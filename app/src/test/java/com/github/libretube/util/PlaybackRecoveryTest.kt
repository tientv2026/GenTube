package com.github.libretube.util

import androidx.media3.common.PlaybackException
import com.github.libretube.util.PlaybackRecovery.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRecoveryTest {
    private val lost = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
    private val badStatus = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS

    @Test
    fun `no network waits instead of failing`() {
        val r = PlaybackRecovery()
        assertEquals(Action.WaitForNetwork, r.onError(lost, networkUp = false, nowMs = 0))
        assertTrue(r.isRecovering)
    }

    @Test
    fun `network coming back retries soon`() {
        val r = PlaybackRecovery()
        r.onError(lost, networkUp = false, nowMs = 0)
        assertEquals(Action.Retry(1_000), r.onNetworkAvailable(nowMs = 120_000))
    }

    @Test
    fun `network callback is ignored when not waiting`() {
        val r = PlaybackRecovery()
        assertNull(r.onNetworkAvailable(nowMs = 0))
        r.onError(lost, networkUp = true, nowMs = 0)
        // a retry is already scheduled: a flapping network must not schedule another
        assertNull(r.onNetworkAvailable(nowMs = 500))
    }

    @Test
    fun `failures with network up back off`() {
        val r = PlaybackRecovery()
        val delays = (0 until 5).map { (r.onError(lost, networkUp = true, nowMs = it * 1_000L) as Action.Retry).delayMs }
        assertEquals(listOf(1_000L, 2_000, 4_000, 8_000, 15_000), delays)
    }

    @Test
    fun `keeps failing with network up gives up`() {
        // e.g. YouTube refusing the stream: do not pretend for ten minutes that the network is down
        val r = PlaybackRecovery()
        repeat(5) { r.onError(lost, networkUp = true, nowMs = 0) }
        assertEquals(Action.GiveUp, r.onError(lost, networkUp = true, nowMs = 0))
    }

    @Test
    fun `losing the network again starts the count over`() {
        val r = PlaybackRecovery()
        repeat(4) { r.onError(lost, networkUp = true, nowMs = 0) }
        assertEquals(Action.WaitForNetwork, r.onError(lost, networkUp = false, nowMs = 0))
        r.onNetworkAvailable(nowMs = 0)
        repeat(5) { assertTrue(r.onError(lost, networkUp = true, nowMs = 0) is Action.Retry) }
    }

    @Test
    fun `gives up after ten minutes of outage`() {
        val r = PlaybackRecovery()
        r.onError(lost, networkUp = false, nowMs = 0)
        assertEquals(Action.GiveUp, r.onNetworkAvailable(nowMs = 10 * 60_000L + 1))
        assertFalse(r.isRecovering)
    }

    @Test
    fun `error after the window gives up`() {
        val r = PlaybackRecovery()
        r.onError(lost, networkUp = true, nowMs = 0)
        assertEquals(Action.GiveUp, r.onError(lost, networkUp = true, nowMs = 10 * 60_000L + 1))
    }

    @Test
    fun `wait timeout gives up only while waiting`() {
        val r = PlaybackRecovery()
        assertNull(r.onWaitTimeout())
        r.onError(lost, networkUp = false, nowMs = 0)
        assertEquals(Action.GiveUp, r.onWaitTimeout())
        assertFalse(r.isRecovering)
    }

    @Test
    fun `bad http status is retried at most three times`() {
        val r = PlaybackRecovery()
        repeat(3) { assertTrue(r.onError(badStatus, networkUp = true, nowMs = 0) is Action.Retry) }
        assertEquals(Action.GiveUp, r.onError(badStatus, networkUp = true, nowMs = 0))
    }

    @Test
    fun `errors that a reload cannot fix give up at once`() {
        val r = PlaybackRecovery()
        listOf(
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_UNSPECIFIED,
        ).forEach { assertEquals(it.toString(), Action.GiveUp, r.onError(it, networkUp = true, nowMs = 0)) }
    }

    @Test
    fun `playing again starts a fresh outage`() {
        val r = PlaybackRecovery()
        repeat(4) { r.onError(lost, networkUp = true, nowMs = 0) }
        r.onPlaybackReady()
        assertFalse(r.isRecovering)
        assertEquals(Action.Retry(1_000), r.onError(lost, networkUp = true, nowMs = 20 * 60_000L))
    }

    @Test
    fun `cancel stops recovery`() {
        val r = PlaybackRecovery()
        r.onError(lost, networkUp = false, nowMs = 0)
        r.cancel()
        assertFalse(r.isRecovering)
        assertNull(r.onNetworkAvailable(nowMs = 1))
    }
}
