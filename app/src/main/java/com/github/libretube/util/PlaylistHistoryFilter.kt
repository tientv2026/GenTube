package com.github.libretube.util

import com.github.libretube.db.obj.PlaylistHistoryItem
import com.github.libretube.enums.PlaylistType

/** Identity of a playlist history row (its primary key); playedAt and title can change. */
data class PlaylistHistoryKey(val owner: String, val playlistId: String, val playlistType: PlaylistType)

val PlaylistHistoryItem.historyKey: PlaylistHistoryKey
    get() = PlaylistHistoryKey(owner, playlistId, playlistType)

/** Rows not waiting for removal whose name matches [query] (accents and case ignored). */
fun filterPlaylistHistory(
    list: List<PlaylistHistoryItem>,
    query: String,
    hidden: Set<PlaylistHistoryKey>
): List<PlaylistHistoryItem> {
    val searching = TextSearch.fold(query).isNotEmpty()
    return list.filter {
        it.historyKey !in hidden && (!searching || TextSearch.matchRange(it.name, query) != null)
    }
}
