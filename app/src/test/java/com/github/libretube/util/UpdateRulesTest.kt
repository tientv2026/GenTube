package com.github.libretube.util

import com.github.libretube.obj.update.UpdateAsset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateRulesTest {
    @Test
    fun `a higher version on GitHub is an update`() {
        assertTrue(UpdateRules.isNewer("GenTube 32.2", "32.1"))
        assertTrue(UpdateRules.isNewer("v33.0", "32.9"))
        // 32.10 is after 32.9, even though "3210" vs "329" compares the same way only by luck
        assertTrue(UpdateRules.isNewer("GenTube 32.10", "32.9"))
        assertTrue(UpdateRules.isNewer("GenTube 32.1.1", "32.1"))
    }

    @Test
    fun `the same or an older version is not an update`() {
        assertFalse(UpdateRules.isNewer("GenTube 32.1", "32.1"))
        // the old check only asked "is it different", so it offered to go back to an older build
        assertFalse(UpdateRules.isNewer("GenTube 32.1", "32.2"))
        assertFalse(UpdateRules.isNewer("GenTube 32.9", "32.10"))
        assertFalse(UpdateRules.isNewer("GenTube 32.1", "32.1.0"))
    }

    @Test
    fun `a release name without a version is never an update`() {
        assertFalse(UpdateRules.isNewer("GenTube", "32.1"))
    }

    @Test
    fun `checks at most once a day`() {
        val day = 24 * 60 * 60 * 1000L
        assertTrue(UpdateRules.isCheckDue(lastCheck = 0, now = 5 * day))
        assertFalse(UpdateRules.isCheckDue(lastCheck = 5 * day, now = 5 * day + day - 1))
        assertTrue(UpdateRules.isCheckDue(lastCheck = 5 * day, now = 6 * day))
        // the phone's clock was set back: check instead of waiting for a day that never comes
        assertTrue(UpdateRules.isCheckDue(lastCheck = 6 * day, now = 5 * day))
    }

    @Test
    fun `picks the apk among the release files`() {
        val assets = listOf(
            UpdateAsset("checksums.txt", "https://example.invalid/checksums.txt"),
            UpdateAsset("GenTube-32.2.apk", "https://example.invalid/GenTube-32.2.apk")
        )
        assertEquals("https://example.invalid/GenTube-32.2.apk", UpdateRules.apkUrl(assets))
        assertNull(UpdateRules.apkUrl(listOf(UpdateAsset("notes.md", "https://example.invalid/notes.md"))))
    }

    @Test
    fun `the in-app notes leave out how to install from the release page`() {
        val body = "- Tự sang tập sau\n- Đỡ tốn dữ liệu\n\n## Cách cài\n\nTải tệp GenTube-32.2.apk bên dưới."
        val notes = UpdateRules.notesForApp(body)
        assertTrue(notes.contains("Tự sang tập sau"))
        assertFalse(notes.contains("Cách cài"))
        assertFalse(notes.contains("GenTube-32.2.apk"))
        // notes without that part are shown whole
        assertEquals("- Tự sang tập sau", UpdateRules.notesForApp("- Tự sang tập sau"))
    }
}
