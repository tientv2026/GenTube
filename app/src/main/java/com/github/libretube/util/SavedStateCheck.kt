package com.github.libretube.util

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * When the player's "Lưu" button checks whether the video is saved: once per video and view,
 * and only after the player is ready, so the playlist requests never compete with the video
 * starting up.
 */
class SavedStateGate {
    private var checkedId: String? = null
    private var pendingId: String? = null

    /**
     * The player shows [id]. True when it is another video than the one last checked or waiting:
     * the button must be reset to "not saved" now and a check waits for [onPlayerReady].
     */
    fun onVideoShown(id: String): Boolean {
        if (id == checkedId || id == pendingId) return false
        checkedId = null
        pendingId = id
        return true
    }

    /** The player is ready: the video to check now, or null when nothing waits. */
    fun onPlayerReady(): String? {
        val id = pendingId ?: return null
        pendingId = null
        checkedId = id
        return id
    }

    /** New view: its button starts unsaved, so the next shown video must be checked again. */
    fun reset() {
        checkedId = null
        pendingId = null
    }
}

/** Ids from [playlistIds] for which [contains] is true, with at most [maxConcurrent] at a time. */
suspend fun playlistsContaining(
    playlistIds: List<String>,
    maxConcurrent: Int,
    contains: suspend (String) -> Boolean
): Set<String> = coroutineScope {
    val permits = Semaphore(maxConcurrent)
    playlistIds.map { id -> async { permits.withPermit { id.takeIf { contains(it) } } } }
        .awaitAll().filterNotNull().toSet()
}
