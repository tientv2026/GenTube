package com.github.libretube.db.obj

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Video người dùng chọn "Không quan tâm": bị ẩn khỏi bảng tin, chỉ lưu trên máy này. */
@Entity(tableName = "hiddenVideo")
data class HiddenVideo(
    @PrimaryKey val videoId: String,
    val hiddenAt: Long
)
