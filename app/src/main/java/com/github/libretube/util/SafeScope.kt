package com.github.libretube.util

import android.util.Log
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Scope for writes that must outlive the screen. A failure (e.g. sync server unreachable) is
 * handed to [onError] instead of reaching the thread's uncaught handler, which kills the app.
 */
fun safeIoScope(onError: (Throwable) -> Unit = { Log.e("GenTube", "background write failed", it) }): CoroutineScope =
    CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e -> onError(e) })
