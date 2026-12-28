package com.github.libretube.ui.models

import com.github.libretube.util.safeIoScope
import kotlinx.coroutines.flow.MutableSharedFlow
import com.github.libretube.util.filterPlaylistHistory
import com.github.libretube.util.historyKey
import com.github.libretube.util.PlaylistHistoryKey
import com.github.libretube.R
import androidx.lifecycle.LiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asFlow
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import com.github.libretube.api.obj.WatchHistoryEntry
import com.github.libretube.constants.PreferenceKeys
import com.github.libretube.db.DatabaseHolder
import com.github.libretube.db.obj.PlaylistHistoryItem
import com.github.libretube.enums.SyncServerType
import com.github.libretube.enums.WatchHistoryStatus
import com.github.libretube.extensions.toID
import com.github.libretube.helpers.PreferenceHelper
import com.github.libretube.repo.UserDataRepositoryHelper
import com.github.libretube.util.HistoryListItem
import com.github.libretube.util.TextSearch
import com.github.libretube.util.filterHistory
import com.github.libretube.util.groupHistory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import java.time.ZonedDateTime

private sealed class WatchHistoryPage {
    object First : WatchHistoryPage()
    class HasNext(val nextCursor: Any?) : WatchHistoryPage()
    object AllLoaded : WatchHistoryPage()
}

@OptIn(FlowPreview::class)
class WatchHistoryModel : ViewModel() {
    private val playlists = DatabaseHolder.Database.playlistHistoryDao()
    private val owner = UserDataRepositoryHelper.playlistHistoryOwner
    val recentPlaylists = playlists.observe(owner)
    var showingPlaylists = false
    private var previousVisit: Long? = null

    /** Từ khoá tìm, dùng chung cho hai tab. */
    val query = MutableStateFlow("")

    // Mục đã bấm × nhưng còn chờ Hoàn tác: ẩn ngay, chỉ xoá thật khi commit.
    private val hiddenVideos = MutableStateFlow<Set<String>>(emptySet())
    // theo khoá chính (owner, playlistId, type): phát lại trong lúc chờ đổi playedAt nhưng vẫn là dòng đó
    private val hiddenPlaylists = MutableStateFlow<Map<PlaylistHistoryKey, PlaylistHistoryItem>>(emptyMap())

    /** Thông báo lỗi (chuỗi) cho màn hiện: xoá thất bại thì mục đã hiện lại. */
    val errors = MutableSharedFlow<Int>(extraBufferCapacity = 4)

    private val entries = MutableStateFlow<List<WatchHistoryEntry>>(emptyList())
    private val _allLoaded = MutableStateFlow(false)
    val allLoaded: LiveData<Boolean> = _allLoaded.asLiveData()

    /** Video đang hiển thị (đã lọc), dùng cho Phát tất cả. */
    val visibleEntries: List<WatchHistoryEntry>
        get() = filterHistory(entries.value, query.value, hiddenVideos.value)

    /** Danh sách đã chia theo ngày để hiển thị. */
    val historyItems: LiveData<List<HistoryListItem>> =
        combine(entries, query, hiddenVideos) { list, q, hidden ->
            groupHistory(filterHistory(list, q, hidden), ZonedDateTime.now())
        }.flowOn(Dispatchers.Default).asLiveData()

    val playlistItems: LiveData<List<PlaylistHistoryItem>> =
        combine(recentPlaylists.asFlow(), query, hiddenPlaylists) { list, q, hidden ->
            filterPlaylistHistory(list, q, hidden.keys)
        }.flowOn(Dispatchers.Default).asLiveData()

    /** Chỉ máy chủ LibreTube đồng bộ lịch sử xem; Piped vẫn lưu lịch sử trên máy. */
    val syncServerType: SyncServerType
        get() = if (PreferenceHelper.getToken().isNotBlank() &&
            UserDataRepositoryHelper.syncServerType == SyncServerType.LIBRETUBE
        ) SyncServerType.LIBRETUBE else SyncServerType.NONE

    // The video tab is paged and survives navigation to a playlist. Refresh it after
    // playback so the latest episode is also first when returning to that tab.
    fun onPlaylistsChanged(items: List<PlaylistHistoryItem>) {
        val latest = items.firstOrNull()?.playedAt ?: 0L
        val previous = previousVisit
        if (previous != null && latest > previous) reloadVideos()
        previousVisit = latest
    }

