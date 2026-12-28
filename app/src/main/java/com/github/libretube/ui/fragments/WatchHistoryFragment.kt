package com.github.libretube.ui.fragments

import android.widget.Toast
import com.github.libretube.ui.extensions.selectHomeOrFirstTab
import com.github.libretube.ui.extensions.hideKeyboardOnSearchKey
import com.github.libretube.ui.extensions.anchorAboveBottomNav
import android.content.res.Configuration
import android.os.Bundle
import android.os.Parcelable
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.core.view.MenuProvider
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.github.libretube.sync.SyncEngine
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.github.libretube.R
import com.github.libretube.databinding.FragmentWatchHistoryBinding
import com.github.libretube.enums.SyncServerType
import com.github.libretube.enums.WatchHistoryStatus
import com.github.libretube.extensions.ceilHalf
import com.github.libretube.extensions.dpToPx
import com.github.libretube.extensions.toastFromMainDispatcher
import com.github.libretube.helpers.NavigationHelper
import com.github.libretube.parcelable.PlayerData
import com.github.libretube.ui.adapters.PlaylistHistoryAdapter
import com.github.libretube.ui.adapters.WatchHistoryAdapter
import com.github.libretube.ui.base.DynamicLayoutManagerFragment
import com.github.libretube.ui.extensions.addOnBottomReachedListener
import com.github.libretube.ui.models.CommonPlayerViewModel
import com.github.libretube.ui.models.WatchHistoryModel
import com.github.libretube.util.HistoryListItem
import com.github.libretube.util.PlayingQueue
import com.github.libretube.util.TextSearch
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayout
import kotlinx.coroutines.launch

class WatchHistoryFragment : DynamicLayoutManagerFragment(R.layout.fragment_watch_history) {
    private var _binding: FragmentWatchHistoryBinding? = null
    private val binding get() = _binding!!

    private val commonPlayerViewModel: CommonPlayerViewModel by activityViewModels()
    private var recyclerViewState: Parcelable? = null

    private val viewModel: WatchHistoryModel by viewModels()
    private var undoSnackbar: Snackbar? = null

