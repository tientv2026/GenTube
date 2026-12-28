package com.github.libretube.ui.sheets

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OneShotTest {
    @Test
    fun onlyFirstClaimSucceeds() {
        val shot = OneShot()
        assertTrue(shot.tryClaim())
        assertFalse(shot.tryClaim())
        assertFalse(shot.tryClaim())
    }
}
