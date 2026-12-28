package com.github.libretube.util

import android.os.SystemClock
import com.github.libretube.api.MediaServiceRepository
import com.github.libretube.api.obj.Streams

/** Lấy trước luồng video dùng chung giữa màn phát và dịch vụ phát (cùng tiến trình). */
object VideoPrefetch {
    val streams = StreamPrefetcher<Streams>(
        scope = safeIoScope(),
        maxAgeMs = 60_000,
        now = SystemClock::elapsedRealtime
    ) { videoId -> MediaServiceRepository.instance.getStreams(videoId) }
}
