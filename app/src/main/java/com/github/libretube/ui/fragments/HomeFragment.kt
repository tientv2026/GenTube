package com.github.libretube.ui.fragments

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.github.libretube.sync.SyncEngine
import com.github.libretube.sync.SyncReason
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.RecyclerView
import com.github.libretube.R
import com.github.libretube.api.MediaServiceRepository
import com.github.libretube.api.TrendingCategory
import com.github.libretube.api.obj.Playlists
import com.github.libretube.api.obj.StreamItem
import com.github.libretube.constants.PreferenceKeys
import com.github.libretube.constants.PreferenceKeys.HOME_TAB_CONTENT
import com.github.libretube.databinding.FragmentHomeBinding
import com.github.libretube.db.obj.PlaylistBookmark
import com.github.libretube.enums.PlaylistType
import com.github.libretube.helpers.PreferenceHelper
import com.github.libretube.util.HiddenVideos
import com.github.libretube.util.withoutHidden
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import com.github.libretube.ui.activities.SettingsActivity
import com.github.libretube.ui.adapters.CarouselPlaylist
import com.github.libretube.ui.adapters.CarouselPlaylistAdapter
import com.github.libretube.ui.adapters.PlaylistBookmarkAdapter
import com.github.libretube.ui.adapters.VideosAdapter
import com.github.libretube.ui.activities.MainActivity
import com.github.libretube.databinding.LibrarySectionHeaderBinding
import androidx.annotation.StringRes
import com.github.libretube.ui.adapters.VideoCardsAdapter
import com.github.libretube.ui.models.HomeViewModel
import com.github.libretube.ui.models.SubscriptionsViewModel
import com.github.libretube.ui.models.TrendsViewModel
import com.google.android.material.carousel.CarouselLayoutManager
import com.google.android.material.carousel.CarouselSnapHelper
import com.google.android.material.carousel.UncontainedCarouselStrategy
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar


class HomeFragment : Fragment(R.layout.fragment_home) {
    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private val homeViewModel: HomeViewModel by activityViewModels()
    private val subscriptionsViewModel: SubscriptionsViewModel by activityViewModels()
    private val trendsViewModel: TrendsViewModel by activityViewModels()

    private val trendingAdapter = VideoCardsAdapter(columnWidthDp = CARD_WIDTH_DP)
    private val feedAdapter = VideosAdapter(compact = true)
    private val watchingAdapter = VideoCardsAdapter(columnWidthDp = CARD_WIDTH_DP)
    private val bookmarkAdapter = PlaylistBookmarkAdapter()
    private val playlistAdapter = CarouselPlaylistAdapter(PlaylistType.PRIVATE)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentHomeBinding.bind(view)
        super.onViewCreated(view, savedInstanceState)

        binding.playlistsRV.layoutManager = CarouselLayoutManager(UncontainedCarouselStrategy())

        val playlistsSnapHelper = CarouselSnapHelper()
        playlistsSnapHelper.attachToRecyclerView(binding.playlistsRV)

