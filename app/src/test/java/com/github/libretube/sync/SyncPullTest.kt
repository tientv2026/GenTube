package com.github.libretube.sync

import com.github.libretube.api.ltsync.obj.Channel
import com.github.libretube.api.ltsync.obj.CreateVideo
import com.github.libretube.api.ltsync.obj.ExtendedPlaylist
import com.github.libretube.api.ltsync.obj.ExtendedPublicPlaylist
import com.github.libretube.api.ltsync.obj.ExtendedWatchHistoryItem
import com.github.libretube.api.ltsync.obj.WatchHistoryItem
import com.github.libretube.api.ltsync.obj.WatchedState
import com.github.libretube.db.AppDatabase
import com.github.libretube.db.obj.SyncBookmark
import com.github.libretube.db.obj.SyncGroup
import com.github.libretube.db.obj.SyncGroupChannel
import com.github.libretube.db.obj.SyncPlaylist
import com.github.libretube.db.obj.SyncPlaylistVideo
import com.github.libretube.db.obj.SyncSubscription
import com.github.libretube.db.obj.SyncWatch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [35])
class SyncPullTest {
    private lateinit var db: AppDatabase
    private lateinit var api: FakeSyncApi
    private var t = 5_000_000L
    private lateinit var pull: SyncPull
    private val o = "A"

    @Before fun setUp() {
        db = SyncTestDb.create()
        api = FakeSyncApi()
        pull = SyncPull(db, api) { t }
    }

    @After fun tearDown() { db.close() }

    private val dao get() = db.syncDao()
    private fun chan(id: String, name: String = id) = Channel(id = id, name = name, verified = false)
    private fun video(id: String) = CreateVideo(10, id, "th-$id", "T-$id", 1L, chan("up"))
    private suspend fun enq(op: OutboxOp) = Outbox.enqueue(db, o, op, t)
    private suspend fun run(manual: Boolean = false) = pull.run(o, manual)
    private fun pullCalls(name: String) = api.calls.filter { it.startsWith("$name(") }

    private suspend fun localSub(vararg ids: String) =
        dao.upsertSubscriptions(ids.map { SyncSubscription(o, it, "old-$it", null, false) })

    private suspend fun subIds() = dao.subscriptions(o).map { it.channelId }.sorted()

    private fun watchItem(id: String, added: Long) = ExtendedWatchHistoryItem(
        WatchHistoryItem(added, WatchedState.Watching, 1000), video(id)
    )

    // ---- đăng ký
    @Test fun unsubscribedElsewhere_disappearsUnlessPending() = runBlocking {
        localSub("a", "b")
        api.subs["a"] = chan("a", "A-new")
        assertEquals(SyncResult.DONE, run())
        assertEquals(listOf("a"), subIds())
        assertEquals("A-new", dao.subscription(o, "a")!!.name)
        // có lệnh đăng ký b đang chờ → b ở lại
        localSub("b")
        enq(OutboxOp.SubAdd(chan("b")))
        run()
        assertEquals(listOf("a", "b"), subIds())
    }

    @Test fun pendingUnsubscribeStaysGone() = runBlocking {
        api.subs["a"] = chan("a")
        enq(OutboxOp.SubRemove("a"))
        run()
        assertEquals(emptyList<String>(), subIds())
    }

    // ---- nhóm
    @Test fun groups_localIdStableAcrossServerRename() = runBlocking {
        dao.upsertGroups(listOf(SyncGroup(o, "L", "srv-1", "Old", 3)))
        api.groups["srv-1"] = FakeGroup("New")
        run()
        val g = dao.groups(o).single()
        assertEquals("L", g.localId)
        assertEquals("New", g.title)
        assertEquals(3, g.position)
        // đổi tên đang chờ → giữ tên máy
        dao.upsertGroups(listOf(g.copy(title = "Mine")))
        enq(OutboxOp.GroupRename("L", "srv-1", "Mine"))
        run()
        assertEquals("Mine", dao.group(o, "L")!!.title)
    }

