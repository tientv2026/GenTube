package com.github.libretube.util

import com.github.libretube.api.obj.WatchHistoryEntry
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

enum class HistoryDay { TODAY, YESTERDAY, THIS_WEEK, EARLIER }

sealed interface HistoryListItem {
    data class Header(val day: HistoryDay, val showPlayAll: Boolean) : HistoryListItem
    data class Entry(val entry: WatchHistoryEntry) : HistoryListItem
}

/** Nhóm ngày theo giờ địa phương của [now]; thời điểm không rõ (≤ 0) là "Trước đó". */
fun historyDayOf(watchedAtMillis: Long, now: ZonedDateTime): HistoryDay {
    if (watchedAtMillis <= 0) return HistoryDay.EARLIER
    val day = Instant.ofEpochMilli(watchedAtMillis).atZone(now.zone).toLocalDate()
    val today = now.toLocalDate()
    return when {
        !day.isBefore(today) -> HistoryDay.TODAY
        day == today.minusDays(1) -> HistoryDay.YESTERDAY
        !day.isBefore(today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))) -> HistoryDay.THIS_WEEK
        else -> HistoryDay.EARLIER
    }
}

/** Chèn tiêu đề ngày vào danh sách (giữ thứ tự, không có nhóm rỗng). */
fun groupHistory(entries: List<WatchHistoryEntry>, now: ZonedDateTime): List<HistoryListItem> {
    val result = ArrayList<HistoryListItem>(entries.size + 4)
    var current: HistoryDay? = null
    for (entry in entries) {
        // Danh sách xếp mới → cũ; mục lệch thứ tự (nhập/khôi phục) ở lại nhóm đang mở
        // để không lặp tiêu đề.
        val own = historyDayOf(entry.metadata.addedDate, now)
        val day = if (current != null && own < current) current else own
        if (day != current) {
            result.add(HistoryListItem.Header(day, showPlayAll = current == null))
            current = day
        }
        result.add(HistoryListItem.Entry(entry))
    }
    return result
}

/** Lọc lịch sử theo tiêu đề hoặc tên kênh (không dấu) và bỏ các mục đang ẩn chờ xoá. */
fun filterHistory(
    entries: List<WatchHistoryEntry>,
    query: String,
    hiddenIds: Set<String>
): List<WatchHistoryEntry> {
    val searching = TextSearch.fold(query).isNotEmpty()
    return entries.filter { entry ->
        entry.metadata.videoId !in hiddenIds && (
            !searching ||
                TextSearch.matchRange(entry.video.title.orEmpty(), query) != null ||
                TextSearch.matchRange(entry.video.uploaderName.orEmpty(), query) != null
            )
    }
}
