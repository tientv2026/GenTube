package com.github.libretube.ui.fragments

import android.os.Bundle
import android.util.Log
import android.view.View
import com.github.libretube.util.WATCH_LATER_PENDING_ID
import com.github.libretube.util.findWatchLaterId
import com.github.libretube.helpers.WatchLaterHelper
import com.github.libretube.helpers.NavigationHelper
import androidx.core.view.updateLayoutParams
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.github.libretube.sync.SyncEngine
import com.github.libretube.sync.SyncReason
import com.github.libretube.sync.SyncSession
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.github.libretube.R
import com.github.libretube.api.PlaylistsHelper
import com.github.libretube.api.obj.Playlists
import com.github.libretube.constants.IntentData
import com.github.libretube.constants.PreferenceKeys
import com.github.libretube.db.DatabaseHolder.Database
import com.github.libretube.databinding.FragmentLibraryBinding
import com.github.libretube.enums.PlaylistType
import com.github.libretube.enums.SyncServerType
import com.github.libretube.enums.WatchHistoryStatus
import com.github.libretube.extensions.TAG
import com.github.libretube.extensions.ceilHalf
import com.github.libretube.extensions.dpToPx
import com.github.libretube.extensions.toastFromMainDispatcher
import com.github.libretube.helpers.NavBarHelper
import com.github.libretube.helpers.PreferenceHelper
import com.github.libretube.repo.UserDataRepositoryHelper
import com.github.libretube.ui.adapters.PlaylistBookmarkAdapter
import com.github.libretube.ui.adapters.PlaylistsAdapter
import com.github.libretube.ui.adapters.VideoCardsAdapter
import com.github.libretube.ui.base.DynamicLayoutManagerFragment
import com.github.libretube.ui.dialogs.CreatePlaylistDialog
import com.github.libretube.ui.dialogs.CreatePlaylistDialog.Companion.CREATE_PLAYLIST_DIALOG_REQUEST_KEY
import com.github.libretube.ui.models.CommonPlayerViewModel
import com.github.libretube.ui.sheets.BaseBottomSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LibraryFragment : DynamicLayoutManagerFragment(R.layout.fragment_library) {
    private var _binding: FragmentLibraryBinding? = null
    private val binding get() = _binding!!

    private val commonPlayerViewModel: CommonPlayerViewModel by activityViewModels()

    private val playlistsAdapter = PlaylistsAdapter(PlaylistType.PRIVATE)
    private val playlistBookmarkAdapter = PlaylistBookmarkAdapter()
    private val continueAdapter = VideoCardsAdapter(columnWidthDp = CONTINUE_CARD_WIDTH_DP)

    override fun setLayoutManagers(gridItems: Int) {
        _binding?.bookmarksRecView?.layoutManager = GridLayoutManager(context, gridItems.ceilHalf())
        _binding?.playlistRecView?.layoutManager = GridLayoutManager(context, gridItems.ceilHalf())
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentLibraryBinding.bind(view)
        super.onViewCreated(view, savedInstanceState)

        setupShortcuts()
        setupContinueWatching()
        setupPlaylists()
        setupBookmarks()

        // keep the last section reachable above the mini player
        commonPlayerViewModel.isMiniPlayerVisible.observe(viewLifecycleOwner) { visible ->
            _binding?.libraryScroll?.updatePadding(
                bottom = (if (visible) MINI_PLAYER_PADDING_DP else 0f).dpToPx()
            )
        }

        binding.playlistRefresh.isEnabled = true
        binding.playlistRefresh.setOnRefreshListener {
            SyncEngine.request(SyncReason.MANUAL)
            refreshAll()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                SyncEngine.changes.collect { refreshAll() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // counts and "continue watching" change while the user is elsewhere
        loadShortcutCounts()
        loadContinueWatching()
        fetchPlaylists()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun refreshAll() {
        loadShortcutCounts()
        loadContinueWatching()
        fetchPlaylists()
        initBookmarks()
    }

    private fun setupShortcuts() {
        val history = binding.watchHistory
        history.shortcutIcon.setImageResource(R.drawable.ic_history)
        history.shortcutLabel.setText(R.string.watch_history)
        history.root.setOnClickListener {
            findNavController().navigate(R.id.action_libraryFragment_to_watchHistoryFragment)
        }

        val watchLater = binding.watchLater
        watchLater.shortcutIcon.setImageResource(R.drawable.ic_time_outlined)
        watchLater.shortcutLabel.setText(R.string.watch_later)
        watchLater.root.setOnClickListener { openWatchLater() }

        val downloads = binding.downloads
        downloads.shortcutIcon.setImageResource(R.drawable.ic_download)
        downloads.shortcutLabel.setText(R.string.library_downloads)
        downloads.root.setOnClickListener {
            findNavController().navigate(R.id.action_libraryFragment_to_downloadsFragment)
        }

        val historyEnabled = PreferenceHelper.getBoolean(PreferenceKeys.WATCH_HISTORY_TOGGLE, true)
        val navBarItems = NavBarHelper.getNavBarItemPreference(requireContext())
        val downloadsInNavBar = navBarItems.any { (itemId, isVisible) ->
            isVisible && itemId == R.id.downloadsFragment
        }
        history.root.isGone = !historyEnabled
        downloads.root.isGone = downloadsInNavBar
        spaceShortcuts()
    }

    /** 9 dp between the visible cards, none before the first. */
    private fun spaceShortcuts() {
        val gap = SHORTCUT_GAP_DP.dpToPx()
        var first = true
        for (card in listOf(binding.watchHistory.root, binding.watchLater.root, binding.downloads.root)) {
            if (card.isGone) continue
            card.updateLayoutParams<ViewGroup.MarginLayoutParams> { marginStart = if (first) 0 else gap }
            first = false
        }
    }

    private fun openWatchLater() {
        val appContext = requireContext().applicationContext
        lifecycleScope.launch {
            // lookup only: an empty Xem sau is not worth a playlist on the server
            val lookup = runCatching {
                withContext(Dispatchers.IO) { WatchLaterHelper.findId() }
            }
            if (lookup.isFailure) {
                Toast.makeText(appContext, R.string.unknown_error, Toast.LENGTH_SHORT).show()
                return@launch
            }
            if (_binding == null) return@launch
            NavigationHelper.navigatePlaylist(
                requireContext(), lookup.getOrNull() ?: WATCH_LATER_PENDING_ID, PlaylistType.PRIVATE
            )
        }
    }

    private fun loadShortcutCounts() {
        lifecycleScope.launch {
            val historyText = runCatching { withContext(Dispatchers.IO) { historyCountText() } }
                .getOrNull()
            val downloadCount = runCatching {
                withContext(Dispatchers.IO) {
                    Database.downloadDao().getAll().count { download ->
                        download.downloadItems.isNotEmpty() &&
                            download.downloadItems.all { it.isFinished }
                    }
                }
            }.getOrNull()

            val binding = _binding ?: return@launch
            binding.watchHistory.shortcutCount.text = historyText.orEmpty()
            binding.downloads.shortcutCount.text = downloadCount?.let { videoCount(it) }.orEmpty()
        }
    }

    private suspend fun historyCountText(): String {
        // with a sync session the history lives in the local copy
        SyncSession.current()?.let { return videoCount(Database.syncDao().historyCount(it.owner)) }
        return videoCount(Database.watchHistoryDao().getSize())
    }

    private fun videoCount(count: Int) =
        resources.getQuantityString(R.plurals.library_video_count, count, count)

    private fun setupContinueWatching() {
        binding.continueHeader.sectionTitle.setText(R.string.library_continue)
        binding.continueHeader.sectionAction.apply {
            isVisible = true
            setText(R.string.library_see_all)
            setOnClickListener {
                findNavController().navigate(
                    R.id.action_libraryFragment_to_watchHistoryFragment,
                    bundleOf(
                        WatchHistoryFragment.ARG_INITIAL_STATUS to
                            WatchHistoryStatus.CONTINUE_WATCHING.name
                    )
                )
            }
        }
        binding.continueRecView.adapter = continueAdapter

        val historyEnabled = PreferenceHelper.getBoolean(PreferenceKeys.WATCH_HISTORY_TOGGLE, true)
        binding.continueHeader.root.isVisible = historyEnabled
        binding.continueRecView.isVisible = historyEnabled
    }

    private fun loadContinueWatching() {
        if (!PreferenceHelper.getBoolean(PreferenceKeys.WATCH_HISTORY_TOGGLE, true)) return
        lifecycleScope.launch {
            val videos = runCatching {
                withContext(Dispatchers.IO) {
                    UserDataRepositoryHelper.userDataRepository.getWatchHistory(
                        CONTINUE_PAGE, null, WatchHistoryStatus.CONTINUE_WATCHING
                    ).first.map { it.video }
                }
            }.getOrElse {
                Log.e(TAG(), it.toString())
                emptyList()
            }

            val binding = _binding ?: return@launch
            continueAdapter.submitList(videos)
            binding.continueRecView.isVisible = videos.isNotEmpty()
            binding.continueEmpty.isVisible = videos.isEmpty()
            binding.continueHeader.sectionAction.isVisible = videos.isNotEmpty()
        }
    }

    private fun setupPlaylists() {
        binding.playlistsHeader.sectionTitle.setText(R.string.library_my_playlists)
        binding.playlistsHeader.sectionAction.apply {
            isVisible = true
            setText(R.string.library_create_playlist)
            setIconResource(R.drawable.ic_add)
            setOnClickListener {
                CreatePlaylistDialog()
                    .show(childFragmentManager, CreatePlaylistDialog::class.java.name)
            }
        }

        // listen for playlists to become deleted
        playlistsAdapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) {
                updatePlaylistsEmpty()
                super.onItemRangeRemoved(positionStart, itemCount)
            }
        })
        binding.playlistRecView.adapter = playlistsAdapter

        childFragmentManager.setFragmentResultListener(
            CREATE_PLAYLIST_DIALOG_REQUEST_KEY,
            this
        ) { _, resultBundle ->
            if (resultBundle.getBoolean(IntentData.playlistTask)) fetchPlaylists()
        }

        // two choices only: newest first, or A–Z. Older reversed values fall back to newest
        // so the button label never misstates the order.
        val sortValues = listOf(SORT_NEWEST, SORT_AZ)
        val sortLabels = listOf(R.string.library_sort_newest, R.string.library_sort_az)
        val stored = PreferenceHelper.getString(PreferenceKeys.PLAYLISTS_ORDER, SORT_NEWEST)
        if (stored !in sortValues) {
            PreferenceHelper.putString(PreferenceKeys.PLAYLISTS_ORDER, SORT_NEWEST)
        }
        val currentIndex = sortValues.indexOf(stored).coerceAtLeast(0)
        binding.sortTV.setText(sortLabels[currentIndex])

        binding.sortTV.setOnClickListener {
            val labels = sortLabels.map { getString(it) }
            val selected = PreferenceHelper.getString(PreferenceKeys.PLAYLISTS_ORDER, SORT_NEWEST)
            BaseBottomSheet().apply {
                setSimpleItems(labels, labels[sortValues.indexOf(selected).coerceAtLeast(0)]) { index ->
                    _binding?.sortTV?.setText(sortLabels[index])
                    PreferenceHelper.putString(PreferenceKeys.PLAYLISTS_ORDER, sortValues[index])
                    fetchPlaylists()
                }
            }.show(childFragmentManager)
        }
    }

    private fun updatePlaylistsEmpty() {
        val binding = _binding ?: return
        val empty = playlistsAdapter.itemCount == 0
        binding.nothingHere.isVisible = empty
        binding.sortTV.isVisible = playlistsAdapter.itemCount > 1
    }

    private fun setupBookmarks() {
        binding.bookmarksHeader.sectionTitle.setText(R.string.library_saved_playlists)
        binding.bookmarksRecView.adapter = playlistBookmarkAdapter
        initBookmarks()
    }

    private fun initBookmarks() {
        lifecycleScope.launch {
            val bookmarks = try {
                withContext(Dispatchers.IO) {
                    UserDataRepositoryHelper.userDataRepository.getPlaylistBookmarks()
                }
            } catch (e: Exception) {
                context?.toastFromMainDispatcher(e.message.orEmpty())
                return@launch
            }

            val binding = _binding ?: return@launch
            playlistBookmarkAdapter.submitList(bookmarks)
            binding.bookmarksRecView.isVisible = bookmarks.isNotEmpty()
            binding.bookmarksEmpty.isVisible = bookmarks.isEmpty()
        }
    }

    private fun fetchPlaylists() {
        _binding?.playlistRefresh?.isRefreshing = true
        lifecycleScope.launch {
            val playlists = try {
                withContext(Dispatchers.IO) {
                    PlaylistsHelper.getPlaylists()
                }
            } catch (e: Exception) {
                Log.e(TAG(), e.toString())
                _binding?.playlistRefresh?.isRefreshing = false
                Toast.makeText(context, R.string.unknown_error, Toast.LENGTH_SHORT).show()
                return@launch
            }

            val binding = _binding ?: return@launch
            binding.playlistRefresh.isRefreshing = false
            showPlaylists(playlists)
        }
    }

    /** Xem sau gets its own card, so it is left out of "Playlist của tôi". */
    private fun showPlaylists(playlists: List<Playlists>) {
        val watchLaterId = findWatchLaterId(playlists.mapNotNull { p -> p.id?.let { it to p.name.orEmpty() } })
        val watchLater = playlists.firstOrNull { it.id == watchLaterId }
        binding.watchLater.shortcutCount.text = videoCount(watchLater?.videos?.toInt() ?: 0)
        playlistsAdapter.submitList(playlists.filter { it.id != watchLaterId }) { updatePlaylistsEmpty() }
    }

    companion object {
        private const val CONTINUE_CARD_WIDTH_DP = 174f
        private const val CONTINUE_PAGE = 10
        private const val MINI_PLAYER_PADDING_DP = 64f
        private const val SORT_NEWEST = "creation_date"
        private const val SORT_AZ = "alphabetic"
        private const val SHORTCUT_GAP_DP = 9f
    }
}
