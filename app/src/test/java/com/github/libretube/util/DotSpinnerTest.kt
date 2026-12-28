package com.github.libretube.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DotSpinnerTest {
    @Test
    fun headDotIsDarkestAndLargest() {
        val head = DotSpinner.style(index = 3, head = 3)
        assertEquals(1f, head.alpha, 0.0001f)
        assertEquals(1f, head.scale, 0.0001f)
    }

    @Test
    fun dotJustAheadOfHeadIsFaintest() {
        // Quay theo chiều kim đồng hồ: chấm ngay phía trước đầu là chấm nhạt và nhỏ nhất.
        val ahead = DotSpinner.style(index = 4, head = 3)
        assertEquals(DotSpinner.MIN_ALPHA, ahead.alpha, 0.0001f)
        assertEquals(DotSpinner.MIN_SCALE, ahead.scale, 0.0001f)
    }

    @Test
    fun dotsFadeStepByStepBehindHead() {
        val head = 7
        val trail = (0 until DotSpinner.COUNT).map { DotSpinner.style((head - it).mod(DotSpinner.COUNT), head) }
        trail.zipWithNext().forEach { (newer, older) ->
            assertTrue("alpha phải giảm dần: $newer -> $older", older.alpha < newer.alpha)
            assertTrue("cỡ phải giảm dần: $newer -> $older", older.scale < newer.scale)
        }
    }

    @Test
    fun headWrapsAroundCount() {
        assertEquals(DotSpinner.style(0, 0), DotSpinner.style(0, DotSpinner.COUNT))
    }
}
