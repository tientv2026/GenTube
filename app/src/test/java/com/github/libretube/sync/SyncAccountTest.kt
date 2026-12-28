package com.github.libretube.sync

import com.github.libretube.api.ltsync.obj.Channel
import com.github.libretube.db.AppDatabase
import com.github.libretube.db.obj.SyncSubscription
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Đăng nhập / đăng xuất / xoá tài khoản / 401 (Task 7). Máy chủ giả, không đụng mạng. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [35])
class SyncAccountTest {
    private lateinit var db: AppDatabase
    private lateinit var api: FakeSyncApi
    private lateinit var runner: SyncRunner
    private var t = 1_000_000L
    private val sessionA = SyncSession("A", "http://x", "tok")
    private val sessionB = SyncSession("B", "http://x", "tokB")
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
    private suspend fun enq(op: OutboxOp, owner: String = "A") = Outbox.enqueue(db, owner, op, t)
    private fun nonZero(owner: String) = rowCounts(db, owner).filterValues { it > 0 }

    /** Bản sao đã kéo (có đăng ký c) + một thay đổi chưa gửi của A. */
    private suspend fun seedCopyAndOutbox() {
        api.subs["c"] = chan("c")
        assertEquals(SyncResult.DONE, runner.run(sessionA, SyncReason.MANUAL))
        dao.upsertSubscriptions(listOf(SyncSubscription("A", "z", "z", null, false)))
        enq(OutboxOp.SubAdd(chan("z")))
    }

    @Test fun logout_serverDown_clearsCopyKeepsOutbox() = runBlocking {
        seedCopyAndOutbox()
        api.down = true
        runner.logout(sessionA, 1_000) { null }
        assertEquals(mapOf("syncOutbox" to 1), nonZero("A"))
    }

    @Test fun logout_serverUp_sendsQueueFirst() = runBlocking {
        seedCopyAndOutbox()
        runner.logout(sessionA, 1_000) { null }
        assertTrue(api.subs.containsKey("z"))
        assertEquals(0, dao.outboxCount("A"))
        assertTrue(nonZero("A").isEmpty())
    }

    @Test fun logout_pushGivesUpAfterTimeout() = runBlocking {
        seedCopyAndOutbox()
        api.delayMs = 2_000
        val start = System.nanoTime()
        runner.logout(sessionA, 200) { null }
        val ms = (System.nanoTime() - start) / 1_000_000
        assertTrue("logout took $ms ms", ms < 1_000)
        assertEquals(1, dao.outboxCount("A"))
        assertEquals(mapOf("syncOutbox" to 1), nonZero("A"))
    }

    @Test fun logout_skipsClearWhenSameOwnerLoggedInAgain() = runBlocking {
        seedCopyAndOutbox()
        api.down = true
        runner.logout(sessionA, 1_000) { "A" }
        assertTrue(rowCounts(db, "A").getValue("syncSubscription") > 0)
    }

    @Test fun keptGroupOpsSurviveLogout() = runBlocking {
        api.down = true
        enq(OutboxOp.SubAdd(chan("c")))
        enq(OutboxOp.GroupCreate("g1", "Nhạc"))
        enq(OutboxOp.GroupChannelAdd("g1", null, "c"))
        runner.logout(sessionA, 1_000) { null }
        assertEquals(3, dao.outboxCount("A"))
        api.down = false
        assertEquals(SyncResult.DONE, runner.run(sessionA, SyncReason.LOGIN))
        assertEquals(1, api.groups.size)
        assertEquals(listOf("c"), api.groups.values.single().channels)
    }

    @Test fun reloginSameOwner_sendsKeptOutboxBeforePull() = runBlocking {
        api.down = true
        enq(OutboxOp.SubAdd(chan("c")))
        runner.logout(sessionA, 1_000) { null }
        api.down = false
        api.calls.clear()
        assertEquals(SyncResult.DONE, runner.run(sessionA, SyncReason.LOGIN))
        val names = callNames()
        assertTrue(names.toString(), names.indexOf("subscribe") >= 0)
        assertTrue(names.toString(), names.indexOf("subscribe") < names.indexOf("getSubscriptions"))
    }

