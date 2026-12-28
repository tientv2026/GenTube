package com.github.libretube.util

/**
 * Pure text rules for thumbnail duration badges and the view-count line (no Context, so they
 * can be unit tested). Labels are passed in by the caller.
 */
object DurationLabel {
    /** A null, zero or negative duration of a non-short item means a livestream. */
    fun isLive(duration: Long?, isShort: Boolean): Boolean =
        !isShort && (duration == null || duration <= 0L)

    /**
     * @param duration seconds, null/-1/0 for livestreams
     * @param isUpcoming the item is scheduled in the future (shown instead of 00:00)
     */
    fun badge(
        duration: Long?,
        isShort: Boolean,
        isUpcoming: Boolean,
        liveLabel: String,
        upcomingLabel: String,
        shortsLabel: String
    ): String = when {
        isShort -> shortsLabel
        // scheduled premieres have duration -1 too, so this must come before the live checks
        isUpcoming -> upcomingLabel
        duration != null && duration < 0L -> liveLabel
        isLive(duration, false) -> liveLabel
        else -> elapsed(duration!!)
    }

    /** Same output as DateUtils.formatElapsedTime (MM:SS, or H:MM:SS from one hour), but pure. */
    fun elapsed(seconds: Long): String {
        val h = seconds / 3600
        val m = seconds % 3600 / 60
        val s = seconds % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }

    /**
     * "<views><separator><date>", or only the date when the view count is unknown (< 0), so
     * neither "-1 views" nor a stray separator is shown.
     */
    fun viewsAndDate(views: Long, formatViews: (Long) -> String, date: String, separator: String): String =
        if (views < 0L) date else formatViews(views) + separator + date
}
