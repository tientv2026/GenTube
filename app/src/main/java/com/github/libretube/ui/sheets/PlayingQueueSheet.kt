package com.github.libretube.ui.sheets

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.setFragmentResult
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import androidx.recyclerview.widget.LinearLayoutManager
import com.github.libretube.R
import com.github.libretube.api.obj.WatchHistoryEntry
import com.github.libretube.api.obj.WatchHistoryEntryMetadata
import com.github.libretube.constants.IntentData
import com.github.libretube.databinding.QueueBottomSheetBinding
import com.github.libretube.db.DatabaseHelper
import com.github.libretube.db.DatabaseHolder
import com.github.libretube.db.obj.WatchPosition
import com.github.libretube.extensions.dpToPx
import com.github.libretube.extensions.setActionListener
import com.github.libretube.extensions.toID
import com.github.libretube.repo.UserDataRepositoryHelper
import com.github.libretube.ui.adapters.PlayingQueueAdapter
import com.github.libretube.ui.dialogs.AddToPlaylistDialog
import com.github.libretube.ui.extensions.show
import com.github.libretube.util.PlayerUiRules
import com.github.libretube.util.PlayingQueue
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Clock

class PlayingQueueSheet : ExpandedBottomSheet(R.layout.queue_bottom_sheet) {
    private var _binding: QueueBottomSheetBinding? = null
    private val binding get() = _binding!!

    @SuppressLint("NotifyDataSetChanged")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = QueueBottomSheetBinding.bind(view)
        super.onViewCreated(view, savedInstanceState)

        // playlist episodes: "Danh sách" + playlist name; otherwise "Tiếp theo"
        val source = PlayingQueue.getCurrent()?.url?.toID()?.let(PlayingQueue::playlistFor)
        if (source != null) {
            binding.queueTitle.setText(R.string.queue_title_playlist)
            binding.queueSubtitle.text = source.name
            binding.queueSubtitle.isVisible = !source.name.isNullOrBlank()
        } else {
            binding.queueTitle.setText(R.string.queue)
            binding.queueSubtitle.isGone = true
        }

        binding.optionsRecycler.layoutManager = LinearLayoutManager(context)
        lateinit var adapter: PlayingQueueAdapter
        adapter = PlayingQueueAdapter(
            onRemove = { position ->
                // the playing video stays in the queue
                if (position != PlayingQueue.currentIndex() && position < PlayingQueue.size()) {
                    PlayingQueue.remove(position)
                    adapter.notifyItemRemoved(position)
                    adapter.notifyItemRangeChanged(position, adapter.itemCount)
                }
            }
        ) { videoId ->
            setFragmentResult(PLAYING_QUEUE_REQUEST_KEY, bundleOf(IntentData.videoId to videoId))
        }
        binding.optionsRecycler.adapter = adapter

