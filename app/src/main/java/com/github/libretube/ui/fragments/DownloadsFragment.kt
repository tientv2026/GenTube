package com.github.libretube.ui.fragments

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import android.os.Parcelable
import android.view.View
import android.view.ViewGroup.MarginLayoutParams
import androidx.activity.OnBackPressedCallback
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.commit
import androidx.fragment.app.replace
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.github.libretube.R
import com.github.libretube.constants.IntentData
import com.github.libretube.constants.PreferenceKeys
import com.github.libretube.databinding.FragmentDownloadContentBinding
import com.github.libretube.databinding.FragmentDownloadsBinding
import com.github.libretube.db.DatabaseHelper
import com.github.libretube.db.DatabaseHolder.Database
import com.github.libretube.db.obj.Download
import com.github.libretube.db.obj.DownloadPlaylistWithDownload
import com.github.libretube.db.obj.DownloadWithItems
import com.github.libretube.db.obj.filterByTab
import com.github.libretube.extensions.ceilHalf
import com.github.libretube.extensions.dpToPx
import com.github.libretube.extensions.formatAsFileSize
import com.github.libretube.extensions.serializable
import com.github.libretube.extensions.setOnDismissListener
import com.github.libretube.helpers.DownloadHelper
import com.github.libretube.helpers.NavigationHelper
import com.github.libretube.helpers.PreferenceHelper
import com.github.libretube.obj.DownloadStatus
import com.github.libretube.obj.bottomsheetitem.BottomSheetItem
import com.github.libretube.obj.bottomsheetitem.BottomSheetItemTitle
import com.github.libretube.parcelable.PlayerData
import com.github.libretube.receivers.DownloadReceiver
import com.github.libretube.services.DownloadService
import com.github.libretube.ui.activities.MainActivity
import com.github.libretube.ui.adapters.DownloadListItem
import com.github.libretube.ui.adapters.DownloadPlaylistAdapter
import com.github.libretube.ui.adapters.DownloadsAdapter
import com.github.libretube.ui.base.DynamicLayoutManagerFragment
import com.github.libretube.ui.extensions.anchorAboveBottomNav
import com.github.libretube.ui.extensions.setOnBackPressed
import com.github.libretube.ui.extensions.show
import com.github.libretube.ui.models.CommonPlayerViewModel
import com.github.libretube.ui.models.DownloadsViewModel
import com.github.libretube.ui.sheets.BaseBottomSheet
import com.github.libretube.ui.viewholders.DownloadsViewHolder
import com.github.libretube.util.safeIoScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayoutMediator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.parcelize.Parcelize
import kotlin.io.path.fileSize

private const val UNDO_DURATION_MS = 5500

/** The removal becomes final when the Snackbar offering Hoàn tác goes away, whatever the reason. */
private fun finishOnDismiss(model: DownloadsViewModel, key: String) = object : Snackbar.Callback() {
    override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
        if (event != DISMISS_EVENT_ACTION) model.finish(key)
    }
}

enum class DownloadTab {
    VIDEO,
    AUDIO,
    PLAYLIST
}

