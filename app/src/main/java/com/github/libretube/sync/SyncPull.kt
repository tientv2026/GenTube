package com.github.libretube.sync

import android.util.Log
import androidx.room.withTransaction
import com.github.libretube.api.ltsync.LibreTubeSyncServerApi
import com.github.libretube.api.ltsync.obj.ExtendedWatchHistoryItem
import com.github.libretube.api.ltsync.obj.PlaylistResponse
import com.github.libretube.api.ltsync.obj.WatchedState
import com.github.libretube.db.AppDatabase
import com.github.libretube.db.obj.SyncBookmark
import com.github.libretube.db.obj.SyncGroup
import com.github.libretube.db.obj.SyncGroupChannel
import com.github.libretube.db.obj.SyncPlaylist
import com.github.libretube.db.obj.SyncState
import com.github.libretube.db.obj.SyncSubscription
import com.github.libretube.db.obj.SyncWatch
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

/**
 * Kéo trạng thái máy chủ về bản sao, giữ nguyên mọi mục còn chờ trong hàng đợi.
 * Mỗi bước: gọi mạng ngoài giao dịch, rồi áp trong một giao dịch riêng đọc `pendingKeys` ngay trong đó.
 */
class SyncPull(
    private val db: AppDatabase,
    private val api: LibreTubeSyncServerApi,
    private val now: () -> Long
) {
    private val dao = db.syncDao()

    private suspend fun pending(owner: String) = Outbox.pendingKeys(db, owner)

    suspend fun run(owner: String, manual: Boolean): SyncResult {
        val first = dao.state(owner)?.lastPullAt == null
        val steps: List<suspend () -> String?> = listOf(
            { pullSubscriptions(owner); null },
            { pullGroups(owner); null },
            { pullPlaylists(owner, manual) },
            { pullBookmarks(owner); null },
            { pullHistory(owner, first); null }
        )
        // các bước độc lập: chỉ mất mạng / cần đăng nhập mới dừng cả lượt; lỗi khác ghi lại rồi đi tiếp
        var error: String? = null
        var stepFailed = false
        for (step in steps) {
            try {
                step()?.let { error = error ?: it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                when (val failure = classify(e)) {
                    Failure.Offline -> return SyncResult.OFFLINE
                    Failure.Auth -> {
                        updateState(owner) { it.copy(needsLogin = true) }
                        return SyncResult.AUTH
                    }
                    else -> {
                        val text = "pull: $failure ${e.message ?: e.javaClass.simpleName}"
                        Log.d(TAG, text)
                        error = error ?: text
                        stepFailed = true
                    }
                }
            }
        }
        if (stepFailed) {
            // 5xx / 4xx khác ở một bước: không coi là đã kéo xong (lần sau vẫn tính là chưa kéo)
            updateState(owner) { it.copy(lastError = error) }
        } else {
            // lỗi chi tiết của từng playlist không giữ lastPullAt: playlist đó chưa detailFetched nên lần sau lấy lại
            updateState(owner) { it.copy(lastPullAt = now(), offlineFailures = 0, lastError = error) }
        }
        return SyncResult.DONE
    }

    private suspend fun updateState(owner: String, change: (SyncState) -> SyncState) {
        dao.upsertState(change(dao.state(owner) ?: SyncState(owner)))
    }

    // ---- 1. Đăng ký
    private suspend fun pullSubscriptions(owner: String) {
        val server = api.getSubscriptions()
        db.withTransaction {
            val p = pending(owner)
            val serverIds = server.map { it.id }.toSet()
            dao.subscriptions(owner).filter { it.channelId !in serverIds && "sub:${it.channelId}" !in p }
                .forEach { dao.deleteSubscription(owner, it.channelId) }
            dao.upsertSubscriptions(
                server.filter { "sub:${it.id}" !in p }
                    .map { SyncSubscription(owner, it.id, it.name, it.avatar, it.verified) }
            )
        }
    }

    // ---- 2. Nhóm
    private suspend fun pullGroups(owner: String) {
        val server = api.getSubscriptionGroups()
        db.withTransaction {
            val p = pending(owner)
            val deletingServerIds = dao.outbox(owner).filter { it.kind == "GroupDelete" }
                .mapNotNull { (Outbox.decode(it) as? OutboxOp.GroupDelete)?.serverId }.toSet()
            val serverById = server.associateBy { it.group.id }
            val local = dao.groups(owner)
            val localByServerId = local.filter { it.serverId != null }.associateBy { it.serverId }

            // nhóm máy có serverId mà máy chủ không còn
            local.filter { it.serverId != null && it.serverId !in serverById && "group:${it.localId}" !in p }
                .forEach { g ->
                    dao.groupChannels(owner).filter { it.groupLocalId == g.localId }
                        .forEach { dao.deleteGroupChannel(owner, g.localId, it.channelId) }
                    dao.deleteGroup(owner, g.localId)
                }

            var nextPosition = (local.maxOfOrNull { it.position } ?: -1) + 1
            val memberGroups = HashMap<String, List<String>>() // localId → channelId theo máy chủ
            for (s in server) {
                val known = localByServerId[s.group.id]
                if (known != null) {
                    if ("group:${known.localId}:title" !in p) {
                        dao.upsertGroups(listOf(known.copy(title = s.group.title)))
                    }
                    memberGroups[known.localId] = s.channels.map { it.id }
                } else if (s.group.id !in deletingServerIds) {
                    val g = SyncGroup(owner, UUID.randomUUID().toString(), s.group.id, s.group.title, nextPosition++)
                    dao.upsertGroups(listOf(g))
                    memberGroups[g.localId] = s.channels.map { it.id }
                }
            }

            // thành viên: cặp đang chờ giữ bản máy, còn lại theo máy chủ
            val localPairs = dao.groupChannels(owner)
            for ((localId, channelIds) in memberGroups) {
                val want = channelIds.toSet()
                localPairs.filter { it.groupLocalId == localId }
                    .filter { it.channelId !in want && "gc:$localId:${it.channelId}" !in p }
                    .forEach { dao.deleteGroupChannel(owner, localId, it.channelId) }
                dao.upsertGroupChannels(
                    channelIds.filter { "gc:$localId:$it" !in p }.map { SyncGroupChannel(owner, localId, it) }
                )
            }
        }
    }

    // ---- 3. Playlist. Trả lỗi đầu tiên khi lấy chi tiết (null = không lỗi).
    private suspend fun pullPlaylists(owner: String, manual: Boolean): String? {
        val server = api.getPlaylists()
        val before = pending(owner)
        val localById = dao.playlists(owner).associateBy { it.id }
        val details = HashMap<String, PlaylistResponse>()
        var error: String? = null
        for (s in server) {
            if ("pl:${s.id}" in before) continue
            val l = localById[s.id]
            val need = manual || l == null || !l.detailFetched || l.title != s.title ||
                l.videoCount != s.videoCount
            if (!need) continue
            try {
                details[s.id] = api.getPlaylist(s.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val failure = classify(e)
                if (failure == Failure.Offline || failure == Failure.Auth) throw e
                // 404: playlist vừa bị xoá, bỏ qua. Lỗi khác: bỏ chi tiết playlist này, lần kéo sau lấy lại
                if (failure != Failure.Client(404)) {
                    val text = "pull: getPlaylist(${s.id}) $failure ${e.message ?: e.javaClass.simpleName}"
                    Log.d(TAG, text)
                    error = error ?: text
                }
            }
        }
        db.withTransaction {
            val p = pending(owner)
            val serverIds = server.map { it.id }.toSet()
            for (l in dao.playlists(owner)) {
                if (l.id !in serverIds && "pl:${l.id}" !in p) {
                    dao.playlistVideos(owner, l.id).forEach { dao.deletePlaylistVideo(owner, l.id, it.videoId) }
                    dao.deletePlaylist(owner, l.id)
                }
            }
            for (s in server) {
                if ("pl:${s.id}" in p) continue // chờ tạo: giữ; chờ xoá: không chèn lại
                val l = dao.playlist(owner, s.id)
                val keepMeta = "pl:${s.id}:meta" in p && l != null
                dao.upsertPlaylists(
                    listOf(
                        SyncPlaylist(
                            owner, s.id,
                            title = if (keepMeta) l!!.title else s.title,
                            description = if (keepMeta) l!!.description else s.description,
                            thumbnail = if (keepMeta) l!!.thumbnail else s.thumbnailUrl,
                            videoCount = s.videoCount,
                            detailFetched = l?.detailFetched ?: false
                        )
                    )
                )
                details[s.id]?.let { applyDetail(owner, s.id, it, p) }
            }
        }
        return error
    }

    private suspend fun applyDetail(owner: String, id: String, detail: PlaylistResponse, p: Set<String>) {
        val local = dao.playlistVideos(owner, id)
        val localById = local.associateBy { it.videoId }
        val serverIds = detail.videos.map { it.id }.toSet()
        local.filter { it.videoId !in serverIds && "plv:$id:${it.videoId}" !in p }
            .forEach { dao.deletePlaylistVideo(owner, id, it.videoId) }
        var next = (dao.maxVideoPosition(owner, id) ?: -1) + 1
        for (v in detail.videos) {
            if ("plv:$id:${v.id}" in p) continue
            val position = localById[v.id]?.position ?: next++
            dao.upsertPlaylistVideos(listOf(v.toSyncPlaylistVideo(owner, id, position)))
        }
        val count = dao.playlistVideos(owner, id).size
        dao.playlist(owner, id)?.let {
            dao.upsertPlaylists(listOf(it.copy(videoCount = count.toLong(), detailFetched = true)))
        }
    }

    // ---- 4. Đánh dấu
    private suspend fun pullBookmarks(owner: String) {
        val server = api.getPlaylistBookmarks()
        db.withTransaction {
            val p = pending(owner)
            val serverIds = server.map { it.playlist.id }.toSet()
            dao.bookmarks(owner).filter { it.playlistId !in serverIds && "bm:${it.playlistId}" !in p }
                .forEach { dao.deleteBookmark(owner, it.playlistId) }
            dao.upsertBookmarks(
                server.filter { "bm:${it.playlist.id}" !in p }.map {
                    SyncBookmark(
                        owner, it.playlist.id, it.playlist.title, it.playlist.thumbnailUrl,
                        it.uploader.name, it.uploader.id, it.uploader.avatar,
                        it.playlist.videoCount?.toInt() ?: -1
                    )
                }
            )
        }
    }

    // ---- 5. Lịch sử (không bao giờ xoá dòng máy)
    private suspend fun pullHistory(owner: String, first: Boolean) {
        if ("watch:*" in pending(owner)) return
        val pages = if (first) SyncPolicy.INITIAL_HISTORY_PAGES else 1
        for (page in 1..pages) {
            val items = api.getWatchHistory(page, SyncPolicy.HISTORY_PAGE_SIZE, null)
            val skip = db.withTransaction {
                val p = pending(owner)
                if ("watch:*" in p) return@withTransaction true
                dao.upsertWatch(items.filter { "watch:${it.video.id}" !in p }.map { it.toSyncWatch(owner) })
                false
            }
            if (skip || items.size < SyncPolicy.HISTORY_PAGE_SIZE) return
        }
    }

    private fun ExtendedWatchHistoryItem.toSyncWatch(owner: String) = SyncWatch(
        owner = owner,
        videoId = video.id,
        title = video.title,
        thumbnail = video.thumbnailUrl,
        durationSeconds = video.duration,
        uploadDate = video.uploadDate,
        uploaderId = video.uploader.id,
        uploaderName = video.uploader.name,
        uploaderAvatar = video.uploader.avatar,
        uploaderVerified = video.uploader.verified,
        addedDate = metadata.addedDate,
        positionMillis = metadata.positionMillis?.toLong(),
        finished = metadata.watchedState == WatchedState.Completed
    )

    private companion object {
        const val TAG = "GenTubeSync"
    }
}
