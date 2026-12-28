package com.github.libretube.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GroupNameTest {
    private val existing = listOf("Âm nhạc", "Du lịch")

    @Test fun blankNameIsEmpty() {
        assertEquals(GroupNameError.EMPTY, validateGroupName("   ", existing, editing = null))
    }

    @Test fun sameNameAfterFoldingExists() {
        assertEquals(GroupNameError.EXISTS, validateGroupName(" am NHAC", existing, editing = null))
    }

    @Test fun keepingOwnNameWhileEditingIsValid() {
        assertNull(validateGroupName("Âm nhạc ", existing, editing = "Âm nhạc"))
    }

    @Test fun renamingOntoAnotherGroupExists() {
        assertEquals(GroupNameError.EXISTS, validateGroupName("du lich", existing, editing = "Âm nhạc"))
    }

    @Test fun newNameIsValid() {
        assertNull(validateGroupName("Ẩm thực", existing, editing = null))
    }
}
