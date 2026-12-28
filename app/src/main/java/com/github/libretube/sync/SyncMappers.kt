package com.github.libretube.sync

import com.github.libretube.api.ltsync.obj.Channel
import com.github.libretube.api.ltsync.obj.CreateVideo
import com.github.libretube.api.ltsync.obj.ExtendedPlaylist
import com.github.libretube.api.ltsync.obj.ExtendedPublicPlaylist
import com.github.libretube.api.ltsync.obj.WatchHistoryItem
import com.github.libretube.api.ltsync.obj.WatchedState
import com.github.libretube.api.obj.StreamItem
import com.github.libretube.api.obj.WatchHistoryEntry
import com.github.libretube.api.obj.WatchHistoryEntryMetadata
import com.github.libretube.db.obj.PlaylistBookmark
import com.github.libretube.db.obj.SyncBookmark
import com.github.libretube.db.obj.SyncPlaylistVideo
import com.github.libretube.db.obj.SyncWatch
import com.github.libretube.extensions.toID

fun StreamItem.toCreateVideo(): CreateVideo = CreateVideo(
    id = url!!.toID(),
    title = title.orEmpty(),
    thumbnailUrl = thumbnail.orEmpty(),
    duration = duration?.toInt() ?: -1,
    uploadDate = uploaded,
    uploader = Channel(
        id = uploaderUrl!!.toID(),
        name = uploaderName.orEmpty(),
        avatar = uploaderAvatar,
        verified = uploaderVerified == true
    )
)

fun SyncPlaylistVideo.toCreateVideo(): CreateVideo = CreateVideo(
    duration = durationSeconds,
    id = videoId,
    thumbnailUrl = thumbnail,
    title = title,
    uploadDate = uploadDate,
    uploader = Channel(
        id = uploaderId,
        name = uploaderName,
        avatar = uploaderAvatar,
        verified = uploaderVerified
    )
)

fun CreateVideo.toSyncPlaylistVideo(owner: String, playlistId: String, position: Int) = SyncPlaylistVideo(
    owner = owner,
    playlistId = playlistId,
    videoId = id,
    title = title,
    thumbnail = thumbnailUrl,
    durationSeconds = duration,
    uploadDate = uploadDate,
    uploaderId = uploader.id,
    uploaderName = uploader.name,
    uploaderAvatar = uploader.avatar,
    uploaderVerified = uploader.verified,
    position = position
)

/** Dòng chỉ-vị-trí (`title == null`) → `StreamItem(url = videoId)`. */
fun SyncWatch.toWatchHistoryEntry(): WatchHistoryEntry {
    val stream = if (title == null) {
        StreamItem(url = videoId)
    } else {
        CreateVideo(
            duration = durationSeconds ?: -1,
            id = videoId,
            thumbnailUrl = thumbnail.orEmpty(),
            title = title,
            uploadDate = uploadDate ?: 0L,
            uploader = Channel(
                id = uploaderId.orEmpty(),
                name = uploaderName.orEmpty(),
                avatar = uploaderAvatar,
                verified = uploaderVerified
            )
        ).toStreamItem()
    }
    return WatchHistoryEntry(
        metadata = WatchHistoryEntryMetadata(
            videoId = videoId,
            addedDate = addedDate,
            finished = finished,
            positionMillis = positionMillis
        ),
        video = stream
    )
}

fun WatchHistoryEntryMetadata.toWatchHistoryItem(): WatchHistoryItem = WatchHistoryItem(
    addedDate = addedDate,
    watchedState = if (finished) WatchedState.Completed else WatchedState.Watching,
    positionMillis = positionMillis?.toInt()
)

fun SyncBookmark.toPlaylistBookmark(): PlaylistBookmark = PlaylistBookmark(
    playlistId = playlistId,
    playlistName = playlistName,
    thumbnailUrl = thumbnailUrl,
    uploader = uploader,
    uploaderUrl = uploaderUrl,
    uploaderAvatar = uploaderAvatar,
    videos = videos
)

fun PlaylistBookmark.toExtendedPublicPlaylist(): ExtendedPublicPlaylist = ExtendedPublicPlaylist(
    playlist = ExtendedPlaylist(
        id = playlistId,
        title = playlistName.orEmpty(),
        description = "", // TODO: also store and support playlist descriptions
        thumbnailUrl = thumbnailUrl,
        videoCount = videos.toLong()
    ),
    uploader = Channel(
        id = uploaderUrl?.toID().orEmpty(),
        avatar = uploaderAvatar,
        name = uploader.orEmpty(),
        verified = false
    )
)
