package com.github.libretube.ui.models

import android.content.Intent
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.github.libretube.LibreTubeApp
import com.github.libretube.db.DatabaseHolder.Database
import com.github.libretube.db.obj.DownloadPlaylist
import com.github.libretube.db.obj.DownloadWithItems
import com.github.libretube.helpers.DownloadHelper
import com.github.libretube.receivers.NotificationReceiver.Companion.ACTION_DOWNLOAD_STOP
import com.github.libretube.services.DownloadService
import com.github.libretube.util.DownloadSnapshot
import com.github.libretube.util.PendingDelete
import com.github.libretube.util.safeIoScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DownloadsViewModel : ViewModel() {
    val searchQuery = MutableLiveData<String?>(null)

    /** Keys (video id, or [playlistKey]) removed by the user but not yet deleted (undo window). */
    val hiddenIds = MutableLiveData<Set<String>>(emptySet())

    /** One-shot: emits a key once its files/rows are really gone (not replayed to new collectors). */
    val committed = MutableSharedFlow<String>(extraBufferCapacity = 16)

    private val pendingEntries = mutableMapOf<String, DownloadWithItems>()
    private val pendingPlaylists = mutableMapOf<String, DownloadPlaylist>()
    private val pendingPlaylistVideos = mutableMapOf<String, List<String>>()

    // the undo Snackbar decides when a removal becomes final ([finish]); this timer is only a
    // backstop, longer than any system accessibility timeout, so it never beats a visible Hoàn tác
    private val pendingDelete = PendingDelete<String>(onCommit = ::commit, delayMs = BACKSTOP_MS)
    private val scope = safeIoScope()

    fun setQuery(query: String?) {
        searchQuery.value = query
    }

    /**
     * Whether [entry] is the download that is waiting for its undo window. A video downloaded
     * again in the meantime is another download and stays visible.
     */
    fun isHidden(entry: DownloadWithItems): Boolean {
        val id = entry.download.videoId
        if (id !in hiddenIds.value.orEmpty()) return false
        if (synchronized(pendingEntries) { pendingPlaylistVideos.values.any { id in it } }) return true
        val snapshot = synchronized(pendingEntries) { pendingEntries[id] } ?: return false
        return DownloadSnapshot.isSameDownload(
            snapshot.downloadItems.map { it.id },
            entry.downloadItems.map { it.id }
        )
    }

    fun isHidden(playlist: DownloadPlaylist) = playlistKey(playlist.playlistId) in hiddenIds.value.orEmpty()

    fun remove(entry: DownloadWithItems) {
        val id = entry.download.videoId
        synchronized(pendingEntries) { pendingEntries[id] = entry }
        hide(id)
    }

    /** @param videoIds when not null, these downloaded videos are deleted with the playlist. */
    fun removePlaylist(playlist: DownloadPlaylist, videoIds: List<String>? = null) {
        val key = playlistKey(playlist.playlistId)
        synchronized(pendingEntries) {
            pendingPlaylists[key] = playlist
            if (videoIds != null) pendingPlaylistVideos[key] = videoIds
        }
        hide(key, videoIds.orEmpty())
    }

    private fun hide(key: String, alsoHidden: List<String> = emptyList()) {
        hiddenIds.value = hiddenIds.value.orEmpty() + key + alsoHidden
        pendingDelete.schedule(key)
    }

    /** @return false if the deletion already happened. */
    fun undo(key: String): Boolean {
        if (!pendingDelete.undo(key)) return false
        var alsoHidden: List<String> = emptyList()
        synchronized(pendingEntries) {
            pendingEntries.remove(key)
            pendingPlaylists.remove(key)
            alsoHidden = pendingPlaylistVideos.remove(key).orEmpty()
        }
        hiddenIds.value = hiddenIds.value.orEmpty() - key - alsoHidden.toSet()
        return true
    }

    fun commitAll() = pendingDelete.commitAll()

    /** Makes the removal of [key] final now: its undo Snackbar went away without Hoàn tác. */
    fun finish(key: String) {
        pendingDelete.commit(key)
    }

    private fun commit(key: String) {
        val entry = synchronized(pendingEntries) { pendingEntries.remove(key) }
        val playlist = synchronized(pendingEntries) { pendingPlaylists.remove(key) }
        val videoIds = synchronized(pendingEntries) { pendingPlaylistVideos.remove(key) }
        scope.launch {
            if (playlist != null) {
                Database.downloadDao().deletePlaylistIncludingVideoRefs(playlist)
                videoIds?.forEach { id ->
                    Database.downloadDao().getDownloadById(id)?.let { deleteFiles(it) }
                }
            } else if (entry != null) {
                // the same video may have been downloaded again during the undo window: that new
                // download (same file names) must survive
                val current = Database.downloadDao().getDownloadById(key)
                if (!DownloadSnapshot.shouldDelete(
                        entry.downloadItems.map { it.id },
                        current?.downloadItems?.map { it.id }
                    )
                ) {
                    // nothing was deleted: just stop hiding, and do not announce a removal
                    withContext(Dispatchers.Main) { hiddenIds.value = hiddenIds.value.orEmpty() - key }
                    return@launch
                }
                deleteFiles(entry)
            } else return@launch

            withContext(Dispatchers.Main) {
                hiddenIds.value = hiddenIds.value.orEmpty() - key - videoIds.orEmpty().toSet()
                committed.tryEmit(key)
            }
        }
    }

    private suspend fun deleteFiles(entry: DownloadWithItems) {
        // an unfinished download still runs in the service: stop its job first
        if (DownloadService.IS_DOWNLOAD_RUNNING) {
            val context = LibreTubeApp.instance
            entry.downloadItems.filter { !it.isFinished }.forEach { item ->
                context.startService(
                    Intent(context, DownloadService::class.java).apply {
                        action = ACTION_DOWNLOAD_STOP
                        putExtra("id", item.id)
                    }
                )
            }
            delay(STOP_GRACE_MS)
        }
        DownloadHelper.deleteDownloadIncludingFiles(entry)
    }

    companion object {
        private const val STOP_GRACE_MS = 400L
        private const val BACKSTOP_MS = 150_000L

        fun playlistKey(playlistId: String) = "playlist:$playlistId"
    }
}
