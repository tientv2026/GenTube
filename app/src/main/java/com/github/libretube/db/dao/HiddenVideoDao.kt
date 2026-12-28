package com.github.libretube.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.github.libretube.db.obj.HiddenVideo

@Dao
interface HiddenVideoDao {
    @Query("SELECT * FROM hiddenVideo")
    suspend fun getAll(): List<HiddenVideo>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(video: HiddenVideo)

    @Query("DELETE FROM hiddenVideo WHERE videoId = :videoId")
    suspend fun delete(videoId: String)
}
