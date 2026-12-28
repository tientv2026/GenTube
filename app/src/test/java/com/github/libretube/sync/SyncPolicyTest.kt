package com.github.libretube.sync

import com.github.libretube.db.obj.SyncState
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncPolicyTest {
    private val now = 10_000_000L
    private fun state(lastPullAt: Long? = null, needsLogin: Boolean = false) =
        SyncState("A", lastPullAt = lastPullAt, needsLogin = needsLogin)

    @Test fun backoffSequence() {
        assertEquals(
            listOf(30_000L, 120_000L, 600_000L, 3_600_000L, 21_600_000L, 21_600_000L, 21_600_000L),
            listOf(1, 2, 3, 4, 5, 6, 9).map(::backoffDelayMs)
        )
    }

    @Test fun offlineRetryDelaysGrowToSixHours() {
        assertEquals(
            listOf(30_000L, 120_000L, 600_000L, 3_600_000L, 21_600_000L, 21_600_000L, 21_600_000L),
            (1..7).map(::backoffDelayMs)
        )
    }

    @Test fun foregroundWithinTwoMinutes_pushOnly() {
        assertEquals(
            RunPlan(true, false),
            planRun(SyncReason.FOREGROUND, state(lastPullAt = now - 60_000), now)
        )
        assertEquals(
            RunPlan(true, false),
            planRun(SyncReason.WRITE, state(lastPullAt = now - 119_999), now)
        )
    }

    @Test fun foregroundAfterTwoMinutes_pushAndPull() {
        for (r in listOf(SyncReason.FOREGROUND, SyncReason.NETWORK, SyncReason.PERIODIC, SyncReason.WRITE)) {
            assertEquals(RunPlan(true, true), planRun(r, state(lastPullAt = now - 120_000), now))
        }
    }

    @Test fun manualAndLoginAlwaysPull() {
        for (r in listOf(SyncReason.MANUAL, SyncReason.LOGIN)) {
            assertEquals(RunPlan(true, true), planRun(r, state(lastPullAt = now - 1_000), now))
        }
    }

    @Test fun neverPulled_alwaysPull() {
        assertEquals(RunPlan(true, true), planRun(SyncReason.WRITE, state(lastPullAt = null), now))
        assertEquals(RunPlan(true, true), planRun(SyncReason.FOREGROUND, null, now))
    }

    @Test fun needsLogin_blocksAllButLogin() {
        val s = state(lastPullAt = now - 999_999, needsLogin = true)
        for (r in SyncReason.values().filter { it != SyncReason.LOGIN }) {
            assertEquals("$r", RunPlan(false, false), planRun(r, s, now))
        }
        assertEquals(RunPlan(true, true), planRun(SyncReason.LOGIN, s, now))
    }
}