    fun hidePlaylist(item: PlaylistHistoryItem) = hiddenPlaylists.update { it + (item.historyKey to item) }
    fun undoHidePlaylist(item: PlaylistHistoryItem) = hiddenPlaylists.update { it - item.historyKey }
    fun commitPlaylistRemoval(item: PlaylistHistoryItem) {
        val key = item.historyKey
        if (key !in hiddenPlaylists.value) return
        removalScope.launch {
            // @Delete matches the primary key, so a newer playedAt does not matter
            if (runCatching { playlists.remove(item) }.isFailure) errors.tryEmit(R.string.history_remove_failed)
            hiddenPlaylists.update { it - key }
        }
    }

    fun hideVideo(videoId: String) = hiddenVideos.update { it + videoId }
    fun undoHideVideo(videoId: String) = hiddenVideos.update { it - videoId }
    fun commitVideoRemoval(videoId: String) {
        if (videoId !in hiddenVideos.value) return
        // Màn có thể đóng ngay sau khi commit: không để viewModelScope huỷ lệnh xoá.
        removalScope.launch {
            val removed = runCatching {
                UserDataRepositoryHelper.userDataRepository.removeFromWatchHistory(videoId)
            }.isSuccess
            if (removed) {
                entries.update { list -> list.filterNot { it.metadata.videoId == videoId } }
            } else {
                errors.tryEmit(R.string.history_remove_failed)
            }
            hiddenVideos.update { it - videoId }
        }
    }

    /** Xoá thật mọi mục còn đang ẩn (khi rời màn trước khi snackbar đóng). */
    fun commitPendingRemovals() {
        hiddenVideos.value.forEach(::commitVideoRemoval)
        hiddenPlaylists.value.values.forEach(::commitPlaylistRemoval)
    }

    /**
     * Xoá toàn bộ lịch sử video, tiến độ xem và lịch sử playlist. Màn trống ngay; lệnh xoá chạy
     * trong [removalScope] nên rời màn giữa chừng vẫn xoá hết.
     */
    fun clearAll() {
        generation++
        fetchJob?.cancel()
        nextHistoryPage = WatchHistoryPage.AllLoaded
        _allLoaded.value = true
        watchPositions.clear()
        hiddenVideos.value = emptySet()
        hiddenPlaylists.value = emptyMap()
        entries.value = emptyList()
        removalScope.launch {
            runCatching {
                UserDataRepositoryHelper.userDataRepository.clearWatchHistory()
                DatabaseHolder.Database.watchPositionDao().deleteAll()
                playlists.clear(owner)
            }.onFailure { errors.tryEmit(R.string.history_remove_failed) }
        }
    }

    /** Tải nốt mọi trang (cho Phát tất cả); trả về khi xong hoặc khi lỗi. */
    suspend fun loadAllPages() {
        if (nextHistoryPage == WatchHistoryPage.AllLoaded) return
        fetchAllPages()
        fetchJob?.join()
    }

    private var nextHistoryPage: WatchHistoryPage = WatchHistoryPage.First
    private var fetchJob: Job? = null

    // Tăng mỗi khi danh sách bị nạp lại/xoá; trang tải xong của lượt cũ bị bỏ.
    // Chỉ đọc/ghi trên luồng chính.
    private var generation = 0
    private val downloadedVideoIds = mutableSetOf<String>()
    private val watchPositions = mutableMapOf<String, Long?>()

    private val selectedStatus = MutableStateFlow(
        WatchHistoryStatus.entries.getOrNull(
            PreferenceHelper.getInt(
                PreferenceKeys.SELECTED_HISTORY_STATUS_FILTER,
                WatchHistoryStatus.ALL.ordinal
            )
        ) ?: WatchHistoryStatus.ALL
    )

    private var initialStatusApplied = false

    /**
     * Bộ lọc mở sẵn khi vào từ Thư viện ("Tất cả" của Xem tiếp): chỉ áp một lần cho mỗi
     * lần mở màn và không ghi vào pref, để lần sau mở Lịch sử vẫn theo lựa chọn của người dùng.
     */
    fun applyInitialStatus(status: WatchHistoryStatus) {
        if (initialStatusApplied) return
        initialStatusApplied = true
        selectedStatus.value = status
    }

