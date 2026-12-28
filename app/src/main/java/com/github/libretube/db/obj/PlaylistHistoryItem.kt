package com.github.libretube.db.obj

import androidx.room.Entity
import com.github.libretube.enums.PlaylistType

@Entity(tableName = "playlistHistory", primaryKeys = ["owner", "playlistId", "playlistType"])
data class PlaylistHistoryItem(
    val owner: String,
    val playlistId: String,
    val playlistType: PlaylistType,
    val name: String,
    val thumbnail: String?,
    val videoId: String,
    val videoTitle: String,
    val playedAt: Long
)
