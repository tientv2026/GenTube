package com.github.libretube.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.github.libretube.db.obj.SubscriptionDate

@Dao
interface SubscriptionDateDao {
    @Query("SELECT * FROM subscriptionDate")
    suspend fun getAll(): List<SubscriptionDate>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(date: SubscriptionDate)

    @Query("DELETE FROM subscriptionDate WHERE channelId = :channelId")
    suspend fun delete(channelId: String)
}
