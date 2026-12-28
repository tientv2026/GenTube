package com.github.libretube.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextSearchTest {
    @Test fun foldRemovesVietnameseMarksAndCase() {
        assertEquals("son tung m-tp", TextSearch.fold("Sơn Tùng M-TP"))
        assertEquals("den vau", TextSearch.fold("  Đen Vâu "))
        assertEquals("duong", TextSearch.fold("ĐƯỜNG"))
    }

    @Test fun matchRangeFindsUnaccentedQueryInOriginal() {
        assertEquals(0..7, TextSearch.matchRange("Sơn Tùng M-TP", "son tung"))
        assertEquals(4..6, TextSearch.matchRange("Bếp Nhà Mây", "nha"))
    }

    @Test fun matchRangeMapsBackToOriginalWithCombiningMarks() {
        assertEquals(0..4, TextSearch.matchRange("Tu\u0300ng", "tung"))
        assertEquals(2..4, TextSearch.matchRange("a Tu\u0300ng", "tu"))
    }

    @Test fun matchRangeReturnsNullForNoMatchOrBlankQuery() {
        assertNull(TextSearch.matchRange("TED-Ed", "zzz"))
        assertNull(TextSearch.matchRange("Vũ.", "  "))
    }

    @Test fun foldsLegacyEthAndCollapsesWhitespace() {
        assertEquals("den vau", TextSearch.fold("\u00D0en\u00A0  Vâu "))
    }

    @Test fun matchRangeIgnoresDoubleAndNonBreakingSpaces() {
        assertEquals(0..8, TextSearch.matchRange("Sơn  Tùng M-TP", "son tung"))
        assertEquals(0..7, TextSearch.matchRange("Sơn\u00A0Tùng", "son  tung"))
    }

    @Test fun matchRangeFoldsQueryLikeText() {
        assertEquals(0..3, TextSearch.matchRange("ΟΔΟΣ", "ΟΔΟΣ"))
    }
}
