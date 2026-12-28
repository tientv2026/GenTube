package com.github.libretube.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerUiRulesTest {
    @Test fun upcomingCountsOnlyVideosAfterTheCurrentOne() {
        assertEquals(0, PlayerUiRules.upcomingCount(size = 0, currentIndex = 0))
        assertEquals(0, PlayerUiRules.upcomingCount(size = 1, currentIndex = 0))
        assertEquals(3, PlayerUiRules.upcomingCount(size = 4, currentIndex = 0))
        assertEquals(1, PlayerUiRules.upcomingCount(size = 4, currentIndex = 2))
        assertEquals(0, PlayerUiRules.upcomingCount(size = 4, currentIndex = 3))
    }

    @Test fun upcomingNeverNegativeForBrokenIndex() {
        assertEquals(0, PlayerUiRules.upcomingCount(size = 2, currentIndex = 5))
        assertEquals(2, PlayerUiRules.upcomingCount(size = 2, currentIndex = -1))
    }

    @Test fun queueSheetIsEmptyWhenOnlyTheCurrentVideoIsQueued() {
        assertTrue(PlayerUiRules.isQueueEmpty(size = 0))
        assertTrue(PlayerUiRules.isQueueEmpty(size = 1))
        assertFalse(PlayerUiRules.isQueueEmpty(size = 2))
    }

    @Test fun skippedSecondsCountsFromCurrentPositionToSegmentEnd() {
        // segment 10 s .. 40.4 s, skipped at 12.0 s -> 28.4 s -> 28
        assertEquals(28, PlayerUiRules.skippedSeconds(positionMs = 12_000, segmentEndSec = 40.4f))
        // rounds to nearest second
        assertEquals(29, PlayerUiRules.skippedSeconds(positionMs = 12_000, segmentEndSec = 40.6f))
    }

    @Test fun skippedSecondsIsAtLeastOne() {
        assertEquals(1, PlayerUiRules.skippedSeconds(positionMs = 39_900, segmentEndSec = 40.0f))
        assertEquals(1, PlayerUiRules.skippedSeconds(positionMs = 41_000, segmentEndSec = 40.0f))
    }

    @Test fun playlistEpisodeShowsPositionAndKnownTotal() =
        assertEquals(QueueLabel.Playlist(12, 213), PlayerUiRules.queueLabel(List(100) { "PUBLIC:PL1" }, 11, 213))
    @Test fun playlistTotalFallsBackToQueuedEpisodes() =
        assertEquals(QueueLabel.Playlist(3, 5), PlayerUiRules.queueLabel(List(5) { "k" }, 2, null))
    @Test fun lastEpisodeKeepsTheButton() =
        assertEquals(QueueLabel.Playlist(5, 5), PlayerUiRules.queueLabel(List(5) { "k" }, 4, null))
    @Test fun addedSingleVideoShowsUpcomingNotPlaylist() =
        assertEquals(QueueLabel.Upcoming(1), PlayerUiRules.queueLabel(listOf("k", "k", null, "k"), 2, 3))
    @Test fun playlistPositionSkipsVideosAddedInBetween() =
        assertEquals(QueueLabel.Playlist(2, 2), PlayerUiRules.queueLabel(listOf(null, "k", null, "k"), 3, null))
    @Test fun singleVideoCountsOnlyWhatComesNext() {
        assertEquals(QueueLabel.Upcoming(3), PlayerUiRules.queueLabel(listOf(null, null, null, null), 0, null))
        assertEquals(QueueLabel.Hidden, PlayerUiRules.queueLabel(listOf(null, null, null, null), 3, null))
        assertEquals(QueueLabel.Hidden, PlayerUiRules.queueLabel(emptyList(), -1, null))
    }
    @Test fun chaptersHiddenWhenOnlyTheDefaultStart() {
        assertFalse(PlayerUiRules.showChapters(emptyList()))
        assertFalse(PlayerUiRules.showChapters(listOf(0L)))
        assertFalse(PlayerUiRules.showChapters(listOf(0L, 0L)))
        assertFalse(PlayerUiRules.showChapters(listOf(-1L)))
        assertTrue(PlayerUiRules.showChapters(listOf(0L, 120L)))
        assertTrue(PlayerUiRules.showChapters(listOf(95L)))
    }
}
