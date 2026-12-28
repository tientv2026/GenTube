package com.github.libretube.db.obj

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Thời điểm đăng ký kênh, ghi trên máy này (máy chủ đồng bộ không lưu thông tin này). */
@Entity(tableName = "subscriptionDate")
data class SubscriptionDate(
    @PrimaryKey val channelId: String,
    val subscribedAt: Long
)
