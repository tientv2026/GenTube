package com.github.libretube.util

import androidx.media3.common.PlaybackException

/**
 * Decides what the player does when playback stops on a network error (e.g. switching between
 * Wi-Fi and mobile data while listening with the screen off): wait for the network, then reload
 * the video at the same spot, like YouTube does. Pure logic, so it is unit-tested; the player
 * service runs the timers and the network callback.
 */
class PlaybackRecovery(
    private val maxOutageMs: Long = MAX_OUTAGE_MS,
) {
    sealed interface Action {
        /** Reload the video after [delayMs]. */
        data class Retry(val delayMs: Long) : Action
        /** Nothing to do until the network is back. */
        data object WaitForNetwork : Action
        /** Stop trying and show the error. */
        data object GiveUp : Action
    }

    private var outageStartMs: Long? = null
    private var waiting = false
    private var retries = 0
    private var badStatusRetries = 0

    val isRecovering get() = outageStartMs != null

    fun onError(errorCode: Int, networkUp: Boolean, nowMs: Long): Action {
        val isBadStatus = errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
        if (errorCode !in RECOVERABLE && !isBadStatus) return giveUp()
        val start = outageStartMs ?: nowMs.also { outageStartMs = it }
        if (nowMs - start > maxOutageMs) return giveUp()
        if (!networkUp) {
            // the network really went away: once it is back, start counting failures again
            waiting = true
            retries = 0
            return Action.WaitForNetwork
        }
        // failing while the network works is not an outage (e.g. YouTube refuses the stream)
        if (retries >= MAX_RETRIES_WITH_NETWORK) return giveUp()
        // a 403 right after the network changed is an expired link that one reload fixes;
        // more of them in a row means YouTube refuses the video
        if (isBadStatus && ++badStatusRetries > MAX_BAD_STATUS_RETRIES) return giveUp()
        waiting = false
        return Action.Retry(BACKOFF_MS[retries.coerceAtMost(BACKOFF_MS.lastIndex)]).also { retries++ }
    }

    /** The default network has internet again. */
    fun onNetworkAvailable(nowMs: Long): Action? {
        if (!waiting) return null
        val start = outageStartMs ?: return null
        if (nowMs - start > maxOutageMs) return giveUp()
        waiting = false
        return Action.Retry(NETWORK_BACK_DELAY_MS)
    }

    /** [maxOutageMs] passed with no network: playing on now would surprise the listener. */
    fun onWaitTimeout(): Action? = if (waiting) giveUp() else null

    fun onPlaybackReady() = reset()

    fun cancel() = reset()

    private fun giveUp(): Action {
        reset()
        return Action.GiveUp
    }

    private fun reset() {
        outageStartMs = null
        waiting = false
        retries = 0
        badStatusRetries = 0
    }

    companion object {
        /** Media3 keeps the player service in the foreground this long after playback stops. */
        const val MAX_OUTAGE_MS = 10 * 60_000L
        const val NETWORK_BACK_DELAY_MS = 1_000L
        private const val MAX_BAD_STATUS_RETRIES = 3
        private const val MAX_RETRIES_WITH_NETWORK = 5
        private val BACKOFF_MS = longArrayOf(1_000, 2_000, 4_000, 8_000, 15_000)

        private val RECOVERABLE = setOf(
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            // a Wi-Fi login page answers with HTML instead of video
            PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
            PlaybackException.ERROR_CODE_TIMEOUT,
        )
    }
}
