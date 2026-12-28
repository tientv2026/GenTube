package com.github.libretube.sync

import com.github.libretube.api.obj.StreamItem
import com.github.libretube.api.obj.WatchHistoryEntry
import com.github.libretube.api.obj.WatchHistoryEntryMetadata
import com.github.libretube.db.AppDatabase
import com.github.libretube.db.obj.PlaylistBookmark
import com.github.libretube.enums.WatchHistoryStatus
import com.github.libretube.helpers.WatchLaterHelper
import com.github.libretube.repo.CachedSyncUserDataRepository
import com.github.libretube.repo.HistoryCursor
import com.github.libretube.repo.UserDataRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy

class FakeHooks : SyncHooks {
    var pokes = 0
    var awaits = 0
    val wipes = mutableListOf<String>()
    override fun poke() { pokes++ }
    override suspend fun awaitInitialPull(session: SyncSession) { awaits++ }
    override suspend fun wipeOwner(owner: String) { wipes += owner }
}

/** `remote` giả: mọi hàm ném (và đếm), trừ khi bật [succeed]. */
class FakeRemote {
    var calls = 0
    var succeed = false
    val repo: UserDataRepository = Proxy.newProxyInstance(
        UserDataRepository::class.java.classLoader, arrayOf(UserDataRepository::class.java)
    ) { _, method, _ ->
        calls++
        if (!succeed) throw IllegalStateException("network touched: ${method.name}")
        Unit
    } as UserDataRepository
}

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [35])
class CachedSyncRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var hooks: FakeHooks
    private lateinit var remote: FakeRemote
    private var clock = 1000L

    @Before fun setUp() {
        db = SyncTestDb.create(); hooks = FakeHooks(); remote = FakeRemote(); clock = 1000L
        ClearedWatchHistory.reset()
    }
    @After fun tearDown() { db.close(); ClearedWatchHistory.reset() }

    private fun repo(owner: String = "A") = CachedSyncUserDataRepository(
        SyncSession(owner, "http://x", "tok"), hooks, db, remote.repo, now = { clock }
    )

    private fun stream(id: String, uploaded: Long = 5L) = StreamItem(
        url = "/watch?v=$id", title = "T$id", thumbnail = "th$id", duration = 60L,
        uploaderUrl = "/channel/UC1", uploaderName = "Up", uploaded = uploaded, uploaderVerified = false
    )
    private fun entry(id: String, added: Long, finished: Boolean = false, pos: Long? = null) =
        WatchHistoryEntry(WatchHistoryEntryMetadata(id, added, finished, pos), stream(id))

    @Test fun readsAndWritesNeverTouchNetwork() = runBlocking {
        val r = repo()
        assertFalse(r.isSubscribed("x")!!)
        r.subscribe("c1", "Chan", null, false)
        r.submitSubscriptionChannelInfosChanged(r.getSubscriptions())
        r.getSubscriptionChannelIds()
        val pid = r.createPlaylist("P")!!
        r.addToPlaylist(pid, stream("v1"))
        r.getPlaylists(); r.getPlaylist(pid)
        r.renamePlaylist(pid, "P2"); r.changePlaylistDescription(pid, "d")
        r.removeFromPlaylist(pid, "v1", 0)
        r.deletePlaylist(pid)
        val gid = r.createSubscriptionGroup("G")
        r.addToSubscriptionGroup(gid, "c1"); r.getSubscriptionGroup(gid); r.getSubscriptionGroups()
        r.removeFromSubscriptionGroup(gid, "c1"); r.renameSubscriptionGroup(gid, "G2")
        r.deleteSubscriptionGroup(gid)
        r.addToWatchHistory(entry("v1", 10))
        r.updateWatchHistoryEntry(WatchHistoryEntryMetadata("v1", 11, false, 5L))
        r.getWatchHistory(10, null, WatchHistoryStatus.ALL); r.getFromWatchHistory("v1")
        r.removeFromWatchHistory("v1"); r.clearWatchHistory()
        r.createPlaylistBookmark(PlaylistBookmark("bp", "B")); r.getPlaylistBookmarks()
        r.getPlaylistBookmark("bp"); r.deletePlaylistBookmark("bp")
        r.unsubscribe("c1")
        assertEquals(0, remote.calls)
        assertTrue(r.requiresLogin)
    }

    @Test fun subscribe_writesCopyOutboxAndPokes() = runBlocking {
        val r = repo()
        r.subscribe("c1", "Chan", "av", true)
        assertTrue(r.isSubscribed("c1")!!)
        assertEquals(1, db.syncDao().outboxCount("A"))
        assertEquals(1, hooks.pokes)
        val s = r.getSubscriptions().single()
        assertEquals("c1", s.url); assertEquals("Chan", s.name); assertTrue(s.verified)
    }

    @Test fun createPlaylist_clientIdListedFirstByAge() = runBlocking {
        val r = repo()
        clock = 1000L; val id1 = r.createPlaylist("Xem sau")!!
        clock = 2000L; val id2 = r.createPlaylist("B")!!
        assertEquals(listOf(id1, id2), r.getPlaylists().map { it.id })
        assertEquals(2, db.syncDao().outboxCount("A"))
    }

    @Test fun openingWatchLater_readsOnly_createsNothing() = runBlocking {
        val r = repo()
        val id = WatchLaterHelper.findIdIn { r.getPlaylists() }
        assertNull(id)
        assertEquals(0, db.syncDao().outboxCount("A"))
        assertTrue(db.syncDao().playlists("A").isEmpty())
    }

    @Test fun openingWatchLater_findsExistingWithoutNewWrites() = runBlocking {
        val r = repo()
        val created = r.createPlaylist("Xem sau")!!
        val before = db.syncDao().outboxCount("A")
        assertEquals(created, WatchLaterHelper.findIdIn { r.getPlaylists() })
        assertEquals(before, db.syncDao().outboxCount("A"))
    }

    @Test fun savingFirstVideo_stillCreatesWatchLaterOnce() = runBlocking {
        val r = repo()
        val list = suspend { r.getPlaylists() }
        val create = suspend { r.createPlaylist("Xem sau") }
        val id = WatchLaterHelper.getOrCreateIn(list, create)!!
        assertEquals(1, db.syncDao().outboxCount("A"))
        assertEquals(1, db.syncDao().playlists("A").size)
        assertEquals(id, WatchLaterHelper.getOrCreateIn(list, create))
        assertEquals(1, db.syncDao().outboxCount("A"))
    }

    @Test fun addToPlaylist_dedupesKeepsOrder() = runBlocking {
        val r = repo()
        val pid = r.createPlaylist("P")!!
        assertTrue(r.addToPlaylist(pid, stream("a"), stream("b")))
        assertTrue(r.addToPlaylist(pid, stream("b"), stream("c")))
        val p = r.getPlaylist(pid)
        assertEquals(listOf("a", "b", "c"), p.relatedStreams.map { it.url })
        assertEquals(3, p.videos)
        assertEquals(3L, r.getPlaylists().single().videos)
        // 1 tạo + 3 thêm video (b trùng không xếp thêm)
        assertEquals(4, db.syncDao().outboxCount("A"))
    }

    @Test fun addToPlaylist_existingVideoKeepsItsPosition() = runBlocking {
        val r = repo()
        val pid = r.createPlaylist("P")!!
        r.addToPlaylist(pid, stream("a"), stream("b"))
        r.addToPlaylist(pid, stream("a"), stream("c"))
        assertEquals(listOf("a", "b", "c"), r.getPlaylist(pid).relatedStreams.map { it.url })
    }

    @Test fun getPlaylist_missingThrows() = runBlocking {
        try { repo().getPlaylist("nope"); fail("phải ném") } catch (e: Exception) {
            assertEquals(0, remote.calls)
        }
        Unit
    }

    @Test fun playlistRenameDescribeDelete() = runBlocking {
        val r = repo()
        assertFalse(r.renamePlaylist("nope", "x"))
        val pid = r.createPlaylist("P")!!
        assertTrue(r.renamePlaylist(pid, "P2"))
        assertTrue(r.changePlaylistDescription(pid, "desc"))
        val p = r.getPlaylist(pid)
        assertEquals("P2", p.name); assertEquals("desc", p.description)
        r.addToPlaylist(pid, stream("a"))
        assertTrue(r.removeFromPlaylist(pid, "a", 0))
        assertEquals(0, r.getPlaylist(pid).videos)
        assertTrue(r.deletePlaylist(pid))
        assertTrue(r.getPlaylists().isEmpty())
        assertTrue(db.syncDao().playlistVideos("A", pid).isEmpty())
    }

    @Test fun playlistThumbnailFallsBackToFirstVideo() = runBlocking {
        val r = repo()
        val pid = r.createPlaylist("P")!!
        assertNull(r.getPlaylists().single().thumbnail)
        r.addToPlaylist(pid, stream("a"), stream("b"))
        assertEquals("tha", r.getPlaylists().single().thumbnail)
    }

    @Test fun groups_useStableLocalId() = runBlocking {
        val r = repo()
        val id = r.createSubscriptionGroup("Nhạc")
        r.renameSubscriptionGroup(id, "Nhạc 2")
        val g = r.getSubscriptionGroups().single()
        assertEquals(id, g.id); assertEquals("Nhạc 2", g.name)
        assertEquals(id, r.getSubscriptionGroup(id).id)
        val id2 = r.createSubscriptionGroup("B")
        assertEquals(listOf(id, id2), r.getSubscriptionGroups().map { it.id })
        try { r.getSubscriptionGroup("nope"); fail("phải ném") } catch (_: Exception) {}
        Unit
    }

    @Test fun groupChannels_addRemove() = runBlocking {
        val r = repo()
        r.subscribe("c1", "C", null, false)
        val id = r.createSubscriptionGroup("G")
        r.addToSubscriptionGroup(id, "c1")
        assertEquals(listOf("c1"), r.getSubscriptionGroup(id).channels)
        r.removeFromSubscriptionGroup(id, "c1")
        assertTrue(r.getSubscriptionGroup(id).channels.isEmpty())
        r.addToSubscriptionGroup(id, "c1")
        r.deleteSubscriptionGroup(id)
        assertTrue(r.getSubscriptionGroups().isEmpty())
        assertTrue(db.syncDao().groupChannels("A").isEmpty())
    }

    @Test fun unsubscribe_removesChannelFromGroups() = runBlocking {
        val r = repo()
        r.subscribe("c1", "C", null, false)
        val id = r.createSubscriptionGroup("G")
        r.addToSubscriptionGroup(id, "c1")
        r.unsubscribe("c1")
        assertFalse(r.isSubscribed("c1")!!)
        assertTrue(r.getSubscriptionGroup(id).channels.isEmpty())
        assertTrue(r.getSubscriptionChannelIds().isEmpty())
    }

    @Test fun submitChannelInfos_updatesCopyWithoutOutbox() = runBlocking {
        val r = repo()
        r.subscribe("c1", "Old", null, false)
        val before = db.syncDao().outboxCount("A")
        r.submitSubscriptionChannelInfosChanged(
            listOf(
                com.github.libretube.api.obj.Subscription("c1", "New", "av", true),
                com.github.libretube.api.obj.Subscription("ghost", "G", null, false)
            )
        )
        val s = r.getSubscriptions().single()
        assertEquals("New", s.name); assertEquals("av", s.avatar); assertTrue(s.verified)
        assertEquals(before, db.syncDao().outboxCount("A"))
    }

    @Test fun historyKeysetPagingHasNoDuplicatesWhenRowInserted() = runBlocking {
        val r = repo()
        for (i in 1..5) r.addToWatchHistory(entry("v$i", i * 10L))
        val seen = mutableListOf<String>()
        val (p1, c1) = r.getWatchHistory(2, null, WatchHistoryStatus.ALL)
        seen += p1.map { it.metadata.videoId }
        assertTrue(c1 is HistoryCursor)
        r.addToWatchHistory(entry("new", 999L))
        val (p2, c2) = r.getWatchHistory(2, c1, WatchHistoryStatus.ALL)
        seen += p2.map { it.metadata.videoId }
        val (p3, c3) = r.getWatchHistory(2, c2, WatchHistoryStatus.ALL)
        seen += p3.map { it.metadata.videoId }
        assertEquals(listOf("v5", "v4", "v3", "v2", "v1"), seen)
        assertNull(c3)
    }

    @Test fun history_filtersFinished() = runBlocking {
        val r = repo()
        r.addToWatchHistory(entry("w", 10, finished = false))
        r.addToWatchHistory(entry("f", 20, finished = true))
        assertEquals(listOf("w"), r.getWatchHistory(10, null, WatchHistoryStatus.CONTINUE_WATCHING).first.map { it.metadata.videoId })
        assertEquals(listOf("f"), r.getWatchHistory(10, null, WatchHistoryStatus.FINISHED).first.map { it.metadata.videoId })
        assertEquals(2, r.getWatchHistory(10, null, WatchHistoryStatus.ALL).first.size)
    }

    @Test fun positionReadableWithoutVideoMetadata() = runBlocking {
        val r = repo()
        r.updateWatchHistoryEntry(WatchHistoryEntryMetadata("v", 5L, false, 42_000L))
        assertEquals(42_000L, r.getFromWatchHistory("v")!!.metadata.positionMillis)
        assertTrue(r.getWatchHistory(10, null, WatchHistoryStatus.ALL).first.isEmpty())
        assertEquals(1, db.syncDao().outboxCount("A"))
    }

    @Test fun watchHistory_updateRemoveClear() = runBlocking {
        val r = repo()
        r.addToWatchHistory(entry("v", 10))
        r.updateWatchHistoryEntry(WatchHistoryEntryMetadata("v", 20, true, 7L))
        val e = r.getFromWatchHistory("v")!!
        assertEquals(20L, e.metadata.addedDate); assertTrue(e.metadata.finished)
        assertEquals("Tv", e.video.title)
        r.removeFromWatchHistory("v")
        assertNull(r.getFromWatchHistory("v"))
        r.addToWatchHistory(entry("a", 1)); r.clearWatchHistory()
        assertTrue(r.getWatchHistory(10, null, WatchHistoryStatus.ALL).first.isEmpty())
    }

    @Test fun markAsWatchedWithNegativeAddedDate_keepsHistoryOrder() = runBlocking {
        val r = repo()
        r.addToWatchHistory(entry("old", 5))
        r.addToWatchHistory(entry("v", 500))
        r.updateWatchHistoryEntry(WatchHistoryEntryMetadata("v", -1L, true, 9_000L))
        val e = r.getFromWatchHistory("v")!!
        assertEquals(500L, e.metadata.addedDate)
        assertEquals(9_000L, e.metadata.positionMillis); assertTrue(e.metadata.finished)
        assertEquals(listOf("v", "old"), r.getWatchHistory(10, null, WatchHistoryStatus.ALL).first.map { it.metadata.videoId })
        val ops = db.syncDao().outbox("A").mapNotNull { Outbox.decode(it) }
        val dates = ops.map {
            when (it) {
                is OutboxOp.WatchPut -> it.item.metadata.addedDate
                is OutboxOp.WatchPatch -> it.item.addedDate
                else -> error("unexpected")
            }
        }
        assertEquals(listOf(5L, 500L), dates)
    }

    @Test fun positionOnlyRowWithNegativeAddedDate_usesNow() = runBlocking {
        val r = repo()
        clock = 7777L
        r.updateWatchHistoryEntry(WatchHistoryEntryMetadata("v", -1L, false, 42L))
        assertEquals(7777L, r.getFromWatchHistory("v")!!.metadata.addedDate)
        assertEquals(7777L, (Outbox.decode(db.syncDao().outbox("A").single()) as OutboxOp.WatchPatch).item.addedDate)
    }

    /** L2: có "v" trong lịch sử (vị trí 30 s), xoá hết lịch sử bằng một kho riêng. */
    private suspend fun historyWithVThenCleared() {
        val clearer = repo()
        clearer.addToWatchHistory(entry("v", 10))
        clearer.updateWatchHistoryEntry(WatchHistoryEntryMetadata("v", 20, false, 30_000L))
        clearer.clearWatchHistory()
    }

    private suspend fun decodedOutbox() = db.syncDao().outbox("A").mapNotNull { Outbox.decode(it) }

    @Test fun clearThenRoutinePositionSave_doesNotReAddOrEnqueue() = runBlocking {
        historyWithVThenCleared()
        repo().updateWatchHistoryEntry(WatchHistoryEntryMetadata("v", 999, false, 30_000L))
        assertNull(db.syncDao().watch("A", "v"))
        assertEquals(listOf<OutboxOp>(OutboxOp.WatchClear), decodedOutbox())
        // Lưu lại ngay ngưỡng 5 s cũng vẫn là lưu thường lệ
        repo().updateWatchHistoryEntry(WatchHistoryEntryMetadata("v", 999, false, 35_000L))
        repo().updateWatchHistoryEntry(WatchHistoryEntryMetadata("v", 999, false, null))
        assertNull(db.syncDao().watch("A", "v"))
        assertEquals(listOf<OutboxOp>(OutboxOp.WatchClear), decodedOutbox())
    }

    @Test fun clearThenPlayedOn_reAddsWithTitleAsWatchPut() = runBlocking {
        historyWithVThenCleared()
        clock = 5555L
        repo().updateWatchHistoryEntry(WatchHistoryEntryMetadata("v", 999, false, 90_000L))
        val row = db.syncDao().watch("A", "v")!!
        assertEquals("Tv", row.title)
        assertEquals(90_000L, row.positionMillis)
        assertEquals(5555L, row.addedDate)
        assertEquals(listOf("v"), repo().getWatchHistory(10, null, WatchHistoryStatus.ALL).first.map { it.metadata.videoId })
        val last = decodedOutbox().last() as OutboxOp.WatchPut
        assertEquals("Tv", last.item.video.title)
        assertEquals("v", last.item.video.id)
        assertEquals(5555L, last.item.metadata.addedDate)
        assertEquals(90_000, last.item.metadata.positionMillis)
        // Ảnh chụp đã dùng: lần lưu sau là cập nhật bình thường
        repo().updateWatchHistoryEntry(WatchHistoryEntryMetadata("v", 6000, false, 95_000L))
        assertEquals(95_000L, db.syncDao().watch("A", "v")!!.positionMillis)
        // WatchPatch gộp vào WatchPut chưa gửi (luật 2)
        assertEquals(95_000, (decodedOutbox().last() as OutboxOp.WatchPut).item.metadata.positionMillis)
    }

    @Test fun clearThenNewPlayback_reAdds() = runBlocking {
        historyWithVThenCleared()
        repo().addToWatchHistory(entry("v", 50))
        assertEquals(listOf("v"), repo().getWatchHistory(10, null, WatchHistoryStatus.ALL).first.map { it.metadata.videoId })
        // Phát lại rồi lưu vị trí cũ: không còn bị chặn
        repo().updateWatchHistoryEntry(WatchHistoryEntryMetadata("v", 60, false, 30_000L))
        assertEquals(30_000L, db.syncDao().watch("A", "v")!!.positionMillis)
        assertEquals(30_000, (decodedOutbox().last() as OutboxOp.WatchPut).item.metadata.positionMillis)
    }

    @Test fun clearThenSaveForVideoNeverInHistory_keepsPositionOnlyRow() = runBlocking {
        historyWithVThenCleared()
        repo().updateWatchHistoryEntry(WatchHistoryEntryMetadata("other", 5L, false, 1_000L))
        assertEquals(1_000L, db.syncDao().watch("A", "other")!!.positionMillis)
        assertTrue(decodedOutbox().last() is OutboxOp.WatchPatch)
    }

    @Test fun bookmarks_roundTrip() = runBlocking {
        val r = repo()
        r.createPlaylistBookmark(PlaylistBookmark("bp", "B", "th", "Up", "/channel/UC1", null, 3))
        assertEquals("B", r.getPlaylistBookmark("bp")!!.playlistName)
        assertEquals(1, r.getPlaylistBookmarks().size)
        r.deletePlaylistBookmark("bp")
        assertNull(r.getPlaylistBookmark("bp"))
        assertTrue(r.getPlaylistBookmarks().isEmpty())
    }

    @Test fun ownerIsolation_readsOnlyOwnRows() = runBlocking {
        val a = repo("A"); val b = repo("B")
        a.subscribe("c1", "C", null, false)
        a.createPlaylist("P"); a.addToWatchHistory(entry("v", 1))
        a.createSubscriptionGroup("G")
        a.createPlaylistBookmark(PlaylistBookmark("bp", "B"))
        assertTrue(b.getSubscriptions().isEmpty()); assertFalse(b.isSubscribed("c1")!!)
        assertTrue(b.getPlaylists().isEmpty())
        assertTrue(b.getWatchHistory(10, null, WatchHistoryStatus.ALL).first.isEmpty())
        assertNull(b.getFromWatchHistory("v"))
        assertTrue(b.getSubscriptionGroups().isEmpty())
        assertTrue(b.getPlaylistBookmarks().isEmpty())
    }

    @Test fun listReadsAwaitInitialPull() = runBlocking {
        val r = repo()
        r.isSubscribed("x")
        assertEquals(0, hooks.awaits)
        r.getSubscriptions()
        assertEquals(1, hooks.awaits)
    }

    @Test fun deleteAccount_wipesOnlyAfterRemoteSucceeds() = runBlocking {
        val r = repo()
        try { r.deleteAccount("pw"); fail("phải ném") } catch (_: Exception) {}
        assertTrue(hooks.wipes.isEmpty())
        remote.succeed = true
        r.deleteAccount("pw")
        assertEquals(listOf("A"), hooks.wipes)
    }

    @Test fun accountFunctions_delegateToRemote() = runBlocking {
        remote.succeed = true
        val r = repo()
        r.login("u", "p"); r.register("u", "p")
        assertEquals(2, remote.calls)
    }

    /** F1: video vẫn đang phát lúc xoá: lưu thường lệ sau đó (vị trí đã tiến xa lần lưu cuối) vẫn bị bỏ qua. */
    private suspend fun playingAt60sThenClearedAfter(elapsedMs: Long, savePos: Long = 60_000L) {
        val clearer = repo()
        clearer.addToWatchHistory(entry("v", 10))
        clock = 20L
        clearer.updateWatchHistoryEntry(WatchHistoryEntryMetadata("v", 20, false, savePos))
        clock = 20L + elapsedMs
        clearer.clearWatchHistory()
    }

    @Test fun clearWhilePlaying_saveWithinElapsedBound_staysHidden() = runBlocking {
        playingAt60sThenClearedAfter(20_000)
        repo().updateWatchHistoryEntry(WatchHistoryEntryMetadata("v", 999, false, 80_000L))
        assertNull(db.syncDao().watch("A", "v"))
        assertEquals(listOf<OutboxOp>(OutboxOp.WatchClear), decodedOutbox())
    }

    @Test fun clearWhilePlaying_saveBeyondElapsedBound_reAdds() = runBlocking {
        playingAt60sThenClearedAfter(40_000)
        val bound = 60_000L + 40_000L * 2 + 5_000L
        repo().updateWatchHistoryEntry(WatchHistoryEntryMetadata("v", 999, false, bound))
        assertNull(db.syncDao().watch("A", "v"))
        repo().updateWatchHistoryEntry(WatchHistoryEntryMetadata("v", 999, false, bound + 1))
        assertEquals("Tv", db.syncDao().watch("A", "v")!!.title)
        assertTrue(decodedOutbox().last() is OutboxOp.WatchPut)
    }

    @Test fun clearWhileMarkedWatched_maxPositionDoesNotOverflow() = runBlocking {
        playingAt60sThenClearedAfter(20_000, savePos = Long.MAX_VALUE)
        repo().updateWatchHistoryEntry(WatchHistoryEntryMetadata("v", 999, false, 70_000L))
        repo().updateWatchHistoryEntry(WatchHistoryEntryMetadata("v", 999, false, Long.MAX_VALUE))
        assertNull(db.syncDao().watch("A", "v"))
        assertEquals(listOf<OutboxOp>(OutboxOp.WatchClear), decodedOutbox())
    }

    /** F2: bỏ MỘT video khỏi lịch sử rồi lưu thường lệ không được tạo dòng trần / thay WatchRemove. */
    @Test fun removeOneThenRoutineSave_keepsRemoveAndAddsNothing() = runBlocking {
        val r = repo()
        r.addToWatchHistory(entry("v", 10))
        clock = 20L
        r.updateWatchHistoryEntry(WatchHistoryEntryMetadata("v", 20, false, 30_000L))
        clock = 5_020L
        r.removeFromWatchHistory("v")
        repo().updateWatchHistoryEntry(WatchHistoryEntryMetadata("v", 999, false, 40_000L))
        assertNull(db.syncDao().watch("A", "v"))
        assertEquals(listOf<OutboxOp>(OutboxOp.WatchRemove("v")), decodedOutbox())
    }
}
