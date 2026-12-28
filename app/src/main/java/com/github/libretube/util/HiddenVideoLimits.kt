package com.github.libretube.util

import androidx.media3.exoplayer.trackselection.DefaultTrackSelector

/**
 * Load the smallest picture while nobody can see it (home screen, another app, screen off,
 * "Chỉ nghe"), and bring back the user's quality afterwards.
 *
 * Not by turning the video track off: with HLS, ExoPlayer then keeps loading the video variant
 * it had picked. Measured on an emulator: 43–52 MB per 90 s with the screen off, the same as
 * watching; with the smallest picture about 1 MB.
 */
class HiddenVideoLimits(private val selector: DefaultTrackSelector) {
    /** minWidth, minHeight, maxWidth, maxHeight, maxBitrate from before hiding. */
    private var saved: IntArray? = null

    fun apply(hide: Boolean) {
        if (hide == (saved != null)) return
        val p = selector.parameters
        val builder = selector.buildUponParameters()
        if (hide) {
            saved = intArrayOf(
                p.minVideoWidth, p.minVideoHeight, p.maxVideoWidth, p.maxVideoHeight,
                p.maxVideoBitrate
            )
            // nothing fits, so the selector falls back to the smallest picture
            builder.setMinVideoSize(0, 0).setMaxVideoSize(1, 1).setMaxVideoBitrate(1)
        } else {
            val limits = saved ?: return
            builder.setMinVideoSize(limits[0], limits[1])
                .setMaxVideoSize(limits[2], limits[3])
                .setMaxVideoBitrate(limits[4])
            saved = null
        }
        selector.parameters = builder.build()
    }
}
