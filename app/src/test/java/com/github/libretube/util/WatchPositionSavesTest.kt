package com.github.libretube.util

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchPositionSavesTest {
    @Test fun screenWaitingForASaveIsToldOnceItIsStored() = runBlocking {
        val received = async(start = CoroutineStart.UNDISPATCHED) { WatchPositionSaves.saved.first() }
        // the writer never suspends (it runs inside the player's save), so it must not be dropped
        assertTrue(WatchPositionSaves.notifySaved("v12"))
        assertEquals("v12", withTimeout(1_000) { received.await() })
    }

    @Test fun savingWithNobodyListeningIsFine() {
        assertTrue(WatchPositionSaves.notifySaved("v13"))
    }
}
