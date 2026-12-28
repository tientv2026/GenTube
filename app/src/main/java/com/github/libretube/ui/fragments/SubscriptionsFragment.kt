package com.github.libretube.ui.fragments

import kotlinx.coroutines.flow.drop
import com.github.libretube.util.withoutChannels
import com.github.libretube.ui.extensions.hideKeyboardOnSearchKey
import com.github.libretube.ui.extensions.anchorAboveBottomNav
import android.annotation.SuppressLint
import android.content.res.Configuration
import android.os.Bundle
import android.util.Log
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.github.libretube.api.SubscriptionHelper
import com.github.libretube.api.shouldReloadFeed
import com.github.libretube.sync.SyncEngine
import com.github.libretube.sync.SyncReason
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.github.libretube.R
import com.github.libretube.api.obj.StreamItem
import com.github.libretube.api.obj.Subscription
import com.github.libretube.constants.IntentData
import com.github.libretube.constants.PreferenceKeys
import com.github.libretube.databinding.FragmentSubscriptionsBinding
import com.github.libretube.db.DatabaseHelper
import com.github.libretube.extensions.toID
import com.github.libretube.extensions.toastFromMainDispatcher
import com.github.libretube.helpers.NavigationHelper
import com.github.libretube.helpers.PreferenceHelper
import com.github.libretube.obj.SelectableOption
import com.github.libretube.parcelable.PlayerData
import com.github.libretube.repo.FeedRefresh
import com.github.libretube.repo.UserDataRepositoryHelper
import com.github.libretube.ui.activities.MainActivity
import com.github.libretube.ui.adapters.ChannelListAdapter
import com.github.libretube.ui.adapters.ChannelRailAdapter
import com.github.libretube.ui.adapters.VideoCardsAdapter
import com.github.libretube.ui.base.DynamicLayoutManagerFragment
import com.github.libretube.ui.models.SubscriptionsViewModel
import com.github.libretube.ui.sheets.BaseBottomSheet
import com.github.libretube.ui.sheets.ChannelGroupsSheet
import com.github.libretube.ui.sheets.ChannelOptionsBottomSheet
import com.github.libretube.ui.sheets.FilterSortBottomSheet
import com.github.libretube.ui.sheets.FilterSortBottomSheet.Companion.FILTER_SORT_REQUEST_KEY
import com.github.libretube.util.ChannelListItem
import com.github.libretube.util.ChannelSort
import com.github.libretube.util.GROUP_ALL
import com.github.libretube.util.GROUP_UNGROUPED
import com.github.libretube.util.HiddenVideos
import com.github.libretube.util.PlayingQueue
import com.github.libretube.util.activeFeedFilterCount
import com.github.libretube.util.withoutHidden
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch


class SubscriptionsFragment : DynamicLayoutManagerFragment(R.layout.fragment_subscriptions) {
    private var _binding: FragmentSubscriptionsBinding? = null
    private val binding get() = _binding!!

    private val viewModel: SubscriptionsViewModel by activityViewModels()

    private val selectedFilterGroup
        get() = PreferenceHelper.getInt(PreferenceKeys.SELECTED_CHANNEL_GROUP, GROUP_ALL)

    private var isAppBarFullyExpanded = true
    private var scrollChannelsToTop = false

    private var feedAdapter = VideoCardsAdapter()
    private val railAdapter = ChannelRailAdapter(::showChannelOptions)
    private val channelAdapter = ChannelListAdapter(::showChannelOptions)

    private var selectedSortOrder = PreferenceHelper.getInt(PreferenceKeys.FEED_SORT_ORDER, 0)
        set(value) {
            PreferenceHelper.putInt(PreferenceKeys.FEED_SORT_ORDER, value)
            field = value
        }

    private var hideWatched =
        PreferenceHelper.getBoolean(PreferenceKeys.HIDE_WATCHED_FROM_FEED, false)
        set(value) {
            PreferenceHelper.putBoolean(PreferenceKeys.HIDE_WATCHED_FROM_FEED, value)
            field = value
        }

