package com.github.libretube.util

import androidx.media3.common.Player

object NextVideoSwitch {
    /**
     * Stop the current video before the next one is loaded.
     *
     * Keeps the playlist on purpose: for an empty playlist Media3 removes the notification and
     * the service leaves the foreground, and Android refuses to go back to it while the screen
     * is off, so the next episode would not start (or would be stopped soon after). stop() also
     * lifts the player's error state, so Retry works after an error.
     */
    fun stopCurrent(player: Player) = player.stop()
}
