package com.github.libretube.util

import android.app.Application
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class NextVideoSwitchTest {
    private lateinit var player: ExoPlayer

    @Before
    fun setUp() {
        player = ExoPlayer.Builder(ApplicationProvider.getApplicationContext<Application>()).build()
        player.setMediaItem(MediaItem.fromUri("https://example.invalid/episode-55.mp4"))
        player.playWhenReady = true
    }

    @After
    fun tearDown() = player.release()

    @Test
    fun `switching to the next video keeps the playlist so the notification stays up`() {
        NextVideoSwitch.stopCurrent(player)

        // an empty playlist makes Media3 drop the notification and leave the foreground
        assertEquals(1, player.mediaItemCount)
    }

    @Test
    fun `switching to the next video stops the old one and keeps the play intent`() {
        NextVideoSwitch.stopCurrent(player)

        assertEquals(Player.STATE_IDLE, player.playbackState)
        assertEquals(true, player.playWhenReady)
    }
}
