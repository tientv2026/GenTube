package com.github.libretube.sync

import androidx.test.core.app.ApplicationProvider
import com.github.libretube.constants.PreferenceKeys
import com.github.libretube.helpers.PreferenceHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Task 8: the repository selector reads preferences on every access, so login / logout /
 * a server-type change take effect at once (not frozen at process start).
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [35])
class SyncSelectorTest {
    @Before fun setUp() {
        PreferenceHelper.initialize(ApplicationProvider.getApplicationContext())
        PreferenceHelper.setToken("")
        PreferenceHelper.putString(PreferenceKeys.SYNC_SERVER_TYPE, "libretube")
    }

    @Test fun sessionFollowsLoginAndLogoutWithoutRestart() {
        assertNull(SyncSession.current())
        PreferenceHelper.setToken("jwt")
        val s = SyncSession.current()
        assertNotNull(s)
        assertEquals("jwt", s!!.token)
        PreferenceHelper.setToken("")
        assertNull(SyncSession.current())
    }

    @Test fun sessionFollowsServerTypeChange() {
        PreferenceHelper.setToken("jwt")
        assertNotNull(SyncSession.current())
        PreferenceHelper.putString(PreferenceKeys.SYNC_SERVER_TYPE, "piped")
        assertNull(SyncSession.current())
        PreferenceHelper.putString(PreferenceKeys.SYNC_SERVER_TYPE, "none")
        assertNull(SyncSession.current())
    }
}
