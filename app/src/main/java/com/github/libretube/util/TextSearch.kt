package com.github.libretube.util

import java.text.Normalizer
import java.util.Locale

/** Tìm kiếm không phân biệt dấu tiếng Việt, chữ hoa/thường và khoảng trắng thừa. */
object TextSearch {
    /** Bỏ dấu, đổi đ/Đ/Ð thành d, chữ thường từng ký tự, gộp khoảng trắng, bỏ khoảng trắng hai đầu. */
    fun fold(text: String): String {
        val out = StringBuilder()
        text.forEach { char -> foldChar(char).forEach { appendCollapsed(out, it) } }
        return out.toString().trim()
    }

    // gộp từng ký tự riêng để chữ và từ khoá được gộp giống hệt nhau (vd. sigma cuối)
    private fun foldChar(char: Char): String {
        if (char.isWhitespace() || char == '\u00A0') return " "
        return Normalizer.normalize(char.toString(), Normalizer.Form.NFD)
            .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
            .replace('đ', 'd').replace('Đ', 'd').replace('\u00D0', 'd').replace('\u00F0', 'd')
            .lowercase(Locale.ROOT)
    }

    private fun appendCollapsed(out: StringBuilder, c: Char): Boolean {
        if (c == ' ' && (out.isEmpty() || out.last() == ' ')) return false
        out.append(c)
        return true
    }

    /**
     * Khoảng ký tự (tính trên [text] gốc, gồm cả dấu rời đứng sau) khớp với [query]
     * sau khi gộp; null nếu query rỗng hoặc không khớp.
     */
    fun matchRange(text: String, query: String): IntRange? {
        val needle = fold(query)
        if (needle.isEmpty()) return null
        val folded = StringBuilder()
        val origin = ArrayList<Int>()
        text.forEachIndexed { index, char ->
            foldChar(char).forEach { if (appendCollapsed(folded, it)) origin.add(index) }
        }
        val start = folded.indexOf(needle)
        if (start < 0) return null
        var end = origin[start + needle.length - 1]
        while (end + 1 < text.length &&
            Character.getType(text[end + 1]) == Character.NON_SPACING_MARK.toInt()
        ) end++
        return origin[start]..end
    }
}
