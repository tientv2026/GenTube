package com.github.libretube.util

import com.github.libretube.api.obj.StreamItem
import com.github.libretube.db.DatabaseHolder
import com.github.libretube.db.obj.HiddenVideo
import com.github.libretube.extensions.toID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** Bỏ các video đã chọn "Không quan tâm" khỏi một bảng tin. Video không có url được giữ lại. */
fun withoutHidden(items: List<StreamItem>, hiddenIds: Set<String>): List<StreamItem> {
    if (hiddenIds.isEmpty()) return items
    return items.filter { item -> item.url?.toID() !in hiddenIds }
}

interface HiddenVideoStorage {
    suspend fun all(): Set<String>
    suspend fun add(id: String, at: Long)
    suspend fun remove(id: String)
}

/** Tập id video bị ẩn, giữ trong bộ nhớ để các bảng tin lọc ngay và cập nhật khi Hoàn tác. */
class HiddenVideoIds(private val storage: HiddenVideoStorage) {
    private val state = MutableStateFlow<Set<String>>(emptySet())
    @Volatile private var loaded = false

    val ids: StateFlow<Set<String>> get() = state

    suspend fun ensureLoaded() {
        if (loaded) return
        val stored = storage.all()
        // an id hidden while loading must survive the load
        state.update { it + stored }
        loaded = true
    }

    suspend fun hide(id: String) {
        ensureLoaded()
        storage.add(id, System.currentTimeMillis())
        state.update { it + id }
    }

    suspend fun unhide(id: String) {
        ensureLoaded()
        storage.remove(id)
        state.update { it - id }
    }
}

object HiddenVideos {
    val store = HiddenVideoIds(object : HiddenVideoStorage {
        private val dao get() = DatabaseHolder.Database.hiddenVideoDao()
        override suspend fun all() = dao.getAll().map { it.videoId }.toSet()
        override suspend fun add(id: String, at: Long) = dao.insert(HiddenVideo(id, at))
        override suspend fun remove(id: String) = dao.delete(id)
    })
}
