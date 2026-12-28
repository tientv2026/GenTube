package com.github.libretube.sync

import com.github.libretube.api.ltsync.obj.Channel
import com.github.libretube.api.ltsync.obj.CreateVideo
import com.github.libretube.api.ltsync.obj.ExtendedWatchHistoryItem
import com.github.libretube.api.ltsync.obj.WatchHistoryItem
import com.github.libretube.api.ltsync.obj.WatchedState
import com.github.libretube.db.AppDatabase
import com.github.libretube.db.obj.SyncOutbox
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [35])
class OutboxTest {
    private lateinit var db: AppDatabase

    @Before fun setUp() { db = SyncTestDb.create() }
    @After fun tearDown() { db.close() }

    private val chan = Channel(id = "c", name = "C", verified = false)
    private fun video(id: String = "v") = CreateVideo(10, id, "th", "T", 0L, chan)
    private fun put(id: String, pos: Int) = OutboxOp.WatchPut(
        ExtendedWatchHistoryItem(WatchHistoryItem(1L, WatchedState.Watching, pos), video(id))
    )
    private fun patch(id: String, pos: Int) =
        OutboxOp.WatchPatch(id, WatchHistoryItem(2L, WatchedState.Completed, pos))

    private suspend fun enq(op: OutboxOp, owner: String = "A") = Outbox.enqueue(db, owner, op, 1L)
    private suspend fun rows(owner: String = "A") = db.syncDao().outbox(owner)
    private suspend fun markSent(kind: String, owner: String = "A") {
        rows(owner).filter { it.kind == kind }.forEach { db.syncDao().updateOutbox(it.copy(sentBefore = true)) }
    }

    @Test fun subscribeThenUnsubscribe_keepsOnlyLast() = runBlocking {
        enq(OutboxOp.SubAdd(chan)); enq(OutboxOp.SubRemove("c"))
        val r = rows()
        assertEquals(1, r.size); assertEquals("sub:c", r[0].targetKey); assertEquals("SubRemove", r[0].kind)
    }

    @Test fun twoPositionUpdates_keepLatest() = runBlocking {
        enq(patch("v", 5000)); enq(patch("v", 9000))
        val r = rows()
        assertEquals(1, r.size); assertEquals("watch:v", r[0].targetKey)
        assertEquals(9000, (Outbox.decode(r[0]) as OutboxOp.WatchPatch).item.positionMillis)
    }

    @Test fun patchMergesIntoUnsentPut() = runBlocking {
        enq(put("v", 1000)); enq(patch("v", 9000))
        val r = rows()
        assertEquals(1, r.size); assertEquals("WatchPut", r[0].kind)
        val m = (Outbox.decode(r[0]) as OutboxOp.WatchPut).item.metadata
        assertEquals(9000, m.positionMillis); assertEquals(2L, m.addedDate)
        assertEquals(WatchedState.Completed, m.watchedState)
    }

    @Test fun renameWhileCreateUnsent_editsCreatePayload() = runBlocking {
        enq(OutboxOp.PlaylistCreate("p", "Cũ", "")); enq(OutboxOp.PlaylistUpdate("p", "Mới", "mô tả", null))
        val r = rows()
        assertEquals(1, r.size)
        val c = Outbox.decode(r[0]) as OutboxOp.PlaylistCreate
        assertEquals("Mới", c.title); assertEquals("mô tả", c.description)
    }

    @Test fun createThenUpdateThumbnailUnsent_keepsThumbnailInCreate() = runBlocking {
        enq(OutboxOp.PlaylistCreate("p", "P", "")); enq(OutboxOp.PlaylistUpdate("p", "P", "", "https://t/x.jpg"))
        val r = rows()
        assertEquals(1, r.size)
        assertEquals("https://t/x.jpg", (Outbox.decode(r[0]) as OutboxOp.PlaylistCreate).thumbnail)
    }

    @Test fun renameAfterCreateSent_queuesUpdate() = runBlocking {
        enq(OutboxOp.PlaylistCreate("p", "Cũ", "")); markSent("PlaylistCreate")
        enq(OutboxOp.PlaylistUpdate("p", "Mới", "", null))
        assertEquals(listOf("pl:p", "pl:p:meta"), rows().map { it.targetKey })
    }

    @Test fun groupRenameWhileCreateUnsent_editsCreate() = runBlocking {
        enq(OutboxOp.GroupCreate("g", "Cũ")); enq(OutboxOp.GroupRename("g", null, "Mới"))
        val r = rows()
        assertEquals(1, r.size); assertEquals("Mới", (Outbox.decode(r[0]) as OutboxOp.GroupCreate).title)
    }

    @Test fun createAddDeleteUnsent_leavesNothing() = runBlocking {
        enq(OutboxOp.PlaylistCreate("p", "P", "")); enq(OutboxOp.PlaylistVideoAdd("p", video()))
        enq(OutboxOp.PlaylistUpdate("p", "Q", "", "t")); enq(OutboxOp.PlaylistDelete("p"))
        assertEquals(0, db.syncDao().outboxCount("A"))
    }

    @Test fun createInFlightThenDelete_queuesDelete() = runBlocking {
        enq(OutboxOp.PlaylistCreate("p", "P", "")); markSent("PlaylistCreate")
        enq(OutboxOp.PlaylistVideoAdd("p", video())); enq(OutboxOp.PlaylistDelete("p"))
        assertEquals(listOf("PlaylistCreate", "PlaylistDelete"), rows().map { it.kind })
    }

