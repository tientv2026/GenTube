package com.github.libretube.util

import android.os.SystemClock
import android.util.Log
import com.github.libretube.BuildConfig

/** Mốc giờ mở video (chỉ ghi ở bản debug): logcat -s GenTubeTiming. */
object StartupTiming {
    private const val TAG = "GenTubeTiming"
    @Volatile private var start = 0L

    fun begin(videoId: String) {
        start = SystemClock.elapsedRealtime()
        if (BuildConfig.DEBUG) Log.d(TAG, "begin $videoId")
    }

    fun mark(event: String) {
        if (BuildConfig.DEBUG) Log.d(TAG, "+${SystemClock.elapsedRealtime() - start}ms $event")
    }
}
