package com.github.libretube.ui.adapters

import android.content.Context
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.core.os.bundleOf
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.github.libretube.R
import com.github.libretube.constants.IntentData
import com.github.libretube.databinding.RowDownloadBinding
import com.github.libretube.databinding.RowDownloadHeaderBinding
import com.github.libretube.db.obj.DownloadWithItems
import com.github.libretube.enums.FileType
import com.github.libretube.extensions.formatAsFileSize
import com.github.libretube.helpers.ImageHelper
import com.github.libretube.helpers.NavigationHelper
import com.github.libretube.parcelable.PlayerData
import com.github.libretube.ui.adapters.callbacks.DiffUtilItemCallback
import com.github.libretube.ui.base.BaseActivity
import com.github.libretube.ui.extensions.setWatchProgressLength
import com.github.libretube.ui.fragments.DownloadSortingOrder
import com.github.libretube.ui.fragments.DownloadTab
import com.github.libretube.ui.sheets.DownloadOptionsBottomSheet
import com.github.libretube.ui.sheets.DownloadOptionsBottomSheet.Companion.DELETE_DOWNLOAD_REQUEST_KEY
import com.github.libretube.ui.viewholders.DownloadsHeaderViewHolder
import com.github.libretube.ui.viewholders.DownloadsViewHolder
import kotlin.io.path.exists
import kotlin.io.path.fileSize

sealed class DownloadListItem {
    data class Header(@StringRes val title: Int) : DownloadListItem()

    /** [inProgress]: at least one file is not completely downloaded yet. */
    data class Entry(val value: DownloadWithItems, val inProgress: Boolean) : DownloadListItem()
}

