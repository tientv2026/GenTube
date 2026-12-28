package com.github.libretube.repo

import androidx.room.withTransaction
import com.github.libretube.api.ltsync.obj.Channel
import com.github.libretube.api.ltsync.obj.CreateVideo
import com.github.libretube.api.ltsync.obj.ExtendedWatchHistoryItem
import com.github.libretube.api.obj.Playlist
import com.github.libretube.api.obj.Playlists
import com.github.libretube.api.obj.StreamItem
import com.github.libretube.api.obj.Subscription
import com.github.libretube.api.obj.WatchHistoryEntry
import com.github.libretube.api.obj.WatchHistoryEntryMetadata
import com.github.libretube.db.AppDatabase
import com.github.libretube.db.DatabaseHolder
import com.github.libretube.db.obj.PlaylistBookmark
import com.github.libretube.db.obj.SubscriptionGroup
import com.github.libretube.db.obj.SyncBookmark
import com.github.libretube.db.obj.SyncGroup
import com.github.libretube.db.obj.SyncGroupChannel
import com.github.libretube.db.obj.SyncPlaylist
import com.github.libretube.db.obj.SyncSubscription
import com.github.libretube.db.obj.SyncWatch
import com.github.libretube.enums.WatchHistoryStatus
import com.github.libretube.extensions.toID
import com.github.libretube.sync.ClearedWatchHistory
import com.github.libretube.sync.Outbox
import com.github.libretube.sync.OutboxOp
import com.github.libretube.sync.SyncHooks
import com.github.libretube.sync.SyncSession
import com.github.libretube.sync.toCreateVideo
import com.github.libretube.sync.toExtendedPublicPlaylist
import com.github.libretube.sync.toPlaylistBookmark
import com.github.libretube.sync.toSyncPlaylistVideo
import com.github.libretube.sync.toWatchHistoryEntry
import com.github.libretube.sync.toWatchHistoryItem
import com.github.libretube.util.newTimeOrderedId
import java.util.UUID

/** Con trỏ trang Lịch sử theo khoá (R9), không dùng offset. */
data class HistoryCursor(val addedDate: Long, val videoId: String)

/**
 * Kho dữ liệu đọc/ghi bản sao trong Room; mọi thay đổi xếp vào hàng đợi gửi (`syncOutbox`).
 * Chỉ nhóm tài khoản (login/register/OIDC/deleteAccount) gọi [remote].
 */
