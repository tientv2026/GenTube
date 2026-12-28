package com.github.libretube.util

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** Episodes watched outside the playlist (search, channel, link) after the one played in it. */
class OutsideWatchesTest {
    private val ids = (1..100).map { "v$it" }

    private fun follow(from: Reached, watched: Map<String, Long>) =
        runBlocking { followOutsideWatches(ids, from) { watched[it] } }

    @Test fun nextEpisodeWatchedOutsideLaterIsReached() =
        assertEquals(Reached("v61", 2_000), follow(Reached("v60", 1_000), mapOf("v61" to 2_000L)))

    @Test fun severalEpisodesWatchedInOrderAreAllFollowed() = assertEquals(
        Reached("v63", 4_000),
        follow(Reached("v60", 1_000), mapOf("v61" to 2_000L, "v62" to 3_000L, "v63" to 4_000L))
    )

    @Test fun nextEpisodeWatchedBeforeThePlaylistVisitIsIgnored() =
        assertEquals(Reached("v60", 1_000), follow(Reached("v60", 1_000), mapOf("v61" to 500L)))

    @Test fun nothingWatchedAfterKeepsThePlaylistEpisode() =
        assertEquals(Reached("v60", 1_000), follow(Reached("v60", 1_000), emptyMap()))

    @Test fun anEpisodeWatchedEarlierThanTheOneBeforeStopsTheWalk() = assertEquals(
        Reached("v61", 2_000),
        follow(Reached("v60", 1_000), mapOf("v61" to 2_000L, "v62" to 1_500L, "v63" to 5_000L))
    )

    @Test fun aSkippedEpisodeStopsTheWalk() =
        assertEquals(Reached("v60", 1_000), follow(Reached("v60", 1_000), mapOf("v62" to 3_000L)))

    @Test fun lastEpisodeOfTheListStaysPut() =
        assertEquals(Reached("v100", 1_000), follow(Reached("v100", 1_000), emptyMap()))

    @Test fun episodeNotInTheListStaysPut() =
        assertEquals(Reached("x", 1_000), follow(Reached("x", 1_000), mapOf("v1" to 9_000L)))
}