@Parcelize
sealed class DownloadSortingOrder(
    @get:StringRes @field:StringRes
    val titleStringRes: Int,
    @get:DrawableRes @field:DrawableRes
    val drawableRes: Int,
    val ordinal: Int,
) : BottomSheetItem(
    title = BottomSheetItemTitle.StringResource(titleStringRes),
    drawable = drawableRes,
), Parcelable {
    companion object {
        val entries = listOf(
            Oldest, Newest, Alphabetic, Duration, Channel, Size
        ).sortedBy(DownloadSortingOrder::ordinal)
    }

    data object Oldest : DownloadSortingOrder(
        titleStringRes = R.string.least_recent,
        drawableRes = R.drawable.ic_sort_by_oldest,
        ordinal = 1,
    )

    data object Newest : DownloadSortingOrder(
        titleStringRes = R.string.most_recent,
        drawableRes = R.drawable.ic_sort_by_newest,
        ordinal = 2,
    )

    data object Alphabetic : DownloadSortingOrder(
        titleStringRes = R.string.alphabetic,
        drawableRes = R.drawable.ic_sort_by_alpha,
        ordinal = 3,
    )

    data object Duration : DownloadSortingOrder(
        titleStringRes = R.string.duration,
        drawableRes = R.drawable.ic_time_outlined,
        ordinal = 4,
    )

    data object Channel : DownloadSortingOrder(
        titleStringRes = R.string.sort_channel,
        drawableRes = R.drawable.ic_person,
        ordinal = 5,
    )

    data object Size : DownloadSortingOrder(
        titleStringRes = R.string.sort_size,
        drawableRes = R.drawable.ic_sort_by_file_size,
        ordinal = 6,
    )
}

class DownloadsFragment : Fragment(R.layout.fragment_downloads) {
    private var _binding: FragmentDownloadsBinding? = null
    private val binding get() = _binding!!
    private val downloadsModel: DownloadsViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentDownloadsBinding.bind(view)
        super.onViewCreated(view, savedInstanceState)

        binding.downloadsPager.adapter = DownloadsFragmentAdapter(this)

