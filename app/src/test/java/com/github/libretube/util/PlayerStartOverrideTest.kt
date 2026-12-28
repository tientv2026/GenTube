package com.github.libretube.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class PlayerStartOverrideTest {
    @Before fun clean() = PlayerStartOverride.reset()
    @Test fun requestIsUsedOnce() {
        PlayerStartOverride.request("a", 892_000, nowMs = 0)
        assertEquals(892_000L, PlayerStartOverride.consume("a", nowMs = 1_000))
        assertNull(PlayerStartOverride.consume("a", nowMs = 2_000))
    }
    @Test fun anotherVideoStartingDropsTheRequest() {
        PlayerStartOverride.request("a", 892_000, nowMs = 0)
        assertNull(PlayerStartOverride.consume("b", nowMs = 1_000))
        assertNull(PlayerStartOverride.consume("a", nowMs = 2_000))
    }
    @Test fun staleRequestIsIgnored() {
        PlayerStartOverride.request("a", 892_000, nowMs = 0)
        assertNull(PlayerStartOverride.consume("a", nowMs = 60_001))
    }
    @Test fun startFromBeginningIsZeroAndShowsNoResumeLine() {
        PlayerStartOverride.request("a", 0, nowMs = 0)
        assertEquals(0L, PlayerStartOverride.consume("a", nowMs = 10))
        assertNull(PlayerStartOverride.resumedAt("a"))
    }
    @Test fun resumeLineBelongsToTheResumedVideoOnly() {
        PlayerStartOverride.request("a", 892_000, nowMs = 0)
        PlayerStartOverride.consume("a", nowMs = 10)
        assertEquals(892_000L, PlayerStartOverride.resumedAt("a"))
        assertNull(PlayerStartOverride.resumedAt("b"))
        PlayerStartOverride.consume("b", nowMs = 20)
        assertNull(PlayerStartOverride.resumedAt("a"))
    }
    @Test fun staleConsumeClearsResumeLine() {
        PlayerStartOverride.request("a", 892_000, nowMs = 0)
        PlayerStartOverride.consume("a", nowMs = 10)
        PlayerStartOverride.request("a", 5_000, nowMs = 100)
        assertNull(PlayerStartOverride.consume("a", nowMs = 100_000))
        assertNull(PlayerStartOverride.resumedAt("a"))
    }
    @Test fun newRequestReplacesOldOne() {
        PlayerStartOverride.request("a", 1_000, nowMs = 0)
        PlayerStartOverride.request("b", 2_000, nowMs = 5)
        assertNull(PlayerStartOverride.consume("a", nowMs = 10))
    }
}