class DownloadsAdapter(
    private val context: Context,
    private val downloadTab: DownloadTab,
    private val playlistId: String?,
    private val currentSortOrder: () -> DownloadSortingOrder,
    private val isActive: (DownloadWithItems) -> Boolean,
    private val onTogglePause: (DownloadWithItems) -> Unit,
    /** [cancelled] is true for an unfinished download, false for a finished one. */
    private val onRemove: (DownloadWithItems, cancelled: Boolean) -> Unit,
) : ListAdapter<DownloadListItem, RecyclerView.ViewHolder>(
    DiffUtilItemCallback<DownloadListItem>(
        areItemsTheSame = { a, b ->
            when {
                a is DownloadListItem.Header && b is DownloadListItem.Header -> a.title == b.title
                a is DownloadListItem.Entry && b is DownloadListItem.Entry ->
                    a.value.download.videoId == b.value.download.videoId

                else -> false
            }
        },
        areContentsTheSame = { a, b -> a == b }
    )
) {
    /** Live byte counters of the running downloads, by download item id. */
    private val liveDownloaded = mutableMapOf<Int, Long>()
    private val liveTotal = mutableMapOf<Int, Long>()

    fun isHeader(position: Int) = getItem(position) is DownloadListItem.Header

    fun hasEntries() = currentList.any { it is DownloadListItem.Entry }

    override fun getItemViewType(position: Int) = if (isHeader(position)) TYPE_HEADER else TYPE_ENTRY

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            DownloadsHeaderViewHolder(RowDownloadHeaderBinding.inflate(inflater, parent, false))
        } else {
            DownloadsViewHolder(RowDownloadBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is DownloadListItem.Header ->
                (holder as DownloadsHeaderViewHolder).binding.groupTitle.setText(item.title)

            is DownloadListItem.Entry -> bindEntry(holder as DownloadsViewHolder, item)
        }
    }

    private fun bindEntry(holder: DownloadsViewHolder, entry: DownloadListItem.Entry) {
        val downloadWithItems = entry.value
        val download = downloadWithItems.download
        val items = downloadWithItems.downloadItems

        holder.binding.apply {
            videoTitle.text = download.title
            watchProgress.setWatchProgressLength(download.videoId, download.duration ?: 0)

            download.thumbnailPath?.let { path ->
                ImageHelper.loadImage(path.toString(), thumbnail)
            }

            progressGroup.isVisible = entry.inProgress
            deleteDownload.isGone = entry.inProgress
            thumbnailDurationCard.isGone = entry.inProgress || download.duration == null

            if (entry.inProgress) {
                videoMeta.text = download.uploader
                renderProgress(holder, entry)
                pauseResume.setOnClickListener {
                    onTogglePause(downloadWithItems)
                    // the label follows the real state from the service's next event
                }
                cancelDownload.setOnClickListener { onRemove(downloadWithItems, true) }
            } else {
                val size = items.sumOf { it.downloadSize }.takeIf { it > 0 }?.formatAsFileSize()
                videoMeta.text = listOfNotNull(download.uploader.takeIf { it.isNotBlank() }, size)
                    .joinToString(" · ")
                download.duration?.let { thumbnailDuration.text = DateUtils.formatElapsedTime(it) }
                deleteDownload.setOnClickListener { onRemove(downloadWithItems, false) }
            }

            root.setOnClickListener {
                val playerData = PlayerData(
                    videoId = download.videoId,
                    playlistId = playlistId,
                    downloadTab = downloadTab,
                    downloadSortingOrder = currentSortOrder(),
                    isOffline = true
                )

                when (downloadTab) {
                    DownloadTab.VIDEO, DownloadTab.PLAYLIST -> {
                        NavigationHelper.navigateVideo(root.context, playerData)
                    }
                    DownloadTab.AUDIO -> {
                        NavigationHelper.navigateVideo(
                            root.context,
                            playerData,
                            audioOnlyPlayerRequested = true
                        )
                    }
                }
            }

            root.setOnLongClickListener {
                val activity = root.context as BaseActivity
                val fragmentManager = activity.supportFragmentManager
                fragmentManager.setFragmentResultListener(
                    DELETE_DOWNLOAD_REQUEST_KEY,
                    activity
                ) { _, _ -> onRemove(downloadWithItems, entry.inProgress) }
                DownloadOptionsBottomSheet()
                    .apply {
                        arguments = bundleOf(
                            IntentData.streamItem to download.toStreamItem(),
                            IntentData.playlistId to playlistId,
                            IntentData.downloadTab to downloadTab
                        )
                    }
                    .show(fragmentManager)
                true
            }
        }
    }

    /** Bytes already on the device and total bytes of [entry]; the total is 0 if unknown. */
    private fun bytesOf(entry: DownloadWithItems): Pair<Long, Long> {
        var current = 0L
        var total = 0L
        for (item in entry.downloadItems) {
            current += liveDownloaded[item.id]
                ?: if (item.path.exists()) runCatching { item.path.fileSize() }.getOrDefault(0L) else 0L
            val itemTotal = maxOf(liveTotal[item.id] ?: 0L, item.downloadSize)
            if (itemTotal <= 0L) return current to 0L
            total += itemTotal
        }
        return current to total
    }

    /** Updates the progress bar, "{n}% · {quality}" line and the pause/resume label of a row. */
    fun renderProgress(holder: DownloadsViewHolder, entry: DownloadListItem.Entry) {
        val (current, total) = bytesOf(entry.value)
        val percent = if (total > 0) (current * 100 / total).toInt().coerceIn(0, 100) else 0
        val quality = qualityLabel(entry.value)

        holder.binding.apply {
            if (total > 0) {
                progressBar.isIndeterminate = false
                progressBar.setProgressCompat((current * 1000 / total).toInt().coerceIn(0, 1000), false)
            } else {
                progressBar.isIndeterminate = true
            }
            progressText.text = if (quality != null) {
                context.getString(R.string.download_progress_quality, percent, quality)
            } else {
                context.getString(R.string.download_progress, percent)
            }
            pauseResume.setText(if (isActive(entry.value)) R.string.pause else R.string.resume)
        }
    }

    /** Position of the row of the download item [itemId], after storing its live byte counts. */
    fun onItemProgress(itemId: Int, downloaded: Long?, total: Long?): Int {
        if (downloaded != null) liveDownloaded[itemId] = downloaded
        if (total != null && total > 0) liveTotal[itemId] = total
        return currentList.indexOfFirst {
            it is DownloadListItem.Entry && it.value.downloadItems.any { item -> item.id == itemId }
        }
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_ENTRY = 1

        fun qualityLabel(entry: DownloadWithItems): String? {
            val items = entry.downloadItems
            val item = items.firstOrNull { it.type == FileType.VIDEO } ?: items.firstOrNull { it.type == FileType.AUDIO }
            return item?.quality?.takeIf { it.isNotBlank() }
        }
    }
}
