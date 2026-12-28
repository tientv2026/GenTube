package com.github.libretube.repo

import com.github.libretube.constants.PreferenceKeys
import com.github.libretube.api.RetrofitInstance
import com.github.libretube.extensions.sha256Sum
import com.github.libretube.enums.SyncServerType
import com.github.libretube.helpers.PreferenceHelper

object UserDataRepositoryHelper {
    // Playlist visits are local even when video history is synced. Keep accounts separate.
    val playlistHistoryOwner: String
        get() {
            if (!loggedIn) return "local"
            val server = when (syncServerType) {
                SyncServerType.PIPED -> RetrofitInstance.pipedAuthUrl
                SyncServerType.LIBRETUBE -> RetrofitInstance.libretubeSyncServerUrl
                SyncServerType.NONE -> return "local"
            }
            return "$syncServerType\n$server\n${PreferenceHelper.getUsername()}".sha256Sum()
        }
    private val loggedIn get() = PreferenceHelper.getToken().isNotBlank()
    val syncServerType: SyncServerType
        get() = when (PreferenceHelper.getString(PreferenceKeys.SYNC_SERVER_TYPE, "none")) {
            "piped" -> SyncServerType.PIPED
            "libretube" -> SyncServerType.LIBRETUBE
            else -> SyncServerType.NONE
        }

    @Deprecated("DO NOT use this directly, use the wrappers from PlaylistHelper and SubscriptionHelper instead!")
    val userDataRepository: UserDataRepository
        get() = when (syncServerType) {
            SyncServerType.PIPED -> PipedUserDataRepository()
            SyncServerType.LIBRETUBE -> com.github.libretube.sync.SyncSession.current()
                ?.let { CachedSyncUserDataRepository(it, com.github.libretube.sync.SyncEngine) }
                ?: LibreTubeSyncServerUserDataRepository()
            else -> LocalUserDataRepository()
        }

    @Deprecated("DO NOT use this directly, use the wrappers from SubscriptionHelper instead!")
    val feedRepository: FeedRepository
        get() = when (syncServerType to loggedIn) {
            SyncServerType.PIPED to true -> PipedAccountFeedRepository()
            else -> LocalFeedRepository()
        }
}