    @Test fun groups_newServerGroupGetsLocalId_goneServerGroupRemoved() = runBlocking {
        dao.upsertGroups(
            listOf(
                SyncGroup(o, "L1", "srv-1", "Gone", 0),
                SyncGroup(o, "L2", null, "NoServerYet", 1)
            )
        )
        dao.upsertGroupChannels(listOf(SyncGroupChannel(o, "L1", "a")))
        api.groups["srv-9"] = FakeGroup("Fresh")
        run()
        val groups = dao.groups(o)
        assertEquals(setOf("L2", groups.first { it.serverId == "srv-9" }.localId), groups.map { it.localId }.toSet())
        assertNull(dao.group(o, "L1"))
        assertTrue(dao.groupChannels(o).isEmpty())
        val fresh = groups.first { it.serverId == "srv-9" }
        assertEquals("Fresh", fresh.title)
        assertEquals(2, fresh.position)
        assertNotNull(fresh.localId.takeIf { it.length >= 32 })
    }

    @Test fun groups_pendingCreateKept_pendingDeleteNotRevived() = runBlocking {
        dao.upsertGroups(listOf(SyncGroup(o, "NEW", null, "Pending", 0)))
        enq(OutboxOp.GroupCreate("NEW", "Pending"))
        // nhóm đã xoá ở máy, lệnh xoá còn chờ; máy chủ vẫn có
        api.groups["srv-3"] = FakeGroup("Deleted here")
        enq(OutboxOp.GroupDelete("DEL", "srv-3"))
        run()
        val groups = dao.groups(o)
        assertEquals(listOf("NEW"), groups.map { it.localId })
    }

    @Test fun groupMembers_respectPendingPairs() = runBlocking {
        api.subs["a"] = chan("a"); api.subs["c"] = chan("c")
        api.groups["srv-1"] = FakeGroup("G", mutableListOf("a", "c"))
        localSub("a", "b", "c")
        dao.upsertGroups(listOf(SyncGroup(o, "L", "srv-1", "G", 0)))
        dao.upsertGroupChannels(listOf(SyncGroupChannel(o, "L", "b"), SyncGroupChannel(o, "L", "d")))
        enq(OutboxOp.GroupChannelAdd("L", "srv-1", "b")) // b chờ thêm → giữ
        enq(OutboxOp.GroupChannelRemove("L", "srv-1", "a")) // a chờ bỏ → không nhận lại
        run()
        // d (máy có, máy chủ không, không chờ) bị bỏ; c theo máy chủ
        assertEquals(listOf("b", "c"), dao.groupChannels(o).map { it.channelId }.sorted())
    }

    // ---- playlist
    private fun serverPlaylist(id: String, title: String, vararg vids: String) {
        api.playlists[id] = FakePlaylist(title, "d", null, vids.map { video(it) }.toMutableList())
    }

    @Test fun playlistDetail_fetchedOnlyWhenChangedOrManual() = runBlocking {
        serverPlaylist("p1", "P", "a")
        run()
        assertEquals(1, pullCalls("getPlaylist").size)
        assertTrue(dao.playlist(o, "p1")!!.detailFetched)
        api.calls.clear()
        run()
        assertEquals(0, pullCalls("getPlaylist").size)
        api.playlists["p1"]!!.videos += video("b")
        api.calls.clear()
        run()
        assertEquals(1, pullCalls("getPlaylist").size)
        assertEquals(listOf("a", "b"), dao.playlistVideos(o, "p1").map { it.videoId })
        api.calls.clear()
        run(manual = true)
        assertEquals(1, pullCalls("getPlaylist").size)
    }

