package com.github.libretube.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistResumeTest {
    private val ids = (1..213).map { "v$it" }

    @Test fun inProgressEpisodeResumesAtSavedPosition() {
        val p = resumePoint(ids, LastPlayed("v12", 892_000, finished = false))
        assertEquals(ResumePoint(11, "v12", 892_000), p); assertTrue(p!!.inProgress)
    }

    @Test fun finishedEpisodeSuggestsTheNextFromStart() {
        val p = resumePoint(ids, LastPlayed("v12", 1_440_000, finished = true))
        assertEquals(ResumePoint(12, "v13", 0), p); assertFalse(p!!.inProgress)
    }

    @Test fun finishedLastEpisodeHasNoResume() =
        assertNull(resumePoint(ids, LastPlayed("v213", 1_440_000, finished = true)))

    @Test fun neverPlayedOrProgressClearedHasNoResume() {
        assertNull(resumePoint(ids, null))
        assertNull(resumePoint(ids, LastPlayed("v12", null, finished = false)))
        assertNull(resumePoint(ids, LastPlayed("v12", 0, finished = false)))
    }

    @Test fun episodeRemovedFromPlaylistHasNoResume() =
        assertNull(resumePoint(ids, LastPlayed("gone", 892_000, finished = false)))

    @Test fun reorderedPlaylistLooksUpById() =
        assertEquals(201, resumePoint(ids.reversed(), LastPlayed("v12", 892_000, false))!!.index)

    @Test fun repeatedVideoUsesFirstOccurrence() =
        assertEquals(0, resumePoint(listOf("a", "b", "a"), LastPlayed("a", 5_000, false))!!.index)

    @Test fun emptyPlaylistHasNoResume() =
        assertNull(resumePoint(emptyList(), LastPlayed("v12", 892_000, false)))

    @Test fun pageBudgetIsSharedByEveryRecomputeOfOneView() {
        val budget = PageBudget(5)
        // first recompute loads 3 pages, the next ones (return to page, mini player) the rest
        repeat(3) { assertTrue(budget.canLoad); budget.spend() }
        repeat(2) { assertTrue(budget.canLoad); budget.spend() }
        assertFalse(budget.canLoad)
        budget.spend() // never more than the limit, even if called again
        assertFalse(budget.canLoad)
        assertEquals(5, budget.used)
    }

    @Test fun pageBudgetStartsOverForANewView() {
        val budget = PageBudget(5)
        repeat(5) { budget.spend() }
        budget.reset()
        assertTrue(budget.canLoad); assertEquals(0, budget.used)
    }

    // I1: a finished episode that is the last loaded one needs the next page to offer the next episode
    @Test fun finishedLastLoadedEpisodeNeedsNextPage() =
        assertTrue(needsNextPage(index = 99, loadedCount = 100, finished = true, hasMorePages = true))

    @Test fun finishedEpisodeInsideLoadedPageNeedsNoMore() =
        assertFalse(needsNextPage(index = 50, loadedCount = 100, finished = true, hasMorePages = true))

    @Test fun inProgressLastLoadedEpisodeNeedsNoMore() =
        assertFalse(needsNextPage(index = 99, loadedCount = 100, finished = false, hasMorePages = true))

    @Test fun finishedLastEpisodeWithoutMorePagesNeedsNoMore() =
        assertFalse(needsNextPage(index = 212, loadedCount = 213, finished = true, hasMorePages = false))
}
