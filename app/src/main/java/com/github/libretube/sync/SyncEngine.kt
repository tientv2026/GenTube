package com.github.libretube.sync

import android.app.Activity
import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.os.Bundle
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.github.libretube.api.RetrofitInstance
import com.github.libretube.api.ltsync.LibreTubeSyncServerApi
import com.github.libretube.db.DatabaseHolder
import com.github.libretube.util.safeIoScope
import com.github.libretube.workers.SyncWorker
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Lõi điều phối: một Mutex cho mọi lượt, cờ chạy lại, gộp ghi, chờ lần kéo đầu. Tách khỏi
 * [SyncEngine] để thử được với thời gian ngắn.
 */
internal class SyncEngineCore(
    private val runner: SyncRunner,
    private val sessionProvider: () -> SyncSession?,
    private val debounceMs: Long,
    private val initialWaitMs: Long,
    private val scope: CoroutineScope
) {
    private val mutex = Mutex()
    private val lock = Any()
    private var running = false
    private var rerun = false
    private var rerunReason: SyncReason = SyncReason.WRITE
    private var pokeJob: Job? = null
    private var retryJob: Job? = null

    private val _changes = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
    val changes: SharedFlow<Unit> = _changes.asSharedFlow()

    /** Owner đã kéo xong ít nhất một lần trong tiến trình này. */
    private val pulledOwners = MutableStateFlow<Set<String>>(emptySet())
    private val waitedOwners = HashSet<String>()

    /** Số lượt đã kết thúc mà không kéo xong (OFFLINE / AUTH / DONE có lỗi một bước) theo owner: để thôi chờ lần kéo đầu. */
    private val failedRuns = MutableStateFlow<Map<String, Int>>(emptyMap())

    fun request(reason: SyncReason) {
        synchronized(lock) {
            if (running) {
                // đang chạy: chỉ đặt cờ, chạy thêm đúng một lượt sau đó (giữ lý do mạnh nhất)
                rerunReason = if (rerun) stronger(rerunReason, reason) else reason
                rerun = true
                return
            }
            running = true
        }
        scope.launch {
            var r = reason
            while (true) {
                try {
                    runExclusive(r)
                } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                    synchronized(lock) { running = false }
                    throw e
                } catch (e: Throwable) {
                    Log.d(TAG, "run failed: ${e.message}")
                }
                synchronized(lock) {
                    if (rerun) {
                        rerun = false
                        r = rerunReason
                    } else {
                        running = false
                        return@launch
                    }
                }
            }
        }
    }

    private fun stronger(a: SyncReason, b: SyncReason): SyncReason = if (rank(b) > rank(a)) b else a
    private fun rank(r: SyncReason) = when (r) {
        SyncReason.LOGIN -> 2
        SyncReason.MANUAL -> 1
        else -> 0
    }

    suspend fun runNow(reason: SyncReason): SyncResult? = runExclusive(reason)

    private suspend fun runExclusive(reason: SyncReason): SyncResult? = mutex.withLock {
        val session = sessionProvider() ?: return@withLock null
        val outcome = runner.runOutcome(session, reason)
        if (outcome.pulled) {
            pulledOwners.value = pulledOwners.value + session.owner
        }
        // kéo hỏng một bước vẫn đã ghi các bước còn lại: làm mới màn hình (không phát khi mất mạng/cần đăng nhập)
        if (outcome.pulled || outcome.pullRan) _changes.tryEmit(Unit)
        // owner chưa từng kéo thì lượt nào cũng có kéo (planRun), nên DONE mà không `pulled` = kéo hỏng một bước
        if (outcome.result != SyncResult.DONE || !outcome.pulled) {
            failedRuns.update { it + (session.owner to ((it[session.owner] ?: 0) + 1)) }
        }
        synchronized(lock) {
            retryJob?.cancel()
            retryJob = null
            if (outcome.result == SyncResult.OFFLINE) {
                val delayMs = backoffDelayMs(outcome.offlineFailures)
                retryJob = scope.launch {
                    delay(delayMs)
                    request(SyncReason.RETRY)
                }
            }
        }
        outcome.result
    }

    /** Gộp nhiều lần ghi trong [debounceMs] thành một lượt `WRITE`. */
    fun poke() {
        synchronized(lock) {
            if (pokeJob?.isActive == true) return
            pokeJob = scope.launch {
                delay(debounceMs)
                request(SyncReason.WRITE)
            }
        }
    }

    suspend fun awaitInitialPull(session: SyncSession) {
        val owner = session.owner
        if (synchronized(lock) { owner in waitedOwners }) return
        if (owner in pulledOwners.value || runner.hasPulled(owner)) return
        // đang cần đăng nhập lại: không lượt nào kéo được, đừng bắt màn chờ
        if (runner.needsLogin(owner)) return
        val failedBefore = failedRuns.value[owner] ?: 0
        request(SyncReason.STARTUP)
        // thôi chờ khi đã kéo xong, hoặc một lượt của owner này kết thúc mà không kéo xong
        withTimeoutOrNull(initialWaitMs) {
            combine(pulledOwners, failedRuns) { pulled, failed ->
                owner in pulled || (failed[owner] ?: 0) > failedBefore
            }.first { it }
        }
        synchronized(lock) { waitedOwners += owner }
    }

    /** Lần [onLoggedIn] gần nhất (gỡ cờ chạy nền). */
    @Volatile private var loginJob: Job? = null

    /** Owner đang cần đăng nhập lại (401). Chờ lần đăng nhập vừa xảy ra gỡ cờ xong rồi mới đọc. */
    suspend fun needsLogin(owner: String): Boolean {
        loginJob?.join()
        return runner.needsLogin(owner)
    }

    /** Vừa đăng nhập: gỡ cờ 401 rồi chạy lượt `LOGIN` (gửi + kéo). Chờ gỡ cờ xong. */
    suspend fun onLoggedInNow() {
        val owner = sessionProvider()?.owner ?: return
        mutex.withLock { runner.markLoggedIn(owner) }
        request(SyncReason.LOGIN)
    }

    fun onLoggedIn() {
        loginJob = scope.launch {
            try {
                onLoggedInNow()
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.d(TAG, "onLoggedIn failed: ${e.message}")
            }
        }
    }

    /**
     * Đăng xuất trong Mutex lõi (không chồng với lượt đang chạy): gửi tối đa [pushTimeoutMs], xoá
     * bản sao nếu chưa đăng nhập lại cùng owner, rồi quên trạng thái "đã kéo" của owner.
     */
    suspend fun logout(session: SyncSession, pushTimeoutMs: Long, currentOwner: () -> String?) {
        synchronized(lock) {
            pokeJob?.cancel(); pokeJob = null
            retryJob?.cancel(); retryJob = null
        }
        exclusive(session.owner) { runner.logout(session, pushTimeoutMs, currentOwner) }
    }

    fun logoutInBackground(session: SyncSession, pushTimeoutMs: Long, currentOwner: () -> String?) {
        scope.launch {
            try {
                logout(session, pushTimeoutMs, currentOwner)
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.d(TAG, "logout failed: ${e.message}")
            }
        }
    }

    /** Xoá sạch owner giữa các lượt rồi quên trạng thái của nó. */
    suspend fun wipeOwner(owner: String) = exclusive(owner) { runner.wipeOwner(owner) }

    /** Chạy [action] giữa các lượt (không chồng với gửi / kéo) rồi quên trạng thái của owner. */
    suspend fun exclusive(owner: String, action: suspend () -> Unit) = mutex.withLock {
        action()
        pulledOwners.value = pulledOwners.value - owner
        synchronized(lock) { waitedOwners -= owner }
    }

    private companion object {
        const val TAG = "GenTubeSync"
    }
}

