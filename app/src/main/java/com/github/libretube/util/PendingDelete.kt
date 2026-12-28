package com.github.libretube.util

import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * Delays a destructive action so the user can undo it: [schedule] starts a per-key timer,
 * [undo] stops it, and [onCommit] runs once per key when the timer ends or [commitAll] is called
 * (e.g. when the screen is left). Each key is independent of the others.
 *
 * [onCommit] may run on a background thread.
 */
class PendingDelete<K : Any>(
    private val onCommit: (K) -> Unit,
    private val delayMs: Long = DEFAULT_DELAY_MS,
    private val scheduler: Scheduler = ExecutorScheduler
) {
    /** Runs [block] after [delayMs]; the returned function cancels it. */
    fun interface Scheduler {
        fun schedule(delayMs: Long, block: () -> Unit): () -> Unit
    }

    private val lock = Any()
    private val pending = LinkedHashMap<K, () -> Unit>()

    fun isPending(key: K): Boolean = synchronized(lock) { pending.containsKey(key) }

    fun schedule(key: K) {
        val cancel = scheduler.schedule(delayMs) { commit(key) }
        val previous = synchronized(lock) { pending.put(key, cancel) }
        previous?.invoke()
    }

    /** @return true if [key] was still pending and is now restored, false if it was already committed. */
    fun undo(key: K): Boolean {
        val cancel = synchronized(lock) { pending.remove(key) } ?: return false
        cancel()
        return true
    }

    fun commitAll() {
        val keys = synchronized(lock) { pending.keys.toList() }
        keys.forEach { commit(it) }
    }

    /**
     * Commits [key] now, e.g. when the Snackbar that offered the undo went away.
     * @return false if [key] was not pending (already undone or committed).
     */
    fun commit(key: K): Boolean {
        val cancel = synchronized(lock) { pending.remove(key) } ?: return false
        cancel()
        onCommit(key)
        return true
    }

    private object ExecutorScheduler : Scheduler {
        private val executor: ScheduledExecutorService by lazy {
            Executors.newSingleThreadScheduledExecutor { runnable ->
                Thread(runnable, "pending-delete").apply { isDaemon = true }
            }
        }

        override fun schedule(delayMs: Long, block: () -> Unit): () -> Unit {
            val future = executor.schedule(block, delayMs, TimeUnit.MILLISECONDS)
            return { future.cancel(false) }
        }
    }

    companion object {
        const val DEFAULT_DELAY_MS = 5500L
    }
}