    @Test fun switchAccounts_neverLeaksOrSendsOtherOwnersRows() = runBlocking {
        api.down = true
        enq(OutboxOp.SubAdd(chan("c")))
        runner.logout(sessionA, 1_000) { null }
        api.down = false
        api.calls.clear()
        assertEquals(SyncResult.DONE, runner.run(sessionB, SyncReason.LOGIN))
        assertFalse(callNames().toString(), api.calls.any { it.contains("subscribe(c)") })
        assertTrue(api.subs.isEmpty())
        assertTrue(nonZero("B").filterKeys { it != "syncState" }.isEmpty())
        assertEquals(1, dao.outboxCount("A"))
    }

    @Test fun deleteAccount_wipesOnlyThatOwner() = runBlocking {
        seedEveryTable(db, "A")
        seedEveryTable(db, "B")
        runner.wipeOwner("A")
        assertTrue(rowCounts(db, "A").values.all { it == 0 })
        assertTrue(rowCounts(db, "B").values.all { it == 1 })
    }

    @Test fun logoutAndClear_leaveOtherOwnerCopyAndOutboxUntouched() = runBlocking {
        seedEveryTable(db, "A")
        seedEveryTable(db, "B")
        api.down = true
        runner.logout(sessionA, 500) { null }
        // hàng đợi giả "k" của seed bị bỏ khi gửi (payload không giải mã được); bản sao A phải sạch
        assertTrue(nonZero("A").isEmpty())
        assertTrue(rowCounts(db, "B").values.all { it == 1 }) // bản sao + hàng đợi của B còn nguyên
        dao.clearCopy("B")
        assertEquals(mapOf("syncOutbox" to 1), nonZero("B"))
    }

    @Test fun unauthorized_keepsReadingCopy_untilLoginClears() = runBlocking {
        api.subs["c"] = chan("c")
        val core = SyncEngineCore(runner, { sessionA }, 50, 100, scope)
        assertEquals(SyncResult.DONE, core.runNow(SyncReason.MANUAL))
        api.unauthorized = true
        assertEquals(SyncResult.AUTH, core.runNow(SyncReason.MANUAL))
        assertTrue(core.needsLogin("A"))
        assertEquals(1, rowCounts(db, "A").getValue("syncSubscription")) // vẫn đọc được bản sao
        api.unauthorized = false
        core.onLoggedInNow()
        assertFalse(core.needsLogin("A"))
        assertFalse(dao.state("A")!!.needsLogin)
    }

    @Test fun logout_runsUnderCoreMutex_notOverlappingARunningSync() = runBlocking {
        api.subs["c"] = chan("c")
        api.delayMs = 120
        val core = SyncEngineCore(runner, { sessionA }, 50, 100, scope)
        val running = async(Dispatchers.Default) { core.runNow(SyncReason.MANUAL) }
        delay(180) // lượt đồng bộ đang giữa chừng
        core.logout(sessionA, 5_000) { null }
        running.await()
        // nếu đăng xuất chen vào giữa lượt kéo thì kéo sẽ ghi lại bản sao sau khi đã xoá
        assertTrue(nonZero("A").isEmpty())
    }

    @Test fun logoutForgetsPulledState_soRelogInWaitsForFreshPull() = runBlocking {
        api.subs["c"] = chan("c")
        val core = SyncEngineCore(runner, { sessionA }, 50, 100, scope)
        core.runNow(SyncReason.MANUAL)
        core.logout(sessionA, 1_000) { null }
        assertFalse(runner.hasPulled("A"))
        api.calls.clear()
        core.awaitInitialPull(sessionA) // phải kéo lại, không coi là đã kéo
        assertTrue(callNames().toString(), callNames().contains("getSubscriptions"))
    }

    // F6: đăng nhập lại từ dòng "Cần đăng nhập lại": đọc cờ ngay sau onLoggedIn() phải thấy cờ đã gỡ
    @Test fun needsLogin_waitsForLoginThatJustHappened() = runBlocking {
        dao.upsertState(com.github.libretube.db.obj.SyncState("A", needsLogin = true))
        enq(OutboxOp.SubAdd(chan("z")))
        val slow = object : SyncRunner(db, { api }, { t += 1000; t }) {
            override suspend fun markLoggedIn(owner: String) {
                delay(300)
                super.markLoggedIn(owner)
            }
        }
        val core = SyncEngineCore(slow, { sessionA }, 50, 100, scope)
        core.onLoggedIn()
        assertFalse(core.needsLogin("A"))
        delay(500)
        assertTrue("hàng đợi của owner được gửi tiếp", api.subs.containsKey("z"))
        assertEquals(0, dao.outboxCount("A"))
    }
}
