package com.github.libretube.util

import org.junit.Assert.assertEquals
import org.junit.Test

class NavBarVisibilityTest {
    private val items = listOf(1 to true, 2 to false, 3 to true)

    @Test fun showsAHiddenItemKeepingOrder() {
        assertEquals(listOf(1 to true, 2 to true, 3 to true), withItemVisible(items, 2, true))
    }

    @Test fun hidesAVisibleItemKeepingOrder() {
        assertEquals(listOf(1 to true, 2 to false, 3 to false), withItemVisible(items, 3, false))
    }

    @Test fun unknownItemLeavesListUntouched() {
        assertEquals(items, withItemVisible(items, 99, true))
    }

    @Test fun readsVisibility() {
        assertEquals(true, isItemVisible(items, 1))
        assertEquals(false, isItemVisible(items, 2))
        assertEquals(false, isItemVisible(items, 99))
    }
}
