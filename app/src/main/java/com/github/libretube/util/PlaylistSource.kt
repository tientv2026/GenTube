package com.github.libretube.util

import com.github.libretube.api.obj.StreamItem
import com.github.libretube.db.obj.PlaylistHistoryItem
import com.github.libretube.enums.PlaylistType
import com.github.libretube.extensions.toID

data class PlaylistSource(
    val id: String,
    val type: PlaylistType,
    val name: String?,
    val thumbnail: String?,
    /** Known number of videos of the whole playlist (not persisted). */
    val total: Int? = null
) {
    val queueKey: String get() = "$type:$id"

    fun historyItem(owner: String, video: StreamItem, playedAt: Long): PlaylistHistoryItem? {
        val videoId = video.url?.toID()?.takeIf { it.isNotBlank() } ?: return null
        if (id.isBlank()) return null
        return PlaylistHistoryItem(
            owner, id, type, name?.takeIf { it.isNotBlank() } ?: id,
            thumbnail?.takeIf { it.isNotBlank() } ?: video.thumbnail,
            videoId, video.title.orEmpty(), playedAt
        )
    }
}
