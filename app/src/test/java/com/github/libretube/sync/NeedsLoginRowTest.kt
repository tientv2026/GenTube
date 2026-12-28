package com.github.libretube.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Quyết định hiện "Cần đăng nhập lại" ở dòng tài khoản (tách khỏi Fragment để thử được). */
class NeedsLoginRowTest {
    @Test fun shows_whenNeedsLoginAndSameOwnerStillCurrent() =
        assertTrue(shouldShowNeedsLogin("A", "A", true))

    @Test fun hidden_whenNotNeedsLogin() = assertFalse(shouldShowNeedsLogin("A", "A", false))

    @Test fun hidden_whenLoggedOutBeforeLookupFinished() = assertFalse(shouldShowNeedsLogin("A", null, true))

    @Test fun hidden_whenAnotherOwnerIsNowCurrent() = assertFalse(shouldShowNeedsLogin("A", "B", true))
}
