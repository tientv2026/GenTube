package com.github.libretube.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.github.libretube.db.obj.SyncBookmark
import com.github.libretube.db.obj.SyncGroup
import com.github.libretube.db.obj.SyncGroupChannel
import com.github.libretube.db.obj.SyncOutbox
import com.github.libretube.db.obj.SyncPlaylist
import com.github.libretube.db.obj.SyncPlaylistVideo
import com.github.libretube.db.obj.SyncState
import com.github.libretube.db.obj.SyncSubscription
import com.github.libretube.db.obj.SyncWatch

@Dao
abstract class SyncDao {
    // ---- Đăng ký kênh
    @Query("SELECT * FROM syncSubscription WHERE owner = :owner")
    abstract suspend fun subscriptions(owner: String): List<SyncSubscription>

    @Query("SELECT * FROM syncSubscription WHERE owner = :owner AND channelId = :channelId")
    abstract suspend fun subscription(owner: String, channelId: String): SyncSubscription?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertSubscriptions(rows: List<SyncSubscription>)

    @Query("DELETE FROM syncSubscription WHERE owner = :owner AND channelId = :channelId")
    abstract suspend fun deleteSubscription(owner: String, channelId: String)

    // ---- Nhóm
    @Query("SELECT * FROM syncGroup WHERE owner = :owner ORDER BY position")
    abstract suspend fun groups(owner: String): List<SyncGroup>

    @Query("SELECT * FROM syncGroup WHERE owner = :owner AND localId = :localId")
    abstract suspend fun group(owner: String, localId: String): SyncGroup?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertGroups(rows: List<SyncGroup>)

    @Query("DELETE FROM syncGroup WHERE owner = :owner AND localId = :localId")
    abstract suspend fun deleteGroup(owner: String, localId: String)

    // ---- Kênh trong nhóm
    @Query("SELECT * FROM syncGroupChannel WHERE owner = :owner")
    abstract suspend fun groupChannels(owner: String): List<SyncGroupChannel>

    @Query("SELECT * FROM syncGroupChannel WHERE owner = :owner AND groupLocalId = :groupLocalId AND channelId = :channelId")
    abstract suspend fun groupChannel(owner: String, groupLocalId: String, channelId: String): SyncGroupChannel?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertGroupChannels(rows: List<SyncGroupChannel>)

    @Query("DELETE FROM syncGroupChannel WHERE owner = :owner AND groupLocalId = :groupLocalId AND channelId = :channelId")
    abstract suspend fun deleteGroupChannel(owner: String, groupLocalId: String, channelId: String)

    @Query("DELETE FROM syncGroupChannel WHERE owner = :owner AND channelId = :channelId")
    abstract suspend fun deleteChannelFromAllGroups(owner: String, channelId: String)

    // ---- Playlist
    @Query("SELECT * FROM syncPlaylist WHERE owner = :owner ORDER BY id")
    abstract suspend fun playlists(owner: String): List<SyncPlaylist>

    @Query("SELECT * FROM syncPlaylist WHERE owner = :owner AND id = :id")
    abstract suspend fun playlist(owner: String, id: String): SyncPlaylist?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertPlaylists(rows: List<SyncPlaylist>)

    @Query("DELETE FROM syncPlaylist WHERE owner = :owner AND id = :id")
    abstract suspend fun deletePlaylist(owner: String, id: String)

    // ---- Video trong playlist
    @Query("SELECT * FROM syncPlaylistVideo WHERE owner = :owner AND playlistId = :playlistId ORDER BY position")
    abstract suspend fun playlistVideos(owner: String, playlistId: String): List<SyncPlaylistVideo>

    @Query("SELECT * FROM syncPlaylistVideo WHERE owner = :owner AND playlistId = :playlistId AND videoId = :videoId")
    abstract suspend fun playlistVideo(owner: String, playlistId: String, videoId: String): SyncPlaylistVideo?

    @Query("SELECT MAX(position) FROM syncPlaylistVideo WHERE owner = :owner AND playlistId = :playlistId")
    abstract suspend fun maxVideoPosition(owner: String, playlistId: String): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertPlaylistVideos(rows: List<SyncPlaylistVideo>)

    @Query("DELETE FROM syncPlaylistVideo WHERE owner = :owner AND playlistId = :playlistId AND videoId = :videoId")
    abstract suspend fun deletePlaylistVideo(owner: String, playlistId: String, videoId: String)

    // ---- Đánh dấu playlist
    @Query("SELECT * FROM syncBookmark WHERE owner = :owner")
    abstract suspend fun bookmarks(owner: String): List<SyncBookmark>

    @Query("SELECT * FROM syncBookmark WHERE owner = :owner AND playlistId = :playlistId")
    abstract suspend fun bookmark(owner: String, playlistId: String): SyncBookmark?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertBookmarks(rows: List<SyncBookmark>)

    @Query("DELETE FROM syncBookmark WHERE owner = :owner AND playlistId = :playlistId")
    abstract suspend fun deleteBookmark(owner: String, playlistId: String)

    // ---- Lịch sử xem / vị trí xem
    @Query("SELECT * FROM syncWatch WHERE owner = :owner")
    abstract suspend fun watches(owner: String): List<SyncWatch>