        TabLayoutMediator(binding.tabLayout, binding.downloadsPager) { tab, position ->
            tab.text = when (position) {
                DownloadTab.VIDEO.ordinal -> getString(R.string.video)
                DownloadTab.AUDIO.ordinal -> getString(R.string.audio)
                DownloadTab.PLAYLIST.ordinal -> getString(R.string.playlists)
                else -> throw IllegalArgumentException()
            }
        }.attach()
    }

    fun bindDownloadService() {
        childFragmentManager.fragments.filterIsInstance<DownloadsFragmentPage>().forEach {
            it.bindDownloadService()
        }
    }

    override fun onStop() {
        super.onStop()
        // leaving the screen makes pending removals final
        downloadsModel.commitAll()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

class DownloadsFragmentAdapter(fragment: Fragment) : FragmentStateAdapter(fragment) {
    override fun getItemCount() = DownloadTab.entries.size

    override fun createFragment(position: Int): Fragment {
        if (position == DownloadTab.PLAYLIST.ordinal) {
            return PlaylistDownloadsFragmentPage()
        }

        return DownloadsFragmentPage().apply {
            arguments = bundleOf(IntentData.downloadTab to DownloadTab.entries[position])
        }
    }
}

@SuppressLint("UnsafeOptInUsageError")
class DownloadsFragmentPage : DynamicLayoutManagerFragment(R.layout.fragment_download_content) {
    private lateinit var adapter: DownloadsAdapter
    private var _binding: FragmentDownloadContentBinding? = null
    private val binding get() = _binding!!

    private val playerViewModel: CommonPlayerViewModel by activityViewModels()
    private val downloadsModel: DownloadsViewModel by activityViewModels()

    private var binder: DownloadService.LocalBinder? = null
    private val downloadReceiver = DownloadReceiver()

    // Either downloadTab or downloadPlaylistId are set, never both at the same time!
    private lateinit var downloadTab: DownloadTab
    private var downloadPlaylistId: String? = null

    private val activeDownloadIds = mutableSetOf<Int>()

    /** All downloads of this tab/playlist as stored; hidden/filtered/sorted in [submitDownloadList]. */
    private var allDownloads: List<DownloadWithItems> = emptyList()
    private var undoSnackbar: Snackbar? = null

    private var selectedSortType
        get() = PreferenceHelper.getInt(
            PreferenceKeys.SELECTED_DOWNLOAD_SORT_TYPE, DownloadSortingOrder.Oldest.ordinal
        )
        set(value) {
            PreferenceHelper.putInt(PreferenceKeys.SELECTED_DOWNLOAD_SORT_TYPE, value)
        }

    private val serviceConnection = object : ServiceConnection {
        var isBound = false
        var job: Job? = null

        override fun onServiceConnected(name: ComponentName?, iBinder: IBinder?) {
            binder = iBinder as DownloadService.LocalBinder
            isBound = true
            job?.cancel()
            job = lifecycleScope.launch {
                binder?.getService()?.downloadFlow?.collectLatest {
                    updateProgress(it.first, it.second)
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            binder = null
            isBound = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        this.downloadTab = requireArguments().serializable(IntentData.downloadTab)!!
        this.downloadPlaylistId = requireArguments().getString(IntentData.playlistId)

        if (downloadTab == DownloadTab.PLAYLIST && downloadPlaylistId == null)
            throw IllegalArgumentException("downloadTab unspecified or missing playlist id")
    }

    override fun setLayoutManagers(gridItems: Int) {
        val manager = GridLayoutManager(context, gridItems.ceilHalf())
        // group titles take a whole row in the grid layout
        manager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int {
                val adapter = _binding?.downloadsRecView?.adapter as? DownloadsAdapter
                return if (adapter != null && position < adapter.itemCount && adapter.isHeader(position)) {
                    manager.spanCount
                } else {
                    1
                }
            }
        }
        _binding?.downloadsRecView?.layoutManager = manager
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentDownloadContentBinding.bind(view)
        super.onViewCreated(view, savedInstanceState)

        adapter = DownloadsAdapter(
            requireContext(), downloadTab, downloadPlaylistId,
            currentSortOrder = { DownloadSortingOrder.entries[selectedSortType] },
            isActive = { entry -> entry.downloadItems.any { activeDownloadIds.contains(it.id) } },
            onTogglePause = { toggleDownload(it) },
            onRemove = ::removeDownload
        )
        binding.downloadsRecView.adapter = adapter
        // skeleton rows while the store is read (spec 7)
        binding.skeleton.root.isVisible = true

        binding.downloadsEmpty.show(
            icon = R.drawable.ic_download,
            title = R.string.downloads_empty_title,
            primary = R.string.downloads_empty_action,
            onPrimary = { (activity as? MainActivity)?.openSearch() }
        )

        val filterOptions = DownloadSortingOrder.entries
        binding.sortType.text = filterOptions[selectedSortType].title.getText(requireContext())

        binding.sortType.setOnClickListener {
            BaseBottomSheet().setItems(filterOptions.toList()) { index ->
                if (index == selectedSortType) return@setItems
                selectedSortType = index

                binding.sortType.text = filterOptions[index].title.getText(requireContext())
                submitDownloadList()
            }.show(childFragmentManager)
        }

        lifecycleScope.launch(Dispatchers.Main) {
            downloadPlaylistId?.let { playlistId ->
                val playlist = withContext(Dispatchers.IO) {
                    Database.downloadDao().getDownloadPlaylistById(playlistId)
                }

                binding.playlistName.text = playlist.downloadPlaylist.title
                binding.playlistName.isVisible = true
            }

            loadDownloads()

            downloadsModel.searchQuery.observe(viewLifecycleOwner) { submitDownloadList() }
            downloadsModel.hiddenIds.observe(viewLifecycleOwner) { submitDownloadList() }
            viewLifecycleOwner.lifecycleScope.launch {
                downloadsModel.committed.collect { key ->
                    allDownloads = allDownloads.filterNot { it.download.videoId == key }
                    submitDownloadList()
                }
            }
        }

        binding.resumeAll.setOnClickListener {
            resumeAllDownloads()

            binding.resumeAll.isGone = true
        }

        binding.deleteAll.setOnClickListener {
            showDeleteAllDialog(binding.root.context)
        }

        binding.shuffleAll.setOnClickListener {
            NavigationHelper.navigateVideo(
                requireContext(),
                playerData = PlayerData(
                    videoId = null,
                    playlistId = downloadPlaylistId,
                    downloadTab = downloadTab,
                    shuffle = true,
                    isOffline = true,
                ),
                audioOnlyPlayerRequested = downloadTab == DownloadTab.AUDIO
            )
        }

        playerViewModel.isMiniPlayerVisible.observe(viewLifecycleOwner) { isMiniPlayerVisible ->
            binding.shuffleAll.updateLayoutParams<MarginLayoutParams> {
                bottomMargin = (if (isMiniPlayerVisible) 64f else 16f).dpToPx()
            }
        }
    }

    /** Reads the downloads of this page from the database and shows them. */
    private suspend fun loadDownloads() {
        val playlistItems = downloadPlaylistId?.let { playlistId ->
            withContext(Dispatchers.IO) {
                Database.downloadDao().getDownloadPlaylistById(playlistId)
            }.downloadVideos.map { it.videoId }
        }

        val downloads = withContext(Dispatchers.IO) {
            Database.downloadDao().getAll()
        }.let { downloads ->
            if (downloadTab != DownloadTab.PLAYLIST) downloads.filterByTab(downloadTab)
            else downloads.filter { playlistItems.orEmpty().contains(it.download.videoId) }
        }

        if (_binding == null) return
        allDownloads = downloads
        binding.skeleton.root.isGone = true
        submitDownloadList()
    }

    private fun toggleDownload(download: DownloadWithItems): Boolean {
        val ids = download.downloadItems
            .filter { item -> item.path.fileSize() < item.downloadSize }
            .map { item -> item.id }

        if (!serviceConnection.isBound) {
            DownloadHelper.startDownloadService(requireContext())
            bindDownloadService(ids.toIntArray())
            return true
        }

        binder?.getService()?.let { service ->
            val isDownloading = ids.any { id -> service.isDownloading(id) }

            for (id in ids) {
                if (isDownloading) {
                    service.pause(id)
                } else {
                    service.resume(id)
                }
            }

            return isDownloading
        }
        return false
    }

    /**
     * Hides the download right away; its files and rows are only deleted once the undo window
     * ends or the screen is left (see [DownloadsViewModel.commitAll]).
     */
    private fun removeDownload(download: DownloadWithItems, cancelled: Boolean) {
        // stop a running job now so nothing keeps writing while the download waits for its undo
        binder?.getService()?.let { service ->
            download.downloadItems.filter { service.isDownloading(it.id) }.forEach { service.pause(it.id) }
        }

        val videoId = download.download.videoId
        downloadsModel.remove(download)

        undoSnackbar?.dismiss()
        undoSnackbar = Snackbar.make(
            binding.root,
            if (cancelled) R.string.download_cancelled else R.string.download_removed,
            UNDO_DURATION_MS
        )
            .anchorAboveBottomNav(activity)
            .setAction(R.string.undo) { downloadsModel.undo(videoId) }
            .addCallback(finishOnDismiss(downloadsModel, videoId))
            .also { it.show() }
    }

    private fun resumeAllDownloads() {
        val intent = Intent(requireContext(), DownloadService::class.java)
        intent.action = DownloadService.ACTION_RESUME_ALL
        requireContext().startService(intent)

        bindDownloadService()
    }

    private fun submitDownloadList() {
        if (_binding == null) return

        val sortOrder = DownloadSortingOrder.entries[selectedSortType]
        var sortedItems = sortDownloadWithItemsList(
            allDownloads.filterNot { downloadsModel.isHidden(it) },
            sortOrder
        )
        val query = downloadsModel.searchQuery.value
        if (!query.isNullOrEmpty()) {
            sortedItems = sortedItems.filter {
                it.download.title.contains(query, ignoreCase = true)
                        || it.download.uploader.contains(query, ignoreCase = true)
            }
        }

        val (active, done) = sortedItems.partition { dl -> dl.downloadItems.any { !it.isFinished } }
        val rows = buildList {
            if (active.isNotEmpty()) {
                add(DownloadListItem.Header(R.string.downloads_group_active))
                active.mapTo(this) { DownloadListItem.Entry(it, inProgress = true) }
            }
            if (done.isNotEmpty()) {
                add(DownloadListItem.Header(R.string.downloads_group_done))
                done.mapTo(this) { DownloadListItem.Entry(it, inProgress = false) }
            }
        }

        adapter.submitList(rows) { toggleVisibilities() }
        toggleVisibilities()
    }

    private fun toggleVisibilities() {
        val binding = _binding ?: return

        val isEmpty = !adapter.hasEntries()
        val hasIncomplete = adapter.currentList.any { row ->
            row is DownloadListItem.Entry && row.inProgress &&
                    row.value.downloadItems.none { activeDownloadIds.contains(it.id) }
        }
        binding.downloadsEmpty.root.isVisible = isEmpty
        binding.downloadsContainer.isGone = isEmpty
        binding.deleteAll.isGone = isEmpty
        binding.resumeAll.isVisible = hasIncomplete
        binding.shuffleAll.isGone = isEmpty
    }

    private fun showDeleteAllDialog(context: Context) {
        var onlyDeleteWatchedVideos = false

        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.delete_all)
            .setMultiChoiceItems(
                arrayOf(getString(R.string.delete_only_watched_videos)),
                null
            ) { _, _, selected ->
                onlyDeleteWatchedVideos = selected
            }
            .setPositiveButton(R.string.okay) { _, _ ->
                deleteAllDownloads(onlyDeleteWatchedVideos)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun deleteAllDownloads(onlyDeleteWatched: Boolean) {
        val candidates = allDownloads.filterNot { downloadsModel.isHidden(it) }
        safeIoScope().launch {
            for (item in candidates) {
                if (onlyDeleteWatched &&
                    !DatabaseHelper.isVideoWatched(item.download.videoId, item.download.duration ?: 0)
                ) continue
                DownloadHelper.deleteDownloadIncludingFiles(item)
            }
            withContext(Dispatchers.Main) {
                if (_binding != null) viewLifecycleOwner.lifecycleScope.launch { loadDownloads() }
            }
        }
    }

    override fun onStart() {
        if (DownloadService.IS_DOWNLOAD_RUNNING) bindDownloadService()

        super.onStart()
    }

    override fun onResume() {
        super.onResume()

        val filter = IntentFilter().apply {
            addAction(DownloadService.ACTION_SERVICE_STARTED)
            addAction(DownloadService.ACTION_SERVICE_STOPPED)
        }
        ContextCompat.registerReceiver(
            requireContext(),
            downloadReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    /**
     * Attach to running [DownloadService]. This should be called whenever it's possible that the service
     * was stopped, so the connection has to be re-initiated.
     */
    fun bindDownloadService(ids: IntArray? = null) {
        if (serviceConnection.isBound) return

        val intent = Intent(context, DownloadService::class.java)
        intent.putExtra("ids", ids)
        context?.bindService(intent, serviceConnection, 0)
    }

    fun updateProgress(id: Int, status: DownloadStatus) {
        if (_binding == null) return

        if (status is DownloadStatus.Progress) activeDownloadIds.add(id)
        else activeDownloadIds.remove(id)

        val index = if (status is DownloadStatus.Progress) {
            adapter.onItemProgress(id, status.downloaded, status.total)
        } else {
            adapter.onItemProgress(id, null, null)
        }

        if (status == DownloadStatus.Completed) {
            // a finished download moves from "Đang tải" to "Đã tải về"
            viewLifecycleOwner.lifecycleScope.launch { loadDownloads() }
            return
        }

        val row = adapter.currentList.getOrNull(index) as? DownloadListItem.Entry
        val holder = binding.downloadsRecView.findViewHolderForAdapterPosition(index) as? DownloadsViewHolder
        if (row != null && holder != null) adapter.renderProgress(holder, row)

        toggleVisibilities()
    }

    override fun onPause() {
        super.onPause()
        context?.unregisterReceiver(downloadReceiver)
    }

    override fun onStop() {
        super.onStop()
        runCatching {
            context?.unbindService(serviceConnection)
        }
        // the Snackbar lives on the activity's content view: close it before the removals
        // become final, so no "Hoàn tác" stays on screen for an already deleted download
        undoSnackbar?.dismiss()
        undoSnackbar = null
        downloadsModel.commitAll()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        fun sortDownloadWithItemsList(
            items: List<DownloadWithItems>,
            selectedSortType: DownloadSortingOrder
        ): List<DownloadWithItems> {
            return when (selectedSortType) {
                DownloadSortingOrder.Oldest -> items
                DownloadSortingOrder.Newest -> items.reversed()
                DownloadSortingOrder.Alphabetic -> items.sortedBy { it.download.title }
                DownloadSortingOrder.Duration -> items.sortedBy { it.download.duration }
                DownloadSortingOrder.Channel -> items.sortedBy { it.download.uploader }
                DownloadSortingOrder.Size -> items.sortedBy { it.downloadItems.sumOf { o -> o.downloadSize } }
            }
        }

        // ugly HACK: should probably be refactored in the future
        fun sortDownloadList(
            items: List<Download>,
            selectedSortType: DownloadSortingOrder
        ): List<Download> {
            return when (selectedSortType) {
                DownloadSortingOrder.Oldest -> items
                DownloadSortingOrder.Newest -> items.reversed()
                DownloadSortingOrder.Alphabetic -> items.sortedBy { it.title }
                DownloadSortingOrder.Duration -> items.sortedBy { it.duration }
                DownloadSortingOrder.Channel -> items.sortedBy { it.uploader }
                DownloadSortingOrder.Size -> items
            }
        }
    }
}

class PlaylistDownloadsFragmentPage : Fragment(R.layout.fragment_download_content) {
    private var selectedSortType
        get() = PreferenceHelper.getInt(PreferenceKeys.SELECTED_DOWNLOAD_PLAYLIST_SORT_TYPE, 0)
        set(value) {
            PreferenceHelper.putInt(PreferenceKeys.SELECTED_DOWNLOAD_PLAYLIST_SORT_TYPE, value)
        }
    private val downloadsModel: DownloadsViewModel by activityViewModels()

    private var allPlaylists: List<DownloadPlaylistWithDownload> = emptyList()
    private var undoSnackbar: Snackbar? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentDownloadContentBinding.bind(view)
        super.onViewCreated(view, savedInstanceState)

        binding.shuffleAll.isGone = true

        var backPressedCallback: OnBackPressedCallback? = null
        backPressedCallback = setOnBackPressed {
            childFragmentManager.fragments.firstOrNull()?.let {
                childFragmentManager.commit { remove(it) }
            }
            backPressedCallback?.isEnabled = false
        }
        backPressedCallback.isEnabled = false

        val adapter = DownloadPlaylistAdapter(
            navigateToPlaylist = { playlist ->
                childFragmentManager.commit {
                    replace<DownloadsFragmentPage>(
                        binding.fragment.id,
                        args = bundleOf(
                            IntentData.downloadTab to DownloadTab.PLAYLIST,
                            IntentData.playlistId to playlist.downloadPlaylist.playlistId
                        )
                    )
                }
                backPressedCallback.isEnabled = true
            },
            // an explicit menu instead of swipe-to-delete
            onLongClick = { playlist ->
                val delete = BottomSheetItem(
                    title = BottomSheetItemTitle.StringResource(R.string.deletePlaylist),
                    drawable = R.drawable.ic_delete
                )
                val deleteWithVideos = BottomSheetItem(
                    title = BottomSheetItemTitle.StringResource(R.string.delete_playlist_and_videos),
                    drawable = R.drawable.ic_delete
                )
                BaseBottomSheet().setItems(listOf(delete, deleteWithVideos)) { index ->
                    removePlaylist(binding, playlist, withVideos = index == 1)
                }
                    .show(childFragmentManager)
            }
        )
        binding.downloadsRecView.adapter = adapter

        binding.downloadsEmpty.show(
            icon = R.drawable.ic_download,
            title = R.string.downloads_empty_title,
            primary = R.string.downloads_empty_action,
            onPrimary = { (activity as? MainActivity)?.openSearch() }
        )

        val filterOptions = DownloadSortingOrder.entries
        val optionTitle = filterOptions[selectedSortType].title.getText(requireContext())
        binding.sortType.text = optionTitle

        // the nothing-here placeholder follows what is currently listed (search, removal, undo)
        adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onChanged() = update()
            override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = update()
            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = update()

            fun update() {
                binding.downloadsEmpty.root.isVisible = adapter.itemCount == 0
                binding.downloadsRecView.isVisible = adapter.itemCount != 0
            }
        })

        lifecycleScope.launch(Dispatchers.Main) {
            allPlaylists = withContext(Dispatchers.IO) {
                Database.downloadDao().getDownloadPlaylists()
            }

            binding.downloadsEmpty.root.isVisible = allPlaylists.isEmpty()
            if (allPlaylists.isNotEmpty()) {
                submitPlaylists(adapter)

                binding.sortType.setOnClickListener {
                    BaseBottomSheet().setItems(filterOptions.toList()) { index ->
                        if (index == selectedSortType) return@setItems
                        selectedSortType = index

                        binding.sortType.text = filterOptions[index].title.getText(requireContext())
                        submitPlaylists(adapter)
                    }.show(childFragmentManager)
                }

                downloadsModel.searchQuery.observe(viewLifecycleOwner) { submitPlaylists(adapter) }
                downloadsModel.hiddenIds.observe(viewLifecycleOwner) { submitPlaylists(adapter) }
                viewLifecycleOwner.lifecycleScope.launch {
                    downloadsModel.committed.collect { key ->
                        allPlaylists = allPlaylists.filterNot {
                            DownloadsViewModel.playlistKey(it.downloadPlaylist.playlistId) == key
                        }
                        submitPlaylists(adapter)
                    }
                }
            } else {
                binding.sortType.isGone = true
            }
        }
    }

    /** Hides the playlist right away; it is only deleted after the undo window or on leaving. */
    private fun removePlaylist(
        binding: FragmentDownloadContentBinding,
        playlist: DownloadPlaylistWithDownload,
        withVideos: Boolean
    ) {
        val key = DownloadsViewModel.playlistKey(playlist.downloadPlaylist.playlistId)
        downloadsModel.removePlaylist(
            playlist.downloadPlaylist,
            if (withVideos) playlist.downloadVideos.map { it.videoId } else null
        )

        undoSnackbar?.dismiss()
        undoSnackbar = Snackbar.make(binding.root, R.string.download_removed, UNDO_DURATION_MS)
            .anchorAboveBottomNav(activity)
            .setAction(R.string.undo) { downloadsModel.undo(key) }
            .addCallback(finishOnDismiss(downloadsModel, key))
            .also { it.show() }
    }

    private fun submitPlaylists(adapter: DownloadPlaylistAdapter) {
        var sorted = applySortOrder(
            allPlaylists.filterNot { downloadsModel.isHidden(it.downloadPlaylist) }
        )
        val query = downloadsModel.searchQuery.value
        if (!query.isNullOrEmpty()) {
            sorted = sorted.filter {
                it.downloadPlaylist.title.contains(query, ignoreCase = true)
            }
        }

        adapter.submitList(sorted)
    }

    fun applySortOrder(items: List<DownloadPlaylistWithDownload>): List<DownloadPlaylistWithDownload> {
        return when (selectedSortType) {
            0 -> items
            else -> items.reversed()
        }
    }

    override fun onStop() {
        super.onStop()
        undoSnackbar?.dismiss()
        undoSnackbar = null
        downloadsModel.commitAll()
    }
}
