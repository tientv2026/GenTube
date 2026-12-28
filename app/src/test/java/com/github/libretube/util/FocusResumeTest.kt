package com.github.libretube.util

import com.github.libretube.util.FocusResume.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusResumeTest {
    private val resume = FocusResume()

    /** Feeds one check per second from [from] to [to] (inclusive) and returns the last step. */
    private fun run(from: Long, to: Long, otherPlaying: Boolean): Step {
        var step = Step.WAIT
        var t = from
        while (t <= to) {
            step = resume.check(t, otherPlaying)
            if (step != Step.WAIT) return step
            t += 1_000
        }
        return step
    }

    @Test
    fun `resumes once the other app has been quiet for 3 seconds`() {
        resume.onFocusLost(0)
        assertEquals(Step.WAIT, run(1_000, 60_000, otherPlaying = true))
        assertEquals(Step.WAIT, resume.check(61_000, false))
        assertEquals(Step.WAIT, resume.check(63_000, false))
        assertEquals(Step.RESUME, resume.check(64_000, false))
        assertFalse(resume.isWaiting)
    }

    @Test
    fun `does not resume before the other app has made any sound`() {
        // Zalo may still be buffering its video: going back now would steal the sound from it
        resume.onFocusLost(0)
        assertEquals(Step.WAIT, run(1_000, 30_000, otherPlaying = false))
    }

    @Test
    fun `a short pause in the other app restarts the quiet count`() {
        resume.onFocusLost(0)
        resume.check(1_000, true)
        resume.check(2_000, false)
        resume.check(4_000, false)
        resume.check(5_000, true)
        assertEquals(Step.WAIT, resume.check(6_000, false))
        assertEquals(Step.WAIT, resume.check(8_000, false))
        assertEquals(Step.RESUME, resume.check(9_000, false))
    }

    @Test
    fun `gives up after 9 minutes so a long listen elsewhere does not end with a surprise`() {
        resume.onFocusLost(0)
        assertEquals(Step.GIVE_UP, run(1_000, 9 * 60_000, otherPlaying = true))
        assertFalse(resume.isWaiting)
        // the other app going quiet afterwards changes nothing
        assertEquals(Step.GIVE_UP, resume.check(9 * 60_000 + 5_000, false))
    }

    @Test
    fun `the other app stopping just before the limit still resumes`() {
        resume.onFocusLost(0)
        run(1_000, 8 * 60_000, otherPlaying = true)
        assertEquals(Step.RESUME, run(8 * 60_000 + 1_000, 8 * 60_000 + 5_000, otherPlaying = false))
    }

    @Test
    fun `cancelling stops the wait`() {
        // the user pressed play or pause themselves
        resume.onFocusLost(0)
        resume.check(1_000, true)
        resume.cancel()
        assertFalse(resume.isWaiting)
        assertEquals(Step.GIVE_UP, run(2_000, 10_000, otherPlaying = false))
    }

    @Test
    fun `losing focus again starts a fresh wait`() {
        resume.onFocusLost(0)
        resume.check(1_000, true)
        resume.onFocusLost(100_000)
        assertTrue(resume.isWaiting)
        // nothing heard since the new loss yet
        assertEquals(Step.WAIT, run(101_000, 120_000, otherPlaying = false))
    }

    @Test
    fun `losing the sound while playing starts the wait`() {
        assertFalse(resume.onPlayWhenReadyChanged(0, playWhenReady = true, focusLost = false))
        assertTrue(resume.onPlayWhenReadyChanged(1_000, playWhenReady = false, focusLost = true))
        assertTrue(resume.isWaiting)
    }

    @Test
    fun `losing the sound after the user paused does not start a wait`() {
        // paused from the notification: the app still holds the sound, so Zalo taking it
        // is reported as a loss too, but the user wanted it paused
        resume.onPlayWhenReadyChanged(0, playWhenReady = true, focusLost = false)
        resume.onPlayWhenReadyChanged(1_000, playWhenReady = false, focusLost = false)
        assertFalse(resume.onPlayWhenReadyChanged(2_000, playWhenReady = false, focusLost = true))
        assertFalse(resume.isWaiting)
    }

    @Test
    fun `pressing play or pause while waiting ends the wait`() {
        resume.onPlayWhenReadyChanged(0, playWhenReady = true, focusLost = false)
        resume.onPlayWhenReadyChanged(1_000, playWhenReady = false, focusLost = true)
        assertFalse(resume.onPlayWhenReadyChanged(2_000, playWhenReady = true, focusLost = false))
        assertFalse(resume.isWaiting)
    }
}