    @Test fun playlistOrder_keepsLocalPositions_appendsNew() = runBlocking {
        dao.upsertPlaylists(listOf(SyncPlaylist(o, "p1", "P", "d", null, 2, true)))
        dao.upsertPlaylistVideos(
            listOf(
                video("c").toSyncPlaylistVideo(o, "p1", 0),
                video("a").toSyncPlaylistVideo(o, "p1", 1),
                video("x").toSyncPlaylistVideo(o, "p1", 2)
            )
        )
        serverPlaylist("p1", "P", "a", "c", "d")
        run(manual = true)
        assertEquals(listOf("c", "a", "d"), dao.playlistVideos(o, "p1").map { it.videoId })
        assertEquals(3L, dao.playlist(o, "p1")!!.videoCount)
    }

    @Test fun playlist_pendingCreateKept_pendingMetaKeepsTitle() = runBlocking {
        dao.upsertPlaylists(
            listOf(
                SyncPlaylist(o, "mine", "Mine", "", null, 0, false),
                SyncPlaylist(o, "p2", "Local title", "", null, 0, true),
                SyncPlaylist(o, "gone", "Gone", "", null, 0, true)
            )
        )
        enq(OutboxOp.PlaylistCreate("mine", "Mine", ""))
        enq(OutboxOp.PlaylistUpdate("p2", "Local title", ""))
        serverPlaylist("p2", "Server title", "a", "b", "c")
        serverPlaylist("p3", "Deleted here")
        enq(OutboxOp.PlaylistDelete("p3"))
        run()
        val ids = dao.playlists(o).map { it.id }
        assertEquals(listOf("mine", "p2"), ids)
        val p2 = dao.playlist(o, "p2")!!
        assertEquals("Local title", p2.title)
        assertEquals(3L, p2.videoCount)
    }

    @Test fun playlistDetail_pendingVideoPairKept_missingRemoved() = runBlocking {
        dao.upsertPlaylists(listOf(SyncPlaylist(o, "p1", "P", "", null, 3, true)))
        dao.upsertPlaylistVideos(
            listOf(
                video("pend").toSyncPlaylistVideo(o, "p1", 0),
                video("old").toSyncPlaylistVideo(o, "p1", 1)
            )
        )
        enq(OutboxOp.PlaylistVideoAdd("p1", video("pend")))
        serverPlaylist("p1", "P", "s")
        run(manual = true)
        assertEquals(listOf("pend", "s"), dao.playlistVideos(o, "p1").map { it.videoId })
    }

    // ---- lịch sử
    @Test fun historyInitialPullTenPagesOf50() = runBlocking {
        for (i in 1..600) api.watch["v$i"] = watchItem("v$i", i.toLong())
        run()
        assertEquals(500, dao.historyCount(o))
        assertEquals((1..10).map { "getWatchHistory($it,50)" }, pullCalls("getWatchHistory"))
        api.calls.clear()
        run()
        assertEquals(listOf("getWatchHistory(1,50)"), pullCalls("getWatchHistory"))
    }

    @Test fun historyStopsOnShortPage() = runBlocking {
        for (i in 1..70) api.watch["v$i"] = watchItem("v$i", i.toLong())
        run()
        assertEquals(listOf("getWatchHistory(1,50)", "getWatchHistory(2,50)"), pullCalls("getWatchHistory"))
        assertEquals(70, dao.historyCount(o))
    }

    @Test fun historyNeverDeletesLocal_skipsWhileClearPending_keepsPendingVideo() = runBlocking {
        dao.upsertWatch(
            listOf(
                SyncWatch(o, "local", "T", null, null, null, null, null, null, false, 1L, 7L, false),
                SyncWatch(o, "pend", "T", null, null, null, null, null, null, false, 2L, 99L, false)
            )
        )
        api.watch["pend"] = watchItem("pend", 5L)
        api.watch["other"] = watchItem("other", 6L)
        enq(OutboxOp.WatchPatch("pend", WatchHistoryItem(2L, WatchedState.Watching, 99)))
        run()
        assertNotNull(dao.watch(o, "local")) // không bao giờ xoá
        assertEquals(99L, dao.watch(o, "pend")!!.positionMillis) // đang chờ → giữ bản máy
        assertNotNull(dao.watch(o, "other"))
        // WatchClear đang chờ → bỏ cả bước
        enq(OutboxOp.WatchClear)
        api.watch["more"] = watchItem("more", 9L)
        api.calls.clear()
        run()
        assertEquals(0, pullCalls("getWatchHistory").size)
        assertNull(dao.watch(o, "more"))
    }

