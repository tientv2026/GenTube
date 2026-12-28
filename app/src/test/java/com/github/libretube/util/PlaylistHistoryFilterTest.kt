package com.github.libretube.util

import com.github.libretube.db.obj.PlaylistHistoryItem
import com.github.libretube.enums.PlaylistType
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistHistoryFilterTest {
    private fun item(id: String, name: String, playedAt: Long) = PlaylistHistoryItem(
        owner = "local", playlistId = id, playlistType = PlaylistType.PUBLIC, name = name,
        thumbnail = null, videoId = "v", videoTitle = "t", playedAt = playedAt
    )

    @Test fun hiddenKeyStillHidesEntryAfterItIsPlayedAgain() {
        val hidden = setOf(item("PL1", "Nhạc", playedAt = 1).historyKey)
        val list = listOf(item("PL1", "Nhạc", playedAt = 99), item("PL2", "Học", playedAt = 5))
        assertEquals(listOf("PL2"), filterPlaylistHistory(list, "", hidden).map { it.playlistId })
    }

    @Test fun queryMatchesNameWithoutMarks() {
        val list = listOf(item("PL1", "Nhạc chill", 1), item("PL2", "Học tập", 2))
        assertEquals(listOf("PL1"), filterPlaylistHistory(list, "nhac", emptySet()).map { it.playlistId })
    }
}
