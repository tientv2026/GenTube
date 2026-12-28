package com.github.libretube.util

import com.github.libretube.api.obj.StreamItem
import com.github.libretube.api.obj.WatchHistoryEntry
import com.github.libretube.api.obj.WatchHistoryEntryMetadata
import com.github.libretube.util.HistoryDay.EARLIER
import com.github.libretube.util.HistoryDay.THIS_WEEK
import com.github.libretube.util.HistoryDay.TODAY
import com.github.libretube.util.HistoryDay.YESTERDAY
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class HistoryGroupingTest {
    private val zone = ZoneId.of("Asia/Ho_Chi_Minh")
    private fun at(day: Int, hour: Int, minute: Int = 0) =
        ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone)
    private fun ms(day: Int, hour: Int, minute: Int = 0) = at(day, hour, minute).toInstant().toEpochMilli()

    // Thứ Tư 23/12/2026, 10:00
    private val wednesday = at(23, 10)

    @Test fun todayAndThisWeekAndEarlier() {
        assertEquals(TODAY, historyDayOf(ms(23, 8), wednesday))
        assertEquals(THIS_WEEK, historyDayOf(ms(21, 9), wednesday)) // thứ Hai
        assertEquals(EARLIER, historyDayOf(ms(20, 23), wednesday)) // Chủ nhật
    }

    @Test fun boundaryAtMidnight() {
        assertEquals(YESTERDAY, historyDayOf(ms(22, 23, 59), wednesday))
        assertEquals(YESTERDAY, historyDayOf(ms(22, 0, 0), wednesday))
        assertEquals(TODAY, historyDayOf(ms(23, 0, 0), wednesday))
    }

    @Test fun unknownTimeIsEarlier() {
        assertEquals(EARLIER, historyDayOf(0, wednesday))
        assertEquals(EARLIER, historyDayOf(-1, wednesday))
    }

    @Test fun mondayHasNoThisWeek() {
        val monday = at(21, 10)
        assertEquals(YESTERDAY, historyDayOf(ms(20, 12), monday))
        assertEquals(EARLIER, historyDayOf(ms(19, 12), monday))
    }

    private fun entry(id: String, added: Long) = WatchHistoryEntry(
        WatchHistoryEntryMetadata(videoId = id, addedDate = added, finished = false),
        StreamItem(url = "/watch?v=$id")
    )

    @Test fun syncAddedDateIsUsed() {
        val items = groupHistory(listOf(entry("a", ms(23, 9))), wednesday)
        assertEquals(HistoryListItem.Header(TODAY, showPlayAll = true), items[0])
    }

    private fun titled(id: String, title: String, channel: String) = WatchHistoryEntry(
        WatchHistoryEntryMetadata(videoId = id, addedDate = -1, finished = false),
        StreamItem(url = "/watch?v=$id", title = title, uploaderName = channel)
    )

    @Test fun filterHistoryMatchesTitleOrChannelWithoutAccentsAndSkipsHidden() {
        val dalat = titled("1", "Đà Lạt, những ngày chẳng vội", "Chuyện Đà Lạt")
        val pine = titled("2", "Cuối tuần trên đồi thông", "Chuyện Đà Lạt")
        val other = titled("3", "Beginner Blender Tutorial", "Blender Guru")
        val all = listOf(dalat, pine, other)
        assertEquals(listOf(dalat, pine), filterHistory(all, "da lat", emptySet()))
        assertEquals(listOf(other), filterHistory(all, "BLENDER", emptySet()))
        assertEquals(listOf(dalat, other), filterHistory(all, "  ", setOf("2")))
        assertEquals(emptyList<WatchHistoryEntry>(), filterHistory(all, "zzz", emptySet()))
    }

    @Test fun groupsKeepOrderSkipEmptyAndOnlyFirstHeaderPlaysAll() {
        val a = entry("a", ms(23, 9))
        val b = entry("b", ms(23, 7))
        val c = entry("c", ms(21, 7))
        val d = entry("d", -1)
        assertEquals(
            listOf(
                HistoryListItem.Header(TODAY, true), HistoryListItem.Entry(a), HistoryListItem.Entry(b),
                HistoryListItem.Header(THIS_WEEK, false), HistoryListItem.Entry(c),
                HistoryListItem.Header(EARLIER, false), HistoryListItem.Entry(d)
            ),
            groupHistory(listOf(a, b, c, d), wednesday)
        )
    }

    // Nhập lịch sử/khôi phục bản sao lưu cho mục cũ (không rõ giờ) nằm trên mục mới:
    // mỗi nhóm chỉ được xuất hiện một lần, mục mới hơn xếp vào nhóm đang mở.
    @Test fun outOfOrderEntriesNeverRepeatAHeader() {
        val imported = entry("old", 0)
        val today = entry("t", ms(23, 9))
        val week = entry("w", ms(21, 7))
        val items = groupHistory(listOf(today, imported, week, entry("t2", ms(23, 8))), wednesday)
        val headers = items.filterIsInstance<HistoryListItem.Header>().map { it.day }
        assertEquals(listOf(TODAY, EARLIER), headers)
    }
}
