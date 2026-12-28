package com.github.libretube.ui.extensions

import android.widget.TextView
import com.github.libretube.R
import com.github.libretube.util.DurationLabel

fun TextView.setFormattedDuration(duration: Long, isShort: Boolean?, uploadDate: Long) {
    this.text = DurationLabel.badge(
        duration = duration,
        isShort = isShort == true,
        isUpcoming = uploadDate > System.currentTimeMillis(),
        liveLabel = context.getString(R.string.live_badge),
        upcomingLabel = context.getString(R.string.upcoming),
        shortsLabel = context.getString(R.string.yt_shorts)
    )
}
