package com.github.libretube.util

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeLabelTest {
    @Test fun formatsLikeThePlayerClock() {
        assertEquals("0:00", clockLabel(0)); assertEquals("1:05", clockLabel(65))
        assertEquals("23:14", clockLabel(1394)); assertEquals("1:00:00", clockLabel(3600))
        assertEquals("1:02:05", clockLabel(3725)); assertEquals("0:00", clockLabel(-5))
    }
}
