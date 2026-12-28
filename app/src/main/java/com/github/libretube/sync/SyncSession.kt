package com.github.libretube.sync

import com.github.libretube.api.RetrofitInstance
import com.github.libretube.enums.SyncServerType
import com.github.libretube.helpers.PreferenceHelper
import com.github.libretube.repo.UserDataRepositoryHelper

/** Ảnh chụp phiên đồng bộ: tài khoản, máy chủ và token tại một thời điểm. */
data class SyncSession(val owner: String, val baseUrl: String, val token: String) {
    companion object {
        /** null trừ khi đang dùng bản sao (Tài khoản GenTube + đã có token). */
        fun current(): SyncSession? {
            val token = PreferenceHelper.getToken()
            if (!useCachedSync(UserDataRepositoryHelper.syncServerType, token)) return null
            return SyncSession(
                UserDataRepositoryHelper.playlistHistoryOwner,
                RetrofitInstance.libretubeSyncServerUrl,
                token
            )
        }
    }
}

fun useCachedSync(type: SyncServerType, token: String): Boolean =
    type == SyncServerType.LIBRETUBE && token.isNotBlank()

/** Hiện "Cần đăng nhập lại" chỉ khi owner đã tra vẫn là phiên hiện tại (đăng xuất giữa chừng thì bỏ). */
fun shouldShowNeedsLogin(lookedUpOwner: String, currentOwner: String?, needsLogin: Boolean): Boolean =
    needsLogin && currentOwner == lookedUpOwner
