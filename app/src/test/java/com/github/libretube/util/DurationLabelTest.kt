package com.github.libretube.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DurationLabelTest {
    private fun badge(duration: Long?, isShort: Boolean = false, upcoming: Boolean = false) =
        DurationLabel.badge(duration, isShort, upcoming, "LIVE", "UPCOMING", "SHORTS")

    @Test fun liveWithMinusOneShowsLive() {
        assertEquals("LIVE", badge(-1))
    }

    @Test fun liveWithZeroOrNullShowsLive() {
        assertEquals("LIVE", badge(0))
        assertEquals("LIVE", badge(null))
    }

    @Test fun normalDurationUnchanged() {
        assertEquals("02:05", badge(125))
        assertEquals("1:00:00", badge(3600))
        assertFalse(DurationLabel.isLive(3600, false))
    }

    @Test fun shortIsNeverLive() {
        assertEquals("SHORTS", badge(0, isShort = true))
        assertEquals("SHORTS", badge(-1, isShort = true))
        assertFalse(DurationLabel.isLive(0, true))
        assertTrue(DurationLabel.isLive(0, false))
    }

    @Test fun upcomingStillShowsUpcoming() {
        assertEquals("UPCOMING", badge(0, upcoming = true))
        assertEquals("02:05", badge(125, upcoming = false))
    }

    @Test fun unknownViewsAreHiddenWithoutSeparator() {
        val fmt = { v: Long -> "$v views" }
        assertEquals("2 days ago", DurationLabel.viewsAndDate(-1, fmt, "2 days ago", " • "))
        assertEquals("5 views • 2 days ago", DurationLabel.viewsAndDate(5, fmt, "2 days ago", " • "))
        assertEquals("0 views • d", DurationLabel.viewsAndDate(0, fmt, "d", " • "))
    }

    @Test
    fun scheduledPremiereWithNegativeDurationIsUpcomingNotLive() {
        assertEquals("UPCOMING", badge(-1, upcoming = true))
        assertEquals("SHORTS", badge(-1, isShort = true, upcoming = true))
    }
}
