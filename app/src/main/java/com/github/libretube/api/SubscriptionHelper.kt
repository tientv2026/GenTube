package com.github.libretube.api

import com.github.libretube.api.obj.Subscription
import com.github.libretube.db.DatabaseHolder
import com.github.libretube.db.obj.SubscriptionDate
import com.github.libretube.db.obj.SubscriptionsFeedItem
import com.github.libretube.repo.FeedProgress
import com.github.libretube.repo.FeedRefresh
import com.github.libretube.repo.FeedRepository
import com.github.libretube.repo.LocalFeedRepository
import com.github.libretube.repo.UserDataRepository
import com.github.libretube.repo.UserDataRepositoryHelper
import com.github.libretube.util.safeIoScope

object SubscriptionHelper {
    @Suppress("DEPRECATION")
    private val userDataRepository: UserDataRepository
        get() = UserDataRepositoryHelper.userDataRepository
    @Suppress("DEPRECATION")
    private val feedRepository: FeedRepository
        get() = UserDataRepositoryHelper.feedRepository

    // process-wide: the feed fetch for a new subscription must outlive the screen that tapped it
    private val newSubscriptionFeed = NewSubscriptionFeed(
        scope = safeIoScope(),
        isLocalFeed = { feedRepository is LocalFeedRepository },
        // null = unknown (e.g. offline server check): keep the items
        isStillSubscribed = { id -> userDataRepository.isSubscribed(id) != false },
        removeFeed = { id -> feedRepository.removeChannel(id) },
        fetch = { channelId -> feedRepository.getFeed(FeedRefresh.OnlySome(listOf(channelId))) }
    )

    /** Increases after a new subscription's videos were fetched into the local feed cache. */
    val feedVersion get() = newSubscriptionFeed.feedVersion

    // one write at a time, so a quick Undo cannot be overtaken by the unsubscribe it undoes
    private val writes = SubscriptionWrites(
        subscribe = { id, name, avatar, verified -> userDataRepository.subscribe(id, name, avatar, verified) },
        unsubscribe = { id -> userDataRepository.unsubscribe(id) },
        // remember when, for the "recently subscribed" sort (not stored by sync servers)
        insertDate = { id ->
            DatabaseHolder.Database.subscriptionDateDao().insert(SubscriptionDate(id, System.currentTimeMillis()))
        },
        deleteDate = { id -> DatabaseHolder.Database.subscriptionDateDao().delete(id) },
        // remove videos from (local) feed
        removeFeed = { id -> feedRepository.removeChannel(id) }
    )

    suspend fun subscribe(
        channelId: String, name: String, uploaderAvatar: String?, verified: Boolean
    ) {
        writes.subscribe(channelId, name, uploaderAvatar, verified)
        // after the write and outside the lock, fire-and-forget (single subscribe only; imports use importSubscriptions)
        newSubscriptionFeed.onSubscribed(channelId)
    }

    suspend fun unsubscribe(channelId: String) = writes.unsubscribe(channelId)

    suspend fun isSubscribed(channelId: String) = userDataRepository.isSubscribed(channelId)
    suspend fun importSubscriptions(newChannels: List<String>) =
        userDataRepository.importSubscriptions(newChannels)

    suspend fun getSubscriptions() =
        userDataRepository.getSubscriptions().sortedBy { it.name.lowercase() }

    /** channelId → thời điểm đăng ký (chỉ kênh đăng ký trên máy này từ bản có tính năng này). */
    suspend fun getSubscriptionDates(): Map<String, Long> =
        DatabaseHolder.Database.subscriptionDateDao().getAll().associate { it.channelId to it.subscribedAt }

    suspend fun getSubscriptionChannelIds() = userDataRepository.getSubscriptionChannelIds()
    suspend fun getFeed(refresh: FeedRefresh, onProgressUpdate: (FeedProgress) -> Unit = {}) =
        feedRepository.getFeed(refresh, onProgressUpdate)

    suspend fun submitFeedItemChange(feedItem: SubscriptionsFeedItem) =
        feedRepository.submitFeedItemChange(feedItem)

    suspend fun submitSubscriptionChannelInfosChanged(subscriptions: List<Subscription>) =
        userDataRepository.submitSubscriptionChannelInfosChanged(subscriptions)
}
