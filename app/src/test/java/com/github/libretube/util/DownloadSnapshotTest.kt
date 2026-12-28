package com.github.libretube.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadSnapshotTest {
    @Test
    fun sameItemsIsTheSameDownload() {
        assertTrue(DownloadSnapshot.isSameDownload(listOf(1, 2), listOf(2, 1)))
    }

    @Test
    fun reDownloadGetsNewItemIds() {
        // the Download row is replaced on a new download, so its items get new ids
        assertFalse(DownloadSnapshot.isSameDownload(listOf(1, 2), listOf(7, 8)))
        assertFalse(DownloadSnapshot.isSameDownload(listOf(1, 2), emptyList()))
    }

    @Test
    fun partlyOverlappingIsAnotherDownload() {
        assertFalse(DownloadSnapshot.isSameDownload(listOf(1), listOf(1, 3)))
    }

    @Test
    fun commitDeletesOnlyTheSnapshotDownload() {
        assertTrue(DownloadSnapshot.shouldDelete(listOf(1, 2), null))
        assertTrue(DownloadSnapshot.shouldDelete(listOf(1, 2), listOf(1, 2)))
        // re-downloaded in the undo window: keep it, and do not announce a removal either
        assertFalse(DownloadSnapshot.shouldDelete(listOf(1, 2), listOf(7)))
    }
}
