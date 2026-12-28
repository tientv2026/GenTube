package com.github.libretube.ui.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.github.libretube.api.obj.Subscription
import com.github.libretube.databinding.ChannelAvatarChipBinding
import com.github.libretube.helpers.ImageHelper
import com.github.libretube.helpers.NavigationHelper
import com.github.libretube.util.ChannelListItem

/** Dải ảnh kênh ngang ở tab Video mới: bấm mở kênh, giữ mở tuỳ chọn kênh. */
class ChannelRailAdapter(
    private val onLongClick: (Subscription) -> Unit
) : ListAdapter<ChannelListItem.Channel, ChannelRailAdapter.ViewHolder>(ChannelDiff) {

    class ViewHolder(val binding: ChannelAvatarChipBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ViewHolder(
        ChannelAvatarChipBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = getItem(position)
        val sub = item.subscription
        holder.binding.apply {
            name.text = sub.name
            root.contentDescription = sub.name
            avatar.setImageDrawable(null)
            ImageHelper.loadImage(sub.avatar, avatar, true)
            newDot.isVisible = item.newVideos > 0
            root.setOnClickListener { NavigationHelper.navigateChannel(root.context, sub.url) }
            root.setOnLongClickListener {
                onLongClick(sub)
                true
            }
        }
    }

    private object ChannelDiff : DiffUtil.ItemCallback<ChannelListItem.Channel>() {
        override fun areItemsTheSame(a: ChannelListItem.Channel, b: ChannelListItem.Channel) =
            a.subscription.url == b.subscription.url

        override fun areContentsTheSame(a: ChannelListItem.Channel, b: ChannelListItem.Channel) =
            a == b
    }
}
