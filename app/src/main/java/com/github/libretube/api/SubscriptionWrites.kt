package com.github.libretube.api

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The write part of subscribe / unsubscribe, one at a time. Unsubscribe followed by a quick Undo
 * started two unordered coroutines, and the unsubscribe could land last and drop the channel.
 *
 * Only plain writes may run inside: the lock is not reentrant, so nothing in [subscribe] or
 * [unsubscribe] may call back into [SubscriptionWrites].
 */
internal class SubscriptionWrites(
    private val subscribe: suspend (channelId: String, name: String, avatar: String?, verified: Boolean) -> Unit,
    private val unsubscribe: suspend (channelId: String) -> Unit,
    private val insertDate: suspend (channelId: String) -> Unit,
    private val deleteDate: suspend (channelId: String) -> Unit,
    private val removeFeed: suspend (channelId: String) -> Unit
) {
    private val lock = Mutex()

    suspend fun subscribe(channelId: String, name: String, avatar: String?, verified: Boolean) =
        lock.withLock {
            subscribe.invoke(channelId, name, avatar, verified)
            insertDate(channelId)
        }

    suspend fun unsubscribe(channelId: String) = lock.withLock {
        unsubscribe.invoke(channelId)
        deleteDate(channelId)
        removeFeed(channelId)
    }
}
