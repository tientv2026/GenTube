package com.github.libretube.util

import com.github.libretube.api.obj.StreamItem
import com.github.libretube.api.obj.Subscription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelListTest {
    private fun sub(id: String, name: String) = Subscription(url = id, name = name, verified = false)

    private val subs = listOf(
        sub("UC4", "Đen Vâu"),
        sub("UC2", "Bếp Nhà Mây"),
        sub("UC1", "An Nhiên"),
        sub("UC3", "Bếp Nhà Hà"),
        sub("UC5", "Sơn Tùng M-TP")
    )

    private fun labels(items: List<ChannelListItem>) = items.map {
        when (it) {
            is ChannelListItem.Header -> it.letter
            is ChannelListItem.Channel -> it.subscription.name
        }
    }

    @Test fun alphabeticalUsesVietnameseOrderWithHeadersKeepingĐ() {
        val items = buildChannelList(subs - subs[4], emptyMap(), "", ChannelSort.ALPHABETICAL)
        assertEquals(
            listOf("A", "An Nhiên", "B", "Bếp Nhà Hà", "Bếp Nhà Mây", "Đ", "Đen Vâu"),
            labels(items)
        )
    }

    @Test fun accentedFirstLetterFoldsIntoBaseHeader() {
        val items = buildChannelList(listOf(sub("a", "Ánh Dương"), sub("b", "An")), emptyMap(), "", ChannelSort.ALPHABETICAL)
        assertEquals(listOf("A", "An", "Ánh Dương"), labels(items))
    }

    @Test fun nonLetterNamesGoUnderHash() {
        val items = buildChannelList(listOf(sub("x", "9GAG"), sub("y", "An")), emptyMap(), "", ChannelSort.ALPHABETICAL)
        assertEquals(listOf("A", "An", "#", "9GAG"), labels(items))
    }

    @Test fun queryFiltersWithoutHeadersAndCarriesMatch() {
        val items = buildChannelList(subs, emptyMap(), "son tung", ChannelSort.ALPHABETICAL)
        assertEquals(1, items.size)
        val channel = items[0] as ChannelListItem.Channel
        assertEquals("Sơn Tùng M-TP", channel.subscription.name)
        assertEquals(0..7, channel.match)
    }

    @Test fun newVideosSortsByCountThenNameWithoutHeaders() {
        val counts = mapOf("UC2" to 1, "UC4" to 3, "UC3" to 1)
        val items = buildChannelList(subs, counts, "", ChannelSort.NEW_VIDEOS)
        assertEquals(listOf("Đen Vâu", "Bếp Nhà Hà", "Bếp Nhà Mây", "An Nhiên", "Sơn Tùng M-TP"), labels(items))
        assertEquals(3, (items[0] as ChannelListItem.Channel).newVideos)
    }

    @Test fun channelKeyIgnoresUrlPrefix() {
        val items = buildChannelList(listOf(sub("/channel/UC9", "Vũ.")), mapOf("UC9" to 2), "", ChannelSort.NEW_VIDEOS)
        assertEquals(2, (items[0] as ChannelListItem.Channel).newVideos)
    }

    @Test fun countNewVideosCountsOnlyAfterMarkAndMergesUrlForms() {
        val feed = listOf(
            StreamItem(url = "/watch?v=1", uploaderUrl = "/channel/UC1", uploaded = 200),
            StreamItem(url = "/watch?v=2", uploaderUrl = "UC1", uploaded = 300),
            StreamItem(url = "/watch?v=3", uploaderUrl = "UC1", uploaded = 50),
            StreamItem(url = "/watch?v=4", uploaderUrl = null, uploaded = 400)
        )
        assertEquals(mapOf("UC1" to 2), countNewVideos(feed, sinceMillis = 100))
    }

    @Test fun emptyQueryResultReportsNoMatch() {
        assertTrue(buildChannelList(subs, emptyMap(), "zzz", ChannelSort.ALPHABETICAL).isEmpty())
    }

    @Test fun newestSubscribedPutsDatedFirstThenUnknownByName() {
        val dates = mapOf("UC2" to 200L, "UC5" to 300L)
        val items = buildChannelList(subs, emptyMap(), "", ChannelSort.NEWEST_SUBSCRIBED, subscribedAt = dates)
        assertEquals(
            listOf("Sơn Tùng M-TP", "Bếp Nhà Mây", "An Nhiên", "Bếp Nhà Hà", "Đen Vâu"),
            labels(items)
        )
    }

    @Test fun feedWithoutChannelsDropsOnlyTheirVideos() {
        val feed = listOf(
            StreamItem(url = "/watch?v=a", uploaderUrl = "/channel/UC1"),
            StreamItem(url = "/watch?v=b", uploaderUrl = "/channel/UC2"),
            StreamItem(url = "/watch?v=c", uploaderUrl = null)
        )
        assertEquals(
            listOf("/watch?v=b", "/watch?v=c"),
            feed.withoutChannels(setOf("UC1")).map { it.url }
        )
        assertEquals(feed, feed.withoutChannels(emptySet()))
    }
}
