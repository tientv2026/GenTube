package com.github.libretube.sync

import android.util.Log
import androidx.room.withTransaction
import com.github.libretube.api.ltsync.LibreTubeSyncServerApi
import com.github.libretube.api.ltsync.obj.CreatePlaylist
import com.github.libretube.api.ltsync.obj.SubscriptionGroup
import com.github.libretube.db.AppDatabase
import com.github.libretube.db.obj.SyncOutbox
import com.github.libretube.db.obj.SyncState
import com.github.libretube.util.TextSearch
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import retrofit2.HttpException

enum class SyncResult { DONE, OFFLINE, AUTH }

sealed interface Failure {
    /** Không tới được máy chủ (kể cả quá giờ): không tính vào số lần thử. */
    data object Offline : Failure

    /** 401, hoặc 404 "account doesn't exist" (tài khoản bị xoá ở máy khác): cần đăng nhập lại. */
    data object Auth : Failure

    /** 5xx hoặc lỗi không rõ: thử lại có lùi, tối đa [SyncPolicy.MAX_ATTEMPTS] lần. */
    data class Server(val code: Int) : Failure

    /** 4xx khác: máy chủ từ chối, bỏ dòng. */
    data class Client(val code: Int) : Failure
}

fun classify(t: Throwable): Failure = when {
    t is IOException -> Failure.Offline
    t is HttpException && t.code() == 401 -> Failure.Auth
    // auth_middleware của máy chủ: token hợp lệ nhưng tài khoản không còn → 404 với thân này
    t is HttpException && t.code() == 404 && ACCOUNT_NOT_EXISTS in t.errorText() -> Failure.Auth
    // 502/503/504 chỉ đến từ proxy phía trước khi dịch vụ đồng bộ tắt (máy chủ chỉ trả 500): như mất mạng
    t is HttpException && t.code() in GATEWAY_CODES -> Failure.Offline
    // 408 và 429: máy chủ tạm bận hoặc giới hạn tốc độ, không được bỏ thay đổi của người dùng
    t is HttpException && (t.code() >= 500 || t.code() == 408 || t.code() == 429) -> Failure.Server(t.code())
    t is HttpException -> Failure.Client(t.code())
    // lỗi không rõ (vd. phản hồi không đọc được): xử như lỗi máy chủ, vẫn bị chặn ở MAX_ATTEMPTS
    else -> Failure.Server(0)
}

private const val ACCOUNT_NOT_EXISTS = "account doesn't exist"
private val GATEWAY_CODES = setOf(502, 503, 504)

/** Thân lỗi dạng chữ, đọc bằng `peek` để không làm mất nó cho chỗ khác. */
private fun HttpException.errorText(): String = try {
    response()?.errorBody()?.source()?.peek()?.readUtf8().orEmpty()
} catch (e: Exception) {
    ""
}

/** Dòng không gửi được vì chưa biết id nhóm trên máy chủ. */
private class MissingServerId : Exception("no server id for group")

