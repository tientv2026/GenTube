package com.github.libretube.sync

import com.github.libretube.enums.SyncServerType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncSessionTest {
    @Test fun cachedOnlyForGenTubeWithToken() {
        assertTrue(useCachedSync(SyncServerType.LIBRETUBE, "jwt"))
        assertFalse(useCachedSync(SyncServerType.LIBRETUBE, " "))
        assertFalse(useCachedSync(SyncServerType.PIPED, "jwt"))
        assertFalse(useCachedSync(SyncServerType.NONE, "jwt"))
    }
}
