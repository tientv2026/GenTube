package com.github.libretube.util

/** The three places user data can live (spec section "Đồng bộ", option A). */
enum class StorageChoice { LOCAL, GENTUBE, PIPED }

enum class StorageAction { STAY, USE_LOCAL, CONFIRM_LOGOUT, CONNECT_GENTUBE, CONNECT_PIPED }

/** The place data really lives: an account type only counts while a session is alive. */
fun storageChoiceOf(syncServerType: String, loggedIn: Boolean): StorageChoice = when {
    loggedIn && syncServerType == "libretube" -> StorageChoice.GENTUBE
    loggedIn && syncServerType == "piped" -> StorageChoice.PIPED
    else -> StorageChoice.LOCAL
}

/** Value of the `sync_server` preference; must stay compatible with `SyncServerType`. */
fun syncServerValue(choice: StorageChoice): String = when (choice) {
    StorageChoice.LOCAL -> "none"
    StorageChoice.GENTUBE -> "libretube"
    StorageChoice.PIPED -> "piped"
}

/** What tapping [picked] means. [current] null = nothing chosen yet (welcome screen). */
fun storageActionFor(current: StorageChoice?, picked: StorageChoice): StorageAction = when {
    picked == current -> StorageAction.STAY
    picked == StorageChoice.GENTUBE -> StorageAction.CONNECT_GENTUBE
    picked == StorageChoice.PIPED -> StorageAction.CONNECT_PIPED
    current == null -> StorageAction.USE_LOCAL
    else -> StorageAction.CONFIRM_LOGOUT
}

/**
 * Card to show once a dialog/sheet closed (cancelled, failed or succeeded) or the session was
 * dropped. A tapped card ([shown]) is only a trial, so the answer comes from the real state.
 */
@Suppress("UNUSED_PARAMETER")
fun selectionAfterClose(shown: StorageChoice, syncServerType: String, loggedIn: Boolean): StorageChoice =
    storageChoiceOf(syncServerType, loggedIn)

/** A child fragment going away because of rotation (not removal) must not reset the trial. */
fun shouldRefreshOnFragmentGone(isRemoving: Boolean): Boolean = isRemoving