    override fun setLayoutManagers(gridItems: Int) {
        _binding?.playlistHistoryList?.layoutManager = GridLayoutManager(context, gridItems.ceilHalf())
        val manager = GridLayoutManager(context, gridItems.ceilHalf())
        // tiêu đề ngày chiếm cả hàng khi hiển thị dạng lưới
        manager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int {
                val adapter = _binding?.watchHistoryRecView?.adapter as? WatchHistoryAdapter
                val item = adapter?.currentList?.getOrNull(position)
                return if (item is HistoryListItem.Header) manager.spanCount else 1
            }
        }
        _binding?.watchHistoryRecView?.layoutManager = manager
    }

    private val hasFilter
        get() = TextSearch.fold(viewModel.query.value).isNotEmpty() ||
            (!viewModel.showingPlaylists && viewModel.selectedStatusFilter != WatchHistoryStatus.ALL)

    private fun renderHistory() = with(binding) {
        val playlists = viewModel.showingPlaylists
        val empty = if (playlists) viewModel.playlistItems.value.isNullOrEmpty()
            else viewModel.historyItems.value.isNullOrEmpty() && viewModel.allLoaded.value == true
        statusFilterScroll.isVisible = !playlists
        historySearchInput.setHint(
            if (playlists) R.string.history_search_playlists_hint else R.string.history_search_hint
        )
        watchHistoryRecView.isVisible = !playlists && !empty
        playlistHistoryList.isVisible = playlists && !empty
        historyEmpty.isVisible = empty
        if (!empty) return@with

        historyEmptyAction.isVisible = true
        when {
            hasFilter -> {
                historyEmptyText.setText(
                    if (playlists) R.string.history_playlists_no_match else R.string.history_no_match
                )
                historyEmptyAction.setText(R.string.history_reset_filters)
                historyEmptyAction.setOnClickListener {
                    historySearchInput.text = null
                    chipAll.isChecked = true
                }
            }
            playlists -> {
                historyEmptyText.setText(R.string.history_playlists_empty)
                historyEmptyAction.isVisible = false
            }
            else -> {
                historyEmptyText.setText(R.string.history_empty_title)
                historyEmptyAction.setText(R.string.history_go_home)
                historyEmptyAction.setOnClickListener { requireActivity().selectHomeOrFirstTab() }
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentWatchHistoryBinding.bind(view)
        super.onViewCreated(view, savedInstanceState)

        arguments?.getString(ARG_INITIAL_STATUS)
            ?.let { name -> WatchHistoryStatus.entries.firstOrNull { it.name == name } }
            ?.let { viewModel.applyInitialStatus(it) }

        val watchHistoryAdapter = WatchHistoryAdapter(
            viewModel::isVideoDownloaded,
            viewModel::getWatchPosition,
            viewModel::onWatchStatusChanged,
            onRemove = { entry ->
                val id = entry.metadata.videoId
                viewModel.hideVideo(id)
                showUndo(
                    onUndo = { viewModel.undoHideVideo(id) },
                    onCommit = { viewModel.commitVideoRemoval(id) }
                )
            },
            onPlayAll = ::playAll
        )
        val playlistAdapter = PlaylistHistoryAdapter { item ->
            viewModel.hidePlaylist(item)
            showUndo(
                onUndo = { viewModel.undoHidePlaylist(item) },
                onCommit = { viewModel.commitPlaylistRemoval(item) }
            )
        }
        binding.playlistHistoryList.adapter = playlistAdapter
        binding.watchHistoryRecView.adapter = watchHistoryAdapter

        binding.historyTabs.apply {
            selectTab(getTabAt(if (viewModel.showingPlaylists) 1 else 0))
            addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(tab: TabLayout.Tab) {
                    viewModel.showingPlaylists = tab.position == 1
                    renderHistory()
                }
                override fun onTabUnselected(tab: TabLayout.Tab) = Unit
                override fun onTabReselected(tab: TabLayout.Tab) = Unit
            })
        }

        binding.historySearchInput.setText(viewModel.query.value)
        binding.historySearchInput.doAfterTextChanged {
            viewModel.query.value = it?.toString().orEmpty()
        }
        binding.historySearchInput.hideKeyboardOnSearchKey()

        val appContext = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.errors.collect { Toast.makeText(appContext, it, Toast.LENGTH_SHORT).show() }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                SyncEngine.changes.collect { viewModel.reloadFromSync() }
            }
        }

        when (viewModel.selectedStatusFilter) {
            WatchHistoryStatus.ALL -> binding.chipAll
            WatchHistoryStatus.CONTINUE_WATCHING -> binding.chipContinue
            WatchHistoryStatus.FINISHED -> binding.chipFinished
        }.isChecked = true
        binding.statusFilterChips.setOnCheckedStateChangeListener { _, checkedIds ->
            viewModel.selectedStatusFilter = when (checkedIds.firstOrNull()) {
                binding.chipContinue.id -> WatchHistoryStatus.CONTINUE_WATCHING
                binding.chipFinished.id -> WatchHistoryStatus.FINISHED
                else -> WatchHistoryStatus.ALL
            }
        }

        binding.historySyncStatus.isVisible = viewModel.syncServerType != SyncServerType.NONE
        binding.historySyncStatus.setText(
            if (viewModel.syncServerType == SyncServerType.PIPED) R.string.history_synced_piped
            else R.string.history_synced_gentube
        )

        requireActivity().addMenuProvider(object : MenuProvider {
            override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) =
                menuInflater.inflate(R.menu.watch_history_menu, menu)

            override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
                if (menuItem.itemId != R.id.clear_all_history) return false
                confirmClearAll()
                return true
            }
        }, viewLifecycleOwner, Lifecycle.State.RESUMED)

        viewModel.recentPlaylists.observe(viewLifecycleOwner) { viewModel.onPlaylistsChanged(it) }
        viewModel.playlistItems.observe(viewLifecycleOwner) {
            playlistAdapter.submitList(it)
            renderHistory()
        }

        commonPlayerViewModel.isMiniPlayerVisible.observe(viewLifecycleOwner) { isMiniPlayerVisible ->
            val bottom = (if (isMiniPlayerVisible) 64f else 0f).dpToPx()
            binding.playlistHistoryList.updatePadding(bottom = bottom)
            binding.watchHistoryRecView.updatePadding(bottom = bottom)
        }

        // manually restore the recyclerview state due to https://github.com/material-components/material-components-android/issues/3473
        binding.watchHistoryRecView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                super.onScrollStateChanged(recyclerView, newState)
                recyclerViewState = recyclerView.layoutManager?.onSaveInstanceState()
            }
        })

        viewModel.allLoaded.observe(viewLifecycleOwner) { renderHistory() }
        viewModel.historyItems.observe(viewLifecycleOwner) { items ->
            renderHistory()
            watchHistoryAdapter.submitList(items) {
                if (_binding?.watchHistoryRecView?.canScrollVertically(1) == false) {
                    viewModel.fetchNextPage()
                }
            }
        }

        binding.watchHistoryRecView.addOnBottomReachedListener(prefetchDistance = 20) {
            viewModel.fetchNextPage()
        }
    }

    private fun showUndo(onUndo: () -> Unit, onCommit: () -> Unit) {
        undoSnackbar = Snackbar.make(binding.root, R.string.history_removed, UNDO_DURATION_MS)
            .anchorAboveBottomNav(activity)
            .setAction(R.string.undo) { onUndo() }
            .addCallback(object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
                    if (event != DISMISS_EVENT_ACTION) onCommit()
                }
            })
            .also { it.show() }
    }

    private fun playAll() {
        viewLifecycleOwner.lifecycleScope.launch {
            // "Phát tất cả" means the whole filtered history, not just the pages scrolled so far
            viewModel.loadAllPages()
            val history = viewModel.visibleEntries
            if (history.isEmpty() || _binding == null) return@launch
            PlayingQueue.add(*history.reversed().map { it.video }.toTypedArray())
            NavigationHelper.navigateVideo(
                requireContext(),
                PlayerData(history.last().metadata.videoId, keepQueue = true)
            )
        }
    }

    private fun confirmClearAll() {
        val synced = viewModel.syncServerType != SyncServerType.NONE
        val scope = getString(if (synced) R.string.history_scope_synced else R.string.history_scope_local)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.history_clear_all_title)
            .setMessage(getString(R.string.history_clear_all_message, scope))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.history_clear_confirm) { _, _ ->
                viewModel.clearAll()
                _binding?.let {
                    Snackbar.make(it.root, R.string.history_cleared, Snackbar.LENGTH_SHORT)
                        .anchorAboveBottomNav(activity)
                        .show()
                }
            }
            .show()
    }

    override fun onStop() {
        // the Snackbar lives on the activity's content view: close it before the pending
        // removals are committed, so no "Undo" stays on screen for an already deleted item
        undoSnackbar?.dismiss()
        undoSnackbar = null
        viewModel.commitPendingRemovals()
        super.onStop()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // manually restore the recyclerview state due to https://github.com/material-components/material-components-android/issues/3473
        binding.watchHistoryRecView.layoutManager?.onRestoreInstanceState(recyclerViewState)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val ARG_INITIAL_STATUS = "initialStatus"
        private const val UNDO_DURATION_MS = 5500
    }
}
