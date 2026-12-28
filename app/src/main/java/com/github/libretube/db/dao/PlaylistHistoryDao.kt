package com.github.libretube.db.dao

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.github.libretube.db.obj.PlaylistHistoryItem
import com.github.libretube.enums.PlaylistType

@Dao
interface PlaylistHistoryDao {
    @Query("SELECT * FROM playlistHistory WHERE owner = :owner ORDER BY playedAt DESC")
    fun observe(owner: String): LiveData<List<PlaylistHistoryItem>>

    @Query("SELECT * FROM playlistHistory WHERE owner = :owner AND playlistId = :playlistId AND playlistType = :playlistType LIMIT 1")
    suspend fun find(owner: String, playlistId: String, playlistType: PlaylistType): PlaylistHistoryItem?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun record(item: PlaylistHistoryItem)

    @Delete
    suspend fun remove(item: PlaylistHistoryItem)

    @Query("DELETE FROM playlistHistory WHERE owner = :owner")
    suspend fun clear(owner: String)
}