object SyncEngine : SyncHooks {
    private const val TAG = "GenTubeSync"

    private val core: SyncEngineCore by lazy {
        val db = DatabaseHolder.Database
        SyncEngineCore(
            runner = SyncRunner(db, ::apiFor) { System.currentTimeMillis() },
            sessionProvider = { SyncSession.current() },
            debounceMs = SyncPolicy.WRITE_DEBOUNCE_MS,
            initialWaitMs = SyncPolicy.INITIAL_PULL_WAIT_MS,
            scope = safeIoScope { Log.d(TAG, "engine error: ${it.message}") }
        )
    }

    private var cachedApi: Triple<String, String, LibreTubeSyncServerApi>? = null

    @Synchronized
    private fun apiFor(session: SyncSession): LibreTubeSyncServerApi {
        cachedApi?.let { (url, token, api) ->
            if (url == session.baseUrl && token == session.token) return api
        }
        val api = RetrofitInstance.buildRetrofitInstance<LibreTubeSyncServerApi>(
            session.baseUrl,
            headersAccessor = { mapOf("Authorization" to session.token) }
        )
        cachedApi = Triple(session.baseUrl, session.token, api)
        return api
    }

    /** Phát sau mỗi lần kéo hoàn tất. */
    val changes: SharedFlow<Unit> get() = core.changes

    fun request(reason: SyncReason) = core.request(reason)

    /** null khi không có phiên. */
    suspend fun runNow(reason: SyncReason): SyncResult? = core.runNow(reason)

    override fun poke() = core.poke()

    override suspend fun awaitInitialPull(session: SyncSession) = core.awaitInitialPull(session)

    override suspend fun wipeOwner(owner: String) = core.wipeOwner(owner)

    /** Vừa đăng nhập (mật khẩu / OIDC / kết nối): gỡ cờ 401 và chạy lượt `LOGIN`. */
    fun onLoggedIn() = core.onLoggedIn()

    /** Đăng xuất: huỷ hẹn, nền gửi tối đa 5 giây bằng phiên đã chụp rồi xoá bản sao (giữ hàng đợi). */
    fun logoutInBackground(session: SyncSession) =
        core.logoutInBackground(session, SyncPolicy.LOGOUT_PUSH_TIMEOUT_MS) { SyncSession.current()?.owner }

    suspend fun needsLogin(owner: String): Boolean = core.needsLogin(owner)

    private var started = false

    @Synchronized
    fun start(app: Application) {
        if (started) return
        started = true

        var activities = 0
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                if (++activities == 1) request(SyncReason.FOREGROUND)
            }

            override fun onActivityStopped(activity: Activity) {
                if (activities > 0) activities--
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })

        try {
            val cm = app.getSystemService(ConnectivityManager::class.java)
            cm?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = request(SyncReason.NETWORK)
            })
        } catch (e: Exception) {
            Log.d(TAG, "network callback: ${e.message}")
        }

        try {
            val work = PeriodicWorkRequestBuilder<SyncWorker>(SyncPolicy.PERIODIC_SYNC_HOURS, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(app).enqueueUniquePeriodicWork(
                SyncPolicy.SYNC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                work
            )
        } catch (e: Exception) {
            Log.d(TAG, "work: ${e.message}")
        }
    }
}
