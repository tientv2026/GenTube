package com.github.libretube.db

import com.github.libretube.api.obj.StreamItem
import com.github.libretube.db.DatabaseHolder.Database
import com.github.libretube.db.obj.SearchHistoryItem
import androidx.room.withTransaction
import com.github.libretube.enums.ContentFilter
import com.github.libretube.extensions.toID
import com.github.libretube.repo.LocalUserDataRepository.Companion.ABSOLUTE_WATCHED_THRESHOLD
import com.github.libretube.repo.LocalUserDataRepository.Companion.RELATIVE_WATCHED_THRESHOLD
import com.github.libretube.repo.UserDataRepositoryHelper
import com.github.libretube.util.MAX_SEARCH_HISTORY
import com.github.libretube.util.searchHistoryAfterAdd
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object DatabaseHelper {
    private const val MAX_SEARCH_HISTORY_SIZE = MAX_SEARCH_HISTORY

    suspend fun addToSearchHistory(searchHistoryItem: SearchHistoryItem) {
        if (searchHistoryItem.query.isBlank()) return
        val dao = Database.searchHistoryDao()
        Database.withTransaction {
            // same rule as [searchHistoryAfterAdd]: case, whitespace and accent-insensitive duplicates go
            val existing = dao.getAll().map { it.query }.reversed() // newest first
            val kept = searchHistoryAfterAdd(existing, searchHistoryItem.query)
            existing.filterNot { it in kept }.forEach { dao.delete(SearchHistoryItem(it)) }
            dao.insert(searchHistoryItem)

            // delete the oldest entries if the limit is reached
            dao.deleteAllExceptLatest(MAX_SEARCH_HISTORY_SIZE)
        }
    }

    suspend fun getWatchPosition(videoId: String) = runCatching {
        UserDataRepositoryHelper.userDataRepository
            .getFromWatchHistory(videoId)
    }.getOrNull()?.metadata?.positionMillis

    suspend fun isVideoWatched(videoId: String, duration: Long): Boolean =
        withContext(Dispatchers.IO) {
            val position = getWatchPosition(videoId) ?: return@withContext false

            return@withContext isVideoWatched(position, duration)
        }

    fun isVideoWatched(positionMillis: Long, durationSeconds: Long?): Boolean {
        if (durationSeconds == null) return false

        val progress = positionMillis / 1000

        return durationSeconds - progress <= ABSOLUTE_WATCHED_THRESHOLD && progress >= RELATIVE_WATCHED_THRESHOLD * durationSeconds
    }

    suspend fun filterUnwatched(streams: List<StreamItem>): List<StreamItem> {
        return streams.filter {
            !isVideoWatched(it.url.orEmpty().toID(), it.duration ?: 0)
        }
    }

    suspend fun filterByStreamTypeAndWatchPosition(
        streams: List<StreamItem>,
        hideWatched: Boolean,
        showUpcoming: Boolean
    ): List<StreamItem> {
        val streamItems = streams.filter {
            if (!showUpcoming && it.isUpcoming) return@filter false

            val isVideo = !it.isShort && !it.isLive
            return@filter when {
                !ContentFilter.SHORTS.isEnabled && it.isShort -> false
                !ContentFilter.VIDEOS.isEnabled && isVideo -> false
                !ContentFilter.LIVESTREAMS.isEnabled && it.isLive -> false
                else -> true
            }
        }
        if (!hideWatched) return streamItems

        return filterUnwatched(streamItems)
    }
}
