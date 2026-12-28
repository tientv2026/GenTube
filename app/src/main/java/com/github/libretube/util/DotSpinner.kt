package com.github.libretube.util

/**
 * Kiểu từng chấm của biểu tượng tải 9 chấm xếp vòng tròn (quay theo chiều kim đồng hồ).
 * Chấm đầu đậm và to nhất; càng lùi về sau càng nhạt và nhỏ dần.
 */
object DotSpinner {
    const val COUNT = 9
    const val MIN_ALPHA = 0.14f
    const val MIN_SCALE = 0.6f

    data class Style(val alpha: Float, val scale: Float)

    /** [index] là vị trí chấm (0 ở đỉnh, tăng theo chiều kim đồng hồ), [head] là vị trí chấm đầu. */
    fun style(index: Int, head: Int): Style {
        val behind = (head - index).mod(COUNT)
        val t = behind / (COUNT - 1f)
        return Style(alpha = 1f - (1f - MIN_ALPHA) * t, scale = 1f - (1f - MIN_SCALE) * t)
    }
}
