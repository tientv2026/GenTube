package com.github.libretube.sync

import android.util.Log
import androidx.room.withTransaction
import com.github.libretube.api.ltsync.obj.WatchedState
import com.github.libretube.db.AppDatabase
import com.github.libretube.db.obj.SyncOutbox
import kotlinx.serialization.json.Json
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.contextual

/** Hàng đợi thao tác chờ gửi + luật gộp. Mọi truy vấn đều theo `owner`. */
object Outbox {
    private val json = Json {
        ignoreUnknownKeys = true
        classDiscriminator = "op"
        // WatchHistoryItem.watchedState được đánh dấu @Contextual
        serializersModule = SerializersModule { contextual(WatchedState.serializer()) }
    }

    fun encode(op: OutboxOp) = json.encodeToString(OutboxOp.serializer(), op)

    /** null khi payload hỏng: bên gọi bỏ dòng và ghi log. */
    fun decode(row: SyncOutbox): OutboxOp? = try {
        json.decodeFromString(OutboxOp.serializer(), row.payload)
    } catch (e: Exception) {
        Log.d("GenTubeSync", "Dòng hàng đợi ${row.id} hỏng: ${e.message}")
        null
    }

    suspend fun pendingKeys(db: AppDatabase, owner: String): Set<String> =
        db.syncDao().outbox(owner).map { it.targetKey }.toSet()

    suspend fun enqueue(db: AppDatabase, owner: String, op: OutboxOp, now: Long) {
        db.withTransaction { Coalescer(db, owner, op, now).run() }
    }

    private class Coalescer(db: AppDatabase, val owner: String, val op: OutboxOp, val now: Long) {
        val dao = db.syncDao()
        lateinit var all: List<SyncOutbox>

        fun unsent(key: String) = all.filter { it.targetKey == key && !it.sentBefore }

        /** Dòng chưa gửi có khoá khớp [match]. */
        suspend fun dropUnsent(match: (String) -> Boolean) {
            all.filter { !it.sentBefore && match(it.targetKey) }.forEach { dao.deleteOutbox(it.id) }
        }

        suspend fun insert() {
            dao.insertOutbox(
                SyncOutbox(owner = owner, kind = op.kind, targetKey = op.targetKey, payload = encode(op), createdAt = now)
            )
        }

        /** Luật 1: bỏ dòng chưa gửi cùng khoá, chèn dòng mới ở cuối. */
        suspend fun replaceByKey() {
            dropUnsent { it == op.targetKey }
            insert()
        }

        suspend fun rewrite(row: SyncOutbox, newOp: OutboxOp) {
            dao.updateOutbox(row.copy(payload = encode(newOp)))
        }

        suspend fun run() {
            all = dao.outbox(owner)
            when (op) {
                is OutboxOp.WatchPatch -> {
                    // Luật 2
                    val putRow = unsent(op.targetKey).lastOrNull { it.kind == "WatchPut" }
                    val put = putRow?.let { decode(it) as? OutboxOp.WatchPut }
                    if (putRow != null && put != null) {
                        rewrite(putRow, put.copy(item = put.item.copy(metadata = op.item)))
                    } else replaceByKey()
                }
                is OutboxOp.GroupRename -> {
                    // Luật 3
                    val row = unsent("group:${op.localId}").lastOrNull { it.kind == "GroupCreate" }
                    val create = row?.let { decode(it) as? OutboxOp.GroupCreate }
                    if (row != null && create != null) rewrite(row, create.copy(title = op.title))
                    else replaceByKey()
                }
                is OutboxOp.PlaylistUpdate -> {
                    // Luật 3
                    val row = unsent("pl:${op.id}").lastOrNull { it.kind == "PlaylistCreate" }
                    val create = row?.let { decode(it) as? OutboxOp.PlaylistCreate }
                    if (row != null && create != null) {
                        rewrite(
                            row,
                            create.copy(
                                title = op.title,
                                description = op.description,
                                thumbnail = op.thumbnail ?: create.thumbnail
                            )
                        )
                    } else replaceByKey()
                }
                is OutboxOp.PlaylistDelete -> {
                    // Luật 4
                    val key = "pl:${op.id}"
                    val related = { k: String -> k == "$key:meta" || k.startsWith("plv:${op.id}:") }
                    if (unsent(key).any { it.kind == "PlaylistCreate" }) {
                        all.filter { it.targetKey == key || related(it.targetKey) }
                            .forEach { dao.deleteOutbox(it.id) }
                    } else {
                        dropUnsent { it == key || related(it) }
                        insert()
                    }
                }
                is OutboxOp.GroupDelete -> {
                    // Luật 5
                    val key = "group:${op.localId}"
                    val related = { k: String -> k == "$key:title" || k.startsWith("gc:${op.localId}:") }
                    if (unsent(key).any { it.kind == "GroupCreate" }) {
                        all.filter { it.targetKey == key || related(it.targetKey) }
                            .forEach { dao.deleteOutbox(it.id) }
                    } else {
                        dropUnsent { it == key || related(it) }
                        insert()
                    }
                }
                is OutboxOp.GroupChannelRemove -> {
                    // Luật 6
                    if (unsent("group:${op.localId}").any { it.kind == "GroupCreate" }) {
                        dropUnsent { it == op.targetKey }
                    } else replaceByKey()
                }
                is OutboxOp.SubRemove -> {
                    // Luật 7 (R16)
                    all.filter { !it.sentBefore && it.kind == "GroupChannelAdd" }.forEach { row ->
                        if ((decode(row) as? OutboxOp.GroupChannelAdd)?.channelId == op.channelId) {
                            dao.deleteOutbox(row.id)
                        }
                    }
                    all = dao.outbox(owner)
                    replaceByKey()
                }
                is OutboxOp.WatchClear -> {
                    // Luật 8: bỏ MỌI dòng lịch sử cũ hơn, kể cả đã gửi / đang lùi — nếu không, dòng đó
                    // gửi sau lệnh xoá và thêm lại mục vừa xoá. An toàn vì gửi chạy từng dòng dưới
                    // Mutex: dòng đang bay xong thì `deleteOutbox(id)` không làm gì, lệnh xoá đi sau nó.
                    all.filter { it.targetKey.startsWith("watch:") }.forEach { dao.deleteOutbox(it.id) }
                    insert()
                }
                else -> replaceByKey()
            }
        }
    }
}
