package com.github.libretube.ui.models

import com.github.libretube.util.safeIoScope
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.StateFlow
import android.content.Context
import android.os.Parcelable
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asFlow
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import com.github.libretube.R
import com.github.libretube.api.SubscriptionHelper
import com.github.libretube.api.obj.StreamItem
import com.github.libretube.api.obj.Subscription
import com.github.libretube.constants.PreferenceKeys
import com.github.libretube.db.obj.SubscriptionGroup
import com.github.libretube.extensions.TAG
import com.github.libretube.extensions.toID
import com.github.libretube.extensions.toastFromMainDispatcher
import com.github.libretube.helpers.PreferenceHelper
import com.github.libretube.repo.FeedProgress
import com.github.libretube.repo.FeedRefresh
import com.github.libretube.util.ChannelListItem
import com.github.libretube.util.ChannelSort
import com.github.libretube.util.GROUP_ALL
import com.github.libretube.util.buildChannelList
import com.github.libretube.util.countNewVideos
import com.github.libretube.util.filterSubscriptionsByGroup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SubscriptionsViewModel : ViewModel() {
    var videoFeed = MutableLiveData<List<StreamItem>?>()

    /** Last [SubscriptionHelper.feedVersion] whose cache content this screen has read. */
    var lastSeenFeedVersion = SubscriptionHelper.feedVersion.value

    var subscriptions = MutableLiveData<List<Subscription>?>()
    val feedProgress = MutableLiveData<FeedProgress?>()

    var subFeedRecyclerViewState: Parcelable? = null

    val groups = MutableLiveData<List<SubscriptionGroup>>()
    var groupToEdit: SubscriptionGroup? = null

    /** Tab đang mở ở màn Đăng ký: 0 = Video mới, 1 = Kênh. */
    var selectedTab = 0

    /**
     * Mốc "video mới": lần cuối người dùng xem feed trước phiên này. Đọc một lần khi tạo
     * ViewModel, vì màn feed cập nhật mốc này ngay khi hiện feed.
     */
    private val newVideosSince = PreferenceHelper.getLastCheckedFeedTime(seenByUser = true)

    val channelQuery = MutableStateFlow("")
    val channelSort = MutableStateFlow(
        runCatching {
            ChannelSort.valueOf(
                PreferenceHelper.getString(PreferenceKeys.CHANNEL_LIST_SORT, ChannelSort.ALPHABETICAL.name)
            )
        }.getOrDefault(ChannelSort.ALPHABETICAL)
    )
    val selectedGroup = MutableStateFlow(
        PreferenceHelper.getInt(PreferenceKeys.SELECTED_CHANNEL_GROUP, GROUP_ALL)
    )

    /** channelId → thời điểm đăng ký trên máy này (cho sắp xếp Mới đăng ký). */
    private val subscriptionDates = MutableStateFlow<Map<String, Long>>(emptyMap())

    /** Kênh vừa bấm Bỏ đăng ký, đang chờ Hoàn tác. */
    private val hiddenChannels = MutableStateFlow<Set<String>>(emptySet())
    val hiddenChannelIds: StateFlow<Set<String>> get() = hiddenChannels

    /** Tăng mỗi lần bỏ đăng ký xong: danh sách tải trước đó đã cũ, có thể còn kênh vừa bỏ. */
    private val subscriptionsVersion = AtomicInteger()

    private fun <T> LiveData<T>.valueFlow(default: T): Flow<T> =
        asFlow().onStart { if (!isInitialized) emit(default) }

    private val visibleSubs = combine(
        subscriptions.valueFlow(null),
        hiddenChannels
    ) { subs, hidden -> subs?.filter { it.url.toID() !in hidden } }

    private val groupedSubs = combine(
        visibleSubs,
        groups.valueFlow(emptyList()),
        selectedGroup
    ) { subs, groups, selected -> subs?.let { filterSubscriptionsByGroup(it, groups, selected) } }

    private val newVideoCounts = videoFeed.valueFlow(null)
        .map { countNewVideos(it.orEmpty(), newVideosSince) }

    /** null khi chưa tải xong danh sách đăng ký. */
    val channelItems: LiveData<List<ChannelListItem>?> = combine(
        groupedSubs, newVideoCounts, channelQuery, channelSort, subscriptionDates
    ) { subs, counts, query, sort, dates ->
        subs?.let { buildChannelList(it, counts, query, sort, subscribedAt = dates) }
    }.flowOn(Dispatchers.Default).asLiveData()

    val railItems: LiveData<List<ChannelListItem.Channel>> = combine(groupedSubs, newVideoCounts) { subs, counts ->
        buildChannelList(subs.orEmpty(), counts, "", ChannelSort.NEW_VIDEOS)
            .filterIsInstance<ChannelListItem.Channel>()
    }.flowOn(Dispatchers.Default).asLiveData()

    /** Tổng số kênh đã đăng ký (không tính nhóm, không tính kênh đang chờ bỏ). */
    val totalChannels: LiveData<Int?> = visibleSubs.map { it?.size }.asLiveData()

    fun setChannelSort(sort: ChannelSort) {
        PreferenceHelper.putString(PreferenceKeys.CHANNEL_LIST_SORT, sort.name)
        channelSort.value = sort
    }

    fun selectGroup(index: Int) {
        PreferenceHelper.putInt(PreferenceKeys.SELECTED_CHANNEL_GROUP, index)
        selectedGroup.value = index
    }

    fun hideChannel(channelId: String) = hiddenChannels.update { it + channelId }

    fun undoHideChannel(channelId: String) = hiddenChannels.update { it - channelId }

    /** Bỏ đăng ký thật sau khi Snackbar đóng mà không bấm Hoàn tác. */
    fun commitUnsubscribe(context: Context, channelId: String) {
        removalScope.launch {
            try {
                SubscriptionHelper.unsubscribe(channelId)
            } catch (e: Exception) {
                Log.e(TAG(), e.toString())
                context.toastFromMainDispatcher(e.message.orEmpty())
                hiddenChannels.update { it - channelId }
                return@launch
            }
            withContext(Dispatchers.Main) {
                subscriptionsVersion.incrementAndGet()
                subscriptions.value = subscriptions.value?.filter { it.url.toID() != channelId }
                videoFeed.value?.let { feed ->
                    videoFeed.value = feed.filter { it.uploaderUrl?.toID() != channelId }
                }
                hiddenChannels.update { it - channelId }
            }
        }
    }

    fun fetchFeed(context: Context, refresh: FeedRefresh) {
        viewModelScope.launch(Dispatchers.IO) {
            val videoFeed = try {
                SubscriptionHelper.getFeed(refresh) { feedProgress ->
                    this@SubscriptionsViewModel.feedProgress.postValue(feedProgress)
                }
            } catch (e: Exception) {
                context.toastFromMainDispatcher(R.string.server_error)
                Log.e(TAG(), e.toString())
                return@launch
            }
            this@SubscriptionsViewModel.videoFeed.postValue(videoFeed)
            videoFeed.firstOrNull { !it.isUpcoming }?.uploaded?.let {
                PreferenceHelper.updateLastFeedWatchedTime(it, false)
            }
        }
    }

    fun fetchSubscriptions(context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            val version = subscriptionsVersion.get()
            val subscriptions = try {
                SubscriptionHelper.getSubscriptions()
            } catch (e: Exception) {
                context.toastFromMainDispatcher(R.string.server_error)
                Log.e(TAG(), e.toString())
                return@launch
            }
            subscriptionDates.value = runCatching { SubscriptionHelper.getSubscriptionDates() }
                .getOrDefault(emptyMap())
            withContext(Dispatchers.Main) {
                // checked and set on the main thread, where unsubscribes also land: if one
                // finished meanwhile this list may still hold that channel, so fetch again
                if (version != subscriptionsVersion.get()) {
                    fetchSubscriptions(context)
                } else {
                    this@SubscriptionsViewModel.subscriptions.value = subscriptions
                }
            }
        }
    }

    companion object {
        // outlives the screen so a pending unsubscribe still happens after leaving it
        private val removalScope = safeIoScope()
    }
}
