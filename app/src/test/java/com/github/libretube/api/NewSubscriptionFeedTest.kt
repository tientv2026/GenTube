package com.github.libretube.api

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewSubscriptionFeedTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @Test
    fun subscribe_fetchesFeedForThatChannelAndSignals() = runBlocking {
        val fetched = mutableListOf<String>()
        val feed = NewSubscriptionFeed(scope, isLocalFeed = { true }, isStillSubscribed = { true }, removeFeed = { }) { fetched += it }
        assertEquals(0L, feed.feedVersion.value)

        feed.onSubscribed("x").join()

        assertEquals(listOf("x"), fetched)
        assertEquals(1L, feed.feedVersion.value)
        // a collector that starts late still sees that a fetch completed
        assertEquals(1L, feed.feedVersion.first())
    }

    @Test
    fun subscribe_feedFetchFailure_doesNotFailSubscribe() = runBlocking {
        val feed = NewSubscriptionFeed(scope, isLocalFeed = { true }, isStillSubscribed = { true }, removeFeed = { }) { throw java.io.IOException("offline") }
        // the call returns normally and the failure stays in the background job
        feed.onSubscribed("x").join()
        assertEquals(0L, feed.feedVersion.value)
    }

    @Test
    fun subscribe_nonLocalFeed_doesNotFetch() = runBlocking {
        val fetched = mutableListOf<String>()
        val feed = NewSubscriptionFeed(scope, isLocalFeed = { false }, isStillSubscribed = { true }, removeFeed = { }) { fetched += it }
        feed.onSubscribed("x").join()
        assertEquals(emptyList<String>(), fetched)
        assertEquals(0L, feed.feedVersion.value)
    }

    @Test
    fun shouldReloadFeed_onlyWhenVersionIsNewerThanLastSeen() {
        assertFalse(shouldReloadFeed(version = 0, lastSeen = 0))
        assertTrue(shouldReloadFeed(version = 1, lastSeen = 0))
        assertFalse(shouldReloadFeed(version = 1, lastSeen = 1))
        assertTrue(shouldReloadFeed(version = 3, lastSeen = 1))
    }

    @Test
    fun unsubscribedWhileFetching_removesItsFeedItemsAndDoesNotBump() = runBlocking {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val removed = mutableListOf<String>()
        var subscribed = true
        val feed = NewSubscriptionFeed(
            scope, isLocalFeed = { true },
            isStillSubscribed = { subscribed },
            removeFeed = { removed += it },
            fetch = { gate.await() }
        )
        val job = feed.onSubscribed("x")
        subscribed = false
        gate.complete(Unit)
        job.join()
        assertEquals(listOf("x"), removed)
        assertEquals(0L, feed.feedVersion.value)
    }

    @Test
    fun stillSubscribedAfterFetch_bumpsAndKeepsItems() = runBlocking {
        val removed = mutableListOf<String>()
        val feed = NewSubscriptionFeed(
            scope, isLocalFeed = { true }, isStillSubscribed = { true },
            removeFeed = { removed += it }, fetch = { }
        )
        feed.onSubscribed("x").join()
        assertEquals(emptyList<String>(), removed)
        assertEquals(1L, feed.feedVersion.value)
    }
}
