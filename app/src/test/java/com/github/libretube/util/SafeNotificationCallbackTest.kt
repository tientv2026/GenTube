package com.github.libretube.util

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import androidx.media3.session.MediaNotification
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Media3 1.9.2 catches ForegroundServiceStartNotAllowedException only on its synchronous
 * notification path. When the artwork loads later it calls the provider callback, which goes
 * straight to startForegroundService() and crashes the app if it is in the background
 * (crash seen on the owner's phone, Android 17, 2026-12-26 09:02).
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [35])
class SafeNotificationCallbackTest {
    private val notification = MediaNotification(
        1,
        Notification.Builder(ApplicationProvider.getApplicationContext(), "c").build()
    )

    @Test fun backgroundStartNotAllowed_isSwallowed() {
        var calls = 0
        val safe = SafeNotificationCallback {
            calls++
            throw ForegroundServiceStartNotAllowedException("startForegroundService() not allowed")
        }
        safe.onNotificationChanged(notification)
        assertEquals(1, calls)
    }

    @Test fun otherIllegalState_isRethrown() {
        val safe = SafeNotificationCallback { throw IllegalStateException("other") }
        assertThrows(IllegalStateException::class.java) { safe.onNotificationChanged(notification) }
    }

    @Test fun normalUpdate_isForwarded() {
        var got: MediaNotification? = null
        SafeNotificationCallback { got = it }.onNotificationChanged(notification)
        assertEquals(notification, got)
    }
}
