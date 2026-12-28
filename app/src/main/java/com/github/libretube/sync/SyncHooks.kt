package com.github.libretube.sync

/** Cầu nối từ kho dữ liệu sang bộ đồng bộ (do Task sau cài đặt). */
interface SyncHooks {
    /** Báo có thay đổi mới ở hàng đợi; trả về ngay. */
    fun poke()

    /** Lần đọc danh sách đầu của owner: chờ lần kéo đầu (có hạn giờ). */
    suspend fun awaitInitialPull(session: SyncSession)

    /** Xoá sạch dữ liệu đồng bộ của owner (sau khi xoá tài khoản thành công). */
    suspend fun wipeOwner(owner: String)
}
