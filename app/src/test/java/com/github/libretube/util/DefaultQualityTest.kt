package com.github.libretube.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DefaultQualityTest {
    @Test fun writesAllFourKeys() {
        assertEquals(
            listOf("default_res", "default_res_mobile", "default_res_no_fullscreen", "default_res_mobile_no_fullscreen"),
            DefaultQuality.KEYS
        )
        assertEquals(
            DefaultQuality.KEYS.associateWith { "1080p" },
            DefaultQuality.valuesToWrite("1080p")
        )
    }

    @Test fun commonValueWhenAllEqual() {
        assertEquals("720p", DefaultQuality.commonValue(listOf("720p", "720p", "720p", "720p")))
        assertEquals("", DefaultQuality.commonValue(listOf("", "", "", "")))
    }

    @Test fun nullWhenTheyDiffer() {
        assertNull(DefaultQuality.commonValue(listOf("720p", "480p", "720p", "720p")))
        assertNull(DefaultQuality.commonValue(listOf("", "720p", "", "")))
        assertNull(DefaultQuality.commonValue(emptyList()))
    }
}
