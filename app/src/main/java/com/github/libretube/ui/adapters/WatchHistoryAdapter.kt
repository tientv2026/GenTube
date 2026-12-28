package com.github.libretube.ui.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.github.libretube.R
import com.github.libretube.api.obj.WatchHistoryEntry
import com.github.libretube.constants.IntentData
import com.github.libretube.databinding.HistoryDayHeaderBinding
import com.github.libretube.databinding.HistoryVideoItemBinding
import com.github.libretube.extensions.toID
import com.github.libretube.extensions.toLocalDate
import com.github.libretube.helpers.ImageHelper
import com.github.libretube.helpers.NavigationHelper
import com.github.libretube.parcelable.PlayerData
import com.github.libretube.ui.base.BaseActivity
import com.github.libretube.ui.extensions.setFormattedDuration
import com.github.libretube.ui.extensions.setWatchProgressLength
import com.github.libretube.ui.sheets.VideoOptionsBottomSheet
import com.github.libretube.util.HistoryDay
import com.github.libretube.util.HistoryListItem
import com.github.libretube.util.TextUtils

/** Lịch sử video: tiêu đề ngày + hàng video có nút ×. */
class WatchHistoryAdapter(
    private val isVideoDownloaded: (String) -> Boolean,
    private val getWatchPosition: (String) -> Long?,
    private val onWatchStatusChanged: (WatchHistoryEntry, Boolean) -> Unit,
    private val onRemove: (WatchHistoryEntry) -> Unit,
    private val onPlayAll: () -> Unit
) : ListAdapter<HistoryListItem, RecyclerView.ViewHolder>(DIFF) {

    class HeaderHolder(val binding: HistoryDayHeaderBinding) : RecyclerView.ViewHolder(binding.root)
    class VideoHolder(val binding: HistoryVideoItemBinding) : RecyclerView.ViewHolder(binding.root)

    override fun getItemViewType(position: Int) =
        if (getItem(position) is HistoryListItem.Header) TYPE_HEADER else TYPE_VIDEO

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderHolder(HistoryDayHeaderBinding.inflate(inflater, parent, false))
        } else {
            VideoHolder(HistoryVideoItemBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is HistoryListItem.Header -> with((holder as HeaderHolder).binding) {
                dayTitle.setText(
                    when (item.day) {
                        HistoryDay.TODAY -> R.string.history_day_today
                        HistoryDay.YESTERDAY -> R.string.history_day_yesterday
                        HistoryDay.THIS_WEEK -> R.string.history_day_this_week
                        HistoryDay.EARLIER -> R.string.history_day_earlier
                    }
                )
                playAll.isVisible = item.showPlayAll
                playAll.setOnClickListener { onPlayAll() }
            }
            is HistoryListItem.Entry -> bindVideo(holder as VideoHolder, item.entry)
        }
    }

    private fun bindVideo(holder: VideoHolder, item: WatchHistoryEntry) {
        val video = item.video
        holder.binding.remove.setOnClickListener { onRemove(item) }
        holder.binding.video.apply {
            videoTitle.text = video.title
            channelName.text = video.uploaderName
            videoInfo.text =
                video.uploaded.toLocalDate().takeIf { !video.isLive }?.let { TextUtils.localizeDate(it) }
            ImageHelper.loadImage(video.thumbnail, thumbnail)

            if (video.duration != null) {
                // we pass in 0 for the uploadDate, as a future video cannot be watched already
                thumbnailDuration.setFormattedDuration(video.duration, null, 0)
                thumbnailDurationCard.isVisible = true
            } else {
                thumbnailDurationCard.isGone = true
            }

            if (video.uploaderAvatar != null) {
                ImageHelper.loadImage(video.uploaderAvatar, channelImage, true)
                channelImageContainer.isVisible = true
            } else {
                channelImageContainer.isGone = true
            }

            channelImage.setOnClickListener {
                NavigationHelper.navigateChannel(root.context, video.uploaderUrl)
            }

            root.setOnClickListener {
                NavigationHelper.navigateVideo(root.context, PlayerData(video.url?.toID()))
            }

            val activity = (root.context as BaseActivity)
            val fragmentManager = activity.supportFragmentManager
            root.setOnLongClickListener {
                fragmentManager.setFragmentResultListener(
                    VideoOptionsBottomSheet.VIDEO_OPTIONS_SHEET_REQUEST_KEY,
                    activity
                ) { _, result ->
                    val isVideoWatched = result.getBoolean(VideoOptionsBottomSheet.IS_VIDEO_WATCHED)
                    onWatchStatusChanged(item, isVideoWatched)
                    currentList.indexOfFirst { it is HistoryListItem.Entry && it.entry == item }
                        .takeIf { it >= 0 }?.let(::notifyItemChanged)
                }
                val sheet = VideoOptionsBottomSheet()
                sheet.arguments = bundleOf(IntentData.streamItem to video)
                sheet.show(fragmentManager, WatchHistoryAdapter::class.java.name)
                true
            }

            if (video.duration != null) watchProgress.setWatchProgressLength(
                getWatchPosition(video.url!!.toID()),
                video.duration
            ) else watchProgress.isGone = true
            downloadBadge.isVisible = isVideoDownloaded(video.url!!.toID())
        }
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_VIDEO = 1

        private val DIFF = object : DiffUtil.ItemCallback<HistoryListItem>() {
            override fun areItemsTheSame(a: HistoryListItem, b: HistoryListItem) = when {
                a is HistoryListItem.Header && b is HistoryListItem.Header -> a.day == b.day
                a is HistoryListItem.Entry && b is HistoryListItem.Entry ->
                    a.entry.metadata.videoId == b.entry.metadata.videoId
                else -> false
            }

            override fun areContentsTheSame(a: HistoryListItem, b: HistoryListItem) = a == b
        }
    }
}
