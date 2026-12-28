package com.github.libretube.ui.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.github.libretube.databinding.PlaylistsRowBinding
import com.github.libretube.db.obj.DownloadPlaylistWithDownload
import com.github.libretube.helpers.ImageHelper
import com.github.libretube.ui.adapters.callbacks.DiffUtilItemCallback

class DownloadPlaylistViewHolder(val binding: PlaylistsRowBinding) :
    RecyclerView.ViewHolder(binding.root)

class DownloadPlaylistAdapter(
    val navigateToPlaylist: (playlist: DownloadPlaylistWithDownload) -> Unit,
    val onLongClick: (playlist: DownloadPlaylistWithDownload) -> Unit
) :
    ListAdapter<DownloadPlaylistWithDownload, DownloadPlaylistViewHolder>(
        DiffUtilItemCallback<DownloadPlaylistWithDownload>(
            areItemsTheSame = { a, b -> a.downloadPlaylist.playlistId == b.downloadPlaylist.playlistId }
        )
    ) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): DownloadPlaylistViewHolder {
        val layoutInflater = LayoutInflater.from(parent.context)
        val binding = PlaylistsRowBinding.inflate(layoutInflater, parent, false)
        return DownloadPlaylistViewHolder(binding)
    }

    override fun onBindViewHolder(
        holder: DownloadPlaylistViewHolder,
        position: Int
    ) {
        val item = getItem(position)!!

        with(holder.binding) {
            playlistTitle.text = item.downloadPlaylist.title
            playlistDescription.text = item.downloadPlaylist.description
            ImageHelper.loadImage(
                item.downloadPlaylist.thumbnailPath?.toUri()?.toString(),
                playlistThumbnail
            )
            videoCount.text = item.downloadVideos.size.toString()

            root.setOnClickListener {
                navigateToPlaylist(item)
            }
            root.setOnLongClickListener {
                onLongClick(item)
                true
            }
        }
    }
}
