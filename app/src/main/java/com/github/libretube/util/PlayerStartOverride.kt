package com.github.libretube.util

/**
 * One-shot request to start a video at a given position (e.g. "Continue watching").
 * Every way of opening a video ends in `OnlinePlayerService.startPlayback()`, which consumes it.
 */
object PlayerStartOverride {
    const val MAX_AGE_MS = 60_000L

    private var pendingId: String? = null
    private var pendingPositionMs = 0L
    private var pendingAtMs = 0L

    private var resumedId: String? = null
    private var resumedPositionMs = 0L

    @Synchronized
    fun request(videoId: String, positionMs: Long, nowMs: Long = System.currentTimeMillis()) {
        pendingId = videoId
        pendingPositionMs = positionMs.coerceAtLeast(0L)
        pendingAtMs = nowMs
    }

    /** Always clears the pending request, whether or not it matched. */
    @Synchronized
    fun consume(videoId: String, nowMs: Long = System.currentTimeMillis()): Long? {
        val id = pendingId
        val position = pendingPositionMs
        val age = nowMs - pendingAtMs
        pendingId = null

        val result = if (id == videoId && age in 0..MAX_AGE_MS) position else null
        if (result != null && result > 0L) {
            resumedId = videoId
            resumedPositionMs = result
        } else {
            resumedId = null
        }
        return result
    }

    @Synchronized
    fun resumedAt(videoId: String): Long? = if (resumedId == videoId) resumedPositionMs else null

    @Synchronized
    fun reset() {
        pendingId = null
        resumedId = null
    }
}
