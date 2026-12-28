package com.github.libretube.sync

import com.github.libretube.api.ltsync.LibreTubeSyncServerApi
import com.github.libretube.api.ltsync.obj.Channel
import com.github.libretube.api.ltsync.obj.CreatePlaylist
import com.github.libretube.api.ltsync.obj.CreateVideo
import com.github.libretube.api.ltsync.obj.DeleteUser
import com.github.libretube.api.ltsync.obj.ExtendedPublicPlaylist
import com.github.libretube.api.ltsync.obj.ExtendedSubscriptionGroup
import com.github.libretube.api.ltsync.obj.ExtendedWatchHistoryItem
import com.github.libretube.api.ltsync.obj.LoginResponse
import com.github.libretube.api.ltsync.obj.LoginUser
import com.github.libretube.api.ltsync.obj.Playlist
import com.github.libretube.api.ltsync.obj.PlaylistResponse
import com.github.libretube.api.ltsync.obj.RegisterUser
import com.github.libretube.api.ltsync.obj.ServerMetaInfo
import com.github.libretube.api.ltsync.obj.SubscriptionGroup
import com.github.libretube.api.ltsync.obj.WatchHistoryItem
import java.io.IOException
import kotlinx.coroutines.delay
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response

class FakeGroup(var title: String, val channels: MutableList<String> = mutableListOf())

class FakePlaylist(
    var title: String,
    var description: String,
    var thumbnail: String?,
    val videos: MutableList<CreateVideo> = mutableListOf()
)

/** Máy chủ giả mô phỏng đúng mã trạng thái của máy chủ đồng bộ thật (bản đồ mục 7). */
class FakeSyncApi : LibreTubeSyncServerApi {
    // ---- dữ liệu "trên máy chủ"
    val subs = LinkedHashMap<String, Channel>()
    val groups = LinkedHashMap<String, FakeGroup>()
    val playlists = LinkedHashMap<String, FakePlaylist>()
    val bookmarks = LinkedHashMap<String, ExtendedPublicPlaylist>()
    val watch = LinkedHashMap<String, ExtendedWatchHistoryItem>()
    val patchedUnknown = LinkedHashMap<String, WatchHistoryItem>()

    // ---- điều khiển
    var down = false
    var unauthorized = false

    /** Tài khoản đã bị xoá ở máy khác: token vẫn hợp lệ nhưng auth_middleware trả 404 "account doesn't exist". */
    var accountDeleted = false
    var delayMs = 0L
    val calls = mutableListOf<String>()

    /** Lần gọi `method` kế tiếp thất bại với [code] (0 = IOException), chưa áp dụng gì. */
    fun failNext(method: String, code: Int) {
        failures.getOrPut(method) { ArrayDeque() }.addLast(code)
    }

    /** Lần gọi `method` kế tiếp được áp dụng rồi ném IOException (mất phản hồi). */
    fun applyThenLoseReply(method: String) {
        loseReply += method
    }

    private val failures = HashMap<String, ArrayDeque<Int>>()
    private val loseReply = mutableSetOf<String>()
    private var groupCounter = 0

    private fun httpError(code: Int, body: String = "{}"): HttpException =
        HttpException(Response.error<Any>(code, body.toResponseBody()))

    /** Ghi lại cuộc gọi, áp các điều khiển lỗi; trả true nếu phải mất phản hồi sau khi áp dụng. */
    private suspend fun enter(method: String, desc: String): Boolean {
        calls += desc
        if (delayMs > 0) delay(delayMs)
        if (down) throw IOException("down")
        if (unauthorized) throw httpError(401)
        // máy chủ thật (handlers/user.rs auth_middleware): JWT hợp lệ mà không thấy tài khoản → 404, thân văn bản
        if (accountDeleted) throw httpError(404, "account doesn't exist")
        val queued = failures[method]?.removeFirstOrNull()
        if (queued != null) {
            if (queued == 0) throw IOException("injected") else throw httpError(queued)
        }
        return loseReply.remove(method)
    }

    private fun <T> done(lose: Boolean, value: T): T {
        if (lose) throw IOException("reply lost")
        return value
    }

    // ---- tài khoản (không dùng ở đây)
    override suspend fun getMetaInfo(): ServerMetaInfo = throw NotImplementedError()
    override suspend fun deleteAccount(deleteUser: DeleteUser) = throw NotImplementedError()
    override suspend fun loginAccount(loginUser: LoginUser): LoginResponse = throw NotImplementedError()
    override suspend fun registerAccount(registerUser: RegisterUser): LoginResponse = throw NotImplementedError()

    // ---- playlist
    override suspend fun deletePlaylist(playlistId: String) {
        val lose = enter("deletePlaylist", "deletePlaylist($playlistId)")
        if (playlists.remove(playlistId) == null) throw httpError(404)
        done(lose, Unit)
    }

