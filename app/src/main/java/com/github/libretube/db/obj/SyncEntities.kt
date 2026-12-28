package com.github.libretube.db.obj

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Bản sao dữ liệu đồng bộ trên máy, tách theo tài khoản (`owner`). */

@Entity(tableName = "syncSubscription", primaryKeys = ["owner", "channelId"])
data class SyncSubscription(
    val owner: String,
    val channelId: String,
    val name: String,
    val avatar: String?,
    val verified: Boolean
)

@Entity(tableName = "syncGroup", primaryKeys = ["owner", "localId"])
data class SyncGroup(
    val owner: String,
    val localId: String,
    val serverId: String?,
    val title: String,
    val position: Int
)

@Entity(tableName = "syncGroupChannel", primaryKeys = ["owner", "groupLocalId", "channelId"])
data class SyncGroupChannel(
    val owner: String,
    val groupLocalId: String,
    val channelId: String
)

@Entity(tableName = "syncPlaylist", primaryKeys = ["owner", "id"])
data class SyncPlaylist(
    val owner: String,
    val id: String,
    val title: String,
    val description: String,
    val thumbnail: String?,
    val videoCount: Long,
    val detailFetched: Boolean
)

@Entity(tableName = "syncPlaylistVideo", primaryKeys = ["owner", "playlistId", "videoId"])
data class SyncPlaylistVideo(
    val owner: String,
    val playlistId: String,
    val videoId: String,
    val title: String,
    val thumbnail: String,
    val durationSeconds: Int,
    val uploadDate: Long,
    val uploaderId: String,
    val uploaderName: String,
    val uploaderAvatar: String?,
    val uploaderVerified: Boolean,
    val position: Int
)

@Entity(tableName = "syncBookmark", primaryKeys = ["owner", "playlistId"])
data class SyncBookmark(
    val owner: String,
    val playlistId: String,
    val playlistName: String?,
    val thumbnailUrl: String?,
    val uploader: String?,
    val uploaderUrl: String?,
    val uploaderAvatar: String?,
    val videos: Int
)

/** `title == null`: chỉ có vị trí xem, không hiện trong danh sách Lịch sử. */
@Entity(
    tableName = "syncWatch",
    primaryKeys = ["owner", "videoId"],
    indices = [Index(value = ["owner", "addedDate"])]
)
data class SyncWatch(
    val owner: String,
    val videoId: String,
    val title: String?,
    val thumbnail: String?,
    val durationSeconds: Int?,
    val uploadDate: Long?,
    val uploaderId: String?,
    val uploaderName: String?,
    val uploaderAvatar: String?,
    val uploaderVerified: Boolean,
    val addedDate: Long,
    val positionMillis: Long?,
    val finished: Boolean
)

@Entity(tableName = "syncOutbox", indices = [Index(value = ["owner", "targetKey"])])
data class SyncOutbox(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val owner: String,
    val kind: String,
    val targetKey: String,
    val payload: String,
    val attempts: Int = 0,
    val sentBefore: Boolean = false,
    val nextAttemptAt: Long = 0,
    val lastError: String? = null,
    val createdAt: Long
)

@Entity(tableName = "syncState")
data class SyncState(
    @PrimaryKey val owner: String,
    val lastPullAt: Long? = null,
    val lastPushAt: Long? = null,
    val lastError: String? = null,
    val needsLogin: Boolean = false,
    val offlineFailures: Int = 0
)
