package com.github.libretube.util

import com.github.libretube.api.obj.StreamItem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class PlayingQueueAddAsNextTest {
    private fun item(id: String) = StreamItem(url = "/watch?v=$id", title = "t $id")

    @Before @After fun reset() = PlayingQueue.clear()

    private fun queueIds(): List<String> {
        val field = PlayingQueue::class.java.getDeclaredField("queue").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        return (field.get(PlayingQueue) as List<StreamItem>).map { it.url!!.substringAfter("=") }
    }

    @Test fun emptyQueueAppendsInsteadOfThrowing() {
        PlayingQueue.addAsNext(item("a"))
        assertEquals(listOf("a"), queueIds())
    }

    @Test fun insertsRightAfterCurrentItem() {
        PlayingQueue.add(item("a"), item("b"))
        PlayingQueue.updateCurrent(item("a"))
        PlayingQueue.addAsNext(item("c"))
        assertEquals(listOf("a", "c", "b"), queueIds())
    }

    @Test fun currentItemLastAppendsAtEnd() {
        PlayingQueue.add(item("a"), item("b"))
        PlayingQueue.updateCurrent(item("b"))
        PlayingQueue.addAsNext(item("c"))
        assertEquals(listOf("a", "b", "c"), queueIds())
    }

    @Test fun singleCurrentItemGetsNextAfterIt() {
        PlayingQueue.updateCurrent(item("a"))
        PlayingQueue.addAsNext(item("b"))
        assertEquals(listOf("a", "b"), queueIds())
    }
}
