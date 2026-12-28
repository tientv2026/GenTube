package com.github.libretube.sync

/** Hằng số chính sách đồng bộ (xem kế hoạch, Global Constraints). */
object SyncPolicy {
    const val PULL_MIN_INTERVAL_MS = 120_000L
    const val WRITE_DEBOUNCE_MS = 3_000L
    const val INITIAL_PULL_WAIT_MS = 15_000L
    const val LOGOUT_PUSH_TIMEOUT_MS = 5_000L
    const val MAX_ATTEMPTS = 20
    val BACKOFF_MS = longArrayOf(30_000L, 120_000L, 600_000L, 3_600_000L, 21_600_000L)
    const val HISTORY_PAGE_SIZE = 50
    const val INITIAL_HISTORY_PAGES = 10
    const val PERIODIC_SYNC_HOURS = 1L
    const val SYNC_WORK_NAME = "gentube_sync"
}

/** Thời gian chờ sau lần thất bại thứ [failures] (1 = lần đầu); quá mức cuối thì giữ 6 giờ. */
fun backoffDelayMs(failures: Int): Long {
    val table = SyncPolicy.BACKOFF_MS
    return table[(failures - 1).coerceIn(0, table.lastIndex)]
}

enum class SyncReason { STARTUP, FOREGROUND, WRITE, NETWORK, MANUAL, LOGIN, PERIODIC, RETRY }

data class RunPlan(val push: Boolean, val pull: Boolean)

/** Một lượt cần gửi / kéo những gì (R3, R4). `needsLogin` chặn mọi lượt trừ [SyncReason.LOGIN]. */
fun planRun(reason: SyncReason, state: com.github.libretube.db.obj.SyncState?, now: Long): RunPlan {
    if (state?.needsLogin == true && reason != SyncReason.LOGIN) return RunPlan(push = false, pull = false)
    val lastPull = state?.lastPullAt
    if (reason == SyncReason.MANUAL || reason == SyncReason.LOGIN || lastPull == null) {
        return RunPlan(push = true, pull = true)
    }
    return RunPlan(push = true, pull = now - lastPull >= SyncPolicy.PULL_MIN_INTERVAL_MS)
}