    // ---- đánh dấu
    @Test fun bookmarks_replaceExceptPending() = runBlocking {
        fun bm(id: String, title: String) =
            ExtendedPublicPlaylist(ExtendedPlaylist("d", id, title, null, 4), chan("up", "Up"))
        fun local(id: String, title: String) = SyncBookmark(o, id, title, null, "Up", "up", null, 4)
        dao.upsertBookmarks(listOf(local("bm1", "Mine"), local("bm2", "Old"), local("bm4", "Gone")))
        enq(OutboxOp.BookmarkAdd(bm("bm1", "Mine")))
        enq(OutboxOp.BookmarkRemove("bm5"))
        api.bookmarks["bm2"] = bm("bm2", "New")
        api.bookmarks["bm3"] = bm("bm3", "Three")
        api.bookmarks["bm5"] = bm("bm5", "Removed here")
        run()
        val rows = dao.bookmarks(o).associateBy { it.playlistId }
        assertEquals(setOf("bm1", "bm2", "bm3"), rows.keys)
        assertEquals("Mine", rows["bm1"]!!.playlistName)
        assertEquals("New", rows["bm2"]!!.playlistName)
        assertEquals("up", rows["bm3"]!!.uploaderUrl)
        assertEquals(4, rows["bm3"]!!.videos)
    }

    // ---- trạng thái
    @Test fun success_setsLastPullAt_resetsOfflineFailures() = runBlocking {
        dao.upsertState(com.github.libretube.db.obj.SyncState(o, offlineFailures = 3))
        run()
        val s = dao.state(o)!!
        assertEquals(t, s.lastPullAt)
        assertEquals(0, s.offlineFailures)
    }

    @Test fun offline_returnsOffline_copyUntouched() = runBlocking {
        localSub("a")
        api.down = true
        assertEquals(SyncResult.OFFLINE, run())
        assertEquals(listOf("a"), subIds())
        assertNull(dao.state(o)?.lastPullAt)
    }

    @Test fun offlineMidway_keepsAppliedSteps() = runBlocking {
        localSub("a", "b")
        api.subs["a"] = chan("a")
        api.failNext("getPlaylists", 0)
        assertEquals(SyncResult.OFFLINE, run())
        assertEquals(listOf("a"), subIds()) // bước đã áp giữ nguyên
        assertNull(dao.state(o)?.lastPullAt)
    }

    @Test fun unauthorized_setsNeedsLogin() = runBlocking {
        api.unauthorized = true
        assertEquals(SyncResult.AUTH, run())
        assertTrue(dao.state(o)!!.needsLogin)
        assertFalse(dao.state(o)!!.lastPullAt != null)
    }

    // ---- vòng sửa cuối
    // F1: tài khoản bị xoá ở máy khác (404 "account doesn't exist") = cần đăng nhập lại
    @Test fun accountDeletedElsewhere_setsNeedsLogin() = runBlocking {
        localSub("a")
        api.accountDeleted = true
        assertEquals(SyncResult.AUTH, run())
        assertTrue(dao.state(o)!!.needsLogin)
        assertNull(dao.state(o)!!.lastPullAt)
        assertEquals(listOf("a"), subIds()) // bản sao còn nguyên
    }

    // F2: 502/503/504 từ proxy = máy chủ tắt → OFFLINE
    @Test fun gatewayError_returnsOffline() = runBlocking {
        api.failNext("getSubscriptions", 502)
        assertEquals(SyncResult.OFFLINE, run())
        assertNull(dao.state(o)?.lastPullAt)
    }

