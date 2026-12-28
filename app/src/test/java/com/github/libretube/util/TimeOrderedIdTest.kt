package com.github.libretube.util

import com.github.libretube.api.PlaylistsHelper
import com.github.libretube.enums.PlaylistType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeOrderedIdTest {
    @Test fun formatVersionAndVariant() {
        val id = newTimeOrderedId(1_766_700_000_000)
        assertTrue(id, Regex("^[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$").matches(id))
    }

    @Test fun first48BitsAreMillis() {
        val ms = 1_766_700_000_000
        val id = newTimeOrderedId(ms)
        assertEquals(ms, id.replace("-", "").substring(0, 12).toLong(16))
    }

    @Test fun laterMillisSortsAfter() {
        assertTrue(newTimeOrderedId(1000) < newTimeOrderedId(1001))
    }

    @Test fun notMistakenForPublicPlaylist() {
        assertEquals(PlaylistType.PRIVATE, PlaylistsHelper.getPlaylistType(newTimeOrderedId(5)))
    }
}
