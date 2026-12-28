package com.github.libretube.ui.sheets

import android.os.Bundle
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.core.os.bundleOf
import androidx.fragment.app.setFragmentResult
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.NavHostFragment
import com.github.libretube.R
import com.github.libretube.api.obj.StreamItem
import com.github.libretube.api.obj.WatchHistoryEntryMetadata
import com.github.libretube.constants.IntentData
import com.github.libretube.constants.PreferenceKeys
import com.github.libretube.enums.ShareObjectType
import com.github.libretube.enums.menuoption.VideoBottomSheetItem
import com.github.libretube.extensions.parcelable
import com.github.libretube.extensions.toID
import com.github.libretube.extensions.toastFromMainDispatcher
import com.github.libretube.helpers.DownloadHelper
import com.github.libretube.helpers.NavigationHelper
import com.github.libretube.helpers.PlayerHelper
import com.github.libretube.helpers.PreferenceHelper
import com.github.libretube.helpers.ShareHelper
import com.github.libretube.obj.ShareData
import com.github.libretube.parcelable.PlayerData
import com.github.libretube.repo.UserDataRepositoryHelper
import com.github.libretube.ui.activities.MainActivity
import com.github.libretube.ui.extensions.anchorAboveBottomNav
import com.github.libretube.ui.fragments.SubscriptionsFragment
import com.github.libretube.util.HiddenVideos
import com.github.libretube.util.PlayingQueue
import com.github.libretube.util.PlayingQueueMode
import com.github.libretube.util.safeIoScope
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Dialog with different options for a selected video.
 *
 * Needs the [streamItem] to load the content from the right video.
 */
class VideoOptionsBottomSheet : BaseBottomSheet() {
    private lateinit var streamItem: StreamItem

    private suspend fun onOptionSelect(
        option: VideoBottomSheetItem,
        videoId: String,
        playlistId: String?
    ) {
        when (option) {
            // Start the background mode
            VideoBottomSheetItem.PlayOnBackground -> {
                NavigationHelper.navigateVideo(
                    requireContext(),
                    playerData = PlayerData(
                        videoId = videoId,
                        playlistId = playlistId,
                    ),
                    audioOnlyPlayerRequested = true
                )
            }
            // Add Video to Playlist Dialog
            VideoBottomSheetItem.AddToPlaylist -> {
                SaveToPlaylistSheet.open(parentFragmentManager, streamItem)
            }

            VideoBottomSheetItem.Download -> {
                DownloadHelper.startDownloadDialog(
                    requireContext(),
                    parentFragmentManager,
                    videoId
                )
            }

            VideoBottomSheetItem.Share -> {
                ShareHelper.shareLink(
                    // using parentFragmentManager is important here
                    parentFragmentManager,
                    requireContext(),
                    videoId,
                    ShareObjectType.VIDEO,
                    ShareData(
                        title = streamItem.title,
                        previewImageUrl = streamItem.thumbnail
                    )
                )
            }

            VideoBottomSheetItem.PlayNext -> {
                // nothing is playing: the video itself starts and becomes the queue
                if (startIfNothingPlaying(videoId)) return
                PlayingQueue.addAsNext(streamItem)
                toast(R.string.queue_play_next_done)
            }

            VideoBottomSheetItem.AddToQueue -> {
                if (startIfNothingPlaying(videoId)) return
                PlayingQueue.add(streamItem)
                toast(R.string.queue_added)
            }

            VideoBottomSheetItem.MarkAsWatched -> {
                withContext(Dispatchers.IO) {
                    if (PlayerHelper.watchHistoryEnabled) {
                        runCatching {
                            UserDataRepositoryHelper.userDataRepository.addToWatchHistory(
                                streamItem.toWatchHistoryEntry(
                                    Long.MAX_VALUE
                                )
                            )
                        }
                    }

                    val watchPosition = WatchHistoryEntryMetadata(
                        videoId = videoId,
                        addedDate = -1,
                        finished = true,
                        positionMillis = Long.MAX_VALUE
                    )
                    UserDataRepositoryHelper.userDataRepository
                        .updateWatchHistoryEntry(watchPosition)
                }
                if (PreferenceHelper.getBoolean(PreferenceKeys.HIDE_WATCHED_FROM_FEED, false)) {
                    // get the host fragment containing the current fragment
                    val navHostFragment = (context as MainActivity).supportFragmentManager
                        .findFragmentById(R.id.fragment) as NavHostFragment?
                    // get the current fragment
                    val fragment = navHostFragment?.childFragmentManager?.fragments
                        ?.firstOrNull() as? SubscriptionsFragment
                    fragment?.removeItem(videoId)
                }
                toast(R.string.marked_as_watched_done)
                setFragmentResult(
                    VIDEO_OPTIONS_SHEET_REQUEST_KEY,
                    bundleOf(IS_VIDEO_WATCHED to true)
                )
            }

            VideoBottomSheetItem.NotInterested -> hideFromFeed(videoId)

            VideoBottomSheetItem.MarkAsUnwatched -> {
                withContext(Dispatchers.IO) {
                    try {
                        UserDataRepositoryHelper.userDataRepository.removeFromWatchHistory(
                            videoId
                        )
                    } catch (e: Exception) {
                        context?.toastFromMainDispatcher(e.message.orEmpty())
                    }
                }
                setFragmentResult(
                    VIDEO_OPTIONS_SHEET_REQUEST_KEY,
                    bundleOf(IS_VIDEO_WATCHED to false)
                )
            }
        }
    }

