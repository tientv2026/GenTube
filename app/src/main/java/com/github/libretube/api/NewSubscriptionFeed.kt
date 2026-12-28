package com.github.libretube.api

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * After a single user-initiated subscribe, fetch that one channel's videos into the local feed
 * cache (in [scope], never blocking the subscribe) and tell screens to re-read the cache.
 */
class NewSubscriptionFeed(
    private val scope: CoroutineScope,
    private val isLocalFeed: () -> Boolean,
    private val isStillSubscribed: suspend (channelId: String) -> Boolean,
    private val removeFeed: suspend (channelId: String) -> Unit,
    private val fetch: suspend (channelId: String) -> Unit
) {
    private val _feedVersion = MutableStateFlow(0L)

    /** Counts completed fetches; a screen created or restarted later still sees it changed. */
    val feedVersion: StateFlow<Long> = _feedVersion.asStateFlow()

    fun onSubscribed(channelId: String): Job = scope.launch {
        if (!isLocalFeed()) return@launch
        try {
            fetch(channelId)
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("GenTube", "feed fetch after subscribe failed", e)
            return@launch
        }
        // The user may have unsubscribed while the fetch ran (outside the write lock): the removal
        // already happened, so drop what the fetch just inserted and do not announce it.
        if (!isStillSubscribed(channelId)) {
            try {
                removeFeed(channelId)
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("GenTube", "removing feed of unsubscribed channel failed", e)
            }
            return@launch
        }
        _feedVersion.update { it + 1 }
    }
}

/** True when a fetch finished that the screen has not yet re-read from the cache. */
fun shouldReloadFeed(version: Long, lastSeen: Long) = version > lastSeen
