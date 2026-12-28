package com.github.libretube.ui.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.github.libretube.databinding.ItemSavePlaylistBinding
import com.github.libretube.util.SaveTarget

data class SaveRow(val target: SaveTarget, val busy: Boolean = false) {
    /** Xem sau keeps its key while its playlist id goes from null to the created id. */
    val key: String get() = if (target.isWatchLater) WATCH_LATER_KEY else target.playlistId.orEmpty()

    companion object {
        const val WATCH_LATER_KEY = "\u0000watch_later"
    }
}

class SaveToPlaylistAdapter(
    private val onToggle: (SaveRow, Boolean) -> Unit
) : ListAdapter<SaveRow, SaveToPlaylistAdapter.Holder>(Diff) {

    class Holder(val binding: ItemSavePlaylistBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemSavePlaylistBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val row = getItem(position)
        holder.binding.checkbox.apply {
            setOnCheckedChangeListener(null)
            text = row.target.name
            isChecked = row.target.checked
            isEnabled = !row.busy
            setOnCheckedChangeListener { _, checked ->
                val current = currentList.getOrNull(holder.bindingAdapterPosition) ?: return@setOnCheckedChangeListener
                onToggle(current, checked)
            }
        }
    }

    private object Diff : DiffUtil.ItemCallback<SaveRow>() {
        override fun areItemsTheSame(oldItem: SaveRow, newItem: SaveRow) = oldItem.key == newItem.key
        override fun areContentsTheSame(oldItem: SaveRow, newItem: SaveRow) = oldItem == newItem
    }
}
