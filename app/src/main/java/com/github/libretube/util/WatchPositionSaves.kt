package com.github.libretube.util

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/**
 * Ids of videos whose watch position was just stored (after the write finished), so a screen
 * that shows progress (e.g. "Xem tiếp" on a playlist) can read it again in the right order.
 */
object WatchPositionSaves {
    private val _saved = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val saved: SharedFlow<String> = _saved

    /** Never suspends; false only if the notice had to be dropped. */
    fun notifySaved(videoId: String): Boolean = _saved.tryEmit(videoId)
}