        binding.trendingRV.adapter = trendingAdapter
        binding.featuredRV.adapter = feedAdapter
        binding.bookmarksRV.adapter = bookmarkAdapter
        binding.playlistsRV.adapter = playlistAdapter
        binding.playlistsRV.adapter?.registerAdapterDataObserver(object :
            RecyclerView.AdapterDataObserver() {
            override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) {
                super.onItemRangeRemoved(positionStart, itemCount)
                if (itemCount == 0) {
                    binding.playlistsRV.isGone = true
                    binding.playlistsHeader.root.isGone = true
                }
            }
        })
        binding.watchingRV.adapter = watchingAdapter

        // sections stay hidden until their data arrives (hidden sections are never loaded)
        listOf(
            binding.watchingHeader, binding.featuredHeader, binding.trendingHeader,
            binding.bookmarksHeader, binding.playlistsHeader
        ).forEach { it.root.isGone = true }

        setupHeaders()

        with(homeViewModel) {
            trending.observe(viewLifecycleOwner, ::showTrending)
            feed.observe(viewLifecycleOwner) { showFeed(it) }
            bookmarks.observe(viewLifecycleOwner, ::showBookmarks)
            playlists.observe(viewLifecycleOwner, ::showPlaylists)
            continueWatching.observe(viewLifecycleOwner, ::showContinueWatching)
            isLoading.observe(viewLifecycleOwner, ::updateLoading)
        }

        // "Không quan tâm" (also its Undo) takes a video out of / back into this section
        viewLifecycleOwner.lifecycleScope.launch {
            HiddenVideos.store.ensureLoaded()
            showFeed(homeViewModel.feed.value) // the feed may have arrived before the ids did
            HiddenVideos.store.ids.drop(1).collect { showFeed(homeViewModel.feed.value) }
        }

        binding.featuredFindChannels.setOnClickListener {
            (activity as? MainActivity)?.openSearch()
        }

        binding.refresh.setOnRefreshListener {
            binding.refresh.isRefreshing = true
            fetchHomeFeed()
        }

        binding.trendingRegion.setOnClickListener {
            TrendsFragment.showChangeRegionDialog(requireContext()) {
                fetchHomeFeed()
            }
        }

        val trendingCategories = MediaServiceRepository.instance.getTrendingCategories()
        binding.trendingCategory.isVisible = trendingCategories.size > 1
        binding.trendingCategory.setOnClickListener {
            val currentTrendingCategoryPref = PreferenceHelper.getString(
                PreferenceKeys.TRENDING_CATEGORY,
                TrendingCategory.GAMING.name
            ).let { categoryName -> trendingCategories.first { it.name == categoryName } }

            val categories = trendingCategories.map { category ->
                category to getString(category.titleRes)
            }

            var selected = trendingCategories.indexOf(currentTrendingCategoryPref)
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.category)
                .setSingleChoiceItems(
                    categories.map { it.second }.toTypedArray(),
                    selected
                ) { _, checked ->
                    selected = checked
                }
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.okay) { _, _ ->
                    PreferenceHelper.putString(
                        PreferenceKeys.TRENDING_CATEGORY,
                        trendingCategories[selected].name
                    )
                    fetchHomeFeed()
                }
                .show()
        }

        binding.refreshButton.setOnClickListener {
            fetchHomeFeed()
        }

        binding.changeInstance.setOnClickListener {
            redirectToIntentSettings()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                SyncEngine.changes.collect { homeViewModel.reloadUserData() }
            }
        }
    }

    override fun onResume() {
        super.onResume()

        // Avoid re-fetching when re-entering the screen if it was loaded successfully, except when
        // the value of trending region has changed
        val isTrendingRegionChanged = homeViewModel.trending.value?.let {
            it.second.region != PreferenceHelper.getTrendingRegion(requireContext())
        } == true

        if (homeViewModel.loadedSuccessfully.value == false || isTrendingRegionChanged) {
            fetchHomeFeed()
        } else if (homeViewModel.feed.value?.isEmpty() == true &&
            subscriptionsViewModel.videoFeed.value?.isNotEmpty() == true
        ) {
            // the user subscribed (and the subscriptions feed was loaded) while Home was empty:
            // only the feed section needs a reload, not the whole page
            homeViewModel.reloadFeed(subscriptionsViewModel)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun fetchHomeFeed() {
        binding.nothingHere.isGone = true
        val defaultItems = resources.getStringArray(R.array.homeTabItemsValues)
        val visibleItems = PreferenceHelper.getStringSet(HOME_TAB_CONTENT, defaultItems.toSet())

        homeViewModel.loadHomeFeed(
            context = requireContext(),
            subscriptionsViewModel = subscriptionsViewModel,
            visibleItems = visibleItems,
            onUnusualLoadTime = ::showChangeInstanceSnackBar
        )
    }

    /** Titles, "Tất cả"/history actions of the four v2 sections + the kept "Playlist của tôi". */
    private fun setupHeaders() {
        fun seeAll(header: LibrarySectionHeaderBinding, @StringRes title: Int, destination: Int) {
            header.sectionTitle.setText(title)
            header.sectionAction.apply {
                isVisible = true
                setText(R.string.library_see_all)
                setOnClickListener { findNavController().navigate(destination) }
            }
        }

        // Xem tiếp: the action is the history icon, not a text button
        binding.watchingHeader.sectionTitle.setText(R.string.library_continue)
        binding.watchingHeader.sectionAction.apply {
            isVisible = true
            text = ""
            setIconResource(R.drawable.ic_history)
            contentDescription = getString(R.string.watch_history)
            setOnClickListener {
                findNavController().navigate(R.id.action_homeFragment_to_watchHistoryFragment)
            }
        }
        seeAll(binding.featuredHeader, R.string.featured, R.id.action_homeFragment_to_subscriptionsFragment)
        seeAll(binding.trendingHeader, R.string.trending, R.id.action_homeFragment_to_trendsFragment)
        seeAll(binding.bookmarksHeader, R.string.bookmarks, R.id.action_homeFragment_to_libraryFragment)
        seeAll(binding.playlistsHeader, R.string.playlists, R.id.action_homeFragment_to_libraryFragment)
    }

    private fun showTrending(trends: Pair<TrendingCategory, TrendsViewModel.TrendingStreams>?) {
        if (trends == null) return
        val (category, trendingStreams) = trends

        // cache the loaded trends in the [TrendsViewModel] so that the trends don't need to be
        // reloaded there
        val region = PreferenceHelper.getTrendingRegion(requireContext())
        trendsViewModel.setStreamsForCategory(
            category,
            TrendsViewModel.TrendingStreams(region, trendingStreams.streams)
        )

        makeVisible(binding.trendingRV, binding.trendingHeader.root, binding.trendingOptions)
        trendingAdapter.submitList(trendingStreams.streams.take(10))
    }

    private fun showFeed(streamItems: List<StreamItem>?) {
        if (streamItems == null) return

        val feedVideos = withoutHidden(streamItems, HiddenVideos.store.ids.value).take(FEED_LIMIT)
        binding.featuredHeader.root.isVisible = true
        binding.featuredRV.isVisible = feedVideos.isNotEmpty()
        binding.featuredEmpty.isVisible = feedVideos.isEmpty()
        feedAdapter.submitList(feedVideos)
    }

    private fun showBookmarks(bookmarks: List<PlaylistBookmark>?) {
        if (bookmarks == null) return

        binding.bookmarksHeader.root.isVisible = true
        binding.bookmarksRV.isVisible = bookmarks.isNotEmpty()
        binding.bookmarksEmpty.isVisible = bookmarks.isEmpty()
        bookmarkAdapter.submitList(bookmarks)
    }

    private fun showPlaylists(playlists: List<Playlists>?) {
        if (playlists == null) return

        makeVisible(binding.playlistsRV, binding.playlistsHeader.root)
        playlistAdapter.submitList(playlists.map { playlist ->
            CarouselPlaylist(
                id = playlist.id!!,
                thumbnail = playlist.thumbnail,
                title = playlist.name
            )
        })
    }

    private fun showContinueWatching(unwatchedVideos: List<StreamItem>?) {
        if (unwatchedVideos == null) return

        binding.watchingHeader.root.isVisible = true
        binding.watchingRV.isVisible = unwatchedVideos.isNotEmpty()
        binding.watchingEmpty.isVisible = unwatchedVideos.isEmpty()
        watchingAdapter.submitList(unwatchedVideos)
    }

    private fun updateLoading(isLoading: Boolean) {
        if (isLoading) {
            showLoading()
        } else {
            hideLoading()
        }
    }

    private fun showLoading() {
        // first load: skeleton rows; later refreshes keep the content (dimmed) on screen
        val firstLoad = !binding.scroll.isVisible
        binding.skeleton.root.isVisible = firstLoad
        binding.nothingHere.isVisible = false
        binding.scroll.alpha = 0.3f
    }

    private fun hideLoading() {
        binding.skeleton.root.isVisible = false
        binding.refresh.isRefreshing = false

        val hasContent = homeViewModel.loadedSuccessfully.value == true
        if (hasContent) {
            showContent()
        } else {
            showNothingHere()
        }
        binding.scroll.alpha = 1.0f
    }

    private fun showNothingHere() {
        binding.nothingHere.isVisible = true
        binding.scroll.isVisible = false
    }

    private fun showContent() {
        binding.nothingHere.isVisible = false
        binding.scroll.isVisible = true
    }

    private fun showChangeInstanceSnackBar() {
        val root = _binding?.root ?: return
        Snackbar
            .make(root, R.string.suggest_change_instance, Snackbar.LENGTH_LONG)
            .apply {
                setAction(R.string.change) {
                    redirectToIntentSettings()
                }
                show()
            }
    }

    private fun redirectToIntentSettings() {
        val settingsIntent = Intent(context, SettingsActivity::class.java).apply {
            putExtra(SettingsActivity.REDIRECT_KEY, SettingsActivity.REDIRECT_TO_INTENT_SETTINGS)
        }
        startActivity(settingsIntent)
    }

    private fun makeVisible(vararg views: View) {
        views.forEach { it.isVisible = true }
    }

    private companion object {
        const val CARD_WIDTH_DP = 174f
        const val FEED_LIMIT = 6
    }
}
