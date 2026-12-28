package com.github.libretube.ui.adapters

import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.github.libretube.R
import com.github.libretube.api.obj.Subscription
import com.github.libretube.databinding.ChannelListHeaderBinding
import com.github.libretube.databinding.ChannelListRowBinding
import com.github.libretube.extensions.toID
import com.github.libretube.helpers.ImageHelper
import com.github.libretube.helpers.NavigationHelper
import com.github.libretube.ui.extensions.setupNotificationBell
import com.github.libretube.util.ChannelListItem
import com.google.android.material.color.MaterialColors

/** Danh bạ kênh ở tab Kênh: tiêu đề chữ cái và hàng kênh, phần khớp tô đỏ đậm. */
class ChannelListAdapter(
    private val onLongClick: (Subscription) -> Unit
) : ListAdapter<ChannelListItem, RecyclerView.ViewHolder>(ItemDiff) {

    class HeaderHolder(val binding: ChannelListHeaderBinding) : RecyclerView.ViewHolder(binding.root)
    class RowHolder(val binding: ChannelListRowBinding) : RecyclerView.ViewHolder(binding.root)

    override fun getItemViewType(position: Int) =
        if (getItem(position) is ChannelListItem.Header) TYPE_HEADER else TYPE_ROW

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderHolder(ChannelListHeaderBinding.inflate(inflater, parent, false))
        } else {
            RowHolder(ChannelListRowBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is ChannelListItem.Header -> (holder as HeaderHolder).binding.letter.text = item.letter
            is ChannelListItem.Channel -> bindRow((holder as RowHolder).binding, item)
        }
    }

    private fun bindRow(binding: ChannelListRowBinding, item: ChannelListItem.Channel) {
        val sub = item.subscription
        val context = binding.root.context
        binding.name.text = highlight(binding, sub.name, item.match)
        binding.status.text = if (item.newVideos > 0) {
            context.resources.getQuantityString(R.plurals.subs_new_videos, item.newVideos, item.newVideos)
        } else {
            context.getString(R.string.subs_no_new_videos)
        }
        binding.newDot.isVisible = item.newVideos > 0
        binding.avatar.setImageDrawable(null)
        ImageHelper.loadImage(sub.avatar, binding.avatar, true)
        binding.notificationBell.setupNotificationBell(sub.url.toID())
        binding.root.setOnClickListener { NavigationHelper.navigateChannel(context, sub.url) }
        binding.root.setOnLongClickListener {
            onLongClick(sub)
            true
        }
    }

    private fun highlight(binding: ChannelListRowBinding, name: String, match: IntRange?): CharSequence {
        if (match == null || match.isEmpty()) return name
        val end = (match.last + 1).coerceAtMost(name.length)
        val color = MaterialColors.getColor(binding.name, androidx.appcompat.R.attr.colorPrimary)
        return SpannableString(name).apply {
            setSpan(ForegroundColorSpan(color), match.first, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(StyleSpan(Typeface.BOLD), match.first, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private object ItemDiff : DiffUtil.ItemCallback<ChannelListItem>() {
        override fun areItemsTheSame(a: ChannelListItem, b: ChannelListItem) = when {
            a is ChannelListItem.Header && b is ChannelListItem.Header -> a.letter == b.letter
            a is ChannelListItem.Channel && b is ChannelListItem.Channel ->
                a.subscription.url == b.subscription.url
            else -> false
        }

        override fun areContentsTheSame(a: ChannelListItem, b: ChannelListItem) = a == b
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_ROW = 1
    }
}
