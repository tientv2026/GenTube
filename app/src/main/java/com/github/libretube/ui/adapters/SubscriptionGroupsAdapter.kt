package com.github.libretube.ui.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import com.github.libretube.R
import com.github.libretube.databinding.SubscriptionGroupRowBinding
import com.github.libretube.db.obj.SubscriptionGroup
import com.github.libretube.ui.viewholders.SubscriptionGroupsViewHolder

/** Rows of "Quản lý nhóm": name and channel count; tapping a row edits the group. */
class SubscriptionGroupsAdapter(
    private val onGroupClick: (SubscriptionGroup) -> Unit
) : ListAdapter<SubscriptionGroup, SubscriptionGroupsViewHolder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = SubscriptionGroupsViewHolder(
        SubscriptionGroupRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: SubscriptionGroupsViewHolder, position: Int) {
        val group = getItem(position)
        holder.binding.apply {
            groupName.text = group.name
            val count = group.channels.size
            groupCount.text = root.resources.getQuantityString(R.plurals.subs_channel_count, count, count)
            root.setOnClickListener { onGroupClick(group) }
        }
    }

    private object Diff : DiffUtil.ItemCallback<SubscriptionGroup>() {
        override fun areItemsTheSame(oldItem: SubscriptionGroup, newItem: SubscriptionGroup) =
            oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: SubscriptionGroup, newItem: SubscriptionGroup) =
            oldItem == newItem && oldItem.id == newItem.id
    }
}
