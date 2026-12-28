package com.github.libretube.constants

import androidx.media3.common.PlaybackException

object CustomPlaybackException {
    const val ERROR_CONTENT_NOT_AVAILABLE = PlaybackException.CUSTOM_ERROR_CODE_BASE + 1
    /** YouTube refused for now (e.g. a bot check): show the reason but keep Retry. */
    const val ERROR_RETRYABLE_REASON = PlaybackException.CUSTOM_ERROR_CODE_BASE + 2
    /** The network dropped: the player resumes by itself once it is back (see PlaybackRecovery). */
    const val ERROR_WAITING_FOR_NETWORK = PlaybackException.CUSTOM_ERROR_CODE_BASE + 3
}