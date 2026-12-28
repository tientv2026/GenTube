package com.github.libretube.sync

import com.github.libretube.api.ltsync.obj.Channel
import com.github.libretube.api.ltsync.obj.CreateVideo
import com.github.libretube.api.ltsync.obj.ExtendedPlaylist
import com.github.libretube.api.ltsync.obj.ExtendedPublicPlaylist
import com.github.libretube.api.ltsync.obj.ExtendedWatchHistoryItem
import com.github.libretube.api.ltsync.obj.WatchHistoryItem
import com.github.libretube.api.ltsync.obj.WatchedState
import com.github.libretube.db.AppDatabase
import com.github.libretube.db.obj.SyncGroup
import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.ResponseBody.Companion.toResponseBody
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
import retrofit2.HttpException
import retrofit2.Response

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [35])
class SyncPushTest {
    private lateinit var db: AppDatabase
    private lateinit var api: FakeSyncApi
    private var t = 1_000_000L
    private lateinit var push: SyncPush

    @Before fun setUp() {
        db = SyncTestDb.create()
        api = FakeSyncApi()
        push = SyncPush(db, api) { t }
    }

    @After fun tearDown() { db.close() }

    private val dao get() = db.syncDao()
    private val chan = Channel(id = "c", name = "C", verified = false)
    private fun chan(id: String) = Channel(id = id, name = id, verified = false)
    private fun video(id: String) = CreateVideo(10, id, "th", "T", 0L, chan)
    private fun item(pos: Int = 5) = WatchHistoryItem(1L, WatchedState.Watching, pos)
    private fun bookmark(id: String) = ExtendedPublicPlaylist(ExtendedPlaylist("d", id, "N", null, 3), chan)

    private suspend fun enq(op: OutboxOp, owner: String = "A") = Outbox.enqueue(db, owner, op, t)
    private suspend fun run(owner: String = "A") = push.run(owner)
    private suspend fun rows(owner: String = "A") = dao.outbox(owner)
    private fun callNames() = api.calls.map { it.substringBefore('(') }

    // ---- classify
    @Test fun classify_mapsFailures() {
        fun http(code: Int) = HttpException(Response.error<Any>(code, "{}".toResponseBody()))
        assertEquals(Failure.Offline, classify(IOException("x")))
        assertEquals(Failure.Offline, classify(SocketTimeoutException("timeout")))
        assertEquals(Failure.Auth, classify(http(401)))
        assertEquals(Failure.Server(500), classify(http(500)))
        assertEquals(Failure.Server(408), classify(http(408)))
        assertEquals(Failure.Server(429), classify(http(429)))
        assertEquals(Failure.Client(404), classify(http(404)))
        assertEquals(Failure.Client(400), classify(http(400)))
        assertTrue(classify(IllegalStateException("bad json")) is Failure.Server)
    }

    // ---- bước 6: kết quả
    @Test fun success_deletesRow() = runBlocking {
        enq(OutboxOp.SubAdd(chan))
        assertEquals(SyncResult.DONE, run())
        assertTrue(api.subs.containsKey("c"))
        assertEquals(0, dao.outboxCount("A"))
        assertEquals(t, dao.state("A")!!.lastPushAt)
    }

    @Test fun offline_keepsRowWithoutCountingAttempt() = runBlocking {
        enq(OutboxOp.SubAdd(chan))
        api.down = true
        assertEquals(SyncResult.OFFLINE, run())
        val r = rows().single()
        assertEquals(0, r.attempts)
        assertEquals(0L, r.nextAttemptAt)
        assertTrue("sentBefore phải bật trước lần gửi", r.sentBefore)
        assertEquals(1, dao.outboxCount("A"))
    }

    @Test fun serverError_backsOffThenDropsAt20() = runBlocking {
        enq(OutboxOp.SubAdd(chan))
        api.failNext("subscribe", 500)
        assertEquals(SyncResult.DONE, run())
        val r = rows().single()
        assertEquals(1, r.attempts)
        assertEquals(t + 30_000, r.nextAttemptAt)
        assertNotNull(r.lastError)
        assertEquals(1, api.calls.size)
        run() // trước hạn
        assertEquals(1, api.calls.size)
        // lần thứ 20
        dao.updateOutbox(r.copy(attempts = 19, nextAttemptAt = 0))
        api.failNext("subscribe", 500)
        run()
        assertEquals(0, dao.outboxCount("A"))
        assertNotNull(dao.state("A")!!.lastError)
    }

