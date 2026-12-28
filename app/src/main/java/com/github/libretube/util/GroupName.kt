package com.github.libretube.util

enum class GroupNameError { EMPTY, EXISTS }

/** Kiểm tên nhóm kênh: không rỗng, không trùng nhóm khác (so không dấu, không phân biệt hoa thường). */
fun validateGroupName(name: String, existing: List<String>, editing: String?): GroupNameError? {
    val folded = TextSearch.fold(name)
    if (folded.isEmpty()) return GroupNameError.EMPTY
    val editingFolded = editing?.let(TextSearch::fold)
    val clash = existing.any { other ->
        val otherFolded = TextSearch.fold(other)
        otherFolded == folded && otherFolded != editingFolded
    }
    return if (clash) GroupNameError.EXISTS else null
}

/**
 * The feed filter is stored as a position in the group list; after the list changes, returns the
 * position of the same group (followed through [renamed] old → new), or [GROUP_ALL] if it is gone.
 */
fun reselectGroup(
    selected: Int,
    before: List<String>,
    after: List<String>,
    renamed: Pair<String, String>? = null
): Int {
    val name = before.getOrNull(selected) ?: return GROUP_ALL
    val current = if (renamed != null && name == renamed.first) renamed.second else name
    return after.indexOf(current).takeIf { it >= 0 } ?: GROUP_ALL
}
