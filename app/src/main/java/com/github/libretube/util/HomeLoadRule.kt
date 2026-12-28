package com.github.libretube.util

/**
 * Decides whether the Home screen has anything worth showing or should fall back to the error
 * screen. Network-backed sections count as soon as they loaded (an empty list still means the
 * request worked); local-only sections (watch history, saved/own playlists) count only when they
 * hold something, otherwise a total network failure would be masked by their empty lists.
 */
object HomeLoadRule {
    fun hasContent(
        trendingLoaded: Boolean,
        feedLoaded: Boolean,
        continueCount: Int = 0,
        bookmarkCount: Int = 0,
        playlistCount: Int = 0
    ) = trendingLoaded || feedLoaded || continueCount > 0 || bookmarkCount > 0 || playlistCount > 0
}
