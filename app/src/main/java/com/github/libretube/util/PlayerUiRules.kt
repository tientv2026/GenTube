package com.github.libretube.util

import kotlin.math.roundToInt

/**
 * Pure rules for the v2 player screen (spec section 4 / 4.1), kept free of Android types
 * so they can be unit-tested.
 */
sealed interface QueueLabel {
    data object Hidden : QueueLabel
    /** "Danh sách · Tập position/total" */
    data class Playlist(val position: Int, val total: Int) : QueueLabel
    /** "Tiếp theo · count" */
    data class Upcoming(val count: Int) : QueueLabel
}

object PlayerUiRules {
    /** Number of queued videos after the one that is playing ("Tiếp theo · n"). */
    fun upcomingCount(size: Int, currentIndex: Int): Int =
        (size - currentIndex.coerceAtLeast(-1) - 1).coerceAtLeast(0)

    /**
     * The queue sheet shows its empty state when nothing but the current video is queued.
     * LibreTube always keeps the playing video in the queue, so a single item means "empty".
     */
    fun isQueueEmpty(size: Int): Boolean = size <= 1

    /** Seconds jumped over by an automatic SponsorBlock skip, at least 1. */
    fun skippedSeconds(positionMs: Long, segmentEndSec: Float): Int =
        ((segmentEndSec * 1000f - positionMs) / 1000f).roundToInt().coerceAtLeast(1)

    /**
     * Label of the queue button. [playlistKeys][i] is the playlist key of queue item i
     * (null = a single video). Playing a playlist episode shows its position; a single
     * video shows how many items follow it. [currentIndex] -1 (not queued) is hidden.
     */
    fun queueLabel(playlistKeys: List<String?>, currentIndex: Int, knownTotal: Int?): QueueLabel {
        // -1: the playing video is not in the queue (yet), so there is no position to show
        if (currentIndex < 0) return QueueLabel.Hidden
        val key = playlistKeys.getOrNull(currentIndex)
        if (key != null) {
            val position = playlistKeys.take(currentIndex + 1).count { it == key }
            val inQueue = playlistKeys.count { it == key }
            return QueueLabel.Playlist(position, maxOf(knownTotal ?: 0, inQueue))
        }
        val n = upcomingCount(playlistKeys.size, currentIndex)
        return if (n > 0) QueueLabel.Upcoming(n) else QueueLabel.Hidden
    }

    /** The chapter button is useful only when there is a start other than the default 0. */
    fun showChapters(starts: List<Long>): Boolean {
        val valid = starts.filter { it >= 0 }.toSet()
        return valid.isNotEmpty() && valid != setOf(0L)
    }
}
