package com.github.libretube.sync

import android.util.Log
import com.github.libretube.api.ltsync.LibreTubeSyncServerApi
import com.github.libretube.db.AppDatabase
import com.github.libretube.db.obj.SyncState
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Kết quả một lượt: [pulled] = lần kéo đã hoàn tất thật (lastPullAt tiến lên), không chỉ `DONE`.
 * [pullRan] = bước kéo đã chạy tới cuối (kể cả khi một bước con lỗi): bản sao trên máy có thể đã đổi.
 */
data class RunOutcome(
    val result: SyncResult,
    val pulled: Boolean = false,
    val offlineFailures: Int = 0,
    val pullRan: Boolean = false
)

/**
 * Một lượt đồng bộ của một owner: gửi trước, kéo sau. Một Mutex bao cả hai bước nên gửi và kéo
 * của cùng một owner không bao giờ chồng lên nhau (kẻo kéo xoá nhầm dòng vừa được gửi tạo).
 * Mọi chỗ gọi SyncPush / SyncPull phải đi qua lớp này.
 */
open class SyncRunner(
    private val db: AppDatabase,
    private val apiFor: (SyncSession) -> LibreTubeSyncServerApi,
    private val now: () -> Long
) {
    private val dao = db.syncDao()
    private val mutex = Mutex()

    suspend fun run(session: SyncSession, reason: SyncReason): SyncResult = runOutcome(session, reason).result

    /** Owner đã từng kéo xong (lưu trong CSDL) chưa. */
    open suspend fun hasPulled(owner: String): Boolean = dao.state(owner)?.lastPullAt != null

    /** Owner đang cần đăng nhập lại: không lượt tự động nào kéo được. */
    open suspend fun needsLogin(owner: String): Boolean = dao.state(owner)?.needsLogin == true

    open suspend fun runOutcome(session: SyncSession, reason: SyncReason): RunOutcome = mutex.withLock {
        val owner = session.owner
        val plan = planRun(reason, dao.state(owner), now())
        if (!plan.push && !plan.pull) {
            return@withLock RunOutcome(SyncResult.AUTH, offlineFailures = dao.state(owner)?.offlineFailures ?: 0)
        }
        // lỗi còn lại sau lượt này là lỗi của chính lượt này
        update(owner) { it.copy(lastError = null) }
        val api = apiFor(session)

        var pushError: String? = null
        if (plan.push) {
            val r = SyncPush(db, api, now).run(owner)
            if (r != SyncResult.DONE) return@withLock stop(owner, r)
            pushError = dao.state(owner)?.lastError
        }

        var pulled = false
        if (plan.pull) {
            val before = dao.state(owner)?.lastPullAt
            val r = SyncPull(db, api, now).run(owner, manual = reason == SyncReason.MANUAL)
            if (r != SyncResult.DONE) return@withLock stop(owner, r)
            val after = dao.state(owner)?.lastPullAt
            pulled = after != null && after != before
            // kéo xong sạch xoá lastError; đừng để nó xoá lỗi của bước gửi cùng lượt
            if (pushError != null && dao.state(owner)?.lastError == null) {
                update(owner) { it.copy(lastError = pushError) }
            }
        }
        update(owner) { it.copy(offlineFailures = 0, needsLogin = false) }
        RunOutcome(SyncResult.DONE, pulled, pullRan = plan.pull)
    }

    /**
     * Đăng xuất (R7): thử gửi hàng đợi bằng phiên đã chụp tối đa [pushTimeoutMs], rồi xoá bản sao
     * (GIỮ hàng đợi chưa gửi) trừ khi lúc này đã đăng nhập lại đúng owner đó.
     */
    open suspend fun logout(session: SyncSession, pushTimeoutMs: Long, currentOwner: () -> String?) = mutex.withLock {
        val owner = session.owner
        try {
            withTimeoutOrNull(pushTimeoutMs) { SyncPush(db, apiFor(session), now).run(owner) }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "logout push: ${e.message}")
        }
        if (currentOwner() != owner) dao.clearCopy(owner)
    }

    /** Xoá sạch 9 bảng của owner (sau khi xoá tài khoản). */
    open suspend fun wipeOwner(owner: String) = mutex.withLock { dao.wipeOwner(owner) }

    /** Đăng nhập lại: gỡ cờ cần đăng nhập và số lần mất mạng. Không tạo trạng thái nếu chưa có. */
    open suspend fun markLoggedIn(owner: String) = mutex.withLock {
        dao.state(owner)?.let { dao.upsertState(it.copy(needsLogin = false, offlineFailures = 0)) }
        Unit
    }

    private suspend fun stop(owner: String, r: SyncResult): RunOutcome {
        if (r == SyncResult.OFFLINE) {
            val failures = (dao.state(owner)?.offlineFailures ?: 0) + 1
            update(owner) { it.copy(offlineFailures = failures) }
            Log.d(TAG, "offline ($failures)")
            return RunOutcome(r, offlineFailures = failures)
        }
        return RunOutcome(r, offlineFailures = dao.state(owner)?.offlineFailures ?: 0)
    }

    private suspend fun update(owner: String, change: (SyncState) -> SyncState) {
        dao.upsertState(change(dao.state(owner) ?: SyncState(owner)))
    }

    private companion object {
        const val TAG = "GenTubeSync"
    }
}
