package com.github.libretube.sync

import com.github.libretube.db.obj.SyncWatch

/**
 * Ảnh chụp các dòng lịch sử vừa bị "Xoá tất cả lịch sử", theo owner → (videoId → dòng).
 *
 * Trình phát (cả khi thu nhỏ) vẫn lưu vị trí sau khi xoá; nhờ ảnh chụp này kho dữ liệu phân biệt
 * lần lưu thường lệ (bỏ qua) với việc xem tiếp (thêm lại kèm tiêu đề). Chỉ giữ trong bộ nhớ của
 * tiến trình: kho dữ liệu được tạo mới mỗi lần truy cập nên không giữ được trạng thái này.
 */
object ClearedWatchHistory {
    /** [clearedAt] (ms) = lúc xoá; cùng [SyncWatch.addedDate] (lần lưu cuối) cho biết video có thể đã phát bao xa kể từ đó. */
    data class Snapshot(val row: SyncWatch, val clearedAt: Long)

    private val byOwner = mutableMapOf<String, MutableMap<String, Snapshot>>()

    /** Gộp thêm (không thay) để xoá hai lần liên tiếp không làm mất ảnh chụp của lần trước. */
    @Synchronized
    fun remember(owner: String, rows: List<SyncWatch>, clearedAt: Long) {
        if (rows.isEmpty()) return
        val map = byOwner.getOrPut(owner) { mutableMapOf() }
        rows.forEach { map[it.videoId] = Snapshot(it, clearedAt) }
    }

    @Synchronized
    fun get(owner: String, videoId: String): Snapshot? = byOwner[owner]?.get(videoId)

    @Synchronized
    fun forget(owner: String, videoId: String) {
        val map = byOwner[owner] ?: return
        map.remove(videoId)
        if (map.isEmpty()) byOwner.remove(owner)
    }

    @Synchronized
    fun reset() = byOwner.clear()
}
