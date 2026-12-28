package com.github.libretube.util

import com.github.libretube.api.obj.StreamItem
import com.github.libretube.enums.PlaylistType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class PlayingQueueLabelTest {
    private fun item(id: String) = StreamItem(url = "/watch?v=$id", title = "t $id")
    private val episodes = (0..12).map { item("ep$it") }
    private val source = PlaylistSource("PL1", PlaylistType.PUBLIC, "CS50", null, total = 13)

    @Before @After fun reset() = PlayingQueue.clear()

    // M2: a current item outside the queue has no position yet; never guess "Tập 1"
    @Test fun currentOutsideQueueIsHidden() =
        assertEquals(QueueLabel.Hidden, PlayerUiRules.queueLabel(listOf("k", "k", "k"), -1, 13))

    @Test fun newPlaylistWhileOldVideoStillCurrentIsHidden() {
        PlayingQueue.updateCurrent(item("old"))
        PlayingQueue.setPlaylist(episodes, source)
        assertEquals(QueueLabel.Hidden, PlayingQueue.queueLabel())
        PlayingQueue.updateCurrent(episodes[7])
        assertEquals(QueueLabel.Playlist(8, 13), PlayingQueue.queueLabel())
    }

    // Anh Tiên 2026-12-26: an episode picked from the list is still part of the playlist, even
    // after a video from outside the playlist was played in between
    @Test fun episodePickedFromListAfterLoneVideoIsBackInThePlaylist() {
        PlayingQueue.setPlaylist(episodes, source)
        PlayingQueue.updateCurrent(episodes[7])
        PlayingQueue.clearAfterCurrent()
        val lone = item("lone")
        PlayingQueue.add(lone)
        PlayingQueue.updateCurrent(lone)
        assertEquals(QueueLabel.Hidden, PlayingQueue.queueLabel())
        PlayingQueue.updateCurrent(episodes[1])
        assertEquals(QueueLabel.Playlist(2, 13), PlayingQueue.queueLabel())
    }

    // Anh Tiên 2026-12-26: starting from episode 4 of the playlist page plays the whole playlist
    @Test fun startingFromEpisodeFourIsPlayingThePlaylist() {
        PlayingQueue.setPlaylist(episodes, source)
        PlayingQueue.updateCurrent(episodes[3])
        assertEquals(QueueLabel.Playlist(4, 13), PlayingQueue.queueLabel())
    }
}
