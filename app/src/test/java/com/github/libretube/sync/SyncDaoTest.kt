package com.github.libretube.sync

import com.github.libretube.db.AppDatabase
import com.github.libretube.db.obj.SyncWatch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [35])
class SyncDaoTest {
    private lateinit var db: AppDatabase

    @Before fun setUp() { db = SyncTestDb.create() }
    @After fun tearDown() { db.close() }

    private fun watch(id: String, date: Long, title: String? = "t$id") =
        SyncWatch("A", id, title, null, null, null, null, null, null, false, date, null, false)

    @Test fun clearCopy_keepsOutboxAndOtherOwners() = runBlocking {
        seedEveryTable(db, "A"); seedEveryTable(db, "B")
        db.syncDao().clearCopy("A")
        assertEquals(mapOf("syncOutbox" to 1), rowCounts(db, "A").filterValues { it > 0 })
        assertTrue(rowCounts(db, "B").values.all { it == 1 })
    }

    @Test fun wipeOwner_removesEverythingOfThatOwnerOnly() = runBlocking {
        seedEveryTable(db, "A"); seedEveryTable(db, "B")
        db.syncDao().wipeOwner("A")
        assertTrue(rowCounts(db, "A").values.all { it == 0 })
        assertTrue(rowCounts(db, "B").values.all { it == 1 })
    }

    @Test fun historyPage_keysetOrderNewestFirst_skipsPositionOnlyRows() = runBlocking {
        val dao = db.syncDao()
        dao.upsertWatch(
            listOf(watch("a", 100), watch("b", 200), watch("c", 200), watch("pos", 300, title = null))
        )
        val first = dao.historyPage("A", null, Long.MAX_VALUE, "", 2)
        assertEquals(listOf("c", "b"), first.map { it.videoId })
        val last = first.last()
        val second = dao.historyPage("A", null, last.addedDate, last.videoId, 2)
        assertEquals(listOf("a"), second.map { it.videoId })
        assertEquals(3, dao.historyCount("A"))
    }
}
