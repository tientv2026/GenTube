package com.github.libretube.util

import java.text.Normalizer

/** Fixed name of the private playlist used as "Xem sau" (watch later). */
const val WATCH_LATER_NAME = "Xem sau"

/**
 * Playlist id used to open the Xem sau screen while the playlist does not exist yet; opening
 * must not create it. The screen swaps it for the real id once the first video is saved.
 */
const val WATCH_LATER_PENDING_ID = "\u0000watch_later_pending"

/** One row of the "Lưu vào playlist" sheet. [playlistId] is null while Xem sau does not exist yet. */
data class SaveTarget(
    val playlistId: String?,
    val name: String,
    val isWatchLater: Boolean,
    val checked: Boolean
)

fun isWatchLaterName(name: String?): Boolean =
    // case and spacing only: "Xem sâu" is someone else's playlist, not Xem sau
    name != null && Normalizer.normalize(name.trim(), Normalizer.Form.NFC)
        .equals(WATCH_LATER_NAME, ignoreCase = true)

/** First playlist (id to name) whose name is Xem sau, if any. */
fun findWatchLaterId(playlists: List<Pair<String, String>>): String? =
    playlists.firstOrNull { isWatchLaterName(it.second) }?.first

/**
 * Xem sau always comes first (a placeholder when it does not exist yet), then the other
 * playlists in their given order. [containing] holds ids of playlists that already have the video.
 */
fun buildSaveTargets(
    playlists: List<Pair<String, String>>,
    containing: Set<String>
): List<SaveTarget> {
    val watchLaterId = findWatchLaterId(playlists)
    val watchLater = playlists.firstOrNull { it.first == watchLaterId }
        ?.let { SaveTarget(it.first, it.second, isWatchLater = true, checked = it.first in containing) }
        ?: SaveTarget(null, WATCH_LATER_NAME, isWatchLater = true, checked = false)
    val others = playlists.filter { it.first != watchLaterId }
        .map { SaveTarget(it.first, it.second, isWatchLater = false, checked = it.first in containing) }
    return listOf(watchLater) + others
}
