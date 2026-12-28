package com.github.libretube.util

import android.app.Application
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class HiddenVideoLimitsTest {
    private lateinit var selector: DefaultTrackSelector
    private lateinit var limits: HiddenVideoLimits

    @Before
    fun setUp() {
        selector = DefaultTrackSelector(ApplicationProvider.getApplicationContext<Application>())
        // the user picked 720p
        selector.parameters = selector.buildUponParameters()
            .setMinVideoSize(Int.MIN_VALUE, 720)
            .setMaxVideoSize(Int.MAX_VALUE, 720)
            .build()
        limits = HiddenVideoLimits(selector)
    }

    @Test
    fun `hidden picture asks for the smallest video and keeps the video track on`() {
        limits.apply(hide = true)

        val p = selector.parameters
        assertEquals(1, p.maxVideoHeight)
        assertEquals(1, p.maxVideoBitrate)
        assertEquals(0, p.minVideoHeight)
        // turning the track off makes HLS keep loading the picture it had picked
        assertFalse(p.disabledTrackTypes.contains(androidx.media3.common.C.TRACK_TYPE_VIDEO))
    }

    @Test
    fun `showing the picture again brings back the user's quality`() {
        limits.apply(hide = true)
        limits.apply(hide = false)

        val p = selector.parameters
        assertEquals(720, p.maxVideoHeight)
        assertEquals(720, p.minVideoHeight)
        assertEquals(Int.MAX_VALUE, p.maxVideoBitrate)
    }

    @Test
    fun `hiding twice still restores the user's quality, not the smallest`() {
        limits.apply(hide = true)
        limits.apply(hide = true)
        limits.apply(hide = false)

        assertEquals(720, selector.parameters.maxVideoHeight)
    }

    @Test
    fun `showing without hiding first changes nothing`() {
        limits.apply(hide = false)

        assertEquals(720, selector.parameters.maxVideoHeight)
    }
}