        val canFindMore = arguments?.getBoolean(ARG_CAN_FIND_MORE) == true
        binding.emptyState.show(
            icon = R.drawable.ic_queue,
            title = R.string.queue_empty,
            secondary = if (canFindMore) R.string.queue_find_more else null,
            onSecondary = {
                setFragmentResult(FIND_MORE_REQUEST_KEY, Bundle.EMPTY)
                dismiss()
            }
        )
        // the shared empty state is made for full screens; keep it compact inside the sheet
        binding.emptyState.root.updatePadding(top = 12f.dpToPx())
        updateEmptyState()
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                PlayingQueue.changes.collect { updateEmptyState() }
            }
        }

        // scroll to the currently playing video in the queue
        val currentPlayingIndex = PlayingQueue.currentIndex()
        if (currentPlayingIndex != -1) binding.optionsRecycler.scrollToPosition(currentPlayingIndex)

        binding.addToPlaylist.setOnClickListener {
            AddToPlaylistDialog().show(childFragmentManager, null)
        }

        binding.repeat.setOnClickListener {
            // select the next available repeat mode
            PlayingQueue.repeatMode = when (PlayingQueue.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
                Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
                else -> Player.REPEAT_MODE_OFF
            }
            updateRepeatButton()
        }
        updateRepeatButton()

        binding.clearQueue.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.tooltip_clear_queue)
                .setPositiveButton(R.string.okay) { _, _ ->
                    val currentIndex = PlayingQueue.currentIndex()
                    PlayingQueue.setStreams(
                        PlayingQueue.getStreams()
                            .filterIndexed { index, _ -> index == currentIndex }
                    )
                    adapter.notifyDataSetChanged()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
        binding.sort.setOnClickListener {
            showSortDialog()
        }

        binding.dismiss.setOnClickListener {
            dialog?.dismiss()
        }

        binding.watchPositionsOptions.setOnClickListener {
            showWatchPositionsOptions()
        }

        // v2: no swipe-to-remove (spec: never delete by swiping a row); the × button removes
        binding.optionsRecycler.setActionListener(
            allowSwipe = false,
            allowDrag = true,
            onDragListener = { from, to ->
                PlayingQueue.move(from, to)
                adapter.notifyItemMoved(from, to)
            }
        )
    }

    private fun updateEmptyState() {
        val binding = _binding ?: return
        val isEmpty = PlayerUiRules.isQueueEmpty(PlayingQueue.size())
        binding.emptyState.root.isVisible = isEmpty
        binding.optionsRecycler.isGone = isEmpty
    }

    private fun updateRepeatButton() {
        binding.repeat.alpha = if (PlayingQueue.repeatMode == Player.REPEAT_MODE_OFF) 0.5f else 1f
        val drawableResource = if (PlayingQueue.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat
        binding.repeat.setIconResource(drawableResource)
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun showSortDialog() {
        val sortOptions = listOf(
            R.string.creation_date,
            R.string.most_views,
            R.string.uploader_name,
            R.string.shuffle,
            R.string.tooltip_reverse
        )
            .map { requireContext().getString(it) }
            .toTypedArray()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.sort_by)
            .setItems(sortOptions) { _, index ->
                val newQueue = when (index) {
                    0 -> PlayingQueue.getStreams().sortedBy { it.uploaded }
                    1 -> PlayingQueue.getStreams().sortedBy { it.views }.reversed()
                    2 -> PlayingQueue.getStreams().sortedBy { it.uploaderName }
                    3 -> {
                        val streams = PlayingQueue.getStreams()
                        val currentIndex = PlayingQueue.currentIndex()

                        // save all streams that need to be shuffled to a copy of the list
                        val toShuffle = streams.filterIndexed { queueIndex, _ ->
                            queueIndex > currentIndex
                        }

                        // create a new list by replacing the old queue-end with the new, shuffled one
                        streams
                            .filter { it !in toShuffle }
                            .plus(toShuffle.shuffled())
                    }
                    4 -> PlayingQueue.getStreams().reversed()
                    else -> throw IllegalArgumentException()
                }
                PlayingQueue.setStreams(newQueue)
                _binding?.optionsRecycler?.adapter?.notifyDataSetChanged()
            }
            .show()
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun showWatchPositionsOptions() {
        val options = arrayOf(
            getString(R.string.mark_as_watched),
            getString(R.string.mark_as_unwatched),
            getString(R.string.remove_watched_videos)
        )
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.watch_positions)
            .setItems(options) { _, index ->
                when (index) {
                    0 -> {
                        CoroutineScope(Dispatchers.IO).launch {
                            PlayingQueue.getStreams().forEach {
                                val videoId = it.url.orEmpty().toID()
                                val duration = it.duration ?: 0
                                val watchHistoryEntry = WatchHistoryEntry(
                                    video = it,
                                    metadata = WatchHistoryEntryMetadata(
                                        videoId = videoId,
                                        finished = true,
                                        positionMillis = duration * 1000,
                                        addedDate = Clock.System.now().toEpochMilliseconds()
                                    )
                                )
                                runCatching {
                                    UserDataRepositoryHelper.userDataRepository
                                        .addToWatchHistory(watchHistoryEntry)
                                }
                            }
                        }
                    }

                    1 -> {
                        CoroutineScope(Dispatchers.IO).launch {
                            PlayingQueue.getStreams().forEach {
                                val videoId = it.url.orEmpty().toID()
                                runCatching {
                                    UserDataRepositoryHelper.userDataRepository
                                        .removeFromWatchHistory(videoId)
                                }
                            }
                        }
                    }

                    2 -> {
                        CoroutineScope(Dispatchers.IO).launch {
                            val currentStream = PlayingQueue.getCurrent()
                            val streams = DatabaseHelper
                                .filterUnwatched(PlayingQueue.getStreams())
                                .toMutableList()
                            if (currentStream != null &&
                                streams.none { it.url?.toID() == currentStream.url?.toID() }
                            ) {
                                streams.add(0, currentStream)
                            }
                            PlayingQueue.setStreams(streams)
                            withContext(Dispatchers.Main) {
                                _binding?.optionsRecycler?.adapter?.notifyDataSetChanged()
                            }
                        }
                    }
                }
            }
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val PLAYING_QUEUE_REQUEST_KEY = "playing_queue_request_key"
        const val FIND_MORE_REQUEST_KEY = "playing_queue_find_more_request_key"

        /** Show "Tìm thêm video" in the empty state; the host must handle [FIND_MORE_REQUEST_KEY]. */
        const val ARG_CAN_FIND_MORE = "can_find_more"
    }
}
