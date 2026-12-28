package com.github.libretube.player

import com.github.libretube.api.obj.PipedStream
import com.github.libretube.api.obj.Streams
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal enum class PlaybackSource { HLS, SABR, DASH, UNAVAILABLE }

internal fun PipedStream.hasDirectUrl() = url?.toHttpUrlOrNull() != null

// Use the supplied playlist directly, without reconstructing its signed URL.
internal fun Streams.playbackSource(): PlaybackSource = when {
    hls?.toHttpUrlOrNull() != null -> PlaybackSource.HLS
    isLive -> PlaybackSource.UNAVAILABLE
    !serverAbrStreamingUrl.isNullOrBlank() && !videoPlaybackUstreamerConfig.isNullOrBlank() ->
        PlaybackSource.SABR
    videoStreams.any { it.hasDirectUrl() } -> PlaybackSource.DASH
    else -> PlaybackSource.UNAVAILABLE
}
