package com.github.libretube.player

import com.github.libretube.api.obj.PipedStream
import com.github.libretube.api.obj.Streams
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackSourceTest {
    private val video = Streams(
        title = "Sample", description = "", uploader = "", uploaderUrl = null,
        thumbnailUrl = "", category = "", uploaderVerified = false, duration = 120,
        hls = "https://example.org/index.m3u8",
        serverAbrStreamingUrl = "https://example.org/stream", videoPlaybackUstreamerConfig = "AA=="
    )

    @Test fun prefersAdvertisedPlaylist() {
        assertEquals(PlaybackSource.HLS, video.playbackSource())
        assertEquals(PlaybackSource.HLS, video.copy(livestream = true).playbackSource())
    }

    @Test fun keepsSabrForMissingOrInvalidPlaylists() {
        for (url in listOf(null, "", "  ", "not a URL", "file:///local.m3u8")) {
            assertEquals(PlaybackSource.SABR, video.copy(hls = url).playbackSource())
        }
    }

    @Test fun liveWithoutPlaylistNeverUsesSabr() {
        assertEquals(PlaybackSource.UNAVAILABLE, video.copy(hls = null, duration = 0).playbackSource())
    }

    @Test fun dashNeedsADirectVideoUrl() {
        val incomplete = video.copy(hls = null, videoPlaybackUstreamerConfig = null,
            videoStreams = listOf(PipedStream("sabr://123"), PipedStream()))
        assertEquals(PlaybackSource.UNAVAILABLE, incomplete.playbackSource())
        val direct = PipedStream("https://example.org/video.mp4")
        assertEquals(PlaybackSource.DASH, incomplete.copy(videoStreams = incomplete.videoStreams + direct).playbackSource())
    }
}