    @Test fun unauthorized_stopsKeepsQueue() = runBlocking {
        enq(OutboxOp.SubAdd(chan)); enq(OutboxOp.SubAdd(chan("d")))
        api.unauthorized = true
        assertEquals(SyncResult.AUTH, run())
        assertEquals(2, dao.outboxCount("A"))
        assertTrue(dao.state("A")!!.needsLogin)
        assertEquals(1, api.calls.size)
    }

    @Test fun clientError_dropsOnlyThatRow() = runBlocking {
        api.groups["srv-1"] = FakeGroup("G")
        enq(OutboxOp.GroupChannelAdd("g", "srv-1", "x")) // kênh x chưa đăng ký → 400
        enq(OutboxOp.SubAdd(chan))
        assertEquals(SyncResult.DONE, run())
        assertTrue(api.subs.containsKey("c"))
        assertEquals(0, dao.outboxCount("A"))
        assertNotNull(dao.state("A")!!.lastError)
    }

    @Test fun deleteMissingAndCreateConflict_countAsSuccess() = runBlocking { // PlaylistDelete thiếu: 404 thật; Create trùng: 409 thật
        api.playlists["p2"] = FakePlaylist("T", "D", null)
        enq(OutboxOp.PlaylistDelete("p1"))
        enq(OutboxOp.PlaylistCreate("p2", "T", "D"))
        enq(OutboxOp.BookmarkRemove("b"))
        enq(OutboxOp.WatchRemove("w"))
        enq(OutboxOp.GroupDelete("g", "srv-9"))
        enq(OutboxOp.SubRemove("zzz")) // máy chủ thật: 200 cả khi thiếu
        assertEquals(SyncResult.DONE, run())
        assertEquals(0, dao.outboxCount("A"))
        assertNull(dao.state("A")!!.lastError)
    }

    @Test fun removeMissing_countsAsSuccess() = runBlocking {
        enq(OutboxOp.PlaylistVideoRemove("pX", "v"))
        enq(OutboxOp.GroupChannelRemove("g", "srv-9", "c"))
        assertEquals(SyncResult.DONE, run())
        assertEquals(0, dao.outboxCount("A"))
        assertNull(dao.state("A")!!.lastError)
    }

    @Test fun watchPatchWithoutPriorPut_isDone() = runBlocking {
        // máy chủ thật: PATCH là upsert, trả 200 kể cả khi chưa có mục
        enq(OutboxOp.WatchPatch("v", item(9000)))
        assertEquals(SyncResult.DONE, run())
        assertEquals(listOf("updateWatchHistoryEntry(v)"), api.calls)
        assertEquals(0, dao.outboxCount("A"))
        assertNull(dao.state("A")!!.lastError)
    }

    // phòng thủ: máy chủ thật không trả 404 cho các lệnh này, nhưng nếu có thì vẫn coi là xong
    @Test fun defensive404_countsAsSuccessForIdempotentKinds() = runBlocking {
        enq(OutboxOp.BookmarkRemove("b")); api.failNext("deletePlaylistBookmark", 404)
        enq(OutboxOp.WatchRemove("w")); api.failNext("removeFromWatchHistory", 404)
        enq(OutboxOp.GroupDelete("g", "srv-9")); api.failNext("deleteSubscriptionGroup", 404)
        enq(OutboxOp.SubRemove("zzz")); api.failNext("unsubscribe", 404)
        enq(OutboxOp.WatchPatch("v", item(1))); api.failNext("updateWatchHistoryEntry", 404)
        assertEquals(SyncResult.DONE, run())
        assertEquals(5, api.calls.size)
        assertEquals(0, dao.outboxCount("A"))
        assertNull(dao.state("A")!!.lastError)
    }

    // ---- thứ tự phụ thuộc
    @Test fun dependentWaitsForRoot() = runBlocking {
        api.subs["c"] = chan
        enq(OutboxOp.GroupCreate("g1", "Nhạc"))
        enq(OutboxOp.GroupChannelAdd("g1", null, "c"))
        enq(OutboxOp.SubAdd(chan("d")))
        api.failNext("createSubscriptionGroup", 500)
        assertEquals(SyncResult.DONE, run())
        assertFalse(callNames().contains("addToSubscriptionGroup"))
        assertTrue(api.subs.containsKey("d"))
        assertEquals(2, dao.outboxCount("A"))
    }

