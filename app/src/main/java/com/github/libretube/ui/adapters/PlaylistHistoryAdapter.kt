package com.github.libretube.ui.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isGone
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.github.libretube.R
import com.github.libretube.databinding.HistoryPlaylistItemBinding
import com.github.libretube.db.obj.PlaylistHistoryItem
import com.github.libretube.helpers.ImageHelper
import com.github.libretube.helpers.NavigationHelper
import com.github.libretube.ui.adapters.callbacks.DiffUtilItemCallback

class PlaylistHistoryAdapter(
    private val onRemove: (PlaylistHistoryItem) -> Unit
) : ListAdapter<PlaylistHistoryItem, PlaylistHistoryAdapter.Holder>(
    DiffUtilItemCallback(areItemsTheSame = { a, b ->
        a.playlistId == b.playlistId && a.playlistType == b.playlistType && a.owner == b.owner
    })
) {
    class Holder(val binding: HistoryPlaylistItemBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
        HistoryPlaylistItemBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = getItem(position)
        holder.binding.remove.setOnClickListener { onRemove(item) }
        with(holder.binding.playlist) {
            ImageHelper.loadImage(item.thumbnail, playlistThumbnail)
            playlistTitle.text = item.name
            playlistDescription.text = root.context.getString(R.string.last_played_video, item.videoTitle)
            videoCount.setText(R.string.playlist_history_label)
            bookmarkPlaylist.isGone = true
            root.setOnClickListener {
                NavigationHelper.navigatePlaylist(root.context, item.playlistId, item.playlistType)
            }
        }
    }
}
