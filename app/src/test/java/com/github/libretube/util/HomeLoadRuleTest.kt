package com.github.libretube.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLoadRuleTest {
    @Test
    fun allNetworkSectionsFailed_localSectionsEmpty_isError() {
        assertFalse(HomeLoadRule.hasContent(trendingLoaded = false, feedLoaded = false))
    }

    @Test
    fun emptyLocalHistoryAndBookmarks_doNotMaskNetworkFailure() {
        assertFalse(
            HomeLoadRule.hasContent(
                trendingLoaded = false, feedLoaded = false,
                continueCount = 0, bookmarkCount = 0, playlistCount = 0
            )
        )
    }

    @Test
    fun trendingLoaded_feedLegitimatelyEmpty_isContent() {
        assertTrue(HomeLoadRule.hasContent(trendingLoaded = true, feedLoaded = false))
    }

    @Test
    fun feedLoadedEmpty_isContent() {
        assertTrue(HomeLoadRule.hasContent(trendingLoaded = false, feedLoaded = true))
    }

    @Test
    fun nonEmptyLocalSection_isContent() {
        assertTrue(HomeLoadRule.hasContent(false, false, continueCount = 1))
        assertTrue(HomeLoadRule.hasContent(false, false, bookmarkCount = 2))
        assertTrue(HomeLoadRule.hasContent(false, false, playlistCount = 3))
    }
}
