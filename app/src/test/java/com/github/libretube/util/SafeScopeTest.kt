package com.github.libretube.util

import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class SafeScopeTest {
    @Test
    fun failingWriteIsReportedInsteadOfCrashingTheApp() = runBlocking {
        val reported = mutableListOf<Throwable>()
        var crashed: Throwable? = null
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> crashed = e }
        try {
            val scope = safeIoScope { reported += it }
            scope.launch { throw IOException("offline") }.join()

            assertNull(crashed)
            assertEquals(listOf("offline"), reported.map { it.message })
            // one failure must not cancel later writes
            val next = scope.launch { }
            next.join()
            assertTrue(next.isCompleted && !next.isCancelled)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous)
        }
    }
}
