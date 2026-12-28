package com.github.libretube.util

import androidx.media3.common.Player
import com.github.libretube.api.MediaServiceRepository
import com.github.libretube.api.PlaylistsHelper
import com.github.libretube.api.obj.StreamItem
import com.github.libretube.enums.PlaylistType
import com.github.libretube.extensions.move
import com.github.libretube.extensions.runCatchingIO
import com.github.libretube.extensions.toID
import com.github.libretube.helpers.PlayerHelper
import com.github.libretube.obj.ChannelIdentifier
import com.github.libretube.util.PlayingQueue.queueMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Collections

object PlayingQueue {
    // queue is a synchronized list to be safely accessible from different coroutine threads
    private val queue = Collections.synchronizedList(mutableListOf<StreamItem>())
    private val playlistSources = mutableMapOf<String, PlaylistSource>()

    private val _changes = MutableStateFlow(0L)

    /** Bumped on every change of the queue or of the current item, so the UI can refresh. */
    val changes: StateFlow<Long> = _changes.asStateFlow()

    private fun notifyChanged() = _changes.update { it + 1 }

    fun playlistFor(videoId: String) = synchronized(queue) { playlistSources[videoId] }

    private fun trackPlaylist(streams: List<StreamItem>, source: PlaylistSource) = synchronized(queue) {
        streams.forEach { stream -> stream.url?.toID()?.let { playlistSources[it] = source } }
    }

    fun setPlaylist(streams: List<StreamItem>, source: PlaylistSource) {
        clearJobs()
        synchronized(queue) {
            playlistSources.clear()
            setStreams(streams)
            trackPlaylist(streams, source)
        }
    }
    private var currentStream: StreamItem? = null

    private val queueJobs = mutableListOf<Job>()

    /**
     * Current use case of the queue. Do NOT add any offline videos while the [queueMode] is online
     * or vice versa.
     */
    var queueMode: PlayingQueueMode = PlayingQueueMode.ONLINE

    // wrapper around PlayerHelper#repeatMode for compatibility
    var repeatMode: Int
        get() = PlayerHelper.repeatMode
        set(value) {
            PlayerHelper.repeatMode = value
        }

    private fun clearJobs() {
        queueJobs.forEach {
            it.cancel()
        }
        queueJobs.clear()
    }

    fun clear() {
        clearJobs()
        synchronized(queue) {
            playlistSources.clear()
            queue.clear()
        }
        currentStream = null
        notifyChanged()
    }

    /**
     * Remove all items after the current [StreamItem] from the queue
     *
     * I.e., the current and all previous streams are kept
     */
    fun clearAfterCurrent() {
        clearJobs()
        synchronized(queue) {
            // a video opened from outside drops the items after the current one; playlist
            // episodes still in the list stay playlist episodes (anh Tiên 2026-12-26), setStreams
            // forgets the sources of the dropped items
            val newQueue = queue.filterIndexed { index, item -> index <= currentIndex() }
            setStreams(newQueue)
        }
    }

    /**
     * @param skipExisting Whether to skip the [streamItem] if it's already part of the queue
     */
    fun add(vararg streamItem: StreamItem, skipExisting: Boolean = false) = synchronized(queue) {
        for (stream in streamItem) {
            if ((skipExisting && contains(stream)) || stream.title.isNullOrBlank()) continue

            queue.remove(stream)
            queue.add(stream)
        }
        notifyChanged()
    }

    fun addAsNext(streamItem: StreamItem) = synchronized(queue) {
        if (currentStream == streamItem) return
        if (queue.contains(streamItem)) queue.remove(streamItem)
        // an empty queue has no current item: its "next" slot is the end of the list
        queue.add((currentIndex() + 1).coerceAtMost(queue.size), streamItem)
        notifyChanged()
    }

    // return the next item, or if repeating enabled and no video left, the first one of the queue
    fun getNext(): String? = synchronized(queue) {
        val nextItem = queue.getOrNull(currentIndex() + 1)
        if (nextItem != null) return nextItem.url?.toID()

        if (repeatMode == Player.REPEAT_MODE_ALL) return queue.firstOrNull()?.url?.toID()

        return null
    }

    // return the previous item, or if repeating enabled and no video left, the last one of the queue
    fun getPrev(): String? = synchronized(queue) {
        val prevItem = queue.getOrNull(currentIndex() - 1)
        if (prevItem != null) return prevItem.url?.toID()

        if (repeatMode == Player.REPEAT_MODE_ALL) return queue.lastOrNull()?.url?.toID()

        return null
    }

    fun hasPrev() = getPrev() != null

    fun hasNext() = getNext() != null

    fun updateCurrent(streamItem: StreamItem) = synchronized(queue) {
        currentStream = streamItem

        if (!contains(streamItem)) add(streamItem)
        notifyChanged()
    }

    fun isNotEmpty() = queue.isNotEmpty()

    fun isEmpty() = queue.isEmpty()

    fun size() = queue.size

    fun currentIndex(): Int = synchronized(queue) {
        return queue.indexOfFirst {
            it.url?.toID() == currentStream?.url?.toID()
        }.takeIf { it >= 0 } ?: 0
    }

    fun getCurrent(): StreamItem? = currentStream