    override suspend fun getPlaylist(playlistId: String): PlaylistResponse {
        val lose = enter("getPlaylist", "getPlaylist($playlistId)")
        val p = playlists[playlistId] ?: throw httpError(404)
        return done(lose, PlaylistResponse(p.toPlaylist(playlistId), p.videos.toList()))
    }

    override suspend fun getPlaylists(): List<Playlist> {
        val lose = enter("getPlaylists", "getPlaylists()")
        return done(lose, playlists.map { (id, p) -> p.toPlaylist(id) })
    }

    override suspend fun addToPlaylist(playlistId: String, createVideo: List<CreateVideo>) {
        val lose = enter("addToPlaylist", "addToPlaylist($playlistId,${createVideo.size})")
        val p = playlists[playlistId] ?: throw httpError(404)
        createVideo.forEach { v -> if (p.videos.none { it.id == v.id }) p.videos += v }
        done(lose, Unit)
    }

    override suspend fun createPlaylist(createPlaylist: CreatePlaylist): Playlist {
        val lose = enter("createPlaylist", "createPlaylist(${createPlaylist.id})")
        val id = createPlaylist.id ?: "pl-${playlists.size + 1}"
        if (playlists.containsKey(id)) throw httpError(409)
        val p = FakePlaylist(createPlaylist.title, createPlaylist.description, createPlaylist.thumbnailUrl)
        playlists[id] = p
        return done(lose, p.toPlaylist(id))
    }

    override suspend fun removeFromPlaylist(playlistId: String, videoId: String) {
        val lose = enter("removeFromPlaylist", "removeFromPlaylist($playlistId,$videoId)")
        val p = playlists[playlistId] ?: throw httpError(404)
        p.videos.removeAll { it.id == videoId }
        done(lose, Unit)
    }

    override suspend fun updatePlaylist(playlistId: String, createPlaylist: CreatePlaylist): Playlist {
        val lose = enter("updatePlaylist", "updatePlaylist($playlistId)")
        val p = playlists[playlistId] ?: throw httpError(404)
        p.title = createPlaylist.title
        p.description = createPlaylist.description
        p.thumbnail = createPlaylist.thumbnailUrl
        return done(lose, p.toPlaylist(playlistId))
    }

    private fun FakePlaylist.toPlaylist(id: String) =
        Playlist(description, id, title, thumbnail, videos.size.toLong())

    // ---- đăng ký kênh
    override suspend fun getSubscriptions(): List<Channel> {
        val lose = enter("getSubscriptions", "getSubscriptions()")
        return done(lose, subs.values.toList())
    }

    override suspend fun getSubscription(channelId: String): Channel {
        val lose = enter("getSubscription", "getSubscription($channelId)")
        return done(lose, subs[channelId] ?: throw httpError(400))
    }

    override suspend fun subscribe(channel: Channel) {
        val lose = enter("subscribe", "subscribe(${channel.id})")
        subs[channel.id] = channel
        done(lose, Unit)
    }

    override suspend fun unsubscribe(channelId: String) {
        val lose = enter("unsubscribe", "unsubscribe($channelId)")
        subs.remove(channelId)
        groups.values.forEach { it.channels.remove(channelId) }
        done(lose, Unit)
    }

    // ---- nhóm
    override suspend fun createSubscriptionGroup(subscriptionGroup: SubscriptionGroup): SubscriptionGroup {
        val lose = enter("createSubscriptionGroup", "createSubscriptionGroup(${subscriptionGroup.title})")
        val id = "srv-${++groupCounter}"
        groups[id] = FakeGroup(subscriptionGroup.title)
        return done(lose, SubscriptionGroup(id, subscriptionGroup.title))
    }

    override suspend fun deleteSubscriptionGroup(subscriptionGroupId: String) {
        val lose = enter("deleteSubscriptionGroup", "deleteSubscriptionGroup($subscriptionGroupId)")
        groups.remove(subscriptionGroupId) // máy chủ thật: xoá nhóm thiếu vẫn 200
        done(lose, Unit)
    }

    override suspend fun getSubscriptionGroup(subscriptionGroupId: String): ExtendedSubscriptionGroup {
        val lose = enter("getSubscriptionGroup", "getSubscriptionGroup($subscriptionGroupId)")
        val g = groups[subscriptionGroupId] ?: throw httpError(404)
        return done(lose, g.toExtended(subscriptionGroupId))
    }

    override suspend fun getSubscriptionGroups(): List<ExtendedSubscriptionGroup> {
        val lose = enter("getSubscriptionGroups", "getSubscriptionGroups()")
        return done(lose, groups.map { (id, g) -> g.toExtended(id) })
    }

    override suspend fun updateSubscriptionGroup(
        subscriptionGroupId: String,
        subscriptionGroup: SubscriptionGroup
    ): SubscriptionGroup {
        val lose = enter("updateSubscriptionGroup", "updateSubscriptionGroup($subscriptionGroupId)")
        val g = groups[subscriptionGroupId] ?: throw httpError(404)
        g.title = subscriptionGroup.title
        return done(lose, SubscriptionGroup(subscriptionGroupId, g.title))
    }

