package com.github.libretube.util

/** The single "Chất lượng mặc định" row stands for four stored values (network x fullscreen). */
object DefaultQuality {
    val KEYS = listOf(
        "default_res",
        "default_res_mobile",
        "default_res_no_fullscreen",
        "default_res_mobile_no_fullscreen"
    )

    fun valuesToWrite(value: String): Map<String, String> = KEYS.associateWith { value }

    /** The shared value, or null when the four differ (or there are none). */
    fun commonValue(values: List<String>): String? = values.distinct().singleOrNull()
}