    @Test fun droppedRootDropsDependents() = runBlocking {
        api.groups["srv-1"] = FakeGroup("G")
        enq(OutboxOp.SubAdd(chan))
        enq(OutboxOp.GroupChannelAdd("g", "srv-1", "c"))
        api.failNext("subscribe", 400)
        assertEquals(SyncResult.DONE, run())
        assertEquals(0, dao.outboxCount("A"))
        assertEquals(listOf("subscribe(c)"), api.calls)
    }

    @Test fun groupCreate_serverIdFlowsToChannelAdd() = runBlocking {
        api.subs["c"] = chan
        dao.upsertGroups(listOf(SyncGroup("A", "g1", null, "Nhạc", 0)))
        enq(OutboxOp.GroupCreate("g1", "Nhạc"))
        enq(OutboxOp.GroupChannelAdd("g1", null, "c"))
        assertEquals(SyncResult.DONE, run())
        assertEquals(listOf("createSubscriptionGroup(Nhạc)", "addToSubscriptionGroup(srv-1,c)"), api.calls)
        assertEquals("srv-1", dao.group("A", "g1")!!.serverId)
        assertEquals(listOf("c"), api.groups["srv-1"]!!.channels)
    }

    @Test fun groupCreateReplyLost_noDuplicateGroup() = runBlocking {
        dao.upsertGroups(listOf(SyncGroup("A", "g1", null, "Nhạc", 0)))
        enq(OutboxOp.GroupCreate("g1", "Nhạc"))
        api.applyThenLoseReply("createSubscriptionGroup")
        assertEquals(SyncResult.OFFLINE, run())
        assertEquals(1, api.groups.size)
        assertEquals(SyncResult.DONE, run())
        assertEquals(1, api.groups.size)
        assertEquals("srv-1", dao.group("A", "g1")!!.serverId)
        assertEquals(0, dao.outboxCount("A"))
    }

    @Test fun groupCreateRetry_adoptsOnlyExactlyOneUnknownMatch() = runBlocking {
        // hai nhóm lạ trùng tên → không dám nhận, tạo mới
        api.groups["x1"] = FakeGroup("Nhạc"); api.groups["x2"] = FakeGroup("nhac")
        enq(OutboxOp.GroupCreate("g1", "Nhạc"))
        rows().forEach { dao.updateOutbox(it.copy(sentBefore = true)) }
        assertEquals(SyncResult.DONE, run())
        assertEquals(3, api.groups.size)
        assertEquals(0, dao.outboxCount("A"))
    }

    @Test fun groupCreateRetry_adoptsSingleUnknownMatch() = runBlocking {
        api.groups["x1"] = FakeGroup("Nhạc")
        dao.upsertGroups(listOf(SyncGroup("A", "g1", null, "Nhạc", 0)))
        enq(OutboxOp.GroupCreate("g1", "Nhạc"))
        rows().forEach { dao.updateOutbox(it.copy(sentBefore = true)) }
        assertEquals(SyncResult.DONE, run())
        assertEquals(1, api.groups.size)
        assertEquals("x1", dao.group("A", "g1")!!.serverId)
        assertFalse(callNames().contains("createSubscriptionGroup"))
    }

    @Test fun groupCreateRetry_skipsGroupsAlreadyKnownLocally() = runBlocking {
        // x1 đã là serverId của nhóm g0 khác → không phải ứng viên
        api.groups["x1"] = FakeGroup("Nhạc")
        dao.upsertGroups(
            listOf(SyncGroup("A", "g0", "x1", "Nhạc", 0), SyncGroup("A", "g1", null, "Nhạc", 1))
        )
        enq(OutboxOp.GroupCreate("g1", "Nhạc"))
        rows().forEach { dao.updateOutbox(it.copy(sentBefore = true)) }
        run()
        assertEquals(2, api.groups.size)
        assertEquals("srv-1", dao.group("A", "g1")!!.serverId)
    }

    @Test fun channelAddReplyLost_noServerError() = runBlocking {
        api.subs["c"] = chan
        api.groups["srv-1"] = FakeGroup("G")
        enq(OutboxOp.GroupChannelAdd("g", "srv-1", "c"))
        api.applyThenLoseReply("addToSubscriptionGroup")
        assertEquals(SyncResult.OFFLINE, run())
        assertEquals(SyncResult.DONE, run())
        assertEquals(0, dao.outboxCount("A"))
        assertNull(dao.state("A")?.lastError)
        assertEquals(listOf("c"), api.groups["srv-1"]!!.channels)
        assertEquals(1, callNames().count { it == "addToSubscriptionGroup" })
    }

