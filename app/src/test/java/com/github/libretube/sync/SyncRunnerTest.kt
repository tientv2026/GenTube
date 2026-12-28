package com.github.libretube.sync

import com.github.libretube.api.ltsync.obj.Channel
import com.github.libretube.db.AppDatabase
import com.github.libretube.db.obj.SyncState
import com.github.libretube.db.obj.SyncSubscription
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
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

/** Runner giả: không đụng mạng, đếm lượt, có thể treo. */
private class CountingRunner(
    db: AppDatabase,
    private val hangMs: Long = 0,
    private val pulled: Boolean = false,
    private val result: SyncResult = SyncResult.DONE
) :
    SyncRunner(db, { throw IllegalStateException("no api") }, { 0L }) {
    val runs = AtomicInteger()
    val reasons = java.util.Collections.synchronizedList(mutableListOf<SyncReason>())
    override suspend fun hasPulled(owner: String) = false
    override suspend fun runOutcome(session: SyncSession, reason: SyncReason): RunOutcome {
        runs.incrementAndGet()
        reasons += reason
        if (hangMs > 0) delay(hangMs)
        return RunOutcome(result, pulled)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [35])
class SyncRunnerTest {
    private lateinit var db: AppDatabase
    private lateinit var api: FakeSyncApi
    private var t = 1_000_000L
    private lateinit var runner: SyncRunner
    private val session = SyncSession("A", "http://x", "tok")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Before fun setUp() {
        db = SyncTestDb.create()
        api = FakeSyncApi()
        runner = SyncRunner(db, { api }) { t += 1000; t }
    }

    @After fun tearDown() {
        scope.cancel()
        db.close()
    }

    private val dao get() = db.syncDao()
    private fun chan(id: String) = Channel(id = id, name = id, verified = false)
    private fun callNames() = api.calls.map { it.substringBefore('(') }

    // ---- SyncRunner
    @Test fun pushesBeforePull() = runBlocking {
        dao.upsertSubscriptions(listOf(SyncSubscription("A", "x", "x", null, false)))
        Outbox.enqueue(db, "A", OutboxOp.SubAdd(chan("x")), t)
        val r = runner.run(session, SyncReason.MANUAL)
        assertEquals(SyncResult.DONE, r)
        val names = callNames()
        assertTrue(names.toString(), names.indexOf("subscribe") >= 0)
        assertTrue(names.toString(), names.indexOf("subscribe") < names.indexOf("getSubscriptions"))
    }

    @Test fun droppedOpRevertsOnNextPull() = runBlocking {
        dao.upsertSubscriptions(listOf(SyncSubscription("A", "x", "x", null, false)))
        Outbox.enqueue(db, "A", OutboxOp.SubAdd(chan("x")), t)
        api.failNext("subscribe", 400)
        assertEquals(SyncResult.DONE, runner.run(session, SyncReason.MANUAL))
        assertNull(dao.subscription("A", "x"))
        assertEquals(0, dao.outboxCount("A"))
    }

    @Test fun offlineCountsFailures_successResets() = runBlocking {
        api.down = true
        assertEquals(SyncResult.OFFLINE, runner.run(session, SyncReason.MANUAL))
        assertEquals(1, dao.state("A")?.offlineFailures)
        assertEquals(SyncResult.OFFLINE, runner.run(session, SyncReason.MANUAL))
        assertEquals(2, dao.state("A")?.offlineFailures)
        api.down = false
        assertEquals(SyncResult.DONE, runner.run(session, SyncReason.MANUAL))
        assertEquals(0, dao.state("A")?.offlineFailures)
    }

    @Test fun offlineInPushStepAlsoCounts_andSkipsPull() = runBlocking {
        Outbox.enqueue(db, "A", OutboxOp.SubAdd(chan("x")), t)
        api.failNext("subscribe", 0)
        assertEquals(SyncResult.OFFLINE, runner.run(session, SyncReason.MANUAL))
        assertEquals(1, dao.state("A")?.offlineFailures)
        assertFalse(callNames().contains("getSubscriptions"))
    }

    @Test fun authInPushStopsBeforePull_andBlocksLaterRuns() = runBlocking {
        Outbox.enqueue(db, "A", OutboxOp.SubAdd(chan("x")), t)
        api.unauthorized = true
        assertEquals(SyncResult.AUTH, runner.run(session, SyncReason.MANUAL))
        assertTrue(dao.state("A")!!.needsLogin)
        assertFalse(callNames().contains("getSubscriptions"))
        api.calls.clear()
        api.unauthorized = false
        // needsLogin chặn lượt tự động, không gọi mạng
        assertEquals(SyncResult.AUTH, runner.run(session, SyncReason.FOREGROUND))
        assertTrue(api.calls.isEmpty())
        // đăng nhập lại: chạy và gỡ cờ
        assertEquals(SyncResult.DONE, runner.run(session, SyncReason.LOGIN))
        assertFalse(dao.state("A")!!.needsLogin)
    }

    @Test fun pulledMeansLastPullAtAdvanced_notJustDone() = runBlocking {
        api.failNext("getSubscriptions", 500)
        val failed = runner.runOutcome(session, SyncReason.MANUAL)
        assertEquals(SyncResult.DONE, failed.result)
        assertFalse(failed.pulled)
        assertNotNull(dao.state("A")?.lastError)
        assertNull(dao.state("A")?.lastPullAt)
        val ok = runner.runOutcome(session, SyncReason.MANUAL)
        assertTrue(ok.pulled)
        assertNull(dao.state("A")?.lastError)
    }

    @Test fun pushOnlyRunDoesNotCountAsPull() = runBlocking {
        runner.run(session, SyncReason.MANUAL)
        val out = runner.runOutcome(session, SyncReason.WRITE) // vừa kéo xong, chưa tới 2 phút
        assertEquals(SyncResult.DONE, out.result)
        assertFalse(out.pulled)
    }

    @Test fun lastErrorClearedOnCleanRun_keptWhenPushFailedThisRun() = runBlocking {
        dao.upsertState(SyncState("A", lastError = "old"))
        assertEquals(SyncResult.DONE, runner.run(session, SyncReason.MANUAL))
        assertNull(dao.state("A")?.lastError)
        // lỗi gửi cùng lượt không bị lần kéo thành công xoá
        Outbox.enqueue(db, "A", OutboxOp.SubAdd(chan("y")), t)
        api.failNext("subscribe", 500)
        assertEquals(SyncResult.DONE, runner.run(session, SyncReason.MANUAL))
        assertNotNull(dao.state("A")?.lastError)
    }

    // ---- SyncEngineCore
    private fun core(
        runner: SyncRunner,
        debounceMs: Long = 50,
        initialWaitMs: Long = 100,
        owner: () -> String = { "A" }
    ) = SyncEngineCore(runner, { SyncSession(owner(), "http://x", "t") }, debounceMs, initialWaitMs, scope)
    private fun elapsedMs(from: Long) = (System.nanoTime() - from) / 1_000_000

    @Test fun awaitInitialPull_waitsOncePerOwner() = runBlocking {
        val wait = 600L
        val c = core(CountingRunner(db, hangMs = 10_000), initialWaitMs = wait)
        val t1 = System.nanoTime()
        c.awaitInitialPull(SyncSession("A", "u", "t"))
        assertTrue("first wait ${elapsedMs(t1)}", elapsedMs(t1) >= wait / 2)
        val t2 = System.nanoTime()
        c.awaitInitialPull(SyncSession("A", "u", "t"))
        assertTrue("second wait ${elapsedMs(t2)}", elapsedMs(t2) < wait / 2)
        val t3 = System.nanoTime()
        c.awaitInitialPull(SyncSession("B", "u", "t"))
        assertTrue("other owner waits ${elapsedMs(t3)}", elapsedMs(t3) >= wait / 2)
    }

    // ---- M1: không chờ vô ích khi chắc chắn không kéo được
    @Test fun awaitInitialPull_returnsAtOnceWhenNeedsLogin() = runBlocking {
        dao.upsertState(SyncState("A", needsLogin = true))
        val r = SyncRunner(db, { api }) { t += 1000; t }
        val c = core(r, initialWaitMs = 4_000)
        val t1 = System.nanoTime()
        c.awaitInitialPull(SyncSession("A", "u", "t"))
        assertTrue("waited ${elapsedMs(t1)}", elapsedMs(t1) < 2_000)
        assertTrue("no network", api.calls.isEmpty())
    }

    @Test fun awaitInitialPull_endsWhenRunFinishesOffline() = runBlocking {
        val c = core(CountingRunner(db, result = SyncResult.OFFLINE), initialWaitMs = 4_000)
        val t1 = System.nanoTime()
        c.awaitInitialPull(SyncSession("A", "u", "t"))
        assertTrue("waited ${elapsedMs(t1)}", elapsedMs(t1) < 2_000)
    }

    @Test fun awaitInitialPull_endsWhenRunFinishesAuth() = runBlocking {
        val c = core(CountingRunner(db, result = SyncResult.AUTH), initialWaitMs = 4_000)
        val t1 = System.nanoTime()
        c.awaitInitialPull(SyncSession("A", "u", "t"))
        assertTrue("waited ${elapsedMs(t1)}", elapsedMs(t1) < 2_000)
    }

    // F3: lượt DONE mà không kéo xong (vd. 5xx ở một bước) cũng kết thúc màn chờ, không chờ đủ 15 s
    @Test fun awaitInitialPull_endsWhenRunFinishesDoneWithoutPull() = runBlocking {
        val c = core(CountingRunner(db, pulled = false, result = SyncResult.DONE), initialWaitMs = 4_000)
        val t1 = System.nanoTime()
        c.awaitInitialPull(SyncSession("A", "u", "t"))
        assertTrue("waited ${elapsedMs(t1)}", elapsedMs(t1) < 2_000)
    }

    @Test fun pushOnlyDoneRunResetsOfflineFailures() = runBlocking {
        runner.run(session, SyncReason.MANUAL) // kéo xong, lastPullAt gần đây
        dao.upsertState(dao.state("A")!!.copy(offlineFailures = 3))
        val out = runner.runOutcome(session, SyncReason.WRITE) // chỉ gửi
        assertFalse(out.pulled)
        assertEquals(SyncResult.DONE, out.result)
        assertEquals(0, dao.state("A")?.offlineFailures)
    }

    @Test fun awaitInitialPull_returnsEarlyWhenPullCompletes() = runBlocking {
        val c = core(CountingRunner(db, pulled = true), initialWaitMs = 5_000)
        val t1 = System.nanoTime()
        c.awaitInitialPull(SyncSession("A", "u", "t"))
        assertTrue((System.nanoTime() - t1) / 1_000_000 < 3_000)
    }

    @Test fun burstOfPokes_runsOnce() = runBlocking {
        val r = CountingRunner(db)
        val c = core(r)
        repeat(3) { c.poke(); delay(7) }
        delay(400)
        assertEquals(1, r.runs.get())
        assertEquals(listOf(SyncReason.WRITE), r.reasons.toList())
    }

    @Test fun requestDuringRun_triggersExactlyOneRerun() = runBlocking {
        val r = CountingRunner(db, hangMs = 200)
        val c = core(r)
        c.request(SyncReason.FOREGROUND)
        delay(50)
        repeat(3) { c.request(SyncReason.NETWORK) }
        delay(900)
        assertEquals(2, r.runs.get())
    }

    @Test fun changesEmittedOnlyWhenPulled() = runBlocking {
        val withPull = core(CountingRunner(db, pulled = true))
        val got = AtomicInteger()
        val j = scope.launch { withPull.changes.collect { got.incrementAndGet() } }
        delay(50)
        withPull.runNow(SyncReason.MANUAL)
        delay(100)
        assertEquals(1, got.get())
        j.cancel()

        val noPull = core(CountingRunner(db, pulled = false))
        val got2 = AtomicInteger()
        val j2 = scope.launch { noPull.changes.collect { got2.incrementAndGet() } }
        delay(50)
        noPull.runNow(SyncReason.MANUAL)
        delay(100)
        assertEquals(0, got2.get())
        j2.cancel()
    }

    // L1: một bước kéo lỗi (5xx) vẫn để lại dữ liệu đã ghi → màn hình phải được làm mới
    @Test fun partialPullFailure_stillEmitsChanges() = runBlocking {
        api.subs["x"] = chan("x")
        api.failNext("getPlaylists", 500)
        val c = core(SyncRunner(db, { api }) { t += 1000; t })
        val got = scope.async { withTimeoutOrNull(2000) { c.changes.first() } }
        delay(100)
        c.runNow(SyncReason.MANUAL)
        assertNotNull("changes was not emitted", got.await())
        assertNotNull(dao.subscription("A", "x"))
        assertNull(dao.state("A")?.lastPullAt)
    }

    // L1: lượt mất mạng không kéo gì → không phát changes (tránh nháy màn hình)
    @Test fun offlineRun_doesNotEmitChanges() = runBlocking {
        api.down = true
        val c = core(SyncRunner(db, { api }) { t += 1000; t })
        val got = scope.async { withTimeoutOrNull(500) { c.changes.first() } }
        delay(100)
        assertEquals(SyncResult.OFFLINE, c.runNow(SyncReason.MANUAL))
        assertNull(got.await())
    }

    @Test fun noSession_runNowIsNull() = runBlocking {
        val none = SyncEngineCore(CountingRunner(db), { null }, 50, 100, scope)
        assertNull(none.runNow(SyncReason.MANUAL))
    }
}
