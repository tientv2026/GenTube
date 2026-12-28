package com.github.libretube.util

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class StreamPrefetcherTest {
    private val calls = AtomicInteger()
    private var clock = 0L
    private var failNext = false

    private fun prefetcher() = StreamPrefetcher(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        maxAgeMs = 60_000,
        now = { clock }
    ) { id: String ->
        calls.incrementAndGet()
        if (failNext) {
            failNext = false
            throw IllegalStateException("network")
        }
        "streams:$id"
    }

    @Test
    fun getReusesPrefetchedResult() = runBlocking {
        val p = prefetcher()
        p.prefetch("a")
        assertEquals("streams:a", p.get("a"))
        assertEquals(1, calls.get())
    }

    @Test
    fun prefetchIsUsedOnlyOnceSoReloadFetchesFresh() = runBlocking {
        val p = prefetcher()
        p.prefetch("a")
        p.get("a")
        p.get("a")
        assertEquals(2, calls.get())
    }

    @Test
    fun otherVideoIsFetchedDirectly() = runBlocking {
        val p = prefetcher()
        p.prefetch("a")
        assertEquals("streams:b", p.get("b"))
        assertEquals(2, calls.get())
    }

    @Test
    fun stalePrefetchIsIgnored() = runBlocking {
        val p = prefetcher()
        p.prefetch("a")
        clock = 60_001
        p.get("a")
        assertEquals(2, calls.get())
    }

    @Test
    fun failedPrefetchFallsBackToDirectFetch() = runBlocking {
        val p = prefetcher()
        failNext = true
        p.prefetch("a")
        assertEquals("streams:a", p.get("a"))
        assertEquals(2, calls.get())
    }

    @Test
    fun repeatedPrefetchOfSameVideoStartsOneRequest() = runBlocking {
        val p = prefetcher()
        p.prefetch("a")
        p.prefetch("a")
        p.get("a")
        assertEquals(1, calls.get())
    }
}
