package com.github.libretube.extensions

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Runs [ioBlock] on the IO dispatcher and passes its result to [onSuccess] on the main thread.
 * Failures are swallowed; an empty result only counts as success when [allowEmpty] is set.
 */
suspend fun <T> runSafely(
    allowEmpty: Boolean = false,
    onSuccess: (List<T>) -> Unit = { },
    ioBlock: suspend () -> List<T>
) {
    withContext(Dispatchers.IO) {
        val result = runCatching { ioBlock.invoke() }
            .getOrNull()
            ?.takeIf { allowEmpty || it.isNotEmpty() } ?: return@withContext

        withContext(Dispatchers.Main) {
            if (allowEmpty || result.isNotEmpty()) {
                onSuccess.invoke(result)
            }
        }
    }
}
