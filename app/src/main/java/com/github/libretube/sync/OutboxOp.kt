package com.github.libretube.sync

import com.github.libretube.api.ltsync.obj.Channel
import com.github.libretube.api.ltsync.obj.CreateVideo
import com.github.libretube.api.ltsync.obj.ExtendedPublicPlaylist
import com.github.libretube.api.ltsync.obj.ExtendedWatchHistoryItem
import com.github.libretube.api.ltsync.obj.WatchHistoryItem
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Một thao tác chờ gửi lên máy chủ. Payload tự đủ (R6): mang mọi dữ liệu cần gửi,
 * vì đăng xuất xoá bản sao nhưng giữ hàng đợi.
 */
@Serializable
sealed interface OutboxOp {
    /** Tên lớp, lưu ở cột `kind`. */
    val kind: String

    /** Khoá gộp: hai thao tác cùng khoá thì thao tác cuối thắng (xem [Outbox.enqueue]). */
    val targetKey: String

    @Serializable @SerialName("SubAdd")
    data class SubAdd(val channel: Channel) : OutboxOp {
        override val kind get() = "SubAdd"
        override val targetKey get() = "sub:${channel.id}"
    }

    @Serializable @SerialName("SubRemove")
    data class SubRemove(val channelId: String) : OutboxOp {
        override val kind get() = "SubRemove"
        override val targetKey get() = "sub:$channelId"
    }

    @Serializable @SerialName("GroupCreate")
    data class GroupCreate(val localId: String, val title: String) : OutboxOp {
        override val kind get() = "GroupCreate"
        override val targetKey get() = "group:$localId"
    }

    @Serializable @SerialName("GroupRename")
    data class GroupRename(val localId: String, val serverId: String?, val title: String) : OutboxOp {
        override val kind get() = "GroupRename"
        override val targetKey get() = "group:$localId:title"
    }

    @Serializable @SerialName("GroupDelete")
    data class GroupDelete(val localId: String, val serverId: String?) : OutboxOp {
        override val kind get() = "GroupDelete"
        override val targetKey get() = "group:$localId"
    }

    @Serializable @SerialName("GroupChannelAdd")
    data class GroupChannelAdd(val localId: String, val serverId: String?, val channelId: String) : OutboxOp {
        override val kind get() = "GroupChannelAdd"
        override val targetKey get() = "gc:$localId:$channelId"
    }

    @Serializable @SerialName("GroupChannelRemove")
    data class GroupChannelRemove(val localId: String, val serverId: String?, val channelId: String) : OutboxOp {
        override val kind get() = "GroupChannelRemove"
        override val targetKey get() = "gc:$localId:$channelId"
    }

    @Serializable @SerialName("PlaylistCreate")
    data class PlaylistCreate(
        val id: String,
        val title: String,
        val description: String,
        val thumbnail: String? = null
    ) : OutboxOp {
        override val kind get() = "PlaylistCreate"
        override val targetKey get() = "pl:$id"
    }

    @Serializable @SerialName("PlaylistUpdate")
    data class PlaylistUpdate(
        val id: String,
        val title: String,
        val description: String,
        val thumbnail: String? = null
    ) : OutboxOp {
        override val kind get() = "PlaylistUpdate"
        override val targetKey get() = "pl:$id:meta"
    }

    @Serializable @SerialName("PlaylistDelete")
    data class PlaylistDelete(val id: String) : OutboxOp {
        override val kind get() = "PlaylistDelete"
        override val targetKey get() = "pl:$id"
    }

    @Serializable @SerialName("PlaylistVideoAdd")
    data class PlaylistVideoAdd(val playlistId: String, val video: CreateVideo) : OutboxOp {
        override val kind get() = "PlaylistVideoAdd"
        override val targetKey get() = "plv:$playlistId:${video.id}"
    }

    @Serializable @SerialName("PlaylistVideoRemove")
    data class PlaylistVideoRemove(val playlistId: String, val videoId: String) : OutboxOp {
        override val kind get() = "PlaylistVideoRemove"
        override val targetKey get() = "plv:$playlistId:$videoId"
    }

    @Serializable @SerialName("BookmarkAdd")
    data class BookmarkAdd(val bookmark: ExtendedPublicPlaylist) : OutboxOp {
        override val kind get() = "BookmarkAdd"
        override val targetKey get() = "bm:${bookmark.playlist.id}"
    }

    @Serializable @SerialName("BookmarkRemove")
    data class BookmarkRemove(val playlistId: String) : OutboxOp {
        override val kind get() = "BookmarkRemove"
        override val targetKey get() = "bm:$playlistId"
    }

    @Serializable @SerialName("WatchPut")
    data class WatchPut(val item: ExtendedWatchHistoryItem) : OutboxOp {
        override val kind get() = "WatchPut"
        override val targetKey get() = "watch:${item.video.id}"
    }

    @Serializable @SerialName("WatchPatch")
    data class WatchPatch(val videoId: String, val item: WatchHistoryItem) : OutboxOp {
        override val kind get() = "WatchPatch"
        override val targetKey get() = "watch:$videoId"
    }

    @Serializable @SerialName("WatchRemove")
    data class WatchRemove(val videoId: String) : OutboxOp {
        override val kind get() = "WatchRemove"
        override val targetKey get() = "watch:$videoId"
    }

    @Serializable @SerialName("WatchClear")
    data object WatchClear : OutboxOp {
        override val kind get() = "WatchClear"
        override val targetKey get() = "watch:*"
    }
}

/**
 * Khoá của các lệnh gốc mà dòng này phải chờ (chỉ chặn khi còn dòng KHÁC cùng owner,
 * có `targetKey` thuộc danh sách và là lệnh gốc có id nhỏ hơn).
 */
fun OutboxOp.blockingRootKeys(): List<String> = when (this) {
    is OutboxOp.GroupChannelAdd -> listOf("group:$localId", "sub:$channelId")
    is OutboxOp.GroupRename -> listOf("group:$localId")
    is OutboxOp.GroupDelete -> listOf("group:$localId")
    is OutboxOp.GroupChannelRemove -> listOf("group:$localId")
    is OutboxOp.PlaylistUpdate -> listOf("pl:$id")
    is OutboxOp.PlaylistDelete -> listOf("pl:$id")
    is OutboxOp.PlaylistVideoAdd -> listOf("pl:$playlistId")
    is OutboxOp.PlaylistVideoRemove -> listOf("pl:$playlistId")
    is OutboxOp.WatchPut, is OutboxOp.WatchPatch, is OutboxOp.WatchRemove -> listOf("watch:*")
    else -> emptyList()
}
