package com.github.libretube.util

import org.junit.Assert.assertEquals
import org.junit.Test

class OrderedTargetQueueTest {
    private class FakePlayer {
        val log = mutableListOf<String>()
        var volume = 1f
            set(value) {
                field = value
                log += "volume=$value"
            }
    }

    @Test
    fun opsQueuedBeforeConnectRunInOrderAndStopLeavesVolumeRestored() {
        val player = FakePlayer()
        val queue = OrderedTargetQueue<FakePlayer> { it.log += "release" }

        // sleep timer: fade ticks, mute, then stop — all before the controller connected
        queue.run { it.volume = 0.25f }
        queue.run { it.volume = 0f }
        queue.close {
            it.log += "pause"
            it.volume = 1f
        }
        queue.attach(player)

        assertEquals(
            listOf("volume=0.25", "volume=0.0", "pause", "volume=1.0", "release"),
            player.log
        )
        assertEquals(1f, player.volume)
    }

    @Test
    fun opsAfterConnectRunImmediately() {
        val player = FakePlayer()
        val queue = OrderedTargetQueue<FakePlayer> {}
        queue.attach(player)
        queue.run { it.volume = 0.5f }
        assertEquals(listOf("volume=0.5"), player.log)
    }

    @Test
    fun nothingRunsAfterClose() {
        val player = FakePlayer()
        val queue = OrderedTargetQueue<FakePlayer> { it.log += "release" }
        queue.attach(player)
        queue.close { it.volume = 1f }
        queue.run { it.volume = 0f } // a late fade tick must not mute the surviving player
        assertEquals(listOf("volume=1.0", "release"), player.log)
        assertEquals(1f, player.volume)
    }

    @Test
    fun failingOpDoesNotSkipTheRestOrTheRelease() {
        val player = FakePlayer()
        val queue = OrderedTargetQueue<FakePlayer> { it.log += "release" }
        queue.run { error("boom") }
        queue.close { it.volume = 1f }
        queue.attach(player)
        assertEquals(listOf("volume=1.0", "release"), player.log)
    }
}