    @Test fun bookmarkReplyLost_noDuplicate() = runBlocking {
        enq(OutboxOp.BookmarkAdd(bookmark("b1")))
        api.applyThenLoseReply("createPlaylistBookmark")
        assertEquals(SyncResult.OFFLINE, run())
        assertEquals(SyncResult.DONE, run())
        assertEquals(1, api.bookmarks.size)
        assertEquals(0, dao.outboxCount("A"))
        assertNull(dao.state("A")?.lastError)
        assertEquals(1, callNames().count { it == "createPlaylistBookmark" })
    }

    @Test fun bookmarkRetry_sendsWhenServerLacksIt() = runBlocking {
        enq(OutboxOp.BookmarkAdd(bookmark("b1")))
        rows().forEach { dao.updateOutbox(it.copy(sentBefore = true)) }
        assertEquals(SyncResult.DONE, run())
        assertEquals(listOf("getPlaylistBookmark(b1)", "createPlaylistBookmark(b1)"), api.calls)
        assertEquals(1, api.bookmarks.size)
    }

    // ---- gộp video
    @Test fun videoAddsBatchedPerPlaylist() = runBlocking {
        api.playlists["p"] = FakePlaylist("T", "D", null)
        api.playlists["q"] = FakePlaylist("T", "D", null)
        enq(OutboxOp.PlaylistVideoAdd("p", video("v1")))
        enq(OutboxOp.PlaylistVideoAdd("q", video("w1")))
        enq(OutboxOp.PlaylistVideoAdd("p", video("v2")))
        enq(OutboxOp.PlaylistVideoAdd("p", video("v3")))
        assertEquals(SyncResult.DONE, run())
        assertEquals(listOf("addToPlaylist(p,3)", "addToPlaylist(q,1)"), api.calls)
        assertEquals(3, api.playlists["p"]!!.videos.size)
        assertEquals(0, dao.outboxCount("A"))
    }

    @Test fun videoAddsWaitForPlaylistCreate_thenBatch() = runBlocking {
        enq(OutboxOp.PlaylistCreate("p", "T", "D"))
        enq(OutboxOp.PlaylistVideoAdd("p", video("v1")))
        enq(OutboxOp.PlaylistVideoAdd("p", video("v2")))
        assertEquals(SyncResult.DONE, run())
        assertEquals(listOf("createPlaylist(p)", "addToPlaylist(p,2)"), api.calls)
    }

    @Test fun videoAddBatch_serverErrorBacksOffEveryRow() = runBlocking {
        api.playlists["p"] = FakePlaylist("T", "D", null)
        enq(OutboxOp.PlaylistVideoAdd("p", video("v1")))
        enq(OutboxOp.PlaylistVideoAdd("p", video("v2")))
        api.failNext("addToPlaylist", 500)
        run()
        assertEquals(listOf(1, 1), rows().map { it.attempts })
        assertEquals(1, api.calls.size)
    }

    @Test fun playlistCreate_sendsThumbnail() = runBlocking {
        enq(OutboxOp.PlaylistCreate("p", "T", "D", thumbnail = "https://img/x.jpg"))
        run()
        assertEquals("https://img/x.jpg", api.playlists["p"]!!.thumbnail)
        assertEquals("D", api.playlists["p"]!!.description)
    }