    var selectedStatusFilter
        get() = selectedStatus.value
        set(value) {
            PreferenceHelper.putInt(PreferenceKeys.SELECTED_HISTORY_STATUS_FILTER, value.ordinal)
            selectedStatus.value = value
        }

    init {
        viewModelScope.launch {
            selectedStatus.collect { reloadVideos() }
        }
        // Tìm kiếm phải thấy cả những trang chưa cuộn tới.
        viewModelScope.launch {
            query.debounce(QUERY_DEBOUNCE_MS)
                .collect { if (TextSearch.fold(it).isNotEmpty()) fetchAllPages() }
        }
    }

    /** A sync pull finished: show the refreshed local copy. */
    fun reloadFromSync() = reloadVideos()

    private fun reloadVideos() {
        generation++
        fetchJob?.cancel()
        nextHistoryPage = WatchHistoryPage.First
        _allLoaded.value = false
        entries.value = emptyList()
        if (TextSearch.fold(query.value).isNotEmpty()) fetchAllPages() else fetchNextPage()
    }

    fun fetchNextPage() {
        if (nextHistoryPage == WatchHistoryPage.AllLoaded) return
        if (fetchJob?.isActive == true) return
        fetchJob = viewModelScope.launch { loadPage(HISTORY_PAGE_SIZE) }
    }

    private fun fetchAllPages() {
        if (nextHistoryPage == WatchHistoryPage.AllLoaded) return
        // huỷ lượt đang chạy; trang nó đang tải (nếu có) sẽ bị bỏ nhờ generation
        generation++
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            while (nextHistoryPage != WatchHistoryPage.AllLoaded) {
                if (!loadPage(SEARCH_PAGE_SIZE)) break
            }
        }
    }

    /** Tải một trang (gọi trên luồng chính); false nếu lỗi hoặc lượt đã cũ. */
    private suspend fun loadPage(pageSize: Int): Boolean {
        if (nextHistoryPage == WatchHistoryPage.AllLoaded) return true
        val startedAt = generation
        val cursor = (nextHistoryPage as? WatchHistoryPage.HasNext)?.nextCursor
        val status = selectedStatus.value
        val (watchHistoryItems, nextCursor, downloaded) = try {
            withContext(Dispatchers.IO) {
                val (items, next) = UserDataRepositoryHelper.userDataRepository.getWatchHistory(
                    pageSize = pageSize,
                    watchedState = status,
                    cursor = cursor
                )
                val downloaded = DatabaseHolder.Database.downloadDao()
                    .areVideosDownloaded(items.map { it.video.url!!.toID() })
                Triple(items, next, downloaded)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            // TODO: display errors to user
            return false
        }
        if (startedAt != generation) return false

        watchHistoryItems.forEachIndexed { index, item ->
            val videoId = item.video.url!!.toID()
            if (downloaded[index]) {
                downloadedVideoIds += videoId
            } else {
                downloadedVideoIds -= videoId
            }
            watchPositions[videoId] = item.metadata.positionMillis
        }
        nextHistoryPage = if (nextCursor == null) {
            WatchHistoryPage.AllLoaded
        } else {
            WatchHistoryPage.HasNext(nextCursor)
        }
        entries.update { it + watchHistoryItems }
        _allLoaded.value = nextHistoryPage == WatchHistoryPage.AllLoaded
        return true
    }

    fun isVideoDownloaded(videoId: String) = videoId in downloadedVideoIds

    fun getWatchPosition(videoId: String) = watchPositions[videoId]

    fun onWatchStatusChanged(item: WatchHistoryEntry, isVideoWatched: Boolean) {
        val videoId = item.video.url!!.toID()

        if (isVideoWatched) {
            watchPositions[videoId] = Long.MAX_VALUE
        } else {
            watchPositions -= videoId
        }

        if (!isVideoWatched || selectedStatus.value.isWatched == false) {
            entries.update { it - item }
        }
    }

    companion object {
        private const val HISTORY_PAGE_SIZE = 10
        private const val SEARCH_PAGE_SIZE = 100
        private const val QUERY_DEBOUNCE_MS = 200L
        private val removalScope = safeIoScope()
    }
}
