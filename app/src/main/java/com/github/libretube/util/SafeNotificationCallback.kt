package com.github.libretube.util

import android.app.ForegroundServiceStartNotAllowedException
import android.os.Build
import android.util.Log
import androidx.media3.session.MediaNotification

/**
 * Media3 1.9.2 catches [ForegroundServiceStartNotAllowedException] only on its synchronous
 * notification update. When the artwork finishes loading later, the provider calls back into
 * MediaNotificationManager, which calls startForegroundService() without that catch, so the
 * app crashes if playback is running in the background without a foreground service.
 *
 * This wrapper handles the asynchronous path the same way Media3 handles the synchronous one:
 * log and skip this update. Playback keeps going; the next update tries again.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class SafeNotificationCallback(
    private val delegate: MediaNotification.Provider.Callback
) : MediaNotification.Provider.Callback {
    override fun onNotificationChanged(notification: MediaNotification) {
        try {
            delegate.onNotificationChanged(notification)
        } catch (e: IllegalStateException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                e is ForegroundServiceStartNotAllowedException
            ) {
                Log.w(TAG, "Skipped notification update: foreground start not allowed", e)
                return
            }
            throw e
        }
    }

    private companion object {
        const val TAG = "SafeNotificationCallback"
    }
}