    private var showUpcoming =
        PreferenceHelper.getBoolean(PreferenceKeys.SHOW_UPCOMING_IN_FEED, true)
        set(value) {
            PreferenceHelper.putBoolean(PreferenceKeys.SHOW_UPCOMING_IN_FEED, value)
            field = value
        }

    override fun setLayoutManagers(gridItems: Int) {
        _binding?.subFeed?.layoutManager = GridLayoutManager(context, gridItems)
    }

    @SuppressLint("SetTextI18n")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentSubscriptionsBinding.bind(view)
        super.onViewCreated(view, savedInstanceState)

        setupTabs()
        setupSortAndFilter()
        setupChannelPage()
        setupUnsubscribeResult()

        binding.subFeed.adapter = feedAdapter
        binding.channelRail.adapter = railAdapter

        // Check if the AppBarLayout is fully expanded
        binding.subscriptionsAppBar.addOnOffsetChangedListener { _, verticalOffset ->
            isAppBarFullyExpanded = verticalOffset == 0
        }

        // Determine if the child can scroll up
        binding.subRefresh.setOnChildScrollUpCallback { _, _ ->
            !isAppBarFullyExpanded || binding.subFeed.canScrollVertically(-1)
        }

        binding.subRefresh.isEnabled = true
        binding.subProgress.isVisible = true

        if (viewModel.videoFeed.value == null) {
            viewModel.fetchFeed(requireContext(), FeedRefresh.Automatically)
        }
        // refetch every time: channels may have been (un)subscribed on other screens
        viewModel.fetchSubscriptions(requireContext())

