package com.github.libretube.util

/** "m:ss" below one hour, "h:mm:ss" from one hour; negative → "0:00". */
fun clockLabel(seconds: Long): String {
    val s = seconds.coerceAtLeast(0L)
    val h = s / 3600
    val m = s % 3600 / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}
