package com.github.libretube.util

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchHistoryTest {
    @Test
    fun filterIgnoresAccents() {
        assertEquals(listOf("Sơn Tùng"), filterHistory(listOf("Sơn Tùng", "abc"), "son tung"))
    }

    @Test
    fun blankQueryKeepsAll() {
        assertEquals(listOf("a", "b"), filterHistory(listOf("a", "b"), "  "))
    }

    @Test
    fun eleventhEntryDropsOldest() {
        val old = (1..10).map { "q$it" } // newest first
        val result = searchHistoryAfterAdd(old, "new")
        assertEquals(10, result.size)
        assertEquals("new", result.first())
        assertEquals("q9", result.last())
    }

    @Test
    fun duplicateMovesToFrontWithoutDoubling() {
        val result = searchHistoryAfterAdd(listOf("x", "abc", "y"), "ABC ")
        assertEquals(listOf("abc", "x", "y"), result.map { it.trim().lowercase() })
        assertEquals(3, result.size)
    }
}