    @Test fun groupDeleteBeforeCreateSent_dropsGroupOps() = runBlocking {
        enq(OutboxOp.GroupCreate("g", "G")); enq(OutboxOp.GroupChannelAdd("g", null, "c"))
        enq(OutboxOp.GroupRename("g", null, "H")); enq(OutboxOp.GroupDelete("g", null))
        assertEquals(0, db.syncDao().outboxCount("A"))
    }

    @Test fun groupDeleteAfterCreateSent_keepsCreateQueuesDelete() = runBlocking {
        enq(OutboxOp.GroupCreate("g", "G")); markSent("GroupCreate")
        enq(OutboxOp.GroupChannelAdd("g", null, "c")); enq(OutboxOp.GroupDelete("g", null))
        assertEquals(listOf("GroupCreate", "GroupDelete"), rows().map { it.kind })
    }

    @Test fun groupChannelRemoveWhileCreateUnsent_justDropsAdd() = runBlocking {
        enq(OutboxOp.GroupCreate("g", "G")); enq(OutboxOp.GroupChannelAdd("g", null, "c"))
        enq(OutboxOp.GroupChannelRemove("g", null, "c"))
        assertEquals(listOf("GroupCreate"), rows().map { it.kind })
    }

    @Test fun unsubscribe_dropsUnsentGroupChannelAdds() = runBlocking {
        enq(OutboxOp.GroupChannelAdd("g", "sg", "c")); enq(OutboxOp.GroupChannelAdd("g", "sg", "other"))
        enq(OutboxOp.SubRemove("c"))
        assertEquals(listOf("gc:g:other", "sub:c"), rows().map { it.targetKey })
    }

    // F4: dòng lịch sử cũ đã gửi (có thể đang lùi) cũng bỏ, kẻo gửi sau lệnh xoá và thêm lại mục đã xoá
    @Test fun clearHistory_dropsAllOlderWatchOps_sentOrNot() = runBlocking {
        enq(OutboxOp.SubAdd(chan))
        enq(put("a", 1)); markSent("WatchPut")
        enq(patch("b", 2)); enq(OutboxOp.WatchRemove("c"))
        enq(OutboxOp.WatchClear)
        assertEquals(listOf("SubAdd", "WatchClear"), rows().map { it.kind })
        // lệnh xoá cũ đã gửi cũng được thay bằng lệnh mới
        markSent("WatchClear")
        enq(OutboxOp.WatchClear)
        assertEquals(listOf("SubAdd", "WatchClear"), rows().map { it.kind })
        assertFalse(rows()[1].sentBefore)
        // mục lịch sử sau lệnh xoá vẫn xếp sau nó
        enq(put("d", 3))
        assertEquals(listOf("sub:c", "watch:*", "watch:d"), rows().map { it.targetKey })
    }

    @Test fun coalescingNeverTouchesOtherOwner() = runBlocking {
        enq(OutboxOp.SubAdd(chan), "B"); enq(OutboxOp.PlaylistCreate("p", "P", ""), "B")
        enq(OutboxOp.SubAdd(chan)); enq(OutboxOp.SubRemove("c"))
        enq(OutboxOp.PlaylistCreate("p", "P", "")); enq(OutboxOp.PlaylistDelete("p"))
        assertEquals(listOf("SubAdd", "PlaylistCreate"), rows("B").map { it.kind })
        assertEquals(listOf("SubRemove"), rows("A").map { it.kind })
    }

    @Test fun blockingRoots() = runBlocking {
        assertEquals(listOf("group:g", "sub:c"), OutboxOp.GroupChannelAdd("g", null, "c").blockingRootKeys())
        assertEquals(listOf("group:g"), OutboxOp.GroupRename("g", null, "x").blockingRootKeys())
        assertEquals(listOf("pl:p"), OutboxOp.PlaylistVideoAdd("p", video()).blockingRootKeys())
        assertEquals(listOf("watch:*"), patch("v", 1).blockingRootKeys())
        assertEquals(emptyList<String>(), OutboxOp.WatchClear.blockingRootKeys())
        assertEquals(emptyList<String>(), OutboxOp.SubAdd(chan).blockingRootKeys())
    }

    @Test fun targetKeysAndKinds() {
        assertEquals("gc:g:c", OutboxOp.GroupChannelRemove("g", null, "c").targetKey)
        assertEquals("plv:p:v", OutboxOp.PlaylistVideoRemove("p", "v").targetKey)
        assertEquals("watch:*", OutboxOp.WatchClear.targetKey)
        assertEquals("WatchClear", OutboxOp.WatchClear.kind)
    }

    @Test fun pendingKeys_onlyOwner() = runBlocking {
        enq(OutboxOp.SubAdd(chan)); enq(OutboxOp.SubAdd(chan), "B"); enq(OutboxOp.BookmarkRemove("x"), "B")
        assertEquals(setOf("sub:c"), Outbox.pendingKeys(db, "A"))
    }

    @Test fun payloadRoundTrips() = runBlocking {
        enq(OutboxOp.WatchClear); markSent("WatchClear"); enq(put("v", 7))
        val decoded = rows().map { Outbox.decode(it) }
        assertEquals(OutboxOp.WatchClear, decoded[0])
        assertTrue(decoded[1] is OutboxOp.WatchPut)
    }

    @Test fun corruptPayloadDecodesToNull() {
        val bad = SyncOutbox(owner = "A", kind = "SubAdd", targetKey = "sub:c", payload = "{nope", createdAt = 1L)
        assertNull(Outbox.decode(bad))
        assertNull(Outbox.decode(bad.copy(payload = """{"op":"Unknown"}""")))
    }
}
