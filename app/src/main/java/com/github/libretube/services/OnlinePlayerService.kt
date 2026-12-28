package com.github.libretube.services

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaItem.SubtitleConfiguration
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleExtractor
import com.github.libretube.R
import com.github.libretube.api.MediaServiceRepository
import com.github.libretube.api.SubscriptionHelper
import com.github.libretube.api.obj.Segment
import com.github.libretube.api.obj.Streams
import com.github.libretube.constants.CustomPlaybackException
import com.github.libretube.constants.IntentData
import com.github.libretube.db.DatabaseHelper
import com.github.libretube.db.DatabaseHolder.Database
import com.github.libretube.extensions.TAG
import com.github.libretube.extensions.parcelable
import com.github.libretube.extensions.setMetadata
import com.github.libretube.extensions.toastFromMainThread
import com.github.libretube.extensions.updateParameters
import com.github.libretube.helpers.NetworkHelper
import com.github.libretube.helpers.PlayerHelper
import com.github.libretube.helpers.PlayerHelper.getSubtitleRoleFlags
import com.github.libretube.parcelable.PlayerData
import com.github.libretube.player.PlaybackSource
import com.github.libretube.player.SabrMediaSource
import com.github.libretube.player.hasDirectUrl
import com.github.libretube.player.manifest.SabrManifest
import com.github.libretube.player.playbackSource
import com.github.libretube.repo.UserDataRepositoryHelper
import com.github.libretube.util.StartupTiming
import com.github.libretube.util.PlaybackRecovery
import com.github.libretube.util.PlayerStartOverride
import com.github.libretube.util.VideoErrorReason
import com.github.libretube.util.VideoPrefetch
import com.github.libretube.util.DeArrowUtil
import com.github.libretube.util.PlayingQueue
import com.github.libretube.util.YoutubeHlsPlaylistParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Loads the selected videos audio in background mode with a notification area.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
open class OnlinePlayerService : AbstractPlayerService() {
    override val isOfflinePlayer: Boolean = false

    // PlaylistId/ChannelId for autoplay
    private var playlistId: String? = null
    private var channelId: String? = null
    private var startTimestampSeconds: Long? = null

    /**
     * The response that gets when called the Api.
     */
    private var streams: Streams? = null

    private val scope = CoroutineScope(Dispatchers.Main)

    /*
    Current job that's loading a new video (the value is null if no video is loading at the moment).
     */
    private var fetchVideoInfoJob: Job? = null
    private var recordedPlaylist = false