class CachedSyncUserDataRepository(
    private val session: SyncSession,
    private val hooks: SyncHooks,
    private val db: AppDatabase = DatabaseHolder.Database,
    private val remote: UserDataRepository = LibreTubeSyncServerUserDataRepository(),
    private val now: () -> Long = System::currentTimeMillis
) : UserDataRepository {
    override var requiresLogin: Boolean = true

    private val owner get() = session.owner
    private val dao get() = db.syncDao()

    /** Sửa bản sao + xếp lệnh trong một giao dịch, rồi báo bộ đồng bộ. */
    private suspend fun <T> write(block: suspend (enqueue: suspend (OutboxOp) -> Unit) -> T): T {
        val result = db.withTransaction {
            block { op -> Outbox.enqueue(db, owner, op, now()) }
        }
        hooks.poke()
        return result
    }

    // ---- A. Tài khoản
    override suspend fun login(username: String, password: String) = remote.login(username, password)
    override suspend fun register(username: String, password: String) = remote.register(username, password)
    override suspend fun getOidcLoginUrl(redirectUrl: String) = remote.getOidcLoginUrl(redirectUrl)
    override suspend fun getOidcDeleteAccountUrl(redirectUrl: String) =
        remote.getOidcDeleteAccountUrl(redirectUrl)

    override suspend fun deleteAccount(password: String) {
        remote.deleteAccount(password)
        hooks.wipeOwner(owner)
    }

    // ---- B. Đăng ký
    override suspend fun subscribe(channelId: String, name: String, uploaderAvatar: String?, verified: Boolean) {
        write { enqueue ->
            dao.upsertSubscriptions(listOf(SyncSubscription(owner, channelId, name, uploaderAvatar, verified)))
            enqueue(OutboxOp.SubAdd(Channel(id = channelId, name = name, avatar = uploaderAvatar, verified = verified)))
        }
    }

    override suspend fun unsubscribe(channelId: String) {
        write { enqueue ->
            dao.deleteSubscription(owner, channelId)
            dao.deleteChannelFromAllGroups(owner, channelId)
            enqueue(OutboxOp.SubRemove(channelId))
        }
    }

    override suspend fun isSubscribed(channelId: String): Boolean = dao.subscription(owner, channelId) != null

    override suspend fun getSubscriptions(): List<Subscription> {
        hooks.awaitInitialPull(session)
        return dao.subscriptions(owner).map { Subscription(it.channelId, it.name, it.avatar, it.verified) }
    }

    override suspend fun getSubscriptionChannelIds(): List<String> {
        hooks.awaitInitialPull(session)
        return dao.subscriptions(owner).map { it.channelId }
    }

    /** R15: chỉ sửa bản sao, không xếp hàng. */
    override suspend fun submitSubscriptionChannelInfosChanged(subscriptions: List<Subscription>) {
        db.withTransaction {
            val updated = subscriptions.mapNotNull { sub ->
                dao.subscription(owner, sub.url)?.copy(name = sub.name, avatar = sub.avatar, verified = sub.verified)
            }
            if (updated.isNotEmpty()) dao.upsertSubscriptions(updated)
        }
    }

    // ---- C. Playlist
    override suspend fun getPlaylists(): List<Playlists> {
        hooks.awaitInitialPull(session)
        return dao.playlists(owner).map { p ->
            val thumb = p.thumbnail ?: dao.playlistVideos(owner, p.id).firstOrNull()?.thumbnail
            Playlists(id = p.id, name = p.title, shortDescription = p.description, thumbnail = thumb, videos = p.videoCount)
        }
    }

    override suspend fun getPlaylist(playlistId: String): Playlist {
        hooks.awaitInitialPull(session)
        val p = dao.playlist(owner, playlistId) ?: throw Exception("Playlist not found")
        return Playlist(
            name = p.title,
            description = p.description,
            thumbnailUrl = p.thumbnail,
            videos = p.videoCount.toInt(),
            relatedStreams = dao.playlistVideos(owner, playlistId).map { it.toCreateVideo().toStreamItem() }
        )
    }

    override suspend fun createPlaylist(playlistName: String): String? {
        val id = newTimeOrderedId(now())
        write { enqueue ->
            dao.upsertPlaylists(listOf(SyncPlaylist(owner, id, playlistName, "", null, 0, true)))
            enqueue(OutboxOp.PlaylistCreate(id, playlistName, ""))
        }
        return id
    }

    override suspend fun addToPlaylist(playlistId: String, vararg videos: StreamItem): Boolean = write { enqueue ->
        val playlist = dao.playlist(owner, playlistId) ?: return@write false
        var position = (dao.maxVideoPosition(owner, playlistId) ?: -1)
        for (stream in videos) {
            val video = stream.toCreateVideo()
            if (dao.playlistVideo(owner, playlistId, video.id) != null) continue
            position++
            dao.upsertPlaylistVideos(listOf(video.toSyncPlaylistVideo(owner, playlistId, position)))
            enqueue(OutboxOp.PlaylistVideoAdd(playlistId, video))
        }
        dao.upsertPlaylists(listOf(playlist.copy(videoCount = dao.playlistVideos(owner, playlistId).size.toLong())))
        true
    }

    override suspend fun removeFromPlaylist(playlistId: String, videoId: String, index: Int): Boolean =
        write { enqueue ->
            dao.deletePlaylistVideo(owner, playlistId, videoId)
            dao.playlist(owner, playlistId)?.let {
                dao.upsertPlaylists(listOf(it.copy(videoCount = dao.playlistVideos(owner, playlistId).size.toLong())))
            }
            enqueue(OutboxOp.PlaylistVideoRemove(playlistId, videoId))
            true
        }

    private suspend fun updatePlaylist(playlistId: String, change: (SyncPlaylist) -> SyncPlaylist): Boolean =
        write { enqueue ->
            val updated = change(dao.playlist(owner, playlistId) ?: return@write false)
            dao.upsertPlaylists(listOf(updated))
            enqueue(OutboxOp.PlaylistUpdate(updated.id, updated.title, updated.description, updated.thumbnail))
            true
        }

    override suspend fun renamePlaylist(playlistId: String, newName: String) =
        updatePlaylist(playlistId) { it.copy(title = newName) }

    override suspend fun changePlaylistDescription(playlistId: String, newDescription: String) =
        updatePlaylist(playlistId) { it.copy(description = newDescription) }

    override suspend fun deletePlaylist(playlistId: String): Boolean = write { enqueue ->
        dao.playlistVideos(owner, playlistId).forEach { dao.deletePlaylistVideo(owner, playlistId, it.videoId) }
        dao.deletePlaylist(owner, playlistId)
        enqueue(OutboxOp.PlaylistDelete(playlistId))
        true
    }

    // ---- D. Nhóm
    override suspend fun createSubscriptionGroup(name: String): String {
        val localId = UUID.randomUUID().toString()
        write { enqueue ->
            val position = (dao.groups(owner).maxOfOrNull { it.position } ?: -1) + 1
            dao.upsertGroups(listOf(SyncGroup(owner, localId, null, name, position)))
            enqueue(OutboxOp.GroupCreate(localId, name))
        }
        return localId
    }

    override suspend fun renameSubscriptionGroup(subscriptionGroupId: String, newName: String) {
        write { enqueue ->
            val group = dao.group(owner, subscriptionGroupId) ?: return@write
            dao.upsertGroups(listOf(group.copy(title = newName)))
            enqueue(OutboxOp.GroupRename(group.localId, group.serverId, newName))
        }
    }

    override suspend fun deleteSubscriptionGroup(subscriptionGroupId: String) {
        write { enqueue ->
            val group = dao.group(owner, subscriptionGroupId) ?: return@write
            dao.groupChannels(owner).filter { it.groupLocalId == group.localId }
                .forEach { dao.deleteGroupChannel(owner, group.localId, it.channelId) }
            dao.deleteGroup(owner, group.localId)
            enqueue(OutboxOp.GroupDelete(group.localId, group.serverId))
        }
    }

    private fun SyncGroup.toGroup(channels: List<SyncGroupChannel>) = SubscriptionGroup(
        name = title,
        channels = channels.filter { it.groupLocalId == localId }.map { it.channelId },
        index = position,
        id = localId
    )

    override suspend fun getSubscriptionGroup(subscriptionGroupId: String): SubscriptionGroup {
        hooks.awaitInitialPull(session)
        val group = dao.group(owner, subscriptionGroupId) ?: throw Exception("Group not found")
        return group.toGroup(dao.groupChannels(owner))
    }

    override suspend fun getSubscriptionGroups(): List<SubscriptionGroup> {
        hooks.awaitInitialPull(session)
        val channels = dao.groupChannels(owner)
        return dao.groups(owner).map { it.toGroup(channels) }
    }

    override suspend fun addToSubscriptionGroup(subscriptionGroupId: String, channelId: String) {
        write { enqueue ->
            val group = dao.group(owner, subscriptionGroupId) ?: return@write
            dao.upsertGroupChannels(listOf(SyncGroupChannel(owner, group.localId, channelId)))
            enqueue(OutboxOp.GroupChannelAdd(group.localId, group.serverId, channelId))
        }
    }

    override suspend fun removeFromSubscriptionGroup(subscriptionGroupId: String, channelId: String) {
        write { enqueue ->
            val group = dao.group(owner, subscriptionGroupId) ?: return@write
            dao.deleteGroupChannel(owner, group.localId, channelId)
            enqueue(OutboxOp.GroupChannelRemove(group.localId, group.serverId, channelId))
        }
    }

    // ---- E. Lịch sử
    override suspend fun addToWatchHistory(watchHistoryEntry: WatchHistoryEntry) {
        write { enqueue ->
            val meta = watchHistoryEntry.metadata
            val s = watchHistoryEntry.video
            val video = CreateVideo(
                duration = s.duration?.toInt() ?: -1,
                id = meta.videoId,
                thumbnailUrl = s.thumbnail.orEmpty(),
                title = s.title.orEmpty(),
                uploadDate = s.uploaded,
                uploader = Channel(
                    id = s.uploaderUrl?.toID().orEmpty(),
                    name = s.uploaderName.orEmpty(),
                    avatar = s.uploaderAvatar,
                    verified = s.uploaderVerified == true
                )
            )
            dao.upsertWatch(
                listOf(
                    SyncWatch(
                        owner = owner,
                        videoId = meta.videoId,
                        title = video.title,
                        thumbnail = video.thumbnailUrl,
                        durationSeconds = video.duration,
                        uploadDate = video.uploadDate,
                        uploaderId = video.uploader.id,
                        uploaderName = video.uploader.name,
                        uploaderAvatar = video.uploader.avatar,
                        uploaderVerified = video.uploader.verified,
                        addedDate = meta.addedDate,
                        positionMillis = meta.positionMillis,
                        finished = meta.finished
                    )
                )
            )
            enqueue(OutboxOp.WatchPut(ExtendedWatchHistoryItem(meta.toWatchHistoryItem(), video)))
            // Phát mới là xem lại thật: không còn chặn lần lưu vị trí của video này
            ClearedWatchHistory.forget(owner, meta.videoId)
        }
    }

    override suspend fun updateWatchHistoryEntry(metadata: WatchHistoryEntryMetadata) {
        write { enqueue ->
            val existing = dao.watch(owner, metadata.videoId)
            val snapshot = if (existing == null) ClearedWatchHistory.get(owner, metadata.videoId) else null
            if (snapshot != null) {
                val cleared = snapshot.row
                val pos = metadata.positionMillis
                // Lưu thường lệ sau khi xoá lịch sử (tạm dừng, thu nhỏ, đóng trình phát): bỏ qua.
                // Video đang phát có thể đã tiến xa kể từ lần lưu cuối (addedDate) tới lúc xoá nên
                // cộng thêm thời gian trôi qua (tốc độ tối đa MAX_SPEED, không biết tốc độ thật).
                if (pos == null || pos <= clearedReplayBound(cleared, snapshot.clearedAt)) {
                    return@write
                }
                // Người dùng xem tiếp sau khi xoá: thêm lại đủ thông tin video
                val at = now()
                val row = cleared.copy(addedDate = at, positionMillis = pos, finished = metadata.finished)
                dao.upsertWatch(listOf(row))
                val item = WatchHistoryEntryMetadata(metadata.videoId, at, metadata.finished, pos)
                enqueue(OutboxOp.WatchPut(ExtendedWatchHistoryItem(item.toWatchHistoryItem(), row.toCreateVideo())))
                ClearedWatchHistory.forget(owner, metadata.videoId)
                return@write
            }
            // addedDate <= 0 (ví dụ -1 từ "Đánh dấu đã xem") nghĩa là không đổi ngày; dòng mới thì lấy now()
            val addedDate = if (metadata.addedDate > 0) metadata.addedDate else existing?.addedDate ?: now()
            val row = existing?.copy(
                addedDate = addedDate,
                positionMillis = metadata.positionMillis,
                finished = metadata.finished
            ) ?: SyncWatch(
                owner = owner, videoId = metadata.videoId, title = null, thumbnail = null,
                durationSeconds = null, uploadDate = null, uploaderId = null, uploaderName = null,
                uploaderAvatar = null, uploaderVerified = false, addedDate = addedDate,
                positionMillis = metadata.positionMillis, finished = metadata.finished
            )
            dao.upsertWatch(listOf(row))
            enqueue(OutboxOp.WatchPatch(metadata.videoId, metadata.copy(addedDate = addedDate).toWatchHistoryItem()))
        }
    }

    override suspend fun removeFromWatchHistory(videoId: String) {
        write { enqueue ->
            // Video có thể vẫn đang ở trình phát thu nhỏ: chụp lại để lần lưu thường lệ sau đó
            // không tạo dòng trần (và không thay WatchRemove chưa gửi)
            dao.watch(owner, videoId)?.takeIf { it.title != null }
                ?.let { ClearedWatchHistory.remember(owner, listOf(it), now()) }
            dao.deleteWatch(owner, videoId)
            enqueue(OutboxOp.WatchRemove(videoId))
        }
    }

    override suspend fun getWatchHistory(
        pageSize: Int,
        cursor: Any?,
        watchedState: WatchHistoryStatus
    ): Pair<List<WatchHistoryEntry>, Any?> {
        hooks.awaitInitialPull(session)
        val from = cursor as? HistoryCursor
        val rows = dao.historyPage(
            owner, watchedState.isWatched, from?.addedDate ?: Long.MAX_VALUE, from?.videoId.orEmpty(), pageSize
        )
        val next = if (rows.size == pageSize) rows.last().let { HistoryCursor(it.addedDate, it.videoId) } else null
        return rows.map { it.toWatchHistoryEntry() } to next
    }

    override suspend fun getFromWatchHistory(videoId: String): WatchHistoryEntry? =
        dao.watch(owner, videoId)?.toWatchHistoryEntry()

    override suspend fun clearWatchHistory() {
        write { enqueue ->
            // Dòng chỉ-vị-trí (chưa hiện trong Lịch sử) giữ cách cũ nên không chụp
            ClearedWatchHistory.remember(owner, dao.watches(owner).filter { it.title != null }, now())
            dao.deleteAllWatch(owner)
            enqueue(OutboxOp.WatchClear)
        }
    }

    private fun SyncWatch.toCreateVideo() = CreateVideo(
        duration = durationSeconds ?: -1,
        id = videoId,
        thumbnailUrl = thumbnail.orEmpty(),
        title = title.orEmpty(),
        uploadDate = uploadDate ?: 0L,
        uploader = Channel(
            id = uploaderId.orEmpty(),
            name = uploaderName.orEmpty(),
            avatar = uploaderAvatar,
            verified = uploaderVerified
        )
    )

    // ---- F. Đánh dấu playlist
    override suspend fun getPlaylistBookmarks(): List<PlaylistBookmark> {
        hooks.awaitInitialPull(session)
        return dao.bookmarks(owner).map { it.toPlaylistBookmark() }
    }

    override suspend fun getPlaylistBookmark(playlistId: String): PlaylistBookmark? =
        dao.bookmark(owner, playlistId)?.toPlaylistBookmark()

    override suspend fun createPlaylistBookmark(playlist: PlaylistBookmark) {
        write { enqueue ->
            dao.upsertBookmarks(
                listOf(
                    SyncBookmark(
                        owner, playlist.playlistId, playlist.playlistName, playlist.thumbnailUrl,
                        playlist.uploader, playlist.uploaderUrl, playlist.uploaderAvatar, playlist.videos
                    )
                )
            )
            enqueue(OutboxOp.BookmarkAdd(playlist.toExtendedPublicPlaylist()))
        }
    }

    override suspend fun deletePlaylistBookmark(playlistId: String) {
        write { enqueue ->
            dao.deleteBookmark(owner, playlistId)
            enqueue(OutboxOp.BookmarkRemove(playlistId))
        }
    }

    companion object {
        /** Sau khi xoá lịch sử, vị trí phải vượt vị trí đã lưu quá ngưỡng này mới tính là xem tiếp. */
        const val CLEARED_REPLAY_THRESHOLD_MS = 5_000L

        /** Tốc độ phát tối đa giả định khi ước lượng video đã tiến bao xa sau lần lưu cuối. */
        const val MAX_SPEED = 2L

        /** Vị trí tối đa còn coi là lưu thường lệ (saturating, vị trí Long.MAX_VALUE không tràn số). */
        internal fun clearedReplayBound(row: SyncWatch, clearedAt: Long): Long {
            val elapsed = (clearedAt - row.addedDate).coerceAtLeast(0L)
            val advance = if (elapsed > Long.MAX_VALUE / MAX_SPEED) Long.MAX_VALUE else elapsed * MAX_SPEED
            return saturatingAdd(saturatingAdd(row.positionMillis ?: 0L, advance), CLEARED_REPLAY_THRESHOLD_MS)
        }

        private fun saturatingAdd(a: Long, b: Long): Long =
            if (a > Long.MAX_VALUE - b) Long.MAX_VALUE else a + b
    }
}
