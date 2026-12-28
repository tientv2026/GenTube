package com.github.libretube.util

/**
 * Runs operations on one target (e.g. a MediaController that connects asynchronously) strictly
 * in the order they were requested. Operations requested before [attach] wait in a queue.
 * After [close] no new operation runs; the target is released once the queue is drained.
 *
 * Not thread-safe: use it from one thread (the main thread).
 */
class OrderedTargetQueue<T : Any>(private val release: (T) -> Unit) {
    private var target: T? = null
    private val pending = ArrayDeque<(T) -> Unit>()
    private var closed = false
    private var released = false

    fun run(op: (T) -> Unit) {
        if (closed) return
        val current = target
        if (current != null) runSafely(op, current) else pending.addLast(op)
    }

    fun attach(newTarget: T) {
        if (released) {
            release(newTarget)
            return
        }
        target = newTarget
        while (pending.isNotEmpty()) runSafely(pending.removeFirst(), newTarget)
        if (closed) releaseTarget(newTarget)
    }

    /** Queue [finalOp] as the last operation, then release the target once it has run. */
    fun close(finalOp: ((T) -> Unit)? = null) {
        if (closed) return
        finalOp?.let { run(it) }
        closed = true
        target?.let { releaseTarget(it) }
    }

    private fun runSafely(op: (T) -> Unit, on: T) {
        runCatching { op(on) }
    }

    private fun releaseTarget(on: T) {
        if (released) return
        released = true
        target = null
        runCatching { release(on) }
    }
}
