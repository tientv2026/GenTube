package com.github.libretube.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveTargetsTest {
    @Test fun watchLaterNameMatchesIgnoringCaseButNotMarks() {
        assertTrue(isWatchLaterName(" xem SAU "))
        assertFalse(isWatchLaterName("Xem sâu"))
        assertFalse(isWatchLaterName("Xém sau"))
        assertTrue(isWatchLaterName("Xem sau"))
        assertFalse(isWatchLaterName("Xem sau 2"))
        assertFalse(isWatchLaterName(null))
    }

    @Test fun missingWatchLaterIsPlaceholderFirst() {
        val targets = buildSaveTargets(listOf("1" to "Nhạc", "2" to "Học"), containing = setOf("2"))
        assertEquals(3, targets.size)
        assertEquals(SaveTarget(null, WATCH_LATER_NAME, isWatchLater = true, checked = false), targets[0])
        assertEquals(SaveTarget("1", "Nhạc", isWatchLater = false, checked = false), targets[1])
        assertEquals(SaveTarget("2", "Học", isWatchLater = false, checked = true), targets[2])
    }

    @Test fun existingWatchLaterMovesToTopOnce() {
        val targets = buildSaveTargets(
            listOf("1" to "Nhạc", "7" to "xem sau", "9" to "Xem sau"),
            containing = setOf("7")
        )
        assertEquals(listOf("7", "1", "9"), targets.map { it.playlistId })
        assertEquals(SaveTarget("7", "xem sau", isWatchLater = true, checked = true), targets[0])
        assertFalse(targets[2].isWatchLater)
    }

    @Test fun findWatchLaterIdPicksFirstMatch() {
        assertEquals("7", findWatchLaterId(listOf("1" to "Nhạc", "7" to "Xem Sau", "9" to "Xem sau")))
        assertNull(findWatchLaterId(listOf("1" to "Nhạc")))
    }
}
