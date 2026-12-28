package com.github.libretube.util

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Bắt đầu lấy thông tin luồng của một video sớm (ngay khi mở màn phát), để chạy song song với
 * việc khởi động dịch vụ phát. Mỗi kết quả lấy trước chỉ dùng một lần: tải lại video luôn lấy mới.
 */
class StreamPrefetcher<T>(
    private val scope: CoroutineScope,
    private val maxAgeMs: Long,
    private val now: () -> Long,
    private val fetch: suspend (String) -> T
) {
    private class Entry<T>(val id: String, val at: Long, val job: Deferred<T>)

    private var entry: Entry<T>? = null

    fun prefetch(id: String) = synchronized(this) {
        val current = entry
        if (current != null && current.id == id && isFresh(current)) return@synchronized
        current?.job?.cancel()
        entry = Entry(id, now(), scope.async { fetch(id) })
    }

    suspend fun get(id: String): T {
        val prefetched = synchronized(this) {
            val current = entry
            entry = null
            current?.takeIf { it.id == id && isFresh(it) } ?: run {
                current?.job?.cancel()
                null
            }
        }
        if (prefetched != null) {
            try {
                return prefetched.job.await()
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
            } catch (e: Exception) {
                // lấy trước hỏng: thử lại trực tiếp một lần bên dưới
            }
        }
        return fetch(id)
    }

    private fun isFresh(entry: Entry<T>) = now() - entry.at <= maxAgeMs
}
