package com.github.libretube.workers

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.github.libretube.sync.SyncEngine
import com.github.libretube.sync.SyncReason
import kotlin.coroutines.cancellation.CancellationException

/** Đồng bộ định kỳ; đi qua [SyncEngine] để dùng chung khoá với mọi lượt khác. Luôn báo thành công. */
class SyncWorker(appContext: Context, parameters: WorkerParameters) :
    CoroutineWorker(appContext, parameters) {
    override suspend fun doWork(): Result {
        try {
            SyncEngine.runNow(SyncReason.PERIODIC)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.d("GenTubeSync", "periodic: ${e.message}")
        }
        return Result.success()
    }
}
