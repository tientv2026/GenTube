package com.github.libretube.ui.adapters

import kotlinx.coroutines.withContext
import com.github.libretube.util.safeIoScope
import android.widget.Toast
import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.recyclerview.widget.ListAdapter
import com.github.libretube.R
import com.github.libretube.constants.IntentData
import com.github.libretube.databinding.LibraryPlaylistRowBinding
import com.github.libretube.db.obj.PlaylistBookmark
import com.github.libretube.enums.PlaylistType
import com.github.libretube.helpers.ImageHelper
import com.github.libretube.helpers.NavigationHelper
import com.github.libretube.repo.UserDataRepositoryHelper
import com.github.libretube.ui.adapters.callbacks.DiffUtilItemCallback
import com.github.libretube.ui.base.BaseActivity
import com.github.libretube.ui.sheets.PlaylistOptionsBottomSheet
import com.github.libretube.ui.viewholders.PlaylistBookmarkViewHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class PlaylistBookmarkAdapter: ListAdapter<PlaylistBookmark, PlaylistBookmarkViewHolder>(
    DiffUtilItemCallback(
        areItemsTheSame = { oldItem, newItem -> oldItem.playlistId == newItem.playlistId }
    )
) {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PlaylistBookmarkViewHolder {
        val layoutInflater = LayoutInflater.from(parent.context)
        return PlaylistBookmarkViewHolder(
            LibraryPlaylistRowBinding.inflate(layoutInflater, parent, false)
        )
    }

    private fun showPlaylistOptions(context: Context, bookmark: PlaylistBookmark) {
        val sheet = PlaylistOptionsBottomSheet()
        sheet.arguments = bundleOf(
            IntentData.playlistId to bookmark.playlistId,
            IntentData.playlistName to bookmark.playlistName,
            IntentData.playlistType to PlaylistType.PUBLIC,
            IntentData.playlistThumbnail to bookmark.thumbnailUrl,
        )
        sheet.show(
            (context as BaseActivity).supportFragmentManager
        )
    }

    override fun onBindViewHolder(holder: PlaylistBookmarkViewHolder, position: Int) {
        val bookmark = getItem(holder.bindingAdapterPosition)

        with(holder.binding) {
            var isBookmarked = true

            ImageHelper.loadImage(bookmark.thumbnailUrl, playlistThumbnail)
            playlistTitle.text = bookmark.playlistName
            playlistDescription.text = bookmark.uploader
            videoCount.text = bookmark.videos.toString()

            // rows are recycled: always start from the saved state
            bookmarkPlaylist.setImageResource(R.drawable.ic_bookmark)
            bookmarkPlaylist.setOnClickListener {
                isBookmarked = !isBookmarked
                val wanted = isBookmarked
                bookmarkPlaylist.setImageResource(bookmarkIcon(wanted))
                bookmarkScope.launch {
                    val result = runCatching {
                        if (!wanted) {
                            UserDataRepositoryHelper.userDataRepository
                                .deletePlaylistBookmark(bookmark.playlistId)
                        } else {
                            UserDataRepositoryHelper.userDataRepository
                                .createPlaylistBookmark(bookmark)
                        }
                    }
                    if (result.isFailure) withContext(Dispatchers.Main) {
                        isBookmarked = !wanted
                        bookmarkPlaylist.setImageResource(bookmarkIcon(!wanted))
                        Toast.makeText(root.context, R.string.unknown_error, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            bookmarkPlaylist.isVisible = true

            root.setOnClickListener {
                NavigationHelper.navigatePlaylist(
                    root.context,
                    bookmark.playlistId,
                    PlaylistType.PUBLIC
                )
            }

            root.setOnLongClickListener {
                showPlaylistOptions(root.context, bookmark)
                true
            }
        }
    }

    private companion object {
        val bookmarkScope = safeIoScope()
        fun bookmarkIcon(saved: Boolean) =
            if (saved) R.drawable.ic_bookmark else R.drawable.ic_bookmark_outlined
    }
}
