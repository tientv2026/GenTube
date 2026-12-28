package com.github.libretube.util

import kotlin.random.Random

/** UUID v7: 48 bit đầu là mili-giây, nên sắp theo chuỗi = sắp theo thời gian tạo. */
fun newTimeOrderedId(nowMs: Long, random: Random = Random.Default): String {
    val bytes = random.nextBytes(16)
    for (i in 0 until 6) bytes[i] = (nowMs shr (8 * (5 - i))).toByte()
    bytes[6] = ((bytes[6].toInt() and 0x0F) or 0x70).toByte()
    bytes[8] = ((bytes[8].toInt() and 0x3F) or 0x80).toByte()
    val hex = bytes.joinToString("") { "%02x".format(it) }
    return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-" +
        "${hex.substring(16, 20)}-${hex.substring(20)}"
}