    /**
     * The queue only survives while a player runs (opening a video clears it), so with an empty
     * queue "add to queue" / "play next" starts this video instead, as a row tap would.
     */
    private suspend fun startIfNothingPlaying(videoId: String): Boolean {
        if (PlayingQueue.isNotEmpty()) return false
        withContext(Dispatchers.Main) {
            NavigationHelper.navigateVideo(requireContext(), playerData = PlayerData(videoId = videoId))
        }
        return true
    }

    private suspend fun toast(@StringRes message: Int) = withContext(Dispatchers.Main) {
        context?.let { Toast.makeText(it, message, Toast.LENGTH_SHORT).show() }
    }

    /** "Không quan tâm": hides the video from the feeds, with an Undo that removes the row again. */
    private suspend fun hideFromFeed(videoId: String) {
        val activity = activity ?: return
        // the writes must outlive this sheet, which is dismissed right after the option runs
        val scope = safeIoScope()
        HiddenVideos.store.hide(videoId)
        withContext(Dispatchers.Main) {
            Snackbar.make(
                activity.findViewById(android.R.id.content),
                R.string.hidden_from_feed,
                UNDO_DURATION_MS
            )
                .anchorAboveBottomNav(activity)
                .setAction(R.string.undo) { scope.launch { HiddenVideos.store.unhide(videoId) } }
                .show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        streamItem = arguments?.parcelable(IntentData.streamItem)!!
        val playlistId = arguments?.getString(IntentData.playlistId)

        val videoId = streamItem.url?.toID() ?: return

        setTitle(streamItem.title)

        var optionsList = ordered(buildList {
            add(VideoBottomSheetItem.AddToPlaylist)
            if (!streamItem.isLive) add(VideoBottomSheetItem.Download)
            add(VideoBottomSheetItem.Share)
            add(VideoBottomSheetItem.NotInterested)
        })

        setItems(optionsList) { which ->
            onOptionSelect(optionsList[which], videoId, playlistId)
        }

        // these options are only available for other videos than the currently playing one
        if (PlayingQueue.getCurrent()?.url?.toID() != videoId) {
            getOptionsForNotActivePlayback(videoId) { addedOptions ->
                optionsList = ordered(addedOptions + optionsList)

                setItems(optionsList) { which ->
                    onOptionSelect(optionsList[which], videoId, playlistId)
                }
            }
        }

        super.onCreate(savedInstanceState)
    }

    private fun getOptionsForNotActivePlayback(
        videoId: String,
        onOptionsList: (List<VideoBottomSheetItem>) -> Unit
    ) {
        // List that stores the different menu options. In the future could be add more options here.
        val optionsList: MutableList<VideoBottomSheetItem> =
            mutableListOf(VideoBottomSheetItem.PlayOnBackground)

        // queue options are always offered while the queue is used for online videos
        if (PlayingQueue.queueMode == PlayingQueueMode.ONLINE) {
            optionsList += VideoBottomSheetItem.PlayNext
            optionsList += VideoBottomSheetItem.AddToQueue
        }

        if (!PlayerHelper.watchPositionsAny && !PlayerHelper.watchHistoryEnabled) {
            onOptionsList(optionsList)
            return
        }

        // show the mark as watched or unwatched option if watch positions are enabled
        lifecycleScope.launch(Dispatchers.IO) {
            val watchHistoryEntry =
                UserDataRepositoryHelper.userDataRepository.getFromWatchHistory(videoId)

            if (watchHistoryEntry != null) {
                optionsList += VideoBottomSheetItem.MarkAsUnwatched
            }

            if (watchHistoryEntry?.metadata?.finished != true) {
                optionsList += VideoBottomSheetItem.MarkAsWatched
            }

            withContext(Dispatchers.Main) {
                onOptionsList(optionsList)
            }
        }
    }

    companion object {
        private const val UNDO_DURATION_MS = 5500

        /** Spec order first; the kept LibreTube options (background play, unwatched) come after. */
        private val OPTION_ORDER = listOf(
            VideoBottomSheetItem.AddToQueue,
            VideoBottomSheetItem.PlayNext,
            VideoBottomSheetItem.AddToPlaylist,
            VideoBottomSheetItem.Download,
            VideoBottomSheetItem.Share,
            VideoBottomSheetItem.MarkAsWatched,
            VideoBottomSheetItem.NotInterested,
            VideoBottomSheetItem.PlayOnBackground,
            VideoBottomSheetItem.MarkAsUnwatched,
        )

        private fun ordered(options: List<VideoBottomSheetItem>) =
            options.distinct().sortedBy { OPTION_ORDER.indexOf(it) }

        const val VIDEO_OPTIONS_SHEET_REQUEST_KEY = "video_options_sheet_request_key"
        const val IS_VIDEO_WATCHED = "isVideoWatched"
    }
}