    // ---- ánh xạ API
    @Test fun eachKindMapsToItsApiCall() = runBlocking {
        api.subs["c"] = chan; api.subs["d"] = chan("d")
        api.groups["srv-9"] = FakeGroup("Old", mutableListOf("c"))
        api.groups["srv-8"] = FakeGroup("Gone")
        api.playlists["p1"] = FakePlaylist("Old", "", null, mutableListOf(video("v")))
        api.playlists["p2"] = FakePlaylist("Gone", "", null)
        api.bookmarks["b1"] = bookmark("b1")
        api.watch["w1"] = ExtendedWatchHistoryItem(item(), video("w1"))
        enq(OutboxOp.SubRemove("d"))
        enq(OutboxOp.GroupRename("g", "srv-9", "New"))
        enq(OutboxOp.GroupChannelRemove("g", "srv-9", "c"))
        enq(OutboxOp.GroupDelete("g8", "srv-8"))
        enq(OutboxOp.PlaylistUpdate("p1", "NewT", "NewD", "th2"))
        enq(OutboxOp.PlaylistVideoRemove("p1", "v"))
        enq(OutboxOp.PlaylistDelete("p2"))
        enq(OutboxOp.BookmarkRemove("b1"))
        enq(OutboxOp.WatchRemove("w1"))
        enq(OutboxOp.WatchPut(ExtendedWatchHistoryItem(item(77), video("x"))))
        enq(OutboxOp.WatchPatch("x2", item(1)))
        assertEquals(SyncResult.DONE, run())
        assertEquals(setOf("c"), api.subs.keys)
        assertEquals("New", api.groups["srv-9"]!!.title)
        assertTrue(api.groups["srv-9"]!!.channels.isEmpty())
        assertFalse(api.groups.containsKey("srv-8"))
        assertEquals("NewT", api.playlists["p1"]!!.title)
        assertEquals("NewD", api.playlists["p1"]!!.description)
        assertEquals("th2", api.playlists["p1"]!!.thumbnail)
        assertTrue(api.playlists["p1"]!!.videos.isEmpty())
        assertFalse(api.playlists.containsKey("p2"))
        assertTrue(api.bookmarks.isEmpty())
        assertEquals(setOf("x"), api.watch.keys)
        assertEquals(77, api.watch["x"]!!.metadata.positionMillis)
        assertEquals(0, dao.outboxCount("A"))
    }

    @Test fun watchClear_clearsServerHistory() = runBlocking {
        api.watch["w1"] = ExtendedWatchHistoryItem(item(), video("w1"))
        enq(OutboxOp.WatchClear)
        run()
        assertTrue(api.watch.isEmpty())
        assertEquals(0, dao.outboxCount("A"))
    }

    @Test fun droppedWatchClear_dropsWatchDependents() = runBlocking {
        enq(OutboxOp.WatchClear)
        enq(OutboxOp.WatchPut(ExtendedWatchHistoryItem(item(), video("x"))))
        api.failNext("clearWatchHistory", 400)
        run()
        assertEquals(0, dao.outboxCount("A"))
        assertEquals(listOf("clearWatchHistory()"), api.calls)
    }

    @Test fun corruptPayload_isDroppedAndLoopContinues() = runBlocking {
        dao.insertOutbox(
            com.github.libretube.db.obj.SyncOutbox(
                owner = "A", kind = "SubAdd", targetKey = "sub:z", payload = "{not json", createdAt = 1L
            )
        )
        enq(OutboxOp.SubAdd(chan))
        assertEquals(SyncResult.DONE, run())
        assertEquals(0, dao.outboxCount("A"))
        assertEquals(listOf("subscribe(c)"), api.calls)
    }

    // ---- phạm vi và dừng
    @Test fun pushesOnlyGivenOwnersRows() = runBlocking {
        enq(OutboxOp.SubAdd(chan), "A")
        enq(OutboxOp.SubAdd(chan("d")), "B")
        run("A")
        assertEquals(setOf("c"), api.subs.keys)
        assertEquals(1, dao.outboxCount("B"))
        assertEquals(0, dao.outboxCount("A"))
        assertNull(dao.state("B"))
    }

    @Test fun loopEndsWhenEveryRowBlockedOrWaiting() = runBlocking {
        enq(OutboxOp.GroupCreate("g1", "Nhạc"))
        rows().forEach { dao.updateOutbox(it.copy(nextAttemptAt = t + 60_000)) }
        repeat(50) { enq(OutboxOp.GroupChannelAdd("g1", null, "c$it")) }
        val result = withTimeout(10_000) { run() }
        assertEquals(SyncResult.DONE, result)
        assertEquals(0, api.calls.size)
        assertEquals(51, dao.outboxCount("A"))
    }

    // ---- vòng sửa 1
    @Test fun rateLimited429_isRetriedNotDropped() = runBlocking {
        enq(OutboxOp.SubAdd(chan))
        api.failNext("subscribe", 429)
        assertEquals(SyncResult.DONE, run())
        val r = rows().single()
        assertEquals(1, r.attempts)
        assertEquals(t + 30_000, r.nextAttemptAt)
        t += 31_000
        run()
        assertTrue(api.subs.containsKey("c"))
        assertEquals(0, dao.outboxCount("A"))
    }