    // F3: một playlist hỏng không được chặn các playlist khác, Đánh dấu và Lịch sử
    private fun bookmarkOnServer(id: String) {
        api.bookmarks[id] = ExtendedPublicPlaylist(ExtendedPlaylist("d", id, "B-$id", null, 4), chan("up", "Up"))
    }

    @Test fun onePlaylistDetailFails_otherPlaylistsBookmarksHistoryStillPulled() = runBlocking {
        serverPlaylist("p1", "Bad", "a")
        serverPlaylist("p2", "Good", "b")
        bookmarkOnServer("bm1")
        api.watch["w1"] = watchItem("w1", 1L)
        api.failNext("getPlaylist", 500) // lần gọi đầu = p1
        assertEquals(SyncResult.DONE, run())
        assertEquals(listOf("b"), dao.playlistVideos(o, "p2").map { it.videoId })
        assertTrue(dao.playlist(o, "p2")!!.detailFetched)
        assertNotNull(dao.playlist(o, "p1")) // vẫn có trong danh sách
        assertFalse(dao.playlist(o, "p1")!!.detailFetched) // chi tiết lấy lại lần sau
        assertEquals(listOf("bm1"), dao.bookmarks(o).map { it.playlistId })
        assertNotNull(dao.watch(o, "w1"))
        val s = dao.state(o)!!
        assertNotNull(s.lastError)
        assertEquals("một playlist hỏng không được giữ lastPullAt = null mãi", t, s.lastPullAt)
        // lần sau: thử lại đúng playlist đó
        api.calls.clear()
        run()
        assertEquals(listOf("getPlaylist(p1)"), pullCalls("getPlaylist"))
        assertEquals(listOf("a"), dao.playlistVideos(o, "p1").map { it.videoId })
        assertNull(dao.state(o)!!.lastError)
    }

    @Test fun playlistDetail404_isSkipped_pullCompletes() = runBlocking {
        serverPlaylist("p1", "Gone", "a")
        serverPlaylist("p2", "Good", "b")
        api.failNext("getPlaylist", 404)
        assertEquals(SyncResult.DONE, run())
        assertEquals(listOf("b"), dao.playlistVideos(o, "p2").map { it.videoId })
        assertEquals(t, dao.state(o)!!.lastPullAt)
        assertNull(dao.state(o)!!.lastError)
    }

    @Test fun stepServerError_laterStepsStillRun_lastErrorSet_notCountedAsPulled() = runBlocking {
        api.subs["c"] = chan("c")
        serverPlaylist("p1", "P", "a")
        bookmarkOnServer("bm1")
        api.watch["w1"] = watchItem("w1", 1L)
        api.failNext("getSubscriptions", 500)
        assertEquals(SyncResult.DONE, run())
        assertEquals(emptyList<String>(), subIds())
        assertEquals(listOf("a"), dao.playlistVideos(o, "p1").map { it.videoId })
        assertEquals(listOf("bm1"), dao.bookmarks(o).map { it.playlistId })
        assertNotNull(dao.watch(o, "w1"))
        val s = dao.state(o)!!
        assertTrue(s.lastError.toString(), s.lastError!!.contains("500"))
        assertNull(s.lastPullAt)
    }

    @Test fun authInLaterStep_stopsAndSetsNeedsLogin() = runBlocking {
        api.failNext("getPlaylistBookmarks", 401)
        api.watch["w1"] = watchItem("w1", 1L)
        assertEquals(SyncResult.AUTH, run())
        assertTrue(dao.state(o)!!.needsLogin)
        assertNull(dao.watch(o, "w1"))
    }

    @Test fun offlineInPlaylistDetail_stopsPull() = runBlocking {
        serverPlaylist("p1", "P", "a")
        api.watch["w1"] = watchItem("w1", 1L)
        api.failNext("getPlaylist", 0)
        assertEquals(SyncResult.OFFLINE, run())
        assertNull(dao.watch(o, "w1"))
        assertNull(dao.state(o)?.lastPullAt)
    }
}