    @Query("SELECT * FROM syncWatch WHERE owner = :owner AND videoId = :videoId")
    abstract suspend fun watch(owner: String, videoId: String): SyncWatch?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertWatch(rows: List<SyncWatch>)

    @Query("DELETE FROM syncWatch WHERE owner = :owner AND videoId = :videoId")
    abstract suspend fun deleteWatch(owner: String, videoId: String)

    @Query("DELETE FROM syncWatch WHERE owner = :owner")
    abstract suspend fun deleteAllWatch(owner: String)

    @Query(
        "SELECT * FROM syncWatch WHERE owner = :owner AND title IS NOT NULL " +
            "AND (:finished IS NULL OR finished = :finished) " +
            "AND (addedDate < :beforeDate OR (addedDate = :beforeDate AND videoId < :beforeId)) " +
            "ORDER BY addedDate DESC, videoId DESC LIMIT :limit"
    )
    abstract suspend fun historyPage(
        owner: String,
        finished: Boolean?,
        beforeDate: Long,
        beforeId: String,
        limit: Int
    ): List<SyncWatch>

    @Query("SELECT COUNT(*) FROM syncWatch WHERE owner = :owner AND title IS NOT NULL")
    abstract suspend fun historyCount(owner: String): Int

    // ---- Hàng đợi gửi
    @Insert
    abstract suspend fun insertOutbox(row: SyncOutbox): Long

    @Query("SELECT * FROM syncOutbox WHERE owner = :owner ORDER BY id")
    abstract suspend fun outbox(owner: String): List<SyncOutbox>

    @Query("SELECT * FROM syncOutbox WHERE owner = :owner AND targetKey = :targetKey ORDER BY id")
    abstract suspend fun outboxByKey(owner: String, targetKey: String): List<SyncOutbox>

    @Update
    abstract suspend fun updateOutbox(row: SyncOutbox)

    /** Chỉ đổi cột, không ghi đè payload mà Outbox.enqueue có thể vừa gộp vào. */
    @Query("UPDATE syncOutbox SET sentBefore = 1 WHERE id = :id")
    abstract suspend fun markOutboxSent(id: Long)

    @Query("SELECT * FROM syncOutbox WHERE id = :id")
    abstract suspend fun outboxRow(id: Long): SyncOutbox?

    @Query(
        "UPDATE syncOutbox SET sentBefore = 1, attempts = :attempts, nextAttemptAt = :nextAttemptAt, " +
            "lastError = :lastError WHERE id = :id"
    )
    abstract suspend fun markOutboxFailed(id: Long, attempts: Int, nextAttemptAt: Long, lastError: String?)

    @Query("UPDATE syncOutbox SET payload = :payload WHERE id = :id")
    abstract suspend fun setOutboxPayload(id: Long, payload: String)

    @Query("DELETE FROM syncOutbox WHERE id = :id")
    abstract suspend fun deleteOutbox(id: Long)

    @Query("SELECT COUNT(*) FROM syncOutbox WHERE owner = :owner")
    abstract suspend fun outboxCount(owner: String): Int

    // ---- Trạng thái
    @Query("SELECT * FROM syncState WHERE owner = :owner")
    abstract suspend fun state(owner: String): SyncState?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertState(state: SyncState)

    // ---- Dọn
    /** Xoá bản sao + trạng thái của owner, GIỮ hàng đợi gửi. */
    @Transaction
    open suspend fun clearCopy(owner: String) {
        deleteAllSubscriptions(owner)
        deleteAllGroups(owner)
        deleteAllGroupChannels(owner)
        deleteAllPlaylists(owner)
        deleteAllPlaylistVideos(owner)
        deleteAllBookmarks(owner)
        deleteAllWatch(owner)
        deleteState(owner)
    }

    /** Xoá sạch cả 9 bảng của owner. */
    @Transaction
    open suspend fun wipeOwner(owner: String) {
        clearCopy(owner)
        deleteAllOutbox(owner)
    }

    @Query("DELETE FROM syncSubscription WHERE owner = :owner")
    protected abstract suspend fun deleteAllSubscriptions(owner: String)

    @Query("DELETE FROM syncGroup WHERE owner = :owner")
    protected abstract suspend fun deleteAllGroups(owner: String)

    @Query("DELETE FROM syncGroupChannel WHERE owner = :owner")
    protected abstract suspend fun deleteAllGroupChannels(owner: String)

    @Query("DELETE FROM syncPlaylist WHERE owner = :owner")
    protected abstract suspend fun deleteAllPlaylists(owner: String)

    @Query("DELETE FROM syncPlaylistVideo WHERE owner = :owner")
    protected abstract suspend fun deleteAllPlaylistVideos(owner: String)

    @Query("DELETE FROM syncBookmark WHERE owner = :owner")
    protected abstract suspend fun deleteAllBookmarks(owner: String)

    @Query("DELETE FROM syncState WHERE owner = :owner")
    protected abstract suspend fun deleteState(owner: String)

    @Query("DELETE FROM syncOutbox WHERE owner = :owner")
    protected abstract suspend fun deleteAllOutbox(owner: String)
}
