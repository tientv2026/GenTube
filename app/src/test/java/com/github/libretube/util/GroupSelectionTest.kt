package com.github.libretube.util

import org.junit.Assert.assertEquals
import org.junit.Test

class GroupSelectionTest {
    @Test fun deletingAnEarlierGroupKeepsTheSameGroupSelected() {
        assertEquals(1, reselectGroup(2, listOf("A", "B", "C"), listOf("B", "C")))
    }

    @Test fun deletingTheSelectedGroupFallsBackToAll() {
        assertEquals(GROUP_ALL, reselectGroup(1, listOf("A", "B", "C"), listOf("A", "C")))
    }

    @Test fun renamingAnotherGroupThatMovesKeepsTheSelection() {
        // local rename re-inserts the row, so it can move to the end
        assertEquals(0, reselectGroup(1, listOf("A", "B", "C"), listOf("B", "C", "A2"), renamed = "A" to "A2"))
    }

    @Test fun renamingTheSelectedGroupFollowsItsNewName() {
        assertEquals(1, reselectGroup(0, listOf("A", "B"), listOf("B", "Z"), renamed = "A" to "Z"))
    }

    @Test fun groupCreatedAtTheTopShiftsTheSelection() {
        assertEquals(2, reselectGroup(1, listOf("A", "B"), listOf("N", "A", "B")))
    }

    @Test fun allGroupsStaysAll() {
        assertEquals(GROUP_ALL, reselectGroup(GROUP_ALL, listOf("A"), listOf("N", "A")))
    }
}
