package com.github.libretube.util

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class SavedStateCheckTest {
    @Test fun newVideoResetsTheButtonAndWaitsForThePlayer() {
        val gate = SavedStateGate()
        assertTrue(gate.onVideoShown("a"))
        // nothing runs before the player is ready
        assertEquals("a", gate.onPlayerReady())
        assertNull(gate.onPlayerReady())
    }

    @Test fun sameVideoShownAgainNeitherResetsNorChecksAgain() {
        val gate = SavedStateGate()
        gate.onVideoShown("a"); gate.onPlayerReady()
        assertFalse(gate.onVideoShown("a"))
        assertNull(gate.onPlayerReady())
    }

    @Test fun sameVideoShownTwiceBeforeReadyChecksOnce() {
        val gate = SavedStateGate()
        assertTrue(gate.onVideoShown("a"))
        assertFalse(gate.onVideoShown("a"))
        assertEquals("a", gate.onPlayerReady())
        assertNull(gate.onPlayerReady())
    }

    @Test fun switchingVideoBeforeReadyChecksOnlyTheNewOne() {
        val gate = SavedStateGate()
        gate.onVideoShown("a")
        assertTrue(gate.onVideoShown("b"))
        assertEquals("b", gate.onPlayerReady())
    }

    @Test fun newViewForgetsTheCheckedVideo() {
        val gate = SavedStateGate()
        gate.onVideoShown("a"); gate.onPlayerReady()
        gate.reset()
        assertTrue(gate.onVideoShown("a"))
        assertEquals("a", gate.onPlayerReady())
    }

    @Test fun playlistsContainingKeepsOnlyMatchesAndCapsConcurrency() = runBlocking {
        val running = AtomicInteger(0)
        val peak = AtomicInteger(0)
        val found = playlistsContaining((1..10).map { "p$it" }, maxConcurrent = 3) { id ->
            val now = running.incrementAndGet()
            peak.accumulateAndGet(now) { a, b -> maxOf(a, b) }
            delay(20)
            running.decrementAndGet()
            id == "p2" || id == "p7"
        }
        assertEquals(setOf("p2", "p7"), found)
        assertTrue("peak ${peak.get()}", peak.get() in 1..3)
    }
}
