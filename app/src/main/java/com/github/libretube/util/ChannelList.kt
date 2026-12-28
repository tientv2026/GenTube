package com.github.libretube.util

import com.github.libretube.api.obj.StreamItem
import com.github.libretube.api.obj.Subscription
import com.github.libretube.db.obj.SubscriptionGroup
import com.github.libretube.extensions.toID
import java.text.Collator
import java.util.Locale

enum class ChannelSort { ALPHABETICAL, NEW_VIDEOS, NEWEST_SUBSCRIBED }

sealed interface ChannelListItem {
    data class Header(val letter: String) : ChannelListItem
    data class Channel(
        val subscription: Subscription,
        val newVideos: Int,
        val match: IntRange?
    ) : ChannelListItem
}

private const val OTHER_HEADER = "#"

/** Số video mới (đăng sau [sinceMillis]) của từng kênh, khoá là id kênh. */
fun countNewVideos(feed: List<StreamItem>, sinceMillis: Long): Map<String, Int> = feed
    .filter { it.uploaded > sinceMillis && !it.uploaderUrl.isNullOrEmpty() }
    .groupingBy { it.uploaderUrl!!.toID() }
    .eachCount()

private fun headerOf(name: String): String {
    val first = name.trimStart().firstOrNull() ?: return OTHER_HEADER
    if (first == 'Đ' || first == 'đ') return "Đ"
    if (!first.isLetter()) return OTHER_HEADER
    return TextSearch.fold(first.toString()).uppercase(Locale.ROOT).ifEmpty { OTHER_HEADER }
}

/**
 * Danh sách kênh để hiển thị. Có [query] thì chỉ lọc, không chia tiêu đề;
 * A–Z thì chia theo chữ cái đầu (tên không bắt đầu bằng chữ nằm cuối, dưới "#").
 */
fun buildChannelList(
    subs: List<Subscription>,
    newVideos: Map<String, Int>,
    query: String,
    sort: ChannelSort,
    collator: Collator = Collator.getInstance(Locale("vi")),
    subscribedAt: Map<String, Long> = emptyMap()
): List<ChannelListItem> {
    val byName = Comparator<Subscription> { a, b -> collator.compare(a.name, b.name) }
    val channels = subs.mapNotNull { sub ->
        val match = if (TextSearch.fold(query).isEmpty()) null
        else TextSearch.matchRange(sub.name, query) ?: return@mapNotNull null
        ChannelListItem.Channel(sub, newVideos[sub.url.toID()] ?: 0, match)
    }
    if (sort == ChannelSort.NEWEST_SUBSCRIBED) {
        // kênh có ngày đăng ký (ghi trên máy này) trước, mới nhất lên đầu; còn lại theo tên
        return channels.sortedWith(
            compareByDescending<ChannelListItem.Channel> { subscribedAt[it.subscription.url.toID()] ?: Long.MIN_VALUE }
                .then { a, b -> byName.compare(a.subscription, b.subscription) }
        )
    }
    if (sort == ChannelSort.NEW_VIDEOS) {
        return channels.sortedWith(
            compareByDescending<ChannelListItem.Channel> { it.newVideos }
                .then { a, b -> byName.compare(a.subscription, b.subscription) }
        )
    }
    val sorted = channels.sortedWith(
        compareBy<ChannelListItem.Channel> { headerOf(it.subscription.name) == OTHER_HEADER }
            .then { a, b -> byName.compare(a.subscription, b.subscription) }
    )
    if (TextSearch.fold(query).isNotEmpty()) return sorted
    val result = ArrayList<ChannelListItem>(sorted.size + 30)
    var current: String? = null
    for (channel in sorted) {
        val header = headerOf(channel.subscription.name)
        if (header != current) {
            result.add(ChannelListItem.Header(header))
            current = header
        }
        result.add(channel)
    }
    return result
}

const val GROUP_ALL = -1
const val GROUP_UNGROUPED = -2

/** Kênh thuộc nhóm đang chọn: [GROUP_ALL], [GROUP_UNGROUPED] hoặc chỉ số nhóm. */
fun filterSubscriptionsByGroup(
    subs: List<Subscription>,
    groups: List<SubscriptionGroup>,
    selected: Int
): List<Subscription> = when (selected) {
    GROUP_ALL -> subs
    GROUP_UNGROUPED -> {
        val grouped = groups.flatMapTo(HashSet()) { it.channels }
        subs.filter { it.url.toID() !in grouped }
    }
    else -> groups.getOrNull(selected)?.channels?.toHashSet()
        ?.let { members -> subs.filter { it.url.toID() in members } }
        ?: subs
}

/** Số lựa chọn lọc/sắp xếp khác mặc định (mặc định: thứ tự 0, không ẩn đã xem, hiện sắp phát). */
fun activeFeedFilterCount(sortOrder: Int, hideWatched: Boolean, showUpcoming: Boolean): Int =
    listOf(sortOrder != 0, hideWatched, !showUpcoming).count { it }

/** Feed without the videos of [channelIds] (channels waiting for their unsubscribe Undo). */
fun List<StreamItem>.withoutChannels(channelIds: Set<String>): List<StreamItem> =
    if (channelIds.isEmpty()) this else filter { it.uploaderUrl?.toID() !in channelIds }
