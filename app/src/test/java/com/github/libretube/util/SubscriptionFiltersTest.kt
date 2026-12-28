package com.github.libretube.util

import com.github.libretube.api.obj.Subscription
import com.github.libretube.db.obj.SubscriptionGroup
import org.junit.Assert.assertEquals
import org.junit.Test

class SubscriptionFiltersTest {
    private fun sub(id: String) = Subscription(url = "/channel/$id", name = id, verified = false)

    private val subs = listOf(sub("UC1"), sub("UC2"), sub("UC3"), sub("UC4"))
    private val groups = listOf(
        SubscriptionGroup("Âm nhạc", listOf("UC1", "UC2")),
        SubscriptionGroup("Ẩm thực", listOf("UC2", "UC3"))
    )

    private fun ids(list: List<Subscription>) = list.map { it.name }

    @Test fun allGroupsKeepsEveryChannel() {
        assertEquals(ids(subs), ids(filterSubscriptionsByGroup(subs, groups, GROUP_ALL)))
    }

    @Test fun groupIndexKeepsOnlyItsMembers() {
        assertEquals(listOf("UC2", "UC3"), ids(filterSubscriptionsByGroup(subs, groups, 1)))
    }

    @Test fun ungroupedKeepsChannelsInNoGroup() {
        assertEquals(listOf("UC4"), ids(filterSubscriptionsByGroup(subs, groups, GROUP_UNGROUPED)))
    }

    @Test fun missingGroupFallsBackToAll() {
        assertEquals(ids(subs), ids(filterSubscriptionsByGroup(subs, groups, 7)))
    }

    @Test fun filterCountIsZeroForDefaults() {
        assertEquals(0, activeFeedFilterCount(sortOrder = 0, hideWatched = false, showUpcoming = true))
    }

    @Test fun filterCountCountsEachNonDefaultChoice() {
        assertEquals(3, activeFeedFilterCount(sortOrder = 2, hideWatched = true, showUpcoming = false))
        assertEquals(1, activeFeedFilterCount(sortOrder = 0, hideWatched = true, showUpcoming = true))
    }
}
