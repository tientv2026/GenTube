package com.github.libretube.helpers

import com.github.libretube.util.safeIoScope
import com.github.libretube.api.PlaylistsHelper
import com.github.libretube.api.obj.Playlists
import com.github.libretube.enums.PlaylistType
import com.github.libretube.extensions.toID
import com.github.libretube.util.WATCH_LATER_NAME
import com.github.libretube.util.findWatchLaterId
import com.github.libretube.util.playlistsContaining
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * "Xem sau" is a private playlist with the fixed name [WATCH_LATER_NAME], so it syncs like
 * any other playlist.
 */
object WatchLaterHelper {
    private val createLock = Mutex()

    /** Ids of playlists whose videos were just added or removed through "Lưu vào playlist". */
    val playlistChanges = MutableSharedFlow<String>(extraBufferCapacity = 16)

    /** Outlives the screen that started a save, so closing a sheet never drops a write. */
    val saveScope = safeIoScope()

    /** Lookup only: never creates anything. Null while Xem sau does not exist yet. */
    suspend fun findId(): String? = findIdIn { PlaylistsHelper.getPlaylists() }

    internal suspend fun findIdIn(playlists: suspend () -> List<Playlists>): String? =
        findWatchLaterId(playlists().mapNotNull { p -> p.id?.let { it to p.name.orEmpty() } })

    /** The id of Xem sau, creating the playlist once even when called concurrently. */
    suspend fun getOrCreateId(): String? =
        getOrCreateIn({ PlaylistsHelper.getPlaylists() }, { PlaylistsHelper.createPlaylist(WATCH_LATER_NAME) })

    internal suspend fun getOrCreateIn(
        playlists: suspend () -> List<Playlists>,
        create: suspend () -> String?
    ): String? = createLock.withLock { findIdIn(playlists) ?: create() }

    /**
     * Ids of the user's playlists that hold [videoId]; one request per playlist, at most
     * [MAX_CONCURRENT_CHECKS] at a time. Pass [playlists] when the caller already has the list.
     */
    suspend fun savedPlaylistIds(videoId: String, playlists: List<Playlists>? = null): Set<String> {
        val ids = (playlists ?: PlaylistsHelper.getPlaylists()).mapNotNull { it.id }
        return playlistsContaining(ids, MAX_CONCURRENT_CHECKS) { id -> containsVideo(id, videoId) }
    }

    private const val MAX_CONCURRENT_CHECKS = 4

    suspend fun containsVideo(playlistId: String, videoId: String): Boolean =
        PlaylistsHelper.getPlaylist(playlistId, PlaylistType.PRIVATE)
            .relatedStreams.any { it.url?.toID() == videoId }
}