    @Test fun rowInBackoff_blocksLaterRowWithSameTarget_subscribeThenUnsubscribe() = runBlocking {
        enq(OutboxOp.SubAdd(chan))
        api.failNext("subscribe", 500)
        run()
        enq(OutboxOp.SubRemove("c")) // SubAdd đã gửi nên không bị gộp
        assertEquals(2, dao.outboxCount("A"))
        run() // SubAdd còn đang lùi
        assertEquals(listOf("subscribe(c)"), api.calls)
        t += 31_000
        run()
        assertEquals(listOf("subscribe(c)", "subscribe(c)", "unsubscribe(c)"), api.calls)
        assertFalse(api.subs.containsKey("c"))
        assertEquals(0, dao.outboxCount("A"))
    }

    @Test fun rowInBackoff_blocksNewerUpdateOfSamePlaylist() = runBlocking {
        api.playlists["p"] = FakePlaylist("Start", "", null)
        enq(OutboxOp.PlaylistUpdate("p", "Old", ""))
        api.failNext("updatePlaylist", 500)
        run()
        enq(OutboxOp.PlaylistUpdate("p", "New", ""))
        assertEquals(2, dao.outboxCount("A"))
        run()
        assertEquals(1, api.calls.size)
        t += 31_000
        run()
        assertEquals("New", api.playlists["p"]!!.title)
        assertEquals(0, dao.outboxCount("A"))
    }

    @Test fun groupCreate_serverIdRecordedBeforeRowIsDeleted() = runBlocking {
        api.subs["c"] = chan
        dao.upsertGroups(listOf(SyncGroup("A", "g1", null, "Nhạc", 0)))
        enq(OutboxOp.GroupCreate("g1", "Nhạc"))
        enq(OutboxOp.GroupChannelAdd("g1", null, "c"))
        // mô phỏng sự cố giữa "đã tạo trên máy chủ" và "ghi xong serverId": ghi payload kèm id thì lỗi
        val sqlite = db.openHelper.writableDatabase
        sqlite.execSQL(
            "CREATE TRIGGER boom BEFORE UPDATE ON syncOutbox WHEN NEW.payload LIKE '%srv-1%' " +
                "BEGIN SELECT RAISE(ABORT, 'boom'); END"
        )
        run()
        assertEquals("dòng GroupCreate phải còn để nhận lại nhóm", 1, rows().count { it.kind == "GroupCreate" })
        assertEquals(1, api.groups.size)
        sqlite.execSQL("DROP TRIGGER boom")
        t += 31_000
        assertEquals(SyncResult.DONE, run())
        assertEquals(1, api.groups.size) // không tạo trùng
        assertEquals("srv-1", dao.group("A", "g1")!!.serverId)
        assertEquals(listOf("c"), api.groups["srv-1"]!!.channels)
        assertEquals(0, dao.outboxCount("A"))
    }

    // ---- M6: ghi gộp vào dòng giữa lúc chụp hàng đợi và lúc gửi
    @Test fun renameMergedBetweenSnapshotAndSend_isNotLost() = runBlocking {
        enq(OutboxOp.PlaylistCreate("pm", "Old", "D"))
        push.beforeMarkSent = {
            push.beforeMarkSent = null
            enq(OutboxOp.PlaylistUpdate("pm", "New", "D2"))
        }
        assertEquals(SyncResult.DONE, run())
        assertEquals("New", api.playlists["pm"]!!.title)
        assertEquals("D2", api.playlists["pm"]!!.description)
        assertEquals(0, dao.outboxCount("A"))
    }

    @Test fun serverErrorBackoffKeepsMergedPayload() = runBlocking {
        enq(OutboxOp.PlaylistCreate("pm", "Old", "D"))
        api.failNext("createPlaylist", 500)
        assertEquals(SyncResult.DONE, run())
        val row = rows().single()
        assertEquals(1, row.attempts)
        assertTrue(row.sentBefore)
        // đổi tên sau khi lệnh tạo đã gửi: xếp lệnh mới, không sửa lệnh tạo
        enq(OutboxOp.PlaylistUpdate("pm", "New", "D"))
        assertEquals(2, rows().size)
        assertEquals("Old", (Outbox.decode(rows().first()) as OutboxOp.PlaylistCreate).title)
    }