    override suspend fun removeFromSubscriptionGroup(subscriptionGroupId: String, channelId: String) {
        val lose = enter(
            "removeFromSubscriptionGroup",
            "removeFromSubscriptionGroup($subscriptionGroupId,$channelId)"
        )
        val g = groups[subscriptionGroupId] ?: throw httpError(404)
        g.channels.remove(channelId)
        done(lose, Unit)
    }

    override suspend fun addToSubscriptionGroup(subscriptionGroupId: String, channelId: String) {
        val lose = enter("addToSubscriptionGroup", "addToSubscriptionGroup($subscriptionGroupId,$channelId)")
        val g = groups[subscriptionGroupId] ?: throw httpError(404)
        if (!subs.containsKey(channelId)) throw httpError(400)
        // `PUT gc` trùng → 500 (khoá chính trùng)
        if (g.channels.contains(channelId)) throw httpError(500)
        g.channels += channelId
        done(lose, Unit)
    }

    private fun FakeGroup.toExtended(id: String) = ExtendedSubscriptionGroup(
        channels = channels.mapNotNull { subs[it] },
        group = SubscriptionGroup(id, title)
    )

    // ---- lịch sử xem
    override suspend fun addToWatchHistory(extendedWatchHistoryItem: ExtendedWatchHistoryItem): ExtendedWatchHistoryItem {
        val lose = enter("addToWatchHistory", "addToWatchHistory(${extendedWatchHistoryItem.video.id})")
        watch[extendedWatchHistoryItem.video.id] = extendedWatchHistoryItem
        return done(lose, extendedWatchHistoryItem)
    }

    override suspend fun updateWatchHistoryEntry(videoId: String, watchHistoryItem: WatchHistoryItem) {
        val lose = enter("updateWatchHistoryEntry", "updateWatchHistoryEntry($videoId)")
        // máy chủ thật: PATCH là upsert, không bao giờ 404. Video máy chủ chưa biết thì không hiện ở
        // GET/danh sách (bảng video), nên chỉ ghi vào patchedUnknown.
        val old = watch[videoId]
        if (old != null) watch[videoId] = old.copy(metadata = watchHistoryItem)
        else patchedUnknown[videoId] = watchHistoryItem
        done(lose, Unit)
    }

    override suspend fun getFromWatchHistory(videoId: String): ExtendedWatchHistoryItem {
        val lose = enter("getFromWatchHistory", "getFromWatchHistory($videoId)")
        return done(lose, watch[videoId] ?: throw httpError(404))
    }

    override suspend fun getWatchHistory(page: Int, pageSize: Int, state: String?): List<ExtendedWatchHistoryItem> {
        val lose = enter("getWatchHistory", "getWatchHistory($page,$pageSize)")
        val size = pageSize.coerceAtMost(50)
        // máy chủ thật: trang tính từ 1 (offset = size * (page - 1)), mới nhất trước
        if (page < 1) throw httpError(400)
        val sorted = watch.values.sortedByDescending { it.metadata.addedDate }
        return done(lose, sorted.drop((page - 1) * size).take(size))
    }

    override suspend fun removeFromWatchHistory(videoId: String) {
        val lose = enter("removeFromWatchHistory", "removeFromWatchHistory($videoId)")
        watch.remove(videoId) // máy chủ thật: xoá mục thiếu vẫn 200
        done(lose, Unit)
    }

    override suspend fun clearWatchHistory() {
        val lose = enter("clearWatchHistory", "clearWatchHistory()")
        watch.clear()
        done(lose, Unit)
    }

    // ---- đánh dấu playlist
    override suspend fun getPlaylistBookmarks(): List<ExtendedPublicPlaylist> {
        val lose = enter("getPlaylistBookmarks", "getPlaylistBookmarks()")
        return done(lose, bookmarks.values.toList())
    }

    override suspend fun getPlaylistBookmark(publicPlaylistId: String): ExtendedPublicPlaylist {
        val lose = enter("getPlaylistBookmark", "getPlaylistBookmark($publicPlaylistId)")
        return done(lose, bookmarks[publicPlaylistId] ?: throw httpError(404))
    }

    override suspend fun createPlaylistBookmark(extendedPublicPlaylist: ExtendedPublicPlaylist): ExtendedPublicPlaylist {
        val id = extendedPublicPlaylist.playlist.id
        val lose = enter("createPlaylistBookmark", "createPlaylistBookmark($id)")
        if (bookmarks.containsKey(id)) throw httpError(500)
        bookmarks[id] = extendedPublicPlaylist
        return done(lose, extendedPublicPlaylist)
    }

    override suspend fun deletePlaylistBookmark(publicPlaylistId: String) {
        val lose = enter("deletePlaylistBookmark", "deletePlaylistBookmark($publicPlaylistId)")
        bookmarks.remove(publicPlaylistId) // máy chủ thật: xoá đánh dấu thiếu vẫn 200
        done(lose, Unit)
    }
}