/** Gửi hàng đợi của một owner lên máy chủ theo thứ tự id, tôn trọng phụ thuộc và mức lùi. */
class SyncPush(
    private val db: AppDatabase,
    private val api: LibreTubeSyncServerApi,
    private val now: () -> Long
) {
    private val dao = db.syncDao()
/** Chỉ để thử: chạy giữa lúc chụp hàng đợi và lúc đánh dấu `sentBefore` (chỗ một lần ghi có thể gộp vào dòng). */ internal var beforeMarkSent: (suspend () -> Unit)? = null

    private class Entry(val row: SyncOutbox, val op: OutboxOp)

    suspend fun run(owner: String): SyncResult {
        while (true) {
            val rows = dao.outbox(owner)
            val entries = ArrayList<Entry>()
            var removedCorrupt = false
            for (row in rows) {
                val op = Outbox.decode(row)
                if (op == null) {
                    dao.deleteOutbox(row.id)
                    removedCorrupt = true
                } else {
                    entries += Entry(row, op)
                }
            }
            if (removedCorrupt) continue

            val t = now()
            val eligible = entries.filter { it.row.nextAttemptAt <= t && !isBlocked(it, entries) }
            val first = eligible.firstOrNull() ?: break

            val batch = if (first.op is OutboxOp.PlaylistVideoAdd) {
                eligible.filter { (it.op as? OutboxOp.PlaylistVideoAdd)?.playlistId == first.op.playlistId }
            } else {
                listOf(first)
            }

            val outcome = attempt(owner, first, batch)
            if (outcome != null) return outcome
        }
        updateState(owner) { it.copy(lastPushAt = now()) }
        return SyncResult.DONE
    }

    private fun isBlocked(e: Entry, all: List<Entry>): Boolean =
        // dòng cũ hơn cùng đích (kể cả đang lùi) phải đi trước, kẻo ghi đè trạng thái mới
        all.any { it.row.id < e.row.id && it.row.targetKey == e.row.targetKey } ||
            e.op.blockingRootKeys().any { key ->
            all.any { it.row.id < e.row.id && it.row.targetKey == key && it.row.kind in ROOT_KINDS }
        }

    /** null = tiếp tục vòng lặp; khác null = dừng cả lượt với kết quả đó. */
    private suspend fun attempt(owner: String, snapFirst: Entry, snapBatch: List<Entry>): SyncResult? {
        beforeMarkSent?.invoke()
        val wasSent = snapFirst.row.sentBefore
        // chỉ đổi cột `sentBefore` rồi đọc lại dòng: một lần ghi vừa gộp vào payload (đổi tên khi lệnh
        // tạo chưa gửi) không bị bản chụp cũ ghi đè, và lệnh gửi đi là payload mới nhất
        for (e in snapBatch) if (!e.row.sentBefore) dao.markOutboxSent(e.row.id)
        val batch = snapBatch.mapNotNull { e ->
            val row = dao.outboxRow(e.row.id) ?: return@mapNotNull null
            val op = Outbox.decode(row) ?: return@mapNotNull null
            Entry(row, op)
        }
        val first = batch.firstOrNull { it.row.id == snapFirst.row.id } ?: return null
        try {
            val newServerId = execute(owner, first, batch, wasSent)
            // ghi serverId trước, xoá dòng sau, trong một giao dịch: gián đoạn giữa chừng thì
            // dòng GroupCreate còn nguyên để lần sau nhận lại nhóm đã tạo
            db.withTransaction {
                if (first.op is OutboxOp.GroupCreate && newServerId != null) {
                    recordGroupServerId(owner, first.op.localId, newServerId)
                }
                batch.forEach { dao.deleteOutbox(it.row.id) }
            }
            return null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            val failure = if (e is MissingServerId) Failure.Client(0) else classify(e)
            val code = (failure as? Failure.Client)?.code
            if ((code == 404 && first.op.kind in NOT_FOUND_IS_DONE) ||
                (code == 409 && first.op is OutboxOp.PlaylistCreate)
            ) {
                batch.forEach { dao.deleteOutbox(it.row.id) }
                return null
            }
            val message = e.message ?: e.javaClass.simpleName
            when (failure) {
                Failure.Offline -> return SyncResult.OFFLINE
                Failure.Auth -> {
                    updateState(owner) { it.copy(needsLogin = true) }
                    return SyncResult.AUTH
                }
                is Failure.Server -> {
                    val text = "${first.op.kind}: HTTP ${failure.code} $message"
                    Log.d(TAG, text)
                    for (b in batch) {
                        val attempts = b.row.attempts + 1
                        if (attempts >= SyncPolicy.MAX_ATTEMPTS) {
                            drop(owner, b, entries = null)
                        } else {
                            dao.markOutboxFailed(b.row.id, attempts, now() + backoffDelayMs(attempts), text)
                        }
                    }
                    updateState(owner) { it.copy(lastError = text) }
                    return null
                }
                is Failure.Client -> {
                    val text = "${first.op.kind}: HTTP ${failure.code} $message"
                    Log.d(TAG, "Bỏ dòng ${first.row.id} ($text)")
                    batch.forEach { drop(owner, it, entries = null) }
                    updateState(owner) { it.copy(lastError = text) }
                    return null
                }
            }
        }
    }

    /** Bỏ dòng; nếu là lệnh gốc thì bỏ luôn mọi dòng đang bị nó chặn. */
    private suspend fun drop(owner: String, e: Entry, entries: List<Entry>?) {
        // dòng đã bị luật gộp bỏ trong lúc đang gửi (vd. lệnh xoá lịch sử mới thay lệnh cũ):
        // những dòng sau nó giờ thuộc về dòng thay thế, không được bỏ theo
        if (dao.outboxRow(e.row.id) == null) return
        dao.deleteOutbox(e.row.id)
        if (e.row.kind !in ROOT_KINDS) return
        val others = entries ?: dao.outbox(owner).mapNotNull { r -> Outbox.decode(r)?.let { Entry(r, it) } }
        others.filter { it.row.id > e.row.id && e.row.targetKey in it.op.blockingRootKeys() }
            .forEach { dao.deleteOutbox(it.row.id) }
    }

    /** Gửi một lệnh (hoặc một lô thêm video). Trả `serverId` mới của nhóm khi là `GroupCreate`. */
    private suspend fun execute(owner: String, first: Entry, batch: List<Entry>, wasSent: Boolean): String? {
        when (val op = first.op) {
            is OutboxOp.SubAdd -> api.subscribe(op.channel)
            is OutboxOp.SubRemove -> api.unsubscribe(op.channelId)
            is OutboxOp.GroupCreate -> {
                if (wasSent) adoptExistingGroup(owner, op)?.let { return it }
                return api.createSubscriptionGroup(SubscriptionGroup("", op.title)).id
            }
            is OutboxOp.GroupRename -> {
                val sid = groupServerId(owner, op.localId, op.serverId)
                api.updateSubscriptionGroup(sid, SubscriptionGroup(sid, op.title))
            }
            is OutboxOp.GroupDelete -> {
                // chưa từng có trên máy chủ thì không còn gì để xoá
                val sid = op.serverId ?: dao.group(owner, op.localId)?.serverId ?: return null
                api.deleteSubscriptionGroup(sid)
            }
            is OutboxOp.GroupChannelAdd -> {
                val sid = groupServerId(owner, op.localId, op.serverId)
                if (wasSent && api.getSubscriptionGroup(sid).channels.any { it.id == op.channelId }) return null
                api.addToSubscriptionGroup(sid, op.channelId)
            }
            is OutboxOp.GroupChannelRemove ->
                api.removeFromSubscriptionGroup(groupServerId(owner, op.localId, op.serverId), op.channelId)
            is OutboxOp.PlaylistCreate -> api.createPlaylist(
                CreatePlaylist(
                    description = op.description,
                    title = op.title,
                    thumbnailUrl = op.thumbnail,
                    id = op.id
                )
            )
            is OutboxOp.PlaylistUpdate -> api.updatePlaylist(
                op.id,
                CreatePlaylist(description = op.description, title = op.title, thumbnailUrl = op.thumbnail)
            )
            is OutboxOp.PlaylistDelete -> api.deletePlaylist(op.id)
            is OutboxOp.PlaylistVideoAdd ->
                api.addToPlaylist(op.playlistId, batch.map { (it.op as OutboxOp.PlaylistVideoAdd).video })
            is OutboxOp.PlaylistVideoRemove -> api.removeFromPlaylist(op.playlistId, op.videoId)
            is OutboxOp.BookmarkAdd -> {
                if (wasSent && bookmarkExists(op.bookmark.playlist.id)) return null
                api.createPlaylistBookmark(op.bookmark)
            }
            is OutboxOp.BookmarkRemove -> api.deletePlaylistBookmark(op.playlistId)
            is OutboxOp.WatchPut -> api.addToWatchHistory(op.item)
            is OutboxOp.WatchPatch -> api.updateWatchHistoryEntry(op.videoId, op.item)
            is OutboxOp.WatchRemove -> api.removeFromWatchHistory(op.videoId)
            is OutboxOp.WatchClear -> api.clearWatchHistory()
        }
        return null
    }

    private suspend fun groupServerId(owner: String, localId: String, fromPayload: String?): String =
        fromPayload ?: dao.group(owner, localId)?.serverId ?: throw MissingServerId()

    private suspend fun bookmarkExists(playlistId: String): Boolean = try {
        api.getPlaylistBookmark(playlistId)
        true
    } catch (e: HttpException) {
        if (e.code() == 404) false else throw e
    }

    /**
     * Lần gửi trước có thể đã tạo nhóm nhưng mất phản hồi. Nhận lại nhóm đó khi có ĐÚNG MỘT nhóm
     * cùng tên (không dấu) mà máy chưa biết id; nhiều hơn thì không dám đoán.
     */
    private suspend fun adoptExistingGroup(owner: String, op: OutboxOp.GroupCreate): String? {
        val known = HashSet<String>()
        dao.groups(owner).forEach { g -> g.serverId?.let { known += it } }
        dao.outbox(owner).forEach { r ->
            when (val o = Outbox.decode(r)) {
                is OutboxOp.GroupRename -> o.serverId?.let { known += it }
                is OutboxOp.GroupDelete -> o.serverId?.let { known += it }
                is OutboxOp.GroupChannelAdd -> o.serverId?.let { known += it }
                is OutboxOp.GroupChannelRemove -> o.serverId?.let { known += it }
                else -> Unit
            }
        }
        val title = TextSearch.fold(op.title)
        val candidates = api.getSubscriptionGroups()
            .map { it.group }
            .filter { TextSearch.fold(it.title) == title && it.id !in known }
        return candidates.singleOrNull()?.id
    }

    /** R6: điền `serverId` vào bản sao nhóm và payload mọi dòng còn lại của nhóm đó. */
    private suspend fun recordGroupServerId(owner: String, localId: String, serverId: String) {
        dao.group(owner, localId)?.let { dao.upsertGroups(listOf(it.copy(serverId = serverId))) }
        for (r in dao.outbox(owner)) {
            val updated: OutboxOp = when (val o = Outbox.decode(r)) {
                is OutboxOp.GroupRename -> if (o.localId == localId) o.copy(serverId = serverId) else continue
                is OutboxOp.GroupDelete -> if (o.localId == localId) o.copy(serverId = serverId) else continue
                is OutboxOp.GroupChannelAdd -> if (o.localId == localId) o.copy(serverId = serverId) else continue
                is OutboxOp.GroupChannelRemove -> if (o.localId == localId) o.copy(serverId = serverId) else continue
                else -> continue
            }
            dao.setOutboxPayload(r.id, Outbox.encode(updated))
        }
    }

    private suspend fun updateState(owner: String, change: (SyncState) -> SyncState) {
        dao.upsertState(change(dao.state(owner) ?: SyncState(owner)))
    }

    private companion object {
        const val TAG = "GenTubeSync"
        val ROOT_KINDS = setOf("SubAdd", "GroupCreate", "PlaylistCreate", "WatchClear")
        val NOT_FOUND_IS_DONE = setOf(
            "PlaylistDelete", "GroupDelete", "BookmarkRemove", "WatchRemove", "SubRemove",
            "PlaylistVideoRemove", "GroupChannelRemove", "WatchPatch"
        )
    }
}
