package com.github.libretube.ui.sheets

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import com.github.libretube.R
import com.github.libretube.api.PlaylistsHelper
import com.github.libretube.api.obj.StreamItem
import com.github.libretube.constants.IntentData
import com.github.libretube.databinding.SheetSaveToPlaylistBinding
import com.github.libretube.enums.PlaylistType
import com.github.libretube.extensions.parcelable
import com.github.libretube.extensions.toID
import com.github.libretube.helpers.WatchLaterHelper
import com.github.libretube.ui.adapters.SaveRow
import com.github.libretube.ui.adapters.SaveToPlaylistAdapter
import com.github.libretube.ui.dialogs.CreatePlaylistDialog
import com.github.libretube.util.SaveTarget
import com.github.libretube.util.buildSaveTargets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Lưu vào playlist": Xem sau first, then the user's own playlists, each a checkbox.
 * Checking adds the video right away, unchecking removes it, "Tạo playlist" creates a
 * playlist that already holds the video.
 */
class SaveToPlaylistSheet : ExpandedBottomSheet(R.layout.sheet_save_to_playlist) {
    private lateinit var streamItem: StreamItem
    private val videoId: String get() = streamItem.url.orEmpty().toID()

    private var binding: SheetSaveToPlaylistBinding? = null
    private var rows: List<SaveRow> = emptyList()
    private val adapter = SaveToPlaylistAdapter { row, checked -> toggle(row, checked) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        streamItem = requireArguments().parcelable(IntentData.videoInfo)!!

        childFragmentManager.setFragmentResultListener(
            CreatePlaylistDialog.CREATE_PLAYLIST_DIALOG_REQUEST_KEY, this
        ) { _, result ->
            val playlistId = result.getString(IntentData.playlistId)
            if (result.getBoolean(IntentData.playlistTask) && playlistId != null) {
                addToNewPlaylist(playlistId)
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = SheetSaveToPlaylistBinding.bind(view)
        this.binding = binding
        binding.playlists.adapter = adapter
        binding.create.setOnClickListener {
            CreatePlaylistDialog().show(childFragmentManager, CreatePlaylistDialog::class.java.name)
        }
        binding.done.setOnClickListener { dismiss() }
        load()
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    private fun load() {
        binding?.progress?.isVisible = true
        lifecycleScope.launch {
            val targets = withContext(Dispatchers.IO) {
                runCatching {
                    // one list request, reused for the "already saved" check
                    val all = PlaylistsHelper.getPlaylists()
                    val playlists = all.mapNotNull { p -> p.id?.let { it to p.name.orEmpty() } }
                    val containing = WatchLaterHelper.savedPlaylistIds(videoId, all)
                    buildSaveTargets(playlists, containing)
                }
            }
            val binding = binding ?: return@launch
            binding.progress.isVisible = false
            targets.onSuccess { submit(it.map { target -> SaveRow(target) }) }
                .onFailure {
                    Toast.makeText(requireContext(), R.string.unknown_error, Toast.LENGTH_SHORT).show()
                    dismiss()
                }
        }
    }

    private suspend fun containsVideo(playlistId: String): Boolean =
        WatchLaterHelper.containsVideo(playlistId, videoId)

    private fun toggle(row: SaveRow, checked: Boolean) {
        if (row.busy || row.target.checked == checked) return
        replace(row.key, row.copy(busy = true))
        val appContext = requireContext().applicationContext
        val item = streamItem
        val id = videoId
        WatchLaterHelper.saveScope.launch {
            val result = runCatching {
                val playlistId = row.target.playlistId
                    ?: WatchLaterHelper.getOrCreateId()
                    ?: error("Xem sau could not be created")
                if (checked) add(playlistId, item, id) else remove(playlistId, id)
                WatchLaterHelper.playlistChanges.tryEmit(playlistId)
                row.target.copy(playlistId = playlistId, checked = containsVideo(playlistId))
            }
            withContext(Dispatchers.Main) {
                if (result.isFailure || result.getOrNull()?.checked != checked) {
                    Toast.makeText(appContext, R.string.save_failed, Toast.LENGTH_SHORT).show()
                }
                val target: SaveTarget = result.getOrElse { row.target }
                replace(row.key, SaveRow(target))
            }
        }
    }

    private fun addToNewPlaylist(playlistId: String) {
        val appContext = requireContext().applicationContext
        val item = streamItem
        val id = videoId
        WatchLaterHelper.saveScope.launch {
            val added = runCatching { add(playlistId, item, id) }.isSuccess
            WatchLaterHelper.playlistChanges.tryEmit(playlistId)
            withContext(Dispatchers.Main) {
                if (!added) Toast.makeText(appContext, R.string.save_failed, Toast.LENGTH_SHORT).show()
                if (binding != null) load()
            }
        }
    }

    /** Adds the video unless the playlist already has it. */
    private suspend fun add(playlistId: String, item: StreamItem, id: String) {
        val streams = PlaylistsHelper.getPlaylist(playlistId, PlaylistType.PRIVATE).relatedStreams
        if (streams.none { it.url?.toID() == id }) {
            check(PlaylistsHelper.addToPlaylist(playlistId, item))
        }
    }

    /** Removes every copy of the video, highest index first so earlier indices stay valid. */
    private suspend fun remove(playlistId: String, id: String) {
        val streams = PlaylistsHelper.getPlaylist(playlistId, PlaylistType.PRIVATE).relatedStreams
        streams.indices.filter { streams[it].url?.toID() == id }.reversed().forEach { index ->
            PlaylistsHelper.removeFromPlaylist(playlistId, id, index)
        }
    }

    private fun replace(key: String, row: SaveRow) {
        submit(rows.map { if (it.key == key) row else it })
    }

    private fun submit(newRows: List<SaveRow>) {
        rows = newRows
        if (binding != null) adapter.submitList(newRows)
    }

    companion object {
        fun open(fragmentManager: FragmentManager, streamItem: StreamItem) {
            SaveToPlaylistSheet().apply {
                arguments = bundleOf(IntentData.videoInfo to streamItem)
            }.show(fragmentManager, SaveToPlaylistSheet::class.java.name)
        }
    }
}
