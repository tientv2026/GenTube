package com.github.libretube.util

import com.github.libretube.api.obj.StreamItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class HiddenVideoFilterTest {
    private fun item(id: String?) = StreamItem(url = id?.let { "/watch?v=$it" }, title = "t $id")

    @Test fun removesHiddenVideosAndKeepsOrder() {
        val list = listOf(item("a"), item("b"), item("c"))
        assertEquals(listOf("a", "c"), withoutHidden(list, setOf("b")).map { it.url!!.substringAfter("=") })
    }

    @Test fun emptyHiddenSetKeepsSameList() {
        val list = listOf(item("a"))
        assertSame(list, withoutHidden(list, emptySet()))
    }

    @Test fun itemsWithoutUrlAreKept() {
        val list = listOf(item(null), item("a"))
        assertEquals(1, withoutHidden(list, setOf("a")).size)
    }

    @Test fun hideAndUnhideRoundTrip() = runBlocking {
        val store = HiddenVideoIds(FakeHiddenStorage())
        store.hide("a")
        assertEquals(setOf("a"), store.ids.value)
        store.unhide("a")
        assertEquals(emptySet<String>(), store.ids.value)
    }

    @Test fun loadReadsStoredIds() = runBlocking {
        val store = HiddenVideoIds(FakeHiddenStorage(mutableSetOf("x")))
        store.ensureLoaded()
        assertEquals(setOf("x"), store.ids.value)
    }

    private class FakeHiddenStorage(val data: MutableSet<String> = mutableSetOf()) : HiddenVideoStorage {
        override suspend fun all() = data.toSet()
        override suspend fun add(id: String, at: Long) { data += id }
        override suspend fun remove(id: String) { data -= id }
    }
}