    // ---- vòng sửa cuối
    // F1: tài khoản bị xoá ở máy khác → 404 "account doesn't exist" = cần đăng nhập lại
    @Test fun classify_accountDeleted404IsAuth_other404StaysClient() {
        fun http(code: Int, body: String) = HttpException(Response.error<Any>(code, body.toResponseBody()))
        val deleted = http(404, "account doesn't exist")
        assertEquals(Failure.Auth, classify(deleted))
        assertEquals("đọc thân lỗi không được làm mất nó", Failure.Auth, classify(deleted))
        assertEquals(Failure.Client(404), classify(http(404, "playlist doesn't exist")))
        assertEquals(Failure.Client(404), classify(http(404, "{}")))
    }

    @Test fun accountDeletedElsewhere_keepsQueue_setsNeedsLogin() = runBlocking {
        enq(OutboxOp.SubRemove("gone")) // loại "404 = xong"
        enq(OutboxOp.SubAdd(chan))
        enq(OutboxOp.PlaylistCreate("p", "P", "")) // gốc: bỏ nó sẽ bỏ cả dòng phụ thuộc
        enq(OutboxOp.PlaylistVideoAdd("p", video("v")))
        api.accountDeleted = true
        assertEquals(SyncResult.AUTH, run())
        assertEquals(4, dao.outboxCount("A"))
        assertTrue(dao.state("A")!!.needsLogin)
        assertEquals(1, api.calls.size)
    }

    // F2: 502/503/504 chỉ đến từ proxy khi dịch vụ đồng bộ tắt → như mất mạng, không tính lần thử
    @Test fun classify_gatewayErrorsAreOffline() {
        fun http(code: Int) = HttpException(Response.error<Any>(code, "{}".toResponseBody()))
        assertEquals(Failure.Offline, classify(http(502)))
        assertEquals(Failure.Offline, classify(http(503)))
        assertEquals(Failure.Offline, classify(http(504)))
        assertEquals(Failure.Server(501), classify(http(501)))
    }

    @Test fun gatewayError503_isOfflineNotCounted_thenSent() = runBlocking {
        enq(OutboxOp.SubAdd(chan))
        api.failNext("subscribe", 503)
        assertEquals(SyncResult.OFFLINE, run())
        val r = rows().single()
        assertEquals(0, r.attempts)
        assertEquals(0L, r.nextAttemptAt)
        assertNull(r.lastError)
        // 25 lần 502 liền (quá MAX_ATTEMPTS) vẫn không bỏ dòng
        repeat(25) {
            api.failNext("subscribe", 502)
            assertEquals(SyncResult.OFFLINE, run())
        }
        assertEquals(0, rows().single().attempts)
        assertEquals(SyncResult.DONE, run())
        assertTrue(api.subs.containsKey("c"))
        assertEquals(0, dao.outboxCount("A"))
    }

    // F4: "Xoá tất cả lịch sử" không được để một dòng lịch sử cũ đang lùi gửi đè lên sau nó
    @Test fun watchPutInBackoff_thenClear_serverHistoryStaysEmpty_newerPutStillSentAfter() = runBlocking {
        enq(OutboxOp.WatchPut(ExtendedWatchHistoryItem(item(), video("x"))))
        api.failNext("addToWatchHistory", 500)
        run() // x đang lùi (đã gửi một lần)
        enq(OutboxOp.WatchClear)
        enq(OutboxOp.WatchPut(ExtendedWatchHistoryItem(item(), video("y"))))
        run()
        t += 31_000 // qua mức lùi của x
        run()
        assertEquals(setOf("y"), api.watch.keys)
        assertEquals(
            listOf("addToWatchHistory(x)", "clearWatchHistory()", "addToWatchHistory(y)"),
            api.calls
        )
        assertEquals(0, dao.outboxCount("A"))
    }

    @Test fun inFlightOldClearReplacedByNewClear_failingDoesNotDropNewerRows() = runBlocking {
        enq(OutboxOp.WatchClear)
        api.delayMs = 300
        api.failNext("clearWatchHistory", 400) // lệnh xoá cũ đang bay rồi bị từ chối
        val pushing = async { run() }
        delay(100)
        enq(OutboxOp.WatchClear) // bỏ dòng xoá cũ (đang bay), chèn dòng mới
        enq(OutboxOp.WatchPut(ExtendedWatchHistoryItem(item(), video("y"))))
        api.delayMs = 0
        pushing.await()
        assertEquals(setOf("y"), api.watch.keys)
        assertEquals(listOf("clearWatchHistory()", "clearWatchHistory()", "addToWatchHistory(y)"), api.calls)
        assertEquals(0, dao.outboxCount("A"))
    }
}
