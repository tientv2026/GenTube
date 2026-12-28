package com.github.libretube.util

const val MAX_SEARCH_HISTORY = 10

/** [history] is newest first. Puts [query] on top, drops case/whitespace duplicates, keeps [max]. */
fun searchHistoryAfterAdd(history: List<String>, query: String, max: Int = MAX_SEARCH_HISTORY): List<String> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return history.take(max)
    val key = TextSearch.fold(trimmed)
    return (listOf(trimmed) + history.filter { TextSearch.fold(it) != key }).take(max)
}

/** Accent-insensitive filter of search [history]; a blank [query] keeps everything. */
fun filterHistory(history: List<String>, query: String): List<String> {
    val needle = TextSearch.fold(query)
    if (needle.isEmpty()) return history
    return history.filter { TextSearch.fold(it).contains(needle) }
}