    /** Label of the queue button, see [PlayerUiRules.queueLabel]. */
    fun queueLabel(): QueueLabel = synchronized(queue) {
        val keys = queue.map { playlistSources[it.url?.toID()]?.queueKey }
        val currentId = currentStream?.url?.toID()
        // not currentIndex(): a current item that is not queued yet (new playlist set, the new
        // episode still loading) must not be shown as the first item (M2)
        val index = queue.indexOfFirst { it.url?.toID() == currentId }
        PlayerUiRules.queueLabel(keys, index, currentId?.let { playlistSources[it]?.total })
    }

    fun contains(streamItem: StreamItem) = synchronized(queue) {
        queue.any { it.url?.toID() == streamItem.url?.toID() }
    }

    // only returns a copy of the queue, no write access
    fun getStreams() = queue.toList()

    fun setStreams(streams: List<StreamItem>) = synchronized(queue) {
        playlistSources.keys.retainAll(streams.mapNotNull { it.url?.toID() }.toSet())
        queue.clear()

        queue.addAll(streams)
        notifyChanged()
    }

    fun remove(index: Int) = synchronized(queue) {
        val removed = queue.removeAt(index)
        if (!contains(removed)) removed.url?.toID()?.let(playlistSources::remove)
        notifyChanged()
        return@synchronized
    }

    fun move(from: Int, to: Int) = synchronized(queue) {
        queue.move(from, to)
        notifyChanged()
    }

    /**
     * Adds a list of videos to the current queue while updating the position of the current stream
     * @param isMainList whether the videos are part of the list that initially has been used to
     * start the queue, either from a channel or playlist. If it's false, the current stream won't
     * be touched, since it's an independent list.
     */
    private fun addToQueueAsync(
        streams: List<StreamItem>, currentStreamItem: StreamItem? = null, isMainList: Boolean = true
    ) = synchronized(queue) {
        if (!isMainList) {
            add(*streams.toTypedArray())
            return
        }
        val currentStream = currentStreamItem ?: this.currentStream
        // if the stream already got added to the queue earlier, although it's not yet
        // been found in the playlist, remove it and re-add it later
        var reAddStream = true
        if (currentStream != null && streams.any { it.url?.toID() == currentStream.url?.toID() }) {
            queue.removeAll { it.url?.toID() == currentStream.url?.toID() }
            reAddStream = false
        }
        // add all new stream items to the queue
        add(*streams.toTypedArray())

        if (currentStream != null && reAddStream) {
            // re-add the stream to the end of the queue
            updateCurrent(currentStream)
        }
    }

    private suspend fun fetchMoreFromPlaylist(
        source: PlaylistSource,
        nextPage: String?,
        isMainList: Boolean
    ) {
        var playlistNextPage = nextPage
        while (playlistNextPage != null) {
            MediaServiceRepository.instance.getPlaylistNextPage(source.id, playlistNextPage).run {
                trackPlaylist(relatedStreams, source)
                addToQueueAsync(relatedStreams, isMainList = isMainList)
                playlistNextPage = this.nextpage
            }
        }
    }

    fun insertPlaylist(playlistId: String, playlistType: PlaylistType, newCurrentStream: StreamItem?) = runCatchingIO {
        val playlist = PlaylistsHelper.getPlaylist(playlistId, playlistType)
        val source = PlaylistSource(playlistId, playlistType, playlist.name, playlist.thumbnailUrl, playlist.videos)
        trackPlaylist(playlist.relatedStreams, source)
        val isMainList = newCurrentStream != null
        addToQueueAsync(playlist.relatedStreams, newCurrentStream, isMainList)
        if (playlist.nextpage == null) return@runCatchingIO
        fetchMoreFromPlaylist(source, playlist.nextpage, isMainList)
    }.let { queueJobs.add(it) }

    private suspend fun fetchMoreFromChannel(channelId: String, nextPage: String?) {
        var channelNextPage = nextPage
        var pageIndex = 1
        while (channelNextPage != null && pageIndex < 10) {
            MediaServiceRepository.instance.getChannelNextPage(channelId, channelNextPage).run {
                addToQueueAsync(relatedStreams)
                channelNextPage = this.nextpage
                pageIndex++
            }
        }
    }

    private fun insertChannel(channelId: String, newCurrentStream: StreamItem) = runCatchingIO {
        val channel = MediaServiceRepository.instance.getChannel(ChannelIdentifier.Id(channelId))
        addToQueueAsync(channel.relatedStreams, newCurrentStream)
        if (channel.nextpage == null) return@runCatchingIO
        fetchMoreFromChannel(channelId, channel.nextpage)
    }.let { queueJobs.add(it) }

    fun insertByVideoId(videoId: String) = runCatchingIO {
        val streams = MediaServiceRepository.instance.getStreams(videoId.toID())
        add(streams.toStreamItem(videoId))
    }

    fun updateQueue(
        streamItem: StreamItem,
        playlistId: String?,
        channelId: String?,
    ) {
        updateCurrent(streamItem)

        if (playlistId != null) {
            val playlistType = PlaylistsHelper.getPlaylistType(playlistId)
            insertPlaylist(playlistId, playlistType, streamItem)
        } else if (channelId != null) {
            insertChannel(channelId, streamItem)
        }
    }
}

enum class PlayingQueueMode {
    ONLINE,
    OFFLINE
}
