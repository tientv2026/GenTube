package com.github.libretube.util

import com.github.libretube.api.obj.StreamItem
import com.github.libretube.enums.PlaylistType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistHistoryTest {
    private val first = StreamItem(url = "/watch?v=first", title = "First", thumbnail = "cover")
    private val second = StreamItem(url = "/watch?v=second", title = "Second")
    private val source = PlaylistSource("PL1", PlaylistType.PUBLIC, "Tutorial", null)

    @After fun reset() = PlayingQueue.clear()

    @Test fun nextVideoRetainsPlaylistAndSwitchingListsReplacesSource() {
        PlayingQueue.setPlaylist(listOf(first, second), source)
        PlayingQueue.updateCurrent(first)
        assertEquals("second", PlayingQueue.getNext())
        assertEquals(source, PlayingQueue.playlistFor("second"))
        val other = source.copy(id = "2", type = PlaylistType.PRIVATE)
        PlayingQueue.setPlaylist(listOf(second), other)
        assertNull(PlayingQueue.playlistFor("first"))
        assertEquals(other, PlayingQueue.playlistFor("second"))
    }

    @Test fun removedThenReaddedVideoDoesNotInheritAPlaylist() {
        PlayingQueue.setPlaylist(listOf(first, second), source)
        PlayingQueue.remove(1)
        PlayingQueue.add(second)
        assertNull(PlayingQueue.playlistFor("second"))
    }

    // Anh Tiên 2026-12-26: opening a video from outside keeps the playlist episodes still in the
    // list as playlist episodes; only the items after the current one leave the queue
    @Test fun videoFromOutsideKeepsEpisodesStillInTheList() {
        PlayingQueue.setPlaylist(listOf(first, second), source)
        PlayingQueue.updateCurrent(first)
        PlayingQueue.clearAfterCurrent()
        assertEquals(source, PlayingQueue.playlistFor("first"))
        assertNull(PlayingQueue.playlistFor("second"))
        val lone = StreamItem(url = "/watch?v=lone", title = "Lone")
        PlayingQueue.add(lone)
        assertNull(PlayingQueue.playlistFor("lone"))
    }

    @Test fun snapshotUsesVideoCoverAndRejectsMissingIds() {
        val row = requireNotNull(source.historyItem("local", first, 13))
        assertEquals("cover", row.thumbnail)
        assertEquals("first", row.videoId)
        assertEquals("First", row.videoTitle)
        assertEquals(13L, row.playedAt)
        assertNull(source.historyItem("local", StreamItem(), 14))
        assertNull(source.copy(id = "").historyItem("local", second, 15))
    }
}
