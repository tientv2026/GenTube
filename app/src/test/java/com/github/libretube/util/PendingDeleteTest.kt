package com.github.libretube.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingDeleteTest {
    /** Manual clock: tasks run only when the test calls [advance]. */
    private class FakeScheduler : PendingDelete.Scheduler {
        private class Task(val at: Long, val block: () -> Unit) { var cancelled = false }

        private val tasks = mutableListOf<Task>()
        private var now = 0L

        override fun schedule(delayMs: Long, block: () -> Unit): () -> Unit {
            val task = Task(now + delayMs, block)
            tasks += task
            return { task.cancelled = true }
        }

        fun advance(ms: Long) {
            now += ms
            // runs even cancelled-too-late tasks only if not cancelled, like a real timer
            tasks.filter { !it.cancelled && it.at <= now }.forEach {
                it.cancelled = true
                it.block()
            }
        }
    }

    private val committed = mutableListOf<String>()
    private val scheduler = FakeScheduler()
    private val pending = PendingDelete<String>(
        onCommit = { committed += it },
        delayMs = 5500L,
        scheduler = scheduler
    )

    @Test
    fun undoBeforeDeadlineNeverCommits() {
        pending.schedule("a")
        scheduler.advance(3000)
        assertTrue(pending.undo("a"))
        scheduler.advance(10_000)
        assertEquals(emptyList<String>(), committed)
    }

    @Test
    fun commitAllCommitsExactlyThePendingKeysOnce() {
        pending.schedule("a")
        pending.schedule("b")
        pending.schedule("c")
        pending.undo("b")
        pending.commitAll()
        assertEquals(listOf("a", "c"), committed.sorted())
        // the timers must not commit them a second time
        scheduler.advance(10_000)
        assertEquals(listOf("a", "c"), committed.sorted())
        pending.commitAll()
        assertEquals(2, committed.size)
    }

    @Test
    fun keysAreIndependent() {
        pending.schedule("a")
        scheduler.advance(3000)
        pending.schedule("b")
        scheduler.advance(2600) // a is due (5600 > 5500), b is not (2600 < 5500)
        assertEquals(listOf("a"), committed)
        scheduler.advance(3000)
        assertEquals(listOf("a", "b"), committed)
    }

    @Test
    fun undoOfCommittedKeyReturnsFalse() {
        pending.schedule("a")
        scheduler.advance(6000)
        assertEquals(listOf("a"), committed)
        assertFalse(pending.undo("a"))
        assertFalse(pending.undo("never-scheduled"))
    }

    @Test
    fun isPendingReflectsState() {
        pending.schedule("a")
        assertTrue(pending.isPending("a"))
        pending.undo("a")
        assertFalse(pending.isPending("a"))
    }

    @Test
    fun commitNowCommitsOnlyThatKeyOnceAndCancelsItsTimer() {
        pending.schedule("a")
        pending.schedule("b")
        assertTrue(pending.commit("a"))
        assertEquals(listOf("a"), committed)
        assertFalse(pending.isPending("a"))
        assertFalse(pending.undo("a"))
        // the timer of "a" must not commit it again, "b" is untouched until its own deadline
        scheduler.advance(1000)
        assertEquals(listOf("a"), committed)
        assertFalse(pending.commit("a"))
        assertFalse(pending.commit("never-scheduled"))
        scheduler.advance(10_000)
        assertEquals(listOf("a", "b"), committed)
    }
}
