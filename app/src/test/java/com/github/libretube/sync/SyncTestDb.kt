package com.github.libretube.sync

import androidx.room.Room
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.test.core.app.ApplicationProvider
import com.github.libretube.db.AppDatabase
import com.github.libretube.db.obj.SyncBookmark
import com.github.libretube.db.obj.SyncGroup
import com.github.libretube.db.obj.SyncGroupChannel
import com.github.libretube.db.obj.SyncOutbox
import com.github.libretube.db.obj.SyncPlaylist
import com.github.libretube.db.obj.SyncPlaylistVideo
import com.github.libretube.db.obj.SyncState
import com.github.libretube.db.obj.SyncSubscription
import com.github.libretube.db.obj.SyncWatch

val SYNC_TABLES = listOf(
    "syncSubscription", "syncGroup", "syncGroupChannel", "syncPlaylist",
    "syncPlaylistVideo", "syncBookmark", "syncWatch", "syncOutbox", "syncState"
)

object SyncTestDb {
    fun create(): AppDatabase = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(), AppDatabase::class.java
    ).allowMainThreadQueries().build()
}

fun rowCounts(db: AppDatabase, owner: String): Map<String, Int> = SYNC_TABLES.associateWith { table ->
    db.openHelper.readableDatabase
        .query(SimpleSQLiteQuery("SELECT COUNT(*) FROM $table WHERE owner = ?", arrayOf(owner)))
        .use { it.moveToFirst(); it.getInt(0) }
}

suspend fun seedEveryTable(db: AppDatabase, owner: String) {
    val dao = db.syncDao()
    dao.upsertSubscriptions(listOf(SyncSubscription(owner, "c1", "Chan", null, false)))
    dao.upsertGroups(listOf(SyncGroup(owner, "g1", null, "G", 0)))
    dao.upsertGroupChannels(listOf(SyncGroupChannel(owner, "g1", "c1")))
    dao.upsertPlaylists(listOf(SyncPlaylist(owner, "p1", "P", "", null, 1, false)))
    dao.upsertPlaylistVideos(
        listOf(SyncPlaylistVideo(owner, "p1", "v1", "T", "th", 10, 0L, "u", "U", null, false, 0))
    )
    dao.upsertBookmarks(listOf(SyncBookmark(owner, "bp", null, null, null, null, null, 0)))
    dao.upsertWatch(
        listOf(SyncWatch(owner, "v1", "T", null, null, null, null, null, null, false, 1L, null, false))
    )
    dao.insertOutbox(SyncOutbox(owner = owner, kind = "k", targetKey = "t", payload = "{}", createdAt = 1L))
    dao.upsertState(SyncState(owner))
}
