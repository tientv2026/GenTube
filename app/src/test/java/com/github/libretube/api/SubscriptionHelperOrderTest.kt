package com.github.libretube.api

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionHelperOrderTest {
    private class Fake {
        val subscribed = mutableSetOf<String>()
        val dates = mutableSetOf<String>()
        val events = mutableListOf<String>()
        val unsubscribeGate = CompletableDeferred<Unit>()
        val unsubscribeEntered = CompletableDeferred<Unit>()
    }

    private fun writes(f: Fake) = SubscriptionWrites(
        subscribe = { id, _, _, _ -> f.events += "sub-start"; f.subscribed += id; f.events += "sub-end" },
        unsubscribe = { id ->
            f.events += "unsub-start"
            f.unsubscribeEntered.complete(Unit)
            f.unsubscribeGate.await() // a slow (network) repository
            f.subscribed -= id
            f.events += "unsub-end"
        },
        insertDate = { id -> f.dates += id },
        deleteDate = { id -> f.dates -= id },
        removeFeed = { }
    )

    @Test
    fun unsubscribeThenQuickResubscribe_endsSubscribed() = runBlocking {
        val f = Fake()
        val w = writes(f)
        f.subscribed += "c"
        f.dates += "c"

        val unsub = async(Dispatchers.IO) { w.unsubscribe("c") }
        f.unsubscribeEntered.await()
        // Undo tapped while the unsubscribe is still in flight
        val resub = async(Dispatchers.IO) { w.subscribe("c", "n", null, false) }
        delay(100)
        f.unsubscribeGate.complete(Unit)
        unsub.await()
        resub.await()

        assertTrue("channel must stay subscribed", "c" in f.subscribed)
        assertTrue("subscription date must exist", "c" in f.dates)
        assertEquals(listOf("unsub-start", "unsub-end", "sub-start", "sub-end"), f.events)
    }
}
