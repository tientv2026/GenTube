package com.github.libretube.util

import org.junit.Assert.assertEquals
import org.junit.Test

class StorageChoiceTest {
    @Test fun currentPlaceNeedsALiveSession() {
        assertEquals(StorageChoice.GENTUBE, storageChoiceOf("libretube", loggedIn = true))
        assertEquals(StorageChoice.PIPED, storageChoiceOf("piped", loggedIn = true))
        assertEquals(StorageChoice.LOCAL, storageChoiceOf("libretube", loggedIn = false))
        assertEquals(StorageChoice.LOCAL, storageChoiceOf("none", loggedIn = true))
        assertEquals(StorageChoice.LOCAL, storageChoiceOf("", loggedIn = false))
    }

    @Test fun preferenceValuesStayCompatible() =
        assertEquals(listOf("none", "libretube", "piped"), StorageChoice.entries.map(::syncServerValue))

    @Test fun welcomeLocalSavesDirectly() =
        assertEquals(StorageAction.USE_LOCAL, storageActionFor(null, StorageChoice.LOCAL))

    @Test fun leavingAnAccountForLocalAsksToSignOut() {
        assertEquals(StorageAction.CONFIRM_LOGOUT, storageActionFor(StorageChoice.GENTUBE, StorageChoice.LOCAL))
        assertEquals(StorageAction.CONFIRM_LOGOUT, storageActionFor(StorageChoice.PIPED, StorageChoice.LOCAL))
    }

    @Test fun pickingAnAccountAlwaysConnectsFirst() {
        assertEquals(StorageAction.CONNECT_GENTUBE, storageActionFor(StorageChoice.LOCAL, StorageChoice.GENTUBE))
        assertEquals(StorageAction.CONNECT_PIPED, storageActionFor(StorageChoice.GENTUBE, StorageChoice.PIPED))
        assertEquals(StorageAction.CONNECT_GENTUBE, storageActionFor(null, StorageChoice.GENTUBE))
    }

    @Test fun pickingTheCurrentPlaceDoesNothing() =
        StorageChoice.entries.forEach { assertEquals(StorageAction.STAY, storageActionFor(it, it)) }

    // Review focus 5: a card tap is only a trial. When the dialog/sheet closes, the cards show
    // the real place (stored type + live session), never the card that was tried.
    @Test fun cancelledConnectShowsTheRealPlace() {
        // tried GenTube from local, closed the sheet: type still none, no token
        assertEquals(StorageChoice.LOCAL, selectionAfterClose(StorageChoice.GENTUBE, "none", loggedIn = false))
        // tried Piped while on GenTube, cancelled: still GenTube
        assertEquals(StorageChoice.GENTUBE, selectionAfterClose(StorageChoice.PIPED, "libretube", loggedIn = true))
    }

    @Test fun connectionErrorKeepsTheRealPlace() {
        // failed login: nothing was stored, type unchanged
        assertEquals(StorageChoice.LOCAL, selectionAfterClose(StorageChoice.PIPED, "none", loggedIn = false))
        assertEquals(StorageChoice.PIPED, selectionAfterClose(StorageChoice.GENTUBE, "piped", loggedIn = true))
    }

    @Test fun cancelledSignOutKeepsTheAccount() =
        assertEquals(StorageChoice.GENTUBE, selectionAfterClose(StorageChoice.LOCAL, "libretube", loggedIn = true))

    @Test fun serverChangeThatDropsTheSessionFallsBackToLocal() {
        // changing the Piped instance / GenTube address clears the token but keeps the type
        assertEquals(StorageChoice.LOCAL, selectionAfterClose(StorageChoice.PIPED, "piped", loggedIn = false))
        assertEquals(StorageChoice.LOCAL, selectionAfterClose(StorageChoice.GENTUBE, "libretube", loggedIn = false))
    }

    @Test fun successfulConnectShowsTheNewPlace() =
        assertEquals(StorageChoice.PIPED, selectionAfterClose(StorageChoice.PIPED, "piped", loggedIn = true))

    @Test fun rotationDoesNotCountAsClosing() {
        assertEquals(false, shouldRefreshOnFragmentGone(isRemoving = false))
        assertEquals(true, shouldRefreshOnFragmentGone(isRemoving = true))
    }
}