    // network drops (e.g. Wi-Fi <-> mobile data while listening): wait, then reload at the same spot
    private val recovery = PlaybackRecovery()
    // written on main, read by startPlayback on IO
    @Volatile private var recoveryVideoId: String? = null
    @Volatile private var recoveryPositionMs = 0L
    private var recoveryPlayWhenReady: Boolean? = null
    private var shownRecoveryNotice = false
    private var destroyed = false
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val recoveryRetry = Runnable { reloadForRecovery() }
    private val recoveryTimeout = Runnable {
        if (recovery.onWaitTimeout() == PlaybackRecovery.Action.GiveUp) showRecoveryGaveUp(null)
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying || recordedPlaylist || !PlayerHelper.watchHistoryEnabled) return
            val source = PlayingQueue.playlistFor(videoId) ?: return
            val video = streams?.toStreamItem(videoId) ?: return
            val item = source.historyItem(
                UserDataRepositoryHelper.playlistHistoryOwner, video, System.currentTimeMillis()
            ) ?: return
            recordedPlaylist = true
            scope.launch {
                runCatching { Database.playlistHistoryDao().record(item) }
                    .onFailure { Log.e(TAG(), "Could not store playlist history", it) }
            }
        }

        override fun onRenderedFirstFrame() {
            StartupTiming.mark("first frame")
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) StartupTiming.mark("ready")
            if (playbackState == Player.STATE_BUFFERING) StartupTiming.mark("buffering")
            when (playbackState) {
                Player.STATE_ENDED -> {
                    if (!isTransitioning) playNextVideo(relatedStreams = streams?.relatedStreams)
                }
                Player.STATE_BUFFERING -> {}
                Player.STATE_READY -> {
                    if (recovery.isRecovering) Log.d(TAG(), "recovered from network loss")
                    endRecovery()
                    // e.g. Play on the headset while waiting resumed the old source: drop the notice
                    if (shownRecoveryNotice) {
                        shownRecoveryNotice = false
                        sessions.forEach { it.setPlaybackException(null) }
                    }
                    // save video to watch history when the video starts playing or is being resumed
                    // waiting for the player to be ready since the video can't be claimed to be watched
                    // while it did not yet start actually, but did buffer only so far
                    if (PlayerHelper.watchHistoryEnabled) {
                        val watchHistoryEntry = streams?.toStreamItem(videoId)
                            ?.toWatchHistoryEntry(exoPlayer?.currentPosition) ?: return

                        scope.launch(Dispatchers.IO) {
                            runCatching {
                                UserDataRepositoryHelper.userDataRepository.addToWatchHistory(watchHistoryEntry)
                            }
                        }
                    }
                }
            }
        }
    }

    override suspend fun onServiceCreated(args: Bundle) {
        val playerData = args.parcelable<PlayerData>(IntentData.playerData)
        if (playerData == null) {
            stopSelf()
            return
        }
        isAudioOnlyPlayer = args.getBoolean(IntentData.audioOnly)

        // get the intent arguments
        videoId = playerData.videoId!!
        playlistId = playerData.playlistId
        channelId = playerData.channelId
        startTimestampSeconds = playerData.timestamp

        if (!playerData.keepQueue) PlayingQueue.clear()

        exoPlayer?.addListener(playerListener)
        updateVideoLoading()
    }

    override suspend fun startPlayback() {
        super.startPlayback()
        StartupTiming.begin(videoId)
        recordedPlaylist = false

        val override = PlayerStartOverride.consume(videoId)
            ?: recoveryPositionMs.takeIf { recoveryVideoId == videoId && it > 0L }
        val timestampMs = override ?: (startTimestampSeconds?.times(1000) ?: 0L)
        startTimestampSeconds = null

        // stop any previous task for loading video info
        fetchVideoInfoJob?.cancelAndJoin()

        // start loading the video info while keeping a reference to the job
        // so that it can be canceled once a different video is loaded
        fetchVideoInfoJob = scope.launch {
            streams = withContext(Dispatchers.IO) {
                try {
                    VideoPrefetch.streams.get(videoId).let {
                        DeArrowUtil.deArrowStreams(it, videoId)
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Log.e(TAG(), e.stackTraceToString())

                    // YouTube's refusals carry English text: show our own sentence instead
                    val reason = VideoErrorReason.of(e)
                    if (reason == null && generateSequence<Throwable>(e) { it.cause }.take(8)
                            .any { it is IOException }
                    ) {
                        val code = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                        val handled = withContext(Dispatchers.Main) { handleFailure(code, e) }
                        if (handled) return@withContext null
                    }
                    val message = reason?.let { getString(it.message) } ?: e.localizedMessage.orEmpty()
                    val errorCode = when {
                        reason?.isFinal == true -> CustomPlaybackException.ERROR_CONTENT_NOT_AVAILABLE
                        reason != null -> CustomPlaybackException.ERROR_RETRYABLE_REASON
                        else -> PlaybackException.ERROR_CODE_IO_UNSPECIFIED
                    }
                    val exception = PlaybackException(
                        message,
                        null,
                        errorCode,
                        Bundle.EMPTY
                    )

                    withContext(Dispatchers.Main) {
                        // e.g. a bot check after the network changed: this error is final for now
                        stopRecovery()
                        // the player may still hold the previous video: Play must not resume it
                        exoPlayer?.clearMediaItems()
                        sessions.forEach { it.setPlaybackException(exception) }
                        toastFromMainThread(message)
                    }

                    return@withContext null
                }
            } ?: return@launch
            StartupTiming.mark("streams")

            streams?.toStreamItem(videoId)?.let {
                // save the current stream to the queue
                PlayingQueue.updateCurrent(it)

                if (!PlayingQueue.hasNext() && PlayingQueue.playlistFor(videoId) == null) {
                    PlayingQueue.updateQueue(it, playlistId, channelId)
                }
                playlistId = null

                // update feed item with newer information, e.g. more up-to-date views
                SubscriptionHelper.submitFeedItemChange(it.toFeedItem())
            }

            launch {
                val segments = getSponsorBlockSegments()
                withContext(Dispatchers.Main) { setSponsorBlockSegments(segments) }
            }

            withContext(Dispatchers.Main) {
                setStreamSource()
                configurePlayer(timestampMs, useSavedPosition = override == null)
            }
        }

        fetchVideoInfoJob?.join()
        fetchVideoInfoJob = null
    }

    private fun configurePlayer(seekToPositionMs: Long, useSavedPosition: Boolean) {
        // seek to the previous position if available
        if (seekToPositionMs != 0L) {
            exoPlayer?.seekTo(seekToPositionMs)
        } else if (useSavedPosition && watchPositionsEnabled) {
            scope.launch(Dispatchers.IO) {
                UserDataRepositoryHelper.userDataRepository.getFromWatchHistory(videoId)?.metadata?.positionMillis?.let {
                    if (!DatabaseHelper.isVideoWatched(it, streams?.duration)) {
                        withContext(Dispatchers.Main) { exoPlayer?.seekTo(it) }
                    }
                }
            }
        }

        exoPlayer?.apply {
            // automatically start playback when using the audio player
            // a reload after a network drop keeps the play/pause state the listener left
            playWhenReady = recoveryPlayWhenReady
                ?: (PlayerHelper.playAutomatically || isAudioOnlyPlayer)
            recoveryPlayWhenReady = null
            StartupTiming.mark("prepare")
            prepare()
        }
    }

    private suspend fun getSponsorBlockSegments(): List<Segment> {
        return runCatching {
            MediaServiceRepository.instance.getSegments(
                videoId,
                sponsorBlockConfig.keys.toList(),
                listOf("skip", "mute", "full", "poi", "chapter")
            ).segments
        }.getOrElse { emptyList() }
    }

    override fun navigateVideo(videoId: String) {
        this.streams = null
        // the user picked a video (or pressed Retry): stop waiting for the network. Retry of the
        // same video still starts where playback stopped.
        stopRecovery()
        recoveryPlayWhenReady = null
        if (videoId != recoveryVideoId) recoveryVideoId = null
        shownRecoveryNotice = false

        super.navigateVideo(videoId)
    }

    override fun handlePlayerError(error: PlaybackException): Boolean {
        val player = exoPlayer
        val id = currentVideoIdOrNull()
        if (player != null && player.currentMediaItem != null && id != null) {
            recoveryVideoId = id
            recoveryPositionMs = player.currentPosition
        }
        return handleFailure(error.errorCode, error)
    }

    /**
     * Playback failed with [errorCode]. Returns true when the failure is being recovered from
     * (or recovery just gave up and showed its own error), false to let the caller show it.
     */
    private fun handleFailure(errorCode: Int, cause: Throwable): Boolean {
        // a fetch that was still running when the player was closed
        if (destroyed) return true
        val wasRecovering = recovery.isRecovering
        val networkUp = NetworkHelper.isInternetValidated(this)
        val action = recovery.onError(errorCode, networkUp, SystemClock.elapsedRealtime())
        Log.d(TAG(), "playback failure $errorCode, network up: $networkUp -> $action")
        when (action) {
            PlaybackRecovery.Action.GiveUp -> {
                stopRecovery()
                if (!wasRecovering) return false
                showRecoveryGaveUp(cause)
                return true
            }
            PlaybackRecovery.Action.WaitForNetwork -> listenForNetwork()
            is PlaybackRecovery.Action.Retry -> scheduleRecoveryRetry(action.delayMs)
        }
        if (!wasRecovering) handler.postDelayed(recoveryTimeout, PlaybackRecovery.MAX_OUTAGE_MS)
        // with the network up (e.g. an expired link) the reload follows in seconds: say nothing
        if (action == PlaybackRecovery.Action.WaitForNetwork) {
            if (!shownRecoveryNotice) toastFromMainThread(getString(R.string.player_waiting_network_toast))
            val waiting = PlaybackException(
                getString(R.string.player_waiting_network),
                cause,
                CustomPlaybackException.ERROR_WAITING_FOR_NETWORK
            )
            sessions.forEach { it.setPlaybackException(waiting) }
            shownRecoveryNotice = true
        }
        return true
    }

    private fun scheduleRecoveryRetry(delayMs: Long) {
        if (destroyed) return
        handler.removeCallbacks(recoveryRetry)
        handler.postDelayed(recoveryRetry, delayMs)
    }

    private fun reloadForRecovery() {
        val id = currentVideoIdOrNull()
        if (destroyed || !recovery.isRecovering || id == null) return
        // keep what an earlier attempt saw; nothing ever loaded: the usual autoplay rule applies
        exoPlayer?.takeIf { it.currentMediaItem != null }?.playWhenReady
            ?.let { recoveryPlayWhenReady = it }
        // not navigateVideo(): it empties the playlist, so Media3 removes the notification and
        // leaves the foreground, and Android refuses to go back to it while the screen is off.
        // Fetching fresh links and swapping the source keeps the notification up.
        CoroutineScope(Dispatchers.IO).launch { startPlayback() }
    }

    // [videoId] is a lateinit of the base class, so `::videoId.isInitialized` is not allowed here
    private fun currentVideoIdOrNull(): String? = runCatching { videoId }.getOrNull()

    private fun listenForNetwork() {
        if (destroyed || networkCallback != null) return
        val connectivityManager = getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (!NetworkHelper.hasValidatedInternet(caps)) return
                handler.post {
                    when (val action = recovery.onNetworkAvailable(SystemClock.elapsedRealtime())) {
                        is PlaybackRecovery.Action.Retry -> scheduleRecoveryRetry(action.delayMs)
                        PlaybackRecovery.Action.GiveUp -> showRecoveryGaveUp(null)
                        else -> Unit
                    }
                }
            }
        }
        runCatching { connectivityManager.registerDefaultNetworkCallback(callback, handler) }
            .onSuccess { networkCallback = callback }
            .onFailure { Log.e(TAG(), "could not listen for the network", it) }
    }

    private fun showRecoveryGaveUp(cause: Throwable?) {
        stopRecovery()
        if (destroyed) return
        shownRecoveryNotice = false
        val message = getString(R.string.player_error_body)
        val exception = PlaybackException(message, cause, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        sessions.forEach { it.setPlaybackException(exception) }
        toastFromMainThread(message)
    }

    /** Playback works again (or the user moved on): forget the outage. */
    private fun endRecovery() {
        stopRecovery()
        recoveryVideoId = null
    }

    private fun stopRecovery() {
        recovery.cancel()
        handler.removeCallbacks(recoveryRetry)
        handler.removeCallbacks(recoveryTimeout)
        networkCallback?.let { callback ->
            runCatching {
                getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(callback)
            }
        }
        networkCallback = null
    }

    override fun onDestroy() {
        destroyed = true
        stopRecovery()
        super.onDestroy()
    }

    /**
     * Sets the [MediaItem] with the [streams] into the [exoPlayer]
     */
    private fun setStreamSource() {
        val streams = streams ?: return

        val source = streams.playbackSource()
        Log.d("GenTubePlayback", "Using $source")
        when (source) {
            PlaybackSource.HLS -> {
                val hlsMediaSourceFactory = HlsMediaSource.Factory(DefaultDataSource.Factory(this))
                    .setPlaylistParserFactory(YoutubeHlsPlaylistParser.Factory())

                val mediaItem = createMediaItem(
                    requireNotNull(streams.hls).toUri(),
                    MimeTypes.APPLICATION_M3U8,
                    streams
                )
                val mediaSource = hlsMediaSourceFactory.createMediaSource(mediaItem)

                setSourceWithSubtitles(mediaSource, streams)
                return
            }
            PlaybackSource.SABR -> {
                val sabrMediaSourceFactory = SabrMediaSource.Factory(
                    SabrManifest(videoId, streams)
                )
                val mediaItem = createMediaItem(
                    requireNotNull(streams.serverAbrStreamingUrl).toUri(),
                    "application/vnd.yt-ump",
                    streams
                )
                val mediaSource = sabrMediaSourceFactory.createMediaSource(mediaItem)
                setSourceWithSubtitles(mediaSource, streams)
                return
            }
            PlaybackSource.DASH -> {
                val directStreams = streams.videoStreams.filter { it.hasDirectUrl() }
                val dashUri = PlayerHelper.createDashSource(streams.copy(videoStreams = directStreams), this)

                val mediaItem = createMediaItem(dashUri, MimeTypes.APPLICATION_MPD, streams)
                exoPlayer?.setMediaItem(mediaItem)
            }
            PlaybackSource.UNAVAILABLE -> {
                // the player may still hold the previous video: Play must not resume it
                exoPlayer?.clearMediaItems()
                val message = ContextCompat.getString(this, R.string.unknown_error)
                val exception = PlaybackException(
                    message,
                    null,
                    PlaybackException.ERROR_CODE_UNSPECIFIED,
                    Bundle.EMPTY
                )
                sessions.forEach { it.setPlaybackException(exception) }
                toastFromMainThread(message)
                return
            }
        }
    }

    private fun setSourceWithSubtitles(mediaSource: MediaSource, streams: Streams) {
        if (streams.subtitles.isEmpty()) {
            exoPlayer?.setMediaSource(mediaSource)
            return
        }
        val mediaSources = listOf<MediaSource>(mediaSource) + streams.subtitles.map {
            val format = Format.Builder()
                .setSampleMimeType(it.mimeType)
                .setLanguage(it.code)
                .setRoleFlags(getSubtitleRoleFlags(it))
                .build()
            val subtitleParserFactory = DefaultSubtitleParserFactory()
            val extractorsFactory = ExtractorsFactory {
                arrayOf(
                    SubtitleExtractor(
                        subtitleParserFactory.create(format), format
                    )
                )
            }
            val progressiveMediaSourceFactory = ProgressiveMediaSource.Factory(
                DefaultDataSource.Factory(this), extractorsFactory
            ).setLoadOnlySelectedTracks(true)
            try {
                // `enableLazyLoadingWithSingleTrack` is private
                val method =
                    ProgressiveMediaSource.Factory::class.java.getDeclaredMethod(
                        "enableLazyLoadingWithSingleTrack",
                        Int::class.java,
                        Format::class.java
                    )
                method.isAccessible = true
                method.invoke(
                    progressiveMediaSourceFactory, SubtitleExtractor.TRACK_ID,
                    format
                        .buildUpon()
                        .setSampleMimeType(MimeTypes.APPLICATION_MEDIA3_CUES)
                        .setCodecs(format.sampleMimeType)
                        .setCueReplacementBehavior(
                            subtitleParserFactory.getCueReplacementBehavior(
                                format
                            )
                        )
                        .build()
                )
            } catch (e: Exception) {
                Log.w(
                    this::class.simpleName,
                    "failed to set subtitle lazy-loading: ${e.stackTrace}"
                )
            }
            progressiveMediaSourceFactory.createMediaSource(MediaItem.fromUri(it.url!!))
        }.toList()

        exoPlayer?.setMediaSource(MergingMediaSource(*mediaSources.toTypedArray()))
    }

    private fun getSubtitleConfigs(): List<SubtitleConfiguration> = streams?.subtitles?.map {
        val roleFlags = getSubtitleRoleFlags(it)
        SubtitleConfiguration.Builder(it.url!!.toUri())
            .setRoleFlags(roleFlags)
            .setLanguage(it.code)
            .setMimeType(it.mimeType).build()
    }.orEmpty()

    private fun createMediaItem(uri: Uri, mimeType: String, streams: Streams) =
        MediaItem.Builder()
            .setUri(uri)
            .setMimeType(mimeType)
            .setSubtitleConfigurations(getSubtitleConfigs())
            .setMetadata(streams, videoId)
            .build()
}