        // only restore the previous state (i.e. scroll position) the first time the feed is shown
        // any other feed updates are caused by manual refreshing and thus should reset the scroll
        // position to zero
        var alreadyShowedFeedOnce = false
        // a channel waiting for its unsubscribe Undo disappears from the feed too
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.hiddenChannelIds.drop(1).collect {
                if (viewModel.videoFeed.value != null) showFeed(restoreScrollState = false)
            }
        }
        // "Không quan tâm" (also its Undo) takes a video out of / back into the feed
        viewLifecycleOwner.lifecycleScope.launch {
            HiddenVideos.store.ids.drop(1).collect {
                if (viewModel.videoFeed.value != null) showFeed(restoreScrollState = true)
            }
        }
        viewModel.videoFeed.observe(viewLifecycleOwner) { feed ->
            if (feed != null) {
                lifecycleScope.launch {
                    showFeed(!alreadyShowedFeedOnce)
                }
                alreadyShowedFeedOnce = true
            }

            feed?.firstOrNull { !it.isUpcoming }?.uploaded?.let {
                PreferenceHelper.updateLastFeedWatchedTime(it, true)
            }
        }

        viewModel.subscriptions.observe(viewLifecycleOwner) {
            lifecycleScope.launch { showFeed(restoreScrollState = true) }
        }

        viewModel.feedProgress.observe(viewLifecycleOwner) { progress ->
            if (progress == null || progress.currentProgress == progress.total) {
                // the automatic animation by setting animateLayoutChanges looks very buggy
                // so we display a custom animation when the feed finished loading
                // https://stackoverflow.com/questions/37704046/animatelayoutchanges-buggy-when-changing-visibility-to-gone
                binding.feedProgressContainer.animate()
                    .alpha(0.5f)
                    .scaleY(0.5f)
                    .withEndAction {
                        val binding = _binding ?: return@withEndAction
                        binding.feedProgressContainer.isGone = true
                        binding.feedProgressContainer.scaleY = 1f
                        binding.feedProgressContainer.alpha = 1f
                    }
                    .setDuration(200)
                    .start()
            } else {
                binding.feedProgressContainer.isVisible = true
                binding.feedProgressText.text = "${progress.currentProgress}/${progress.total}"
                binding.feedProgressBar.max = progress.total
                binding.feedProgressBar.progress = progress.currentProgress
            }
        }

        binding.subRefresh.setOnRefreshListener {
            SyncEngine.request(SyncReason.MANUAL)
            viewModel.fetchFeed(
                requireContext(),
                when (selectedFilterGroup) {
                    GROUP_ALL -> FeedRefresh.All
                    GROUP_UNGROUPED -> viewModel.subscriptions.value?.let { subscriptions ->
                        FeedRefresh.OnlySome(subscriptions.map { it.url.toID() })
                    } ?: FeedRefresh.All // fallback if subscriptions weren't loaded yet
                    else -> FeedRefresh.OnlySome(
                        viewModel.groups.value?.getOrNull(selectedFilterGroup)
                            ?.channels.orEmpty()
                    )
                }
            )
        }

        binding.feedGroup.setOnClickListener { showGroupPicker() }
        // long press plays the videos of the selected group, as the old group chips did
        binding.feedGroup.setOnLongClickListener {
            lifecycleScope.launch { playByGroup(selectedFilterGroup) }
            true
        }

        viewModel.groups.observe(viewLifecycleOwner) { updateGroupLabels() }
        // group writes can move the filter to another position (see ChannelGroupOps.reload)
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.selectedGroup.drop(1).collect {
                updateGroupLabels()
                if (viewModel.videoFeed.value != null) showFeed(restoreScrollState = false)
            }
        }

        viewModel.railItems.observe(viewLifecycleOwner) { items ->
            railAdapter.submitList(items)
            binding.channelRail.isGone = items.isEmpty()
        }

        binding.subFeed.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                super.onScrollStateChanged(recyclerView, newState)
                viewModel.subFeedRecyclerViewState =
                    recyclerView.layoutManager?.onSaveInstanceState()?.takeIf {
                        recyclerView.computeVerticalScrollOffset() != 0
                    }
            }
        })

        loadGroups()

        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                SyncEngine.changes.collect { viewModel.fetchSubscriptions(requireContext()); loadGroups() }
            }
        }

        // a channel subscribed on another screen: re-read the cache it just filled (no network)
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                SubscriptionHelper.feedVersion.collect { version ->
                    if (shouldReloadFeed(version, viewModel.lastSeenFeedVersion)) {
                        viewModel.lastSeenFeedVersion = version
                        viewModel.fetchFeed(requireContext(), FeedRefresh.Automatically)
                    }
                }
            }
        }
    }

    private fun loadGroups() {
        lifecycleScope.launch(Dispatchers.IO) {
            val groups = try {
                UserDataRepositoryHelper.userDataRepository.getSubscriptionGroups()
            } catch (e: Exception) {
                context?.toastFromMainDispatcher(e.message.orEmpty())
                return@launch
            }
            viewModel.groups.postValue(groups)
        }
    }

    private fun setupTabs() {
        binding.subsTabs.getTabAt(viewModel.selectedTab)?.select()
        showTab(viewModel.selectedTab)
        binding.subsTabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                viewModel.selectedTab = tab.position
                showTab(tab.position)
            }

            override fun onTabUnselected(tab: TabLayout.Tab) = Unit
            override fun onTabReselected(tab: TabLayout.Tab) = Unit
        })

        viewModel.totalChannels.observe(viewLifecycleOwner) { total ->
            binding.subsTabs.getTabAt(TAB_CHANNELS)?.text =
                if (total == null) getString(R.string.channels)
                else getString(R.string.subs_tab_channels, total)
        }
    }

    private fun showTab(position: Int) {
        val binding = _binding ?: return
        binding.feedPage.isVisible = position == TAB_FEED
        binding.channelsPage.isVisible = position == TAB_CHANNELS
        if (position != TAB_CHANNELS) {
            binding.channelSearchInput.clearFocus()
        }
    }

    private fun setupChannelPage() {
        binding.channelList.adapter = channelAdapter
        binding.channelList.itemAnimator = null

        if (binding.channelSearchInput.text.toString() != viewModel.channelQuery.value) {
            binding.channelSearchInput.setText(viewModel.channelQuery.value)
        }
        binding.channelSearchInput.hideKeyboardOnSearchKey()
        binding.channelSearchInput.doAfterTextChanged {
            scrollChannelsToTop = true
            viewModel.channelQuery.value = it?.toString().orEmpty()
        }

        binding.channelGroup.setOnClickListener { showGroupPicker() }
        binding.manageGroups.setOnClickListener {
            ChannelGroupsSheet().show(childFragmentManager, null)
        }

        updateChannelSortLabel()
        binding.channelSort.setOnClickListener {
            val sorts = listOf(
                ChannelSort.ALPHABETICAL, ChannelSort.NEWEST_SUBSCRIBED, ChannelSort.NEW_VIDEOS
            )
            val labels = sorts.map { getString(sortLabel(it)) }
            val current = getString(sortLabel(viewModel.channelSort.value))
            BaseBottomSheet().apply {
                setSimpleItems(labels, current) { index ->
                    scrollChannelsToTop = true
                    viewModel.setChannelSort(sorts[index])
                    updateChannelSortLabel()
                }
            }.show(childFragmentManager)
        }

        viewModel.channelItems.observe(viewLifecycleOwner) { items ->
            val binding = _binding ?: return@observe
            if (items == null) return@observe
            val channelCount = items.count { it is ChannelListItem.Channel }
            channelAdapter.submitList(items) {
                if (scrollChannelsToTop) {
                    scrollChannelsToTop = false
                    _binding?.channelList?.scrollToPosition(0)
                }
            }
            binding.channelCount.text =
                resources.getQuantityString(R.plurals.subs_channel_count, channelCount, channelCount)
            showChannelEmptyState(channelCount)
        }
    }

    private fun showChannelEmptyState(channelCount: Int) {
        val binding = _binding ?: return
        val noSubscriptions = viewModel.totalChannels.value == 0
        binding.channelEmpty.isVisible = channelCount == 0
        binding.channelList.isVisible = channelCount > 0
        if (channelCount > 0) return

        if (noSubscriptions) {
            binding.channelEmptyText.setText(R.string.subs_no_subscriptions)
            binding.channelEmptyAction.setText(R.string.subs_find_channels)
            binding.channelEmptyAction.setOnClickListener { openSearch() }
        } else {
            binding.channelEmptyText.setText(R.string.subs_no_channel_match)
            binding.channelEmptyAction.setText(R.string.subs_show_all_channels)
            binding.channelEmptyAction.setOnClickListener {
                binding.channelSearchInput.setText("")
                selectGroup(GROUP_ALL)
            }
        }
    }

    private fun sortLabel(sort: ChannelSort) = when (sort) {
        ChannelSort.ALPHABETICAL -> R.string.library_sort_az
        ChannelSort.NEW_VIDEOS -> R.string.subs_sort_new_videos
        ChannelSort.NEWEST_SUBSCRIBED -> R.string.subs_sort_newest_subscribed
    }

    private fun updateChannelSortLabel() {
        _binding?.channelSort?.setText(sortLabel(viewModel.channelSort.value))
    }

    private fun openSearch() {
        (activity as? MainActivity)?.openSearch()
    }

    private fun groupLabel(index: Int): String = when (index) {
        GROUP_ALL -> getString(R.string.subs_all_groups)
        GROUP_UNGROUPED -> getString(R.string.ungrouped_channels)
        else -> viewModel.groups.value?.getOrNull(index)?.name
            ?: getString(R.string.subs_all_groups)
    }

    private fun updateGroupLabels() {
        val binding = _binding ?: return
        val label = groupLabel(selectedFilterGroup)
        binding.feedGroup.text = label
        binding.channelGroup.text = label
    }

    private fun showGroupPicker() {
        val groups = viewModel.groups.value.orEmpty()
        val labels = buildList {
            add(getString(R.string.subs_all_groups))
            addAll(groups.map { it.name })
            if (groups.isNotEmpty()) add(getString(R.string.ungrouped_channels))
            add(getString(R.string.subs_manage_groups))
        }
        val current = groupLabel(selectedFilterGroup)
        BaseBottomSheet().apply {
            setSimpleItems(labels, current) { index ->
                when {
                    index == 0 -> selectGroup(GROUP_ALL)
                    index <= groups.size -> selectGroup(index - 1)
                    groups.isNotEmpty() && index == groups.size + 1 -> selectGroup(GROUP_UNGROUPED)
                    else -> ChannelGroupsSheet().show(
                        this@SubscriptionsFragment.childFragmentManager, null
                    )
                }
            }
        }.show(childFragmentManager)
    }

    private fun selectGroup(index: Int) {
        // labels and feed follow through the selectedGroup collector
        viewModel.selectGroup(index)
    }

    private fun showChannelOptions(subscription: Subscription) {
        ChannelOptionsBottomSheet().apply {
            arguments = bundleOf(
                IntentData.channelId to subscription.url.toID(),
                IntentData.channelName to subscription.name,
                IntentData.channelAvatar to subscription.avatar,
                IntentData.isSubscribed to true,
                IntentData.showUnsubscribe to true
            )
        }.show(childFragmentManager)
    }

    private fun setupUnsubscribeResult() {
        childFragmentManager.setFragmentResultListener(
            ChannelOptionsBottomSheet.UNSUBSCRIBE_REQUEST_KEY,
            viewLifecycleOwner
        ) { _, result ->
            val channelId = result.getString(IntentData.channelId) ?: return@setFragmentResultListener
            val name = viewModel.subscriptions.value
                ?.firstOrNull { it.url.toID() == channelId }?.name.orEmpty()
            val appContext = requireContext().applicationContext
            viewModel.hideChannel(channelId)

            Snackbar.make(
                binding.root,
                getString(R.string.subs_unsubscribed, name),
                UNDO_DURATION_MS
            )
                .anchorAboveBottomNav(activity)
                .setAction(R.string.undo) { viewModel.undoHideChannel(channelId) }
                .addCallback(object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                    override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
                        Log.d("GenTubeUndo", "unsub $channelId event=$event")
                        if (event != DISMISS_EVENT_ACTION) {
                            viewModel.commitUnsubscribe(appContext, channelId)
                        }
                    }
                })
                .show()
        }
    }

    private fun setupSortAndFilter() {
        updateFilterLabel()
        binding.filterSort.setOnClickListener {
            childFragmentManager.setFragmentResultListener(
                FILTER_SORT_REQUEST_KEY,
                viewLifecycleOwner
            ) { _, resultBundle ->
                selectedSortOrder = resultBundle.getInt(IntentData.sortOptions)
                hideWatched = resultBundle.getBoolean(IntentData.hideWatched)
                showUpcoming = resultBundle.getBoolean(IntentData.showUpcoming)
                updateFilterLabel()
                lifecycleScope.launch { showFeed() }
            }

            FilterSortBottomSheet()
                .apply {
                    arguments = bundleOf(
                        IntentData.sortOptions to fetchSortOptions(),
                        IntentData.hideWatched to hideWatched,
                        IntentData.showUpcoming to showUpcoming,
                    )
                }
                .show(childFragmentManager)
        }
    }

    private fun updateFilterLabel() {
        val count = activeFeedFilterCount(selectedSortOrder, hideWatched, showUpcoming)
        _binding?.filterSort?.text = if (count == 0) getString(R.string.subs_filter_sort)
        else getString(R.string.subs_filter_sort_count, count)
    }

    private fun resetFeedFilters() {
        selectedSortOrder = 0
        hideWatched = false
        showUpcoming = true
        updateFilterLabel()
        selectGroup(GROUP_ALL)
    }

    private fun fetchSortOptions(): List<SelectableOption> {
        return resources.getStringArray(R.array.sortOptions)
            .mapIndexed { index, option ->
                SelectableOption(isSelected = index == selectedSortOrder, name = option)
            }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private suspend fun playByGroup(groupIndex: Int) {
        val streams = viewModel.videoFeed.value.orEmpty()
            .withoutChannels(viewModel.hiddenChannelIds.value)
            .filterByGroup(groupIndex)
            .let {
                DatabaseHelper.filterByStreamTypeAndWatchPosition(it, hideWatched, showUpcoming)
            }
            .sortedBySelectedOrder()

        if (streams.isEmpty()) return

        PlayingQueue.setStreams(streams)

        NavigationHelper.navigateVideo(
            requireContext(),
            playerData = PlayerData(
                videoId = streams.first().url,
                keepQueue = true
            )
        )
    }

    private fun filterUngroupedStreamItems(streamItems: List<StreamItem>): List<StreamItem> {
        val groups = viewModel.groups.value.orEmpty()

        return streamItems.filter { streamItem ->
            groups.none { it.channels.contains(streamItem.uploaderUrl.orEmpty().toID()) }
        }
    }

    private fun List<StreamItem>.filterByGroup(groupIndex: Int): List<StreamItem> {
        if (groupIndex == GROUP_ALL) return this
        if (groupIndex == GROUP_UNGROUPED) return filterUngroupedStreamItems(this)

        val group = viewModel.groups.value?.getOrNull(groupIndex)
        return filter {
            val channelId = it.uploaderUrl.orEmpty().toID()
            group?.channels?.contains(channelId) != false
        }
    }

    private fun List<StreamItem>.sortedBySelectedOrder() = when (selectedSortOrder) {
        0 -> this
        1 -> this.reversed()
        2 -> this.sortedBy { it.views }.reversed()
        3 -> this.sortedBy { it.views }
        4 -> this.sortedBy { it.uploaderName }
        5 -> this.sortedBy { it.uploaderName }.reversed()
        else -> this
    }

    private suspend fun showFeed(restoreScrollState: Boolean = true) {
        val binding = _binding ?: return
        val noSubscriptions = viewModel.subscriptions.value?.isEmpty() == true
        val videoFeed = viewModel.videoFeed.value
        if (videoFeed == null && !noSubscriptions) return

        HiddenVideos.store.ensureLoaded()
        val feed = withoutHidden(videoFeed.orEmpty(), HiddenVideos.store.ids.value)
            .withoutChannels(viewModel.hiddenChannelIds.value)
            .filterByGroup(selectedFilterGroup)
            .let {
                DatabaseHelper.filterByStreamTypeAndWatchPosition(it, hideWatched, showUpcoming)
            }

        val sortedFeed = feed
            .sortedBySelectedOrder()
            .toMutableList()

        // add an "all caught up item"
        if (selectedSortOrder == 0) {
            val lastCheckedFeedTime = PreferenceHelper.getLastCheckedFeedTime(seenByUser = true)
            val caughtUpIndex =
                feed.indexOfFirst { it.uploaded <= lastCheckedFeedTime && !it.isUpcoming }
            if (caughtUpIndex > 0 && !feed[caughtUpIndex - 1].isUpcoming) {
                sortedFeed.add(
                    caughtUpIndex,
                    StreamItem(type = VideoCardsAdapter.CAUGHT_UP_STREAM_TYPE)
                )
            }
        }

        binding.subProgress.isGone = true

        val empty = feed.isEmpty()
        binding.subFeed.isGone = empty
        binding.emptyFeed.isVisible = empty
        if (empty) {
            if (noSubscriptions) {
                binding.emptyFeedTitle.setText(R.string.subs_no_subscriptions)
                binding.emptyFeedHint.isVisible = true
                binding.emptyFeedAction.setText(R.string.subs_find_channels)
                binding.emptyFeedAction.setOnClickListener { openSearch() }
            } else {
                binding.emptyFeedTitle.setText(R.string.subs_no_matching_videos)
                binding.emptyFeedHint.isVisible = false
                binding.emptyFeedAction.setText(R.string.history_reset_filters)
                binding.emptyFeedAction.setOnClickListener { resetFeedFilters() }
            }
        }

        binding.subRefresh.isRefreshing = false

        feedAdapter.submitList(sortedFeed) {
            if (restoreScrollState) {
                // manually restore the previous feed state
                binding.subFeed.layoutManager?.onRestoreInstanceState(viewModel.subFeedRecyclerViewState)
            } else {
                binding.subFeed.scrollToPosition(0)
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // manually restore the recyclerview state after rotation due to https://github.com/material-components/material-components-android/issues/3473
        binding.subFeed.layoutManager?.onRestoreInstanceState(viewModel.subFeedRecyclerViewState)
    }

    fun removeItem(videoId: String) {
        feedAdapter.removeItemById(videoId)
    }

    companion object {
        private const val TAB_FEED = 0
        private const val TAB_CHANNELS = 1
        private const val UNDO_DURATION_MS = 5500
    }
}
