package com.github.libretube.util

/** What the playlist history says was played last, with the watch position read for it. */
data class LastPlayed(val videoId: String, val positionMs: Long?, val finished: Boolean)

/** Episode to continue: [index] is the position in the playlist's original order. */
data class ResumePoint(val index: Int, val videoId: String, val positionMs: Long) {
    val inProgress: Boolean get() = positionMs > 0
}

/**
 * Looks the last played video up by id in [orderedIds] (first occurrence), never by stored index,
 * so a reordered playlist or a removed episode can not open the wrong one.
 * Finished → the next episode from 0:00 if there is one; unknown position → nothing.
 */
fun resumePoint(orderedIds: List<String>, last: LastPlayed?): ResumePoint? {
    if (last == null) return null
    val index = orderedIds.indexOf(last.videoId)
    if (index < 0) return null
    val position = last.positionMs ?: return null
    if (position <= 0L) return null
    if (last.finished) {
        val next = orderedIds.getOrNull(index + 1) ?: return null
        return ResumePoint(index + 1, next, 0L)
    }
    return ResumePoint(index, last.videoId, position)
}

/**
 * The finished episode at [index] is the last one loaded ([loadedCount]) while more pages exist:
 * the next episode is on the next page, so load it before computing the resume point (else the
 * page would hide "Xem tiếp" at every page boundary).
 */
fun needsNextPage(index: Int, loadedCount: Int, finished: Boolean, hasMorePages: Boolean): Boolean =
    finished && hasMorePages && index >= 0 && index == loadedCount - 1

/**
 * Pages that may be loaded to find the episode to continue (Ruling R3). One budget per shown
 * feed, shared by every recompute (return to the page, mini player shown/hidden), so a removed
 * episode can not make the page load the whole playlist bit by bit.
 */
class PageBudget(private val max: Int) {
    var used = 0
        private set
    val canLoad: Boolean get() = used < max

    fun spend() {
        if (used < max) used++
    }

    fun reset() {
        used = 0
    }
}
