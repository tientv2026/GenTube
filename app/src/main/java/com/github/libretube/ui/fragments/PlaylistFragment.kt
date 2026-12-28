package com.github.libretube.ui.fragments

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.os.Bundle
import android.os.Parcelable
import android.text.format.DateUtils
import android.util.Log
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.text.parseAsHtml
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.setPadding
import androidx.appcompat.widget.TooltipCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.github.libretube.R
import com.github.libretube.api.MediaServiceRepository
import com.github.libretube.api.PlaylistsHelper
import com.github.libretube.api.obj.Playlist
import com.github.libretube.api.obj.StreamItem
import com.github.libretube.constants.IntentData
import com.github.libretube.constants.PreferenceKeys
import com.github.libretube.databinding.FragmentPlaylistBinding
import com.github.libretube.db.DatabaseHelper
import com.github.libretube.db.DatabaseHolder.Database
import com.github.libretube.enums.PlaylistType
import com.github.libretube.enums.menuoption.PlayListSortModeBottomSheetItem
import com.github.libretube.extensions.TAG
import com.github.libretube.extensions.ceilHalf
import com.github.libretube.extensions.dpToPx
import com.github.libretube.extensions.toID
import com.github.libretube.extensions.toastFromMainDispatcher
import com.github.libretube.helpers.ImageHelper
import com.github.libretube.ui.activities.AbstractPlayerHostActivity
import com.github.libretube.ui.activities.MainActivity
import com.github.libretube.util.isWatchLaterName
import com.github.libretube.helpers.WatchLaterHelper
import com.github.libretube.helpers.NavigationHelper
import com.github.libretube.helpers.PlayerHelper
import com.github.libretube.helpers.PreferenceHelper
import com.github.libretube.parcelable.PlayerData
import com.github.libretube.repo.UserDataRepositoryHelper
import com.github.libretube.ui.adapters.PlaylistAdapter
import com.github.libretube.ui.adapters.PlaylistItem
import com.github.libretube.ui.base.BaseActivity
import com.github.libretube.ui.base.DynamicLayoutManagerFragment
import com.github.libretube.ui.extensions.addOnBottomReachedListener
import com.github.libretube.ui.models.CommonPlayerViewModel
import com.github.libretube.ui.models.PlaylistViewModel
import com.github.libretube.ui.sheets.BaseBottomSheet
import com.github.libretube.ui.sheets.PlaylistOptionsBottomSheet
import com.github.libretube.util.LastPlayed
import com.github.libretube.util.PageBudget
import com.github.libretube.util.PlayerStartOverride
import com.github.libretube.util.PlayingQueue
import com.github.libretube.util.PlaylistSource
import com.github.libretube.util.Reached
import com.github.libretube.util.ResumePoint
import com.github.libretube.util.TextUtils
import com.github.libretube.util.WATCH_LATER_NAME
import com.github.libretube.util.WATCH_LATER_PENDING_ID
import com.github.libretube.util.WatchPositionSaves
import com.github.libretube.util.clockLabel
import com.github.libretube.util.followOutsideWatches
import com.github.libretube.util.needsNextPage
import com.github.libretube.util.resumePoint
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlaylistFragment : DynamicLayoutManagerFragment(R.layout.fragment_playlist) {
    private var _binding: FragmentPlaylistBinding? = null
    private val binding get() = _binding!!
    private val args by navArgs<PlaylistFragmentArgs>()

    // general playlist information
    private lateinit var playlistId: String
    private var playlistName: String? = null
    private var playlistThumbnail: String? = null
    private val source get() = PlaylistSource(playlistId, playlistType, playlistName, playlistThumbnail, playlistTotal)
    private var playlistType = PlaylistType.PUBLIC
    private var playlistTotal: Int? = null

    // runtime variables
    private var playlistFeed = mutableListOf<StreamItem>()
    private var playlistAdapter: PlaylistAdapter? = null
    private var nextPage: String? = null
    private var isLoading = true
    private var isBookmarked = false

    // "Xem tiếp": only computed once the first page is shown in the current view
    private var loaded = false
    private var resume: ResumePoint? = null
    private var resumeJob: Job? = null
    private var lastMiniPlayerVisible: Boolean? = null
    private val resumePages = PageBudget(MAX_RESUME_PAGES)

    // view models
    private val commonPlayerViewModel: CommonPlayerViewModel by activityViewModels()
    private val playlistViewModel: PlaylistViewModel by activityViewModels()
    private var selectedSortOrder = PreferenceHelper.getInt(PreferenceKeys.PLAYLIST_SORT_ORDER, 0)
        set(value) {
            PreferenceHelper.putInt(PreferenceKeys.PLAYLIST_SORT_ORDER, value)
            field = value
        }
    private val sortOptions = PlayListSortModeBottomSheetItem.entries

    private var recyclerViewState: Parcelable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        playlistId = args.playlistId
        playlistType = args.playlistType
    }

    override fun setLayoutManagers(gridItems: Int) {
        _binding?.playlistRecView?.layoutManager = GridLayoutManager(context, gridItems.ceilHalf())
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentPlaylistBinding.bind(view)
        super.onViewCreated(view, savedInstanceState)

        binding.playlistProgress.isVisible = true

        lifecycleScope.launch(Dispatchers.IO) {
            isBookmarked =
                UserDataRepositoryHelper.userDataRepository.getPlaylistBookmark(playlistId) != null

            withContext(Dispatchers.Main) {
                updateBookmarkRes()
            }
        }

        lastMiniPlayerVisible = null
        commonPlayerViewModel.isMiniPlayerVisible.observe(viewLifecycleOwner) {
            binding.playlistRecView.updatePadding(bottom = if (it) 64f.dpToPx() else 0)
            // shrinking or closing the player does not pause/resume this fragment, so the
            // watched position has to be read again here (more may have been watched)
            if (lastMiniPlayerVisible != null && lastMiniPlayerVisible != it) refreshResume()
            lastMiniPlayerVisible = it
        }

        // manually restore the recyclerview state due to https://github.com/material-components/material-components-android/issues/3473
        binding.playlistRecView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                super.onScrollStateChanged(recyclerView, newState)
                recyclerViewState = recyclerView.layoutManager?.onSaveInstanceState()
            }
        })

        fetchPlaylist()

        // a watch position was stored (pause, end, player shrunk): the isMiniPlayerVisible
        // recompute above may have read before the write finished, so read again now
        viewLifecycleOwner.lifecycleScope.launch {
            WatchPositionSaves.saved.collect { videoId ->
                if (playlistFeed.any { it.url?.toID() == videoId }) refreshResume()
            }
        }

        // videos added or removed through "Lưu vào playlist" while this screen is open
        viewLifecycleOwner.lifecycleScope.launch {
            WatchLaterHelper.playlistChanges.collect { changedId ->
                // while Xem sau does not exist, the first save creates it: look it up again
                if (changedId == playlistId || playlistId == WATCH_LATER_PENDING_ID) refreshVideos()
            }
        }
    }

    private fun isWatchLater(name: String?) =
        playlistType != PlaylistType.PUBLIC && isWatchLaterName(name)

    /** Xem sau is a plain list under the toolbar: no cover, no name row. */
    private fun showWatchLaterHeader(name: String?) {
        val watchLater = isWatchLater(name)
        if (watchLater) (activity as? MainActivity)?.setSubScreenTitle(getString(R.string.watch_later))
        binding.thumbnailContainer.isGone = watchLater
        binding.playlistName.isGone = watchLater
    }

    private fun showEmptyState(name: String?) {
        val binding = _binding ?: return
        val watchLater = isWatchLater(name)
        binding.nothingHere.isVisible = playlistFeed.isEmpty()
        binding.nothingHereText.setText(
            if (watchLater) R.string.watch_later_empty else R.string.playlist_empty
        )
        binding.nothingHereAction.setText(
            if (watchLater) R.string.watch_later_empty_action else R.string.playlist_empty_action
        )
        binding.nothingHereAction.setOnClickListener {
            (activity as? MainActivity)?.openSearch()
        }
    }

    /** Reloads the videos only, keeping sort order, search and scroll position. */
    private fun refreshVideos() {
        lifecycleScope.launch {
            val response = runCatching {
                withContext(Dispatchers.IO) { loadPlaylist() }
            }.getOrElse {
                Log.e(TAG(), it.toString())
                return@launch
            }
            val binding = _binding ?: return@launch
            playlistAdapter?.playlistId = playlistId
            binding.optionsMenu.isVisible = playlistId != WATCH_LATER_PENDING_ID
            playlistFeed = response.relatedStreams.toMutableList()
            // the menu reads these: after the first save to Xem sau they belong to the new playlist
            playlistName = response.name
            playlistThumbnail = response.thumbnailUrl
            resumePages.reset()
            playlistTotal = response.videos.takeIf { it > 0 } ?: playlistFeed.size
            binding.playlistInfo.text = getChannelAndVideoString(response, playlistFeed.size)
            setPlaylistThumbnail(playlistFeed.firstOrNull()?.thumbnail)
            showPlaylistVideos()
            showEmptyState(response.name)
            updateActions()
            refreshResume()
        }
    }

    /** Play all, and for private playlists Shuffle and Sort, only make sense with videos. */
    private fun updateActions() {
        val binding = _binding ?: return
        val hasVideos = playlistFeed.isNotEmpty()
        binding.playAll.isVisible = hasVideos && resume == null
        if (playlistType != PlaylistType.PUBLIC) {
            binding.bookmark.isVisible = hasVideos
            binding.sortBTN.isVisible = hasVideos
        }
    }

    override fun onResume() {
        super.onResume()
        if (loaded) refreshResume()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        resumeJob?.cancel()
        resumeJob = null
        resume = null
        resumePages.reset()
        loaded = false
        _binding = null
    }

    /** Bookmarking only exists for public playlists; private ones use this button to shuffle. */
    private fun updateBookmarkRes() {
        val binding = _binding ?: return
        if (playlistType != PlaylistType.PUBLIC) return
        binding.bookmark.setIconResource(
            if (isBookmarked) R.drawable.ic_bookmark else R.drawable.ic_bookmark_outlined
        )
        val label = getString(if (isBookmarked) R.string.unbookmark else R.string.bookmark)
        binding.bookmark.contentDescription = label
        TooltipCompat.setTooltipText(binding.bookmark, label)
    }

    /** Recomputes "Xem tiếp", dropping a computation that is still running. */
    private fun refreshResume() {
        if (!loaded || _binding == null) return
        resumeJob?.cancel()
        resumeJob = viewLifecycleOwner.lifecycleScope.launch {
            val point = try {
                loadResume()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG(), "Could not compute the episode to continue", e)
                null
            }
            showPlayActions(point)
        }
    }

    /** Rulings R1–R3: the episode to continue, looked up by id in the original order. */
    private suspend fun loadResume(): ResumePoint? {
        if (!PlayerHelper.watchPositionsAny || !PlayerHelper.watchHistoryEnabled) return null
        val last = withContext(Dispatchers.IO) {
            Database.playlistHistoryDao()
                .find(UserDataRepositoryHelper.playlistHistoryOwner, playlistId, playlistType)
        } ?: return null

        fun findStream(videoId: String) = playlistFeed.firstOrNull { it.url?.toID() == videoId }
        fun canLoadMore() = playlistType == PlaylistType.PUBLIC && nextPage != null && resumePages.canLoad
        while (findStream(last.videoId) == null && canLoadMore()) {
            if (!fetchNextPageAwait(quiet = true)) break
            resumePages.spend()
        }
        if (findStream(last.videoId) == null) return null

        // the next episodes may have been watched outside the playlist (search, channel, link)
        var reached = Reached(last.videoId, last.playedAt)
        while (true) {
            reached = followOutsideWatches(playlistFeed.map { it.url?.toID().orEmpty() }, reached) {
                withContext(Dispatchers.IO) { watchedAt(it) }
            }
            val atLoadedEnd = playlistFeed.lastOrNull()?.url?.toID() == reached.videoId
            if (!atLoadedEnd || !canLoadMore()) break
            if (!fetchNextPageAwait(quiet = true)) break
            resumePages.spend()
        }
        val videoId = reached.videoId
        val stream = findStream(videoId) ?: return null

        val position = withContext(Dispatchers.IO) { DatabaseHelper.getWatchPosition(videoId) }
        val finished = position != null && DatabaseHelper.isVideoWatched(position, stream.duration)
        val index = playlistFeed.indexOf(stream)
        if (playlistType == PlaylistType.PUBLIC && resumePages.canLoad &&
            needsNextPage(index, playlistFeed.size, finished, nextPage != null)
        ) {
            if (fetchNextPageAwait(quiet = true)) resumePages.spend()
        }
        return resumePoint(
            playlistFeed.map { it.url?.toID().orEmpty() },
            LastPlayed(videoId, position, finished)
        )
    }

    /** When [videoId] was last watched, from the watch history (local or synced); null if never. */
    private suspend fun watchedAt(videoId: String): Long? = runCatching {
        UserDataRepositoryHelper.userDataRepository.getFromWatchHistory(videoId)
    }.getOrNull()?.metadata?.addedDate?.takeIf { it > 0 }

    private fun showPlayActions(point: ResumePoint?) {
        val binding = _binding ?: return
        resume = point
        binding.resumePlay.isVisible = point != null
        binding.playFromStart.isVisible = point != null
        binding.playAll.isVisible = point == null && playlistFeed.isNotEmpty()
        if (point != null) {
            val episode = point.index + 1
            binding.resumePlay.text = getString(R.string.playlist_resume, episode)
            binding.resumePlay.contentDescription = getString(
                R.string.playlist_resume_cd, episode, clockLabel(point.positionMs / 1000)
            )
        }
        playlistAdapter?.resume = point
    }

    /** Queue in the original order, start the episode at the saved second (R2, R6). */
    private fun playResume() {
        val point = resume ?: return
        // the feed may have changed since the point was computed: never open another video
        val stream = playlistFeed.getOrNull(point.index)
            ?.takeIf { it.url?.toID() == point.videoId } ?: return
        if (expandIfAlreadyPlaying(point.videoId)) return
        PlayingQueue.setPlaylist(playlistFeed.toList(), source)
        PlayerStartOverride.request(point.videoId, point.positionMs)
        navigateVideo(stream)
    }

    /**
     * The episode is already playing from this playlist (video or audio player): just open it.
     * Reloading would jump back to the saved second, which is only written on pause/end and so
     * is behind the live position while the mini player keeps playing.
     */
    private fun expandIfAlreadyPlaying(videoId: String): Boolean {
        if (PlayingQueue.getCurrent()?.url?.toID() != videoId) return false
        if (PlayingQueue.playlistFor(videoId)?.queueKey != source.queueKey) return false
        val host = activity as? AbstractPlayerHostActivity ?: return false
        return host.runOnPlayerFragment {
            if (isOffline) return@runOnPlayerFragment false
            binding.playerMotionLayout.transitionToStart()
            true
        } || host.runOnAudioPlayerFragment {
            if (isOffline) return@runOnAudioPlayerFragment false
            binding.playerMotionLayout.transitionToStart()
            true
        }
    }

    /** "Phát tất cả" / "Phát từ đầu": shown order as before, but always from 0:00 (R2). */
    private fun playFromStart() {
        val stream = getSortedVideos().firstOrNull()?.item ?: return
        stream.url?.toID()?.let { PlayerStartOverride.request(it, 0) }
        startVideoItemPlayback(stream)
    }

    /**
     * Opening an empty Xem sau from the Library passes [WATCH_LATER_PENDING_ID] so that nothing is
     * created: it shows as an empty Xem sau until a video is saved, then takes the real id.
     */
    private suspend fun loadPlaylist(): Playlist {
        if (playlistId == WATCH_LATER_PENDING_ID) {
            val found = WatchLaterHelper.findId() ?: return Playlist(name = WATCH_LATER_NAME)
            playlistId = found
        }
        return PlaylistsHelper.getPlaylist(playlistId, playlistType)
    }

    private fun fetchPlaylist() {
        lifecycleScope.launch {
            val response = try {
                withContext(Dispatchers.IO) { loadPlaylist() }
            } catch (e: Exception) {
                Log.e(TAG(), e.toString())
                return@launch
            }
            val binding = _binding ?: return@launch

            playlistFeed = response.relatedStreams.toMutableList()
            resumePages.reset()
            playlistTotal = response.videos.takeIf { it > 0 } ?: playlistFeed.size
            nextPage = response.nextpage
            playlistName = response.name
            playlistThumbnail = response.thumbnailUrl
            isLoading = false
            loaded = true

            setPlaylistThumbnail(response.thumbnailUrl)

            binding.playlistProgress.isGone = true
            binding.playlistAppBar.isVisible = true
            binding.playlistRecView.isVisible = true
            binding.optionsMenu.isVisible = playlistId != WATCH_LATER_PENDING_ID
            binding.playlistName.text = response.name

            binding.playlistInfo.text = getChannelAndVideoString(response, response.videos)
            showWatchLaterHeader(response.name)
            binding.playlistInfo.setOnClickListener {
                NavigationHelper.navigateChannel(requireContext(), response.uploaderUrl)
            }

            binding.playlistDescription.text = response.description?.parseAsHtml()
            // hide playlist description text view if not provided
            binding.playlistDescription.isGone = response.description.orEmpty().isBlank()

            playlistAdapter = PlaylistAdapter(playlistId) { streamItem ->
                startVideoItemPlayback(streamItem)
            }
            binding.playlistRecView.adapter = playlistAdapter

            // listen for playlist items to become deleted
            playlistAdapter!!.registerAdapterDataObserver(object :
                RecyclerView.AdapterDataObserver() {
                override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) {
                    if (positionStart == 0) {
                        ImageHelper.loadImage(
                            playlistFeed.firstOrNull()?.thumbnail.orEmpty(),
                            binding.thumbnail
                        )
                    }

                    binding.playlistInfo.text =
                        getChannelAndVideoString(response, playlistFeed.size)
                }
            })

            binding.playlistRecView.addOnBottomReachedListener {
                if (isLoading) return@addOnBottomReachedListener

                // append more playlists to the recycler view
                if (playlistType == PlaylistType.PUBLIC) {
                    fetchNextPage()
                }
            }

            // no swipe-to-remove (design spec: rows never delete on swipe); removal goes through
            // "Lưu vào playlist", which reports back via WatchLaterHelper.playlistChanges

            showPlaylistVideos()

            playlistViewModel.searchQuery.observe(viewLifecycleOwner) {
                showPlaylistVideos()
            }

            // show playlist options
            binding.optionsMenu.setOnClickListener {
                val sheet = PlaylistOptionsBottomSheet()
                sheet.arguments = bundleOf(
                    IntentData.playlistId to playlistId,
                    IntentData.playlistName to playlistName.orEmpty(),
                    IntentData.playlistType to playlistType,
                    IntentData.playlistThumbnail to playlistThumbnail,
                )

                val fragmentManager = (context as BaseActivity).supportFragmentManager
                fragmentManager.setFragmentResultListener(
                    PlaylistOptionsBottomSheet.PLAYLIST_OPTIONS_REQUEST_KEY,
                    (context as BaseActivity)
                ) { _, resultBundle ->
                    val newPlaylistDescription =
                        resultBundle.getString(IntentData.playlistDescription)
                    val newPlaylistName =
                        resultBundle.getString(IntentData.playlistName)
                    val isPlaylistToBeDeleted =
                        resultBundle.getBoolean(IntentData.playlistTask)

                    newPlaylistDescription?.let {
                        binding.playlistDescription.text = it
                        response.description = it
                    }

                    newPlaylistName?.let {
                        binding.playlistName.text = it
                        playlistName = it
                    }

                    if (isPlaylistToBeDeleted) {
                        findNavController().popBackStack()
                        return@setFragmentResultListener
                    }
                }

                sheet.show(fragmentManager)
            }

            showEmptyState(response.name)
            // listeners are set even when empty: the playlist can fill up while open (refreshVideos)
            binding.playAll.setOnClickListener { playFromStart() }
            binding.playFromStart.setOnClickListener { playFromStart() }
            binding.resumePlay.setOnClickListener { playResume() }

            if (playlistType == PlaylistType.PUBLIC) {
                binding.bookmark.setOnClickListener {
                    isBookmarked = !isBookmarked
                    updateBookmarkRes()
                    binding.bookmark.announceForAccessibility(
                        getString(
                            if (isBookmarked) R.string.playlist_bookmarked
                            else R.string.playlist_unbookmarked
                        )
                    )
                    lifecycleScope.launch(Dispatchers.IO) {
                        if (!isBookmarked) {
                            UserDataRepositoryHelper.userDataRepository
                                .deletePlaylistBookmark(playlistId)
                        } else {
                            val bookmark = response.toPlaylistBookmark(playlistId)
                            UserDataRepositoryHelper.userDataRepository
                                .createPlaylistBookmark(bookmark)
                        }
                    }
                }
            } else {
                // private playlist, means shuffle is possible because all videos are received at once
                binding.bookmark.setIconResource(R.drawable.ic_shuffle)
                binding.bookmark.contentDescription = getString(R.string.shuffle)
                TooltipCompat.setTooltipText(binding.bookmark, getString(R.string.shuffle))
                binding.bookmark.setOnClickListener {
                    val queue = playlistFeed.shuffled()
                    PlayingQueue.setPlaylist(queue, source)

                    navigateVideo(queue.firstOrNull() ?: return@setOnClickListener)
                }

                run {
                    binding.sortBTN.setOnClickListener {
                        BaseBottomSheet().apply {
                            setItems(sortOptions) { index ->
                                selectedSortOrder = index
                                binding.sortBTN.text =
                                    sortOptions[index].title.getText(requireContext())
                                showPlaylistVideos()
                            }
                        }.show(childFragmentManager)
                    }
                }

                binding.sortBTN.text =
                    sortOptions[selectedSortOrder].title.getText(requireContext())
            }
            updateActions()
            refreshResume()

            updatePlaylistBookmark(response)
        }
    }

    private fun navigateVideo(streamItem: StreamItem) {
        NavigationHelper.navigateVideo(
            requireContext(),
            playerData = PlayerData(
                streamItem.url!!.toID(),
                playlistId = playlistId,
                keepQueue = true
            )
        )
    }

    private fun startVideoItemPlayback(streamItem: StreamItem) {
        if (playlistFeed.isEmpty()) return

        val sortedStreams = getSortedVideos()
        PlayingQueue.setPlaylist(sortedStreams.map { it.item }, source)

        navigateVideo(streamItem)
    }

    /**
     * If the playlist is bookmarked, update its content if modified by the uploader
     */
    private suspend fun updatePlaylistBookmark(playlist: Playlist) {
        if (!isBookmarked) return
        withContext(Dispatchers.IO) {
            // update the playlist thumbnail and title if bookmarked
            val playlistBookmark =
                UserDataRepositoryHelper.userDataRepository.getPlaylistBookmark(playlistId)
                    ?: return@withContext
            if (playlistBookmark.thumbnailUrl != playlist.thumbnailUrl ||
                playlistBookmark.playlistName != playlist.name ||
                playlistBookmark.videos != playlist.videos
            ) {
                val bookmark = playlist.toPlaylistBookmark(playlistBookmark.playlistId)
                UserDataRepositoryHelper.userDataRepository.createPlaylistBookmark(bookmark)
            }
        }
    }

    private fun getSortedVideos(): List<PlaylistItem> {
        // in addition to sorting, we need to make sure that the original index of the item
        // is still known. We solve this by wrapping the StreamItems into PlaylistItems that contain
        // an additional index attribute.
        val items = playlistFeed.mapIndexed { index, item -> PlaylistItem(item, index) }

        return when {
            selectedSortOrder in listOf(0, 1) || playlistType == PlaylistType.PUBLIC -> {
                items
            }

            selectedSortOrder in listOf(2, 3) -> {
                items.sortedBy { it.item.duration }
            }

            selectedSortOrder in listOf(4, 5) -> {
                items.sortedBy { it.item.title }
            }

            else -> throw IllegalArgumentException()
        }.let {
            if (selectedSortOrder % 2 == 0) it else it.reversed()
        }
    }

    private fun showPlaylistVideos() {
        var videos = getSortedVideos()

        val query = playlistViewModel.searchQuery.value
        if (!query.isNullOrEmpty()) {
            videos = videos.filter {
                it.item.title.orEmpty()
                    .contains(query, ignoreCase = true) || it.item.uploaderName.orEmpty()
                    .contains(query, ignoreCase = true)
            }
        }

        playlistAdapter?.submitList(videos)

        updatePlaylistDuration(videos)
    }

    @SuppressLint("StringFormatInvalid", "StringFormatMatches")
    private fun getChannelAndVideoString(playlist: Playlist, count: Int): String {
        if (count < 0) return playlist.uploader.orEmpty()
        if (playlistType != PlaylistType.PUBLIC) {
            val videos = resources.getQuantityString(R.plurals.library_video_count, count, count)
            return "${getString(R.string.playlist_mine)} · $videos"
        }
        if (playlist.uploader == null) return getString(R.string.videoCount, count)

        return getString(R.string.uploaderAndVideoCount, playlist.uploader, count)
    }

    private fun fetchNextPage() {
        if (nextPage == null || isLoading) return
        lifecycleScope.launch { fetchNextPageAwait() }
    }

    /**
     * Appends the next page; false if there is none, one is already loading, or it failed.
     * [quiet]: an automatic load (resume search) — a failure is only logged, never toasted.
     */
    private suspend fun fetchNextPageAwait(quiet: Boolean = false): Boolean {
        val page = nextPage
        if (page == null || isLoading) return false
        isLoading = true

        val response = try {
            withContext(Dispatchers.IO) {
                // load locally stored playlists with the auth api
                MediaServiceRepository.instance.getPlaylistNextPage(playlistId, page)
            }
        } catch (e: CancellationException) {
            isLoading = false
            throw e
        } catch (e: Exception) {
            // let a later scroll try again (it used to stay blocked for the rest of the visit)
            isLoading = false
            if (!quiet) context?.toastFromMainDispatcher(e.localizedMessage.orEmpty())
            Log.e(TAG(), e.toString())
            return false
        }

        nextPage = response.nextpage
        // index in the original order (the shown list may be filtered by the search)
        val start = playlistFeed.size
        playlistFeed.addAll(response.relatedStreams)
        val currentList = playlistAdapter?.currentList.orEmpty()
        val newList = currentList + response.relatedStreams.mapIndexed { index, item ->
            PlaylistItem(item, start + index)
        }
        playlistAdapter?.submitList(newList)
        if (_binding != null) updatePlaylistDuration(newList)
        isLoading = false
        return true
    }

    @SuppressLint("SetTextI18n")
    private fun updatePlaylistDuration(updatedList: List<PlaylistItem>) {
        val totalDuration = updatedList.sumOf { maxOf(0L, it.item.duration ?: 0L) }
        binding.playlistDuration.text = DateUtils.formatElapsedTime(totalDuration) +
                if (nextPage != null) "+" else ""
    }

    // Update the Cover/Thumbnail of the playlist if the first video was removed
    private fun setPlaylistThumbnail(thumbnailUrl: String?) {
        if (!thumbnailUrl.isNullOrEmpty()) {
            ImageHelper.loadImage(thumbnailUrl, binding.thumbnail)
        } else {
            binding.thumbnail.setImageResource(R.drawable.ic_empty_playlist)
            binding.thumbnail.setPadding(64f.dpToPx())
            binding.thumbnail.setBackgroundColor(com.google.android.material.R.attr.colorSurface)
        }
    }


    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // manually restore the recyclerview state due to https://github.com/material-components/material-components-android/issues/3473
        binding.playlistRecView.layoutManager?.onRestoreInstanceState(recyclerViewState)
    }

    private companion object {
        /** Ruling R3: pages loaded at most to find the episode to continue. */
        const val MAX_RESUME_PAGES = 5
    }
}
