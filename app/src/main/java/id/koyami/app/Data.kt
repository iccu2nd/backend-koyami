package id.koyami.app

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import coil.ImageLoader
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.EventListener
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.PUT
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.PATCH
import retrofit2.http.Path
import retrofit2.http.Query
import java.io.File
import java.security.MessageDigest

@Serializable data class Env<T>(val data: T)
@Serializable data class DlQuota(val tickets: Int = 0, val used: Int = 0, val limit: Int? = null, val resetAt: Long = 0, val unlimited: Boolean = false, val allowed: List<String> = emptyList(), val denied: List<String> = emptyList())
@Serializable data class DlRefs(val refs: List<String>)
@androidx.compose.runtime.Immutable
@Serializable data class Series(
    val id: String, val provider: String = "", val title: String = "", val cover: String = "",
    val type: String? = null, val rating: Double? = null, val latestChapter: String? = null,
    val genres: List<String> = emptyList()
)
@Serializable data class Genre(val slug: String, val name: String, val count: Int = 0)
@Serializable data class Chap(val id: String, val number: String = "", val title: String = "", val date: String? = null)
@Serializable data class Detail(
    val id: String, val provider: String = "", val title: String = "", val cover: String = "",
    val type: String? = null, val status: String? = null, val rating: Double? = null, val genres: List<String> = emptyList(),
    val synopsis: String = "", val author: String = "", val chapters: List<Chap> = emptyList()
)
@Serializable data class Content(
    val seriesId: String? = null, val number: String = "", val images: List<String> = emptyList(), val prev: String? = null,
    val next: String? = null, val imageHeaders: Map<String, String> = emptyMap()
)
@Serializable data class ProviderInfo(val key: String, val imageHeaders: Map<String, String> = emptyMap())
// Endpoint opsional (belum ada di backend): bagian UI otomatis disembunyikan bila kosong/gagal.
/** Popup saat aplikasi dibuka; diatur dari Panel Admin › Popup. [repeat] = tampil tiap aplikasi dibuka, bukan sekali saja. */
@Serializable data class AppPopup(
    val id: Long = 0, val title: String = "", val body: String = "", val imageUrl: String? = null, val buttonText: String? = null,
    val buttonUrl: String? = null, val repeat: Boolean = false, val createdAt: Long = 0, val expiresAt: Long? = null
)
@Serializable data class AdminPopupReq(
    val title: String, val body: String? = null, val imageUrl: String? = null, val buttonText: String? = null,
    val buttonUrl: String? = null, val repeat: Boolean = false, val expiresAt: String? = null
)

@Serializable data class Notice(
    val id: Long = 0, val title: String = "", val body: String = "", val url: String? = null, val createdAt: Long = 0, val expiresAt: Long? = null
)

@Serializable data class AdminStats(val series: Int = 0, val chapters: Int = 0, val users: Int = 0, val comments: Int = 0, val genres: Int = 0, val banned: Int = 0, val muted: Int = 0, val views_7d: Int = 0)
@Serializable data class AdminSeriesPage(val total: Int = 0, val items: List<AdminSeries> = emptyList(), val page: Int = 1, val limit: Int = 30, val hasMore: Boolean = false)
@Serializable data class AdminSeries(
    val id: Long = 0, val provider: String = "", val ref: String = "", val unifiedId: String = "",
    val title: String = "", val cover: String = "", val url: String = "", val type: String? = null, val status: String? = null,
    val synopsis: String = "", val author: String = "", val artist: String = "", val year: Int? = null, val rating: Double? = null,
    val chapterCount: Int? = null, val latestChapter: String? = null, val chapterN: Int = 0, val genres: List<String> = emptyList(),
    val genreSlugs: List<String> = emptyList(),
    val detailFetchedAt: String? = null, val firstSeenAt: String? = null, val lastSeenAt: String? = null, val updatedAt: String? = null,
    val chapters: List<AdminChapter> = emptyList()
)
@Serializable data class AdminChapter(val id: Long = 0, val ref: String = "", val number: Double? = null, val numberText: String = "", val title: String = "", val releasedAt: String? = null, val fixed: Boolean = false)
@Serializable data class AdminSeriesPatch(
    val title: String? = null, val cover: String? = null, val url: String? = null, val type: String? = null, val status: String? = null,
    val synopsis: String? = null, val author: String? = null, val artist: String? = null, val year: Int? = null, val rating: Double? = null,
    val chapterCount: Int? = null, val latestChapter: String? = null, val genres: List<String>? = null
)
@Serializable data class AdminFixResult(val status: String = "", val source: String? = null, val images: Int = 0, val bad: Int = 0, val reason: String? = null)
@Serializable data class AdminUsersPage(val total: Int = 0, val items: List<AdminUser> = emptyList(), val page: Int = 1, val limit: Int = 30, val hasMore: Boolean = false)
@Serializable data class AdminComment(
    val id: Long = 0, val target: String = "", val body: String = "", val parentId: Long? = null, val createdAt: Long = 0,
    val userId: Long = 0, val username: String = "", val displayName: String = "", val avatarV: Int = 0,
    /** URL stiker bila komentar memuat stiker */
    val sticker: String? = null
)
@Serializable data class AdminCommentsPage(val total: Int = 0, val items: List<AdminComment> = emptyList(), val page: Int = 1, val limit: Int = 30, val hasMore: Boolean = false)
/** Komentar / pesan chat yang dilaporkan (`GET v1/admin/reports`), paling banyak dilaporkan dulu. */
@Serializable data class AdminReport(
    val id: Long = 0, val kind: String = "comment", val target: String = "", val body: String = "", val parentId: Long? = null,
    val createdAt: Long = 0, val reports: Int = 0, val lastAt: Long = 0,
    val userId: Long = 0, val username: String = "", val displayName: String = "", val avatarV: Int = 0,
    val sticker: String? = null, val reasons: List<String> = emptyList()
)
@Serializable data class AdminReportsPage(val total: Int = 0, val items: List<AdminReport> = emptyList(), val page: Int = 1, val limit: Int = 30, val hasMore: Boolean = false)
@Serializable data class AdminUser(
    val id: Long = 0, val username: String = "", val email: String? = null, val displayName: String = "", val bio: String = "",
    val xp: Long = 0, val level: Int = 1, val coins: Long = 0, val verified: Boolean = false, val avatarV: Int = 0, val hasAvatar: Boolean = false, val commentCount: Int = 0,
    val createdAt: String? = null, val isOwner: Boolean = false, val premium: Boolean = false,
    /** diblokir: tidak bisa masuk/memakai akun */
    val banned: Boolean = false, val banReason: String = "",
    /** dibisukan sampai (epoch ms); 0 = tidak dibisukan. Selama dibisukan tidak bisa berkomentar. */
    val mutedUntil: Long = 0, val muteReason: String = ""
)
/** Semua field opsional: hanya yang diisi yang diubah di server. `muted = true` tanpa `muteDays` = bisu permanen. */
@Serializable data class AdminUserPatch(
    val verified: Boolean? = null, val premium: Boolean? = null, val banned: Boolean? = null, val banReason: String? = null,
    val muted: Boolean? = null, val muteDays: Int? = null, val muteReason: String? = null,
    val clearBio: Boolean? = null, val clearName: Boolean? = null
)
/** Tepat satu field diisi: [xp] = nilai total, [level] = naik/turun ke level itu, [delta] = tambah/kurang. */
@Serializable data class AdminXpPatch(val xp: Long? = null, val level: Int? = null, val delta: Long? = null)
@Serializable data class AdminCoinPatch(val balance: Long? = null, val delta: Long? = null, val note: String? = null)
@Serializable data class AdminCoinRes(val balance: Long = 0)
@Serializable data class AdminDeletedCount(val deleted: Int = 0)
@Serializable data class AdminRevoked(val revoked: Boolean = true)
@Serializable data class AdminRevokedCount(val revoked: Int = 0)
@Serializable data class AdminAnnounceReq(
    val title: String, val body: String? = null, val url: String? = null, val expiresAt: String? = null
)
@Serializable data class Ok(val ok: Boolean = true)
@Serializable data class BrokenReq(val seriesId: String)
@Serializable data class PushSettings(val enabled: Boolean = true, val newChapter: Boolean = true)
@Serializable data class PushLogItem(val kind: String = "", val title: String = "", val body: String = "", val seriesId: String? = null, val ok: Boolean = true, val error: String? = null, val createdAt: Long = 0)
@Serializable data class AdminPush(val configured: Boolean = false, val settings: PushSettings = PushSettings(), val log: List<PushLogItem> = emptyList())
@Serializable data class AdminPushPatch(val enabled: Boolean? = null, val newChapter: Boolean? = null)
@Serializable data class AdminPushSend(val title: String, val body: String? = null, val seriesId: String? = null)
@Serializable data class AdminPushSent(val sent: Boolean = true, val log: List<PushLogItem> = emptyList())
/** `GET v1/admin/storage`: ukuran & pemakaian database (tab Database di Panel Admin). Semua ukuran dalam byte. */
@Serializable data class StorageThresholds(val notice: Double = 0.7, val warning: Double = 0.8, val high: Double = 0.9, val critical: Double = 0.95)
@Serializable data class StorageForecast(val bytesPerHour: Double = 0.0, val hoursToCritical: Double? = null)
@Serializable data class StorageTable(
    val name: String = "", val totalBytes: Long = 0, val heapBytes: Long = 0, val indexBytes: Long = 0, val toastBytes: Long = 0,
    val rows: Long = 0, val deadRows: Long = 0
)
@Serializable data class StorageAvatars(val count: Int = 0, val bytes: Long = 0)
@Serializable data class StorageBlobs(val avatars: StorageAvatars = StorageAvatars())
@Serializable data class StorageBackupItem(val name: String = "", val bytes: Long = 0, val createdAt: String = "")
@Serializable data class StorageBackups(val enabled: Boolean = false, val items: List<StorageBackupItem> = emptyList())
@Serializable data class StorageEventItem(val createdAt: String = "", val kind: String = "", val dbBytes: Long? = null)
@Serializable data class StorageMaintainReq(val mode: String = "auto")
@Serializable data class StorageMaintainRes(val mode: String = "auto", val level: String = "ok", val skipped: Boolean = false, val beforeBytes: Long? = null, val afterBytes: Long? = null)
/** `GET v1/users/:id/champions`: riwayat juara papan XP season (Top 3) satu pengguna. `weekStart` = awal season 00.00 WIB (epoch ms), `weekXp` = XP season itu. */
@Serializable data class ChampionWeek(val season: Int = 0, val weekStart: Long = 0, val rank: Int = 0, val weekXp: Int = 0)
@Serializable data class ChampionHistory(val first: Int = 0, val second: Int = 0, val third: Int = 0, val recent: List<ChampionWeek> = emptyList(),
    /** jumlah season yang diikuti (lencana Veteran) */ val played: Int = 0)
@Serializable data class AdminStorage(
    val enabled: Boolean = true, val serverless: Boolean = false, val usedBytes: Long? = null, val limitBytes: Long = 0,
    val usedPercent: Double? = null, val level: String = "ok", val thresholds: StorageThresholds = StorageThresholds(),
    val forecast: StorageForecast? = null, val tables: List<StorageTable> = emptyList(), val blobs: StorageBlobs? = null,
    val backups: StorageBackups = StorageBackups(), val lastMaintenance: StorageEventItem? = null, val checkedAt: String? = null
)

@Serializable data class ProviderHealth(val key: String = "", val name: String = "", val baseUrl: String = "", val active: Boolean = false, val step: String = "", val error: String = "", val ms: Long = 0, val log: List<String> = emptyList())

interface Api {
    @GET("v1/latest") suspend fun latest(@Query("page") page: Int = 1, @Query("limit") limit: Int = 12, @Query("type") type: String? = null): Env<List<Series>>
    @GET("v1/popular") suspend fun popular(@Query("page") page: Int = 1, @Query("limit") limit: Int = 12): Env<List<Series>>
    @GET("v1/recommended") suspend fun recommended(@Query("page") page: Int = 1, @Query("limit") limit: Int = 12): Env<List<Series>>
    @GET("v1/search") suspend fun search(@Query("q") q: String, @Query("page") page: Int = 1, @Query("limit") limit: Int = 30): Env<List<Series>>
    @GET("v1/browse") suspend fun browse(@Query("page") page: Int = 1, @Query("limit") limit: Int = 30, @Query("genres") genres: String? = null,
        @Query("sort") sort: String? = null, @Query("type") type: String? = null, @Query("status") status: String? = null): Env<List<Series>>
    @GET("v1/genres") suspend fun genres(): Env<List<Genre>>
    @GET("v1/series/{id}") suspend fun detail(@Path("id") id: String): Env<Detail>
    @GET("v1/chapters/{id}") suspend fun chapter(@Path("id") id: String): Env<Content>
    @Headers("Cache-Control: no-cache") @GET("v1/series/{id}") suspend fun detailFresh(@Path("id") id: String, @Query("refresh") refresh: Int): Env<Detail>
    @Headers("Cache-Control: no-cache") @GET("v1/chapters/{id}") suspend fun chapterFresh(@Path("id") id: String, @Query("refresh") refresh: Int): Env<Content>
    @GET("v1/providers") suspend fun providers(): Env<List<ProviderInfo>>
    @GET("v1/announcements") suspend fun announcements(@Query("limit") limit: Int? = null): Env<List<Notice>>
    @Headers("Cache-Control: no-cache") @GET("v1/popups") suspend fun popups(): Env<List<AppPopup>>
    @GET("v1/notifications") suspend fun notifications(): Env<NotifPage>
    @GET("v1/notifications/unread") suspend fun notifUnread(): Env<NotifCount>
    @POST("v1/notifications/read") suspend fun notifRead(@Query("kind") kind: String? = null): Env<Ok>
    @GET("v1/auth/config") suspend fun authConfig(): Env<AuthConfig>
    @POST("v1/auth/google") suspend fun googleLogin(@Body b: GoogleReq): Env<AuthRes>
    @GET("v1/auth/me") suspend fun me(): Env<AuthUser>
    @PATCH("v1/auth/me") suspend fun updateProfile(@Body b: ProfileReq): Env<AuthUser>
    @PUT("v1/auth/me/avatar") suspend fun putAvatar(@Body jpeg: RequestBody): Env<AuthUser>
    @DELETE("v1/auth/me/avatar") suspend fun deleteAvatar(): Env<AuthUser>
    // ---- Premium ----
    @PATCH("v1/auth/me/style") suspend fun updateStyle(@Body b: StyleReq): Env<AuthUser>
    @GET("v1/comments") suspend fun comments(@Query("target") target: String, @Query("limit") limit: Int = 20, @Query("before") before: Long? = null): Env<CommentPage>
    @GET("v1/comments/{id}/replies") suspend fun replies(@Path("id") id: Long, @Query("after") after: Long? = null, @Query("limit") limit: Int = 20): Env<CommentPage>
    @POST("v1/comments") suspend fun addComment(@Body b: CommentReq): CommentRes
    @GET("v1/stickers") suspend fun stickers(): Env<List<Sticker>>
    @Headers("Cache-Control: no-cache") @GET("v1/friends") suspend fun friends(): Env<FriendList>
    @Headers("Cache-Control: no-cache") @GET("v1/friends/{id}") suspend fun friendState(@Path("id") id: Long): Env<FriendState>
    @POST("v1/friends/{id}") suspend fun addFriend(@Path("id") id: Long): Env<FriendState>
    @retrofit2.http.DELETE("v1/friends/{id}") suspend fun removeFriend(@Path("id") id: Long): Env<FriendState>
    @GET("v1/friends/{id}/messages") suspend fun directMessages(@Path("id") id: Long, @Query("after") after: Long = 0, @Query("before") before: Long = 0): Env<List<DirectMessage>>
    @GET("v1/friends/{id}/read") suspend fun directRead(@Path("id") id: Long): Env<DirectRead>
    @retrofit2.http.DELETE("v1/friends/{id}/messages/{mid}") suspend fun deleteDirect(@Path("id") id: Long, @Path("mid") mid: Long): Env<Ok>
    @POST("v1/friends/{id}/messages") suspend fun sendDirect(@Path("id") id: Long, @Body b: DirectReq): Env<DirectMessage>
    // Endpoint baru untuk status online & blokir (butuh dukungan backend; bila belum ada, fitur terkait diam / menampilkan "Gagal").
    @Headers("Cache-Control: no-cache") @GET("v1/blocks") suspend fun blocks(): Env<List<Long>>
    @POST("v1/blocks/{id}") suspend fun blockUser(@Path("id") id: Long): okhttp3.ResponseBody
    @retrofit2.http.DELETE("v1/blocks/{id}") suspend fun unblockUser(@Path("id") id: Long): okhttp3.ResponseBody
    @GET("v1/shop") suspend fun shop(): Env<ShopData>
    @Headers("Cache-Control: no-cache") @GET("v1/shop/purchases") suspend fun shopPurchases(@Query("limit") limit: Int = 50): Env<List<Purchase>>
    @POST("v1/shop/buy") suspend fun shopBuy(@Body b: BuyReq): Env<BuyRes>
    @Headers("Cache-Control: no-cache") @GET("v1/stickers") suspend fun stickersFresh(): Env<List<Sticker>>
    @POST("v1/admin/stickers") suspend fun adminAddSticker(@Body b: StickerAddReq): Env<Sticker>
    @DELETE("v1/admin/stickers/{id}") suspend fun adminDeleteSticker(@Path("id") id: Long): Env<Ok>
    @PUT("v1/comments/{id}/vote") suspend fun voteComment(@Path("id") id: Long, @Body b: VoteReq): Env<VoteRes>
    @POST("v1/chapters/{id}/broken") suspend fun chapterBroken(@Path("id") id: String, @Body b: BrokenReq): Env<Ok>
    @POST("v1/xp/event") suspend fun xpEvent(@Body b: XpReq): Env<XpRes>
    @GET("v1/xp/streak") suspend fun streak(): Env<StreakRes>
    @GET("v1/xp/leaderboard") suspend fun leaderboard(@Query("limit") limit: Int = 50, @Query("scope") scope: String = "season"): Env<RankBoard>
    @DELETE("v1/auth/me") suspend fun deleteAccount(@Query("confirm") confirm: String): Env<Ok>
    @GET("v1/developer") suspend fun developer(): Env<PublicUser>
    @GET("v1/users/{id}") suspend fun user(@Path("id") id: Long): Env<PublicUser>
    @GET("v1/users/{id}/reading") suspend fun userReading(@Path("id") id: Long, @Query("limit") limit: Int = 30, @Query("before") before: Long? = null, @Query("asPublic") asPublic: Boolean? = null): Env<ReadPage>
    @POST("v1/library/sync") suspend fun librarySync(@Body b: LibSyncReq): Env<LibSyncRes>
    @POST("v1/library/folders") suspend fun createFolder(@Body b: FolderReq): Env<FolderRes>
    @PATCH("v1/library/folders/{id}") suspend fun renameFolder(@Path("id") id: String, @Body b: FolderReq): Env<FolderRes>
    @DELETE("v1/library/folders/{id}") suspend fun deleteFolder(@Path("id") id: String): Env<FolderRes>
    @PUT("v1/favorites") suspend fun setFavorite(@Body b: FavReq): Env<Ok>
    @GET("v1/favorites") suspend fun myFavorites(): Env<ReadPage>
    @GET("v1/users/{id}/favorites") suspend fun userFavorites(@Path("id") id: Long): Env<ReadPage>
    @PUT("v1/reading") suspend fun reportRead(@Body b: ReadReq): Env<Ok>
    @GET("v1/comments/mine") suspend fun myComments(@Query("limit") limit: Int = 20, @Query("before") before: Long? = null): Env<MyCommentPage>
    @POST("v1/comments/{id}/report") suspend fun reportComment(@Path("id") id: Long, @Body b: ChatReportReq): Env<Ok>
    @DELETE("v1/comments/{id}") suspend fun deleteComment(@Path("id") id: Long): Env<Ok>
    // ---- Global Chat: server hanya menyimpan CHAT_LIMIT (200) pesan terakhir ----
    @Headers("Cache-Control: no-cache") @GET("v1/chat") suspend fun chat(): Env<List<ChatMsg>>
    @POST("v1/chat") suspend fun sendChat(@Body b: ChatReq): Env<ChatMsg>
    @DELETE("v1/chat/{id}") suspend fun deleteChat(@Path("id") id: Long): Env<Ok>
    @Headers("Cache-Control: no-cache") @GET("v1/chat/pin") suspend fun chatPin(): Env<ChatPin?>
    @PUT("v1/chat/{id}/pin") suspend fun pinChat(@Path("id") id: Long): Env<ChatPin>
    @DELETE("v1/chat/pin") suspend fun unpinChat(): Env<Ok>
    @POST("v1/giveaways") suspend fun createGiveaway(@Body b: GiveawayReq): Env<GiveawayMade>
    @POST("v1/giveaways/{id}/claim") suspend fun claimGiveaway(@Path("id") id: Long): Env<GiveawayClaimRes>
    @Headers("Cache-Control: no-cache") @GET("v1/giveaways/{id}") suspend fun giveaway(@Path("id") id: Long): Env<GiveawayDetail>
    @Headers("Cache-Control: no-cache") @GET("v1/coins") suspend fun coinBalance(): Env<CoinBalance>
    @Headers("Cache-Control: no-cache") @GET("v1/missions") suspend fun missions(): Env<List<Mission>>
    @POST("v1/missions/{id}/claim") suspend fun claimMission(@Path("id") id: String): Env<MissionClaim>
    @Headers("Cache-Control: no-cache") @GET("v1/coins/history") suspend fun coinHistory(@Query("limit") limit: Int = 30, @Query("before") before: Long? = null): Env<CoinHistory>
    @POST("v1/users/{id}/report") suspend fun reportUser(@Path("id") id: Long, @Body b: ChatReportReq): Env<Ok>
    @POST("v1/chat/{id}/report") suspend fun reportChat(@Path("id") id: Long, @Body b: ChatReportReq): Env<Ok>
    // ---- Admin (owner only) ----
    @GET("v1/admin/stats") suspend fun adminStats(): Env<AdminStats>
    @Headers("Cache-Control: no-cache") @GET("v1/admin/providers/health") suspend fun adminProviderHealth(): Env<List<ProviderHealth>>
    @GET("v1/admin/series") suspend fun adminSeries(@Query("q") q: String? = null, @Query("provider") provider: String? = null, @Query("page") page: Int = 1, @Query("limit") limit: Int = 30): Env<AdminSeriesPage>
    @GET("v1/admin/series/{id}") suspend fun adminSeriesDetail(@Path("id") id: Long): Env<AdminSeries>
    @PATCH("v1/admin/series/{id}") suspend fun adminUpdateSeries(@Path("id") id: Long, @Body b: AdminSeriesPatch): Env<AdminSeries>
    @DELETE("v1/admin/series/{id}") suspend fun adminDeleteSeries(@Path("id") id: Long): Env<Ok>
    @POST("v1/admin/chapters/{id}/fix") suspend fun adminFixChapter(@Path("id") id: Long): Env<AdminFixResult>
    @GET("v1/admin/users") suspend fun adminUsers(@Query("q") q: String? = null, @Query("filter") filter: String? = null, @Query("sort") sort: String? = null, @Query("page") page: Int = 1, @Query("limit") limit: Int = 30): Env<AdminUsersPage>
    @PATCH("v1/admin/users/{id}") suspend fun adminModerateUser(@Path("id") id: Long, @Body b: AdminUserPatch): Env<AdminUser>
    @PATCH("v1/admin/users/{id}/xp") suspend fun adminSetXp(@Path("id") id: Long, @Body b: AdminXpPatch): Env<AdminUser>
    @PATCH("v1/admin/users/{id}/coins") suspend fun adminSetCoins(@Path("id") id: Long, @Body b: AdminCoinPatch): Env<AdminCoinRes>
    @DELETE("v1/admin/users/{id}/chat") suspend fun adminDeleteUserChat(@Path("id") id: Long): Env<AdminDeletedCount>
    @DELETE("v1/admin/chat") suspend fun adminClearChat(): Env<AdminDeletedCount>
    @DELETE("v1/admin/users/{id}/avatar") suspend fun adminClearUserAvatar(@Path("id") id: Long): Env<AdminUser>
    @DELETE("v1/admin/users/{id}/comments") suspend fun adminDeleteUserComments(@Path("id") id: Long): Env<AdminDeletedCount>
    @DELETE("v1/admin/users/{id}") suspend fun adminDeleteUser(@Path("id") id: Long): Env<Ok>
    @POST("v1/admin/users/{id}/logout") suspend fun adminLogoutUser(@Path("id") id: Long): Env<AdminRevoked>
    @POST("v1/admin/logout-all") suspend fun adminLogoutAll(): Env<AdminRevokedCount>
    @GET("v1/admin/comments") suspend fun adminComments(@Query("q") q: String? = null, @Query("page") page: Int = 1, @Query("limit") limit: Int = 30): Env<AdminCommentsPage>
    @DELETE("v1/admin/comments/{id}") suspend fun adminDeleteComment(@Path("id") id: Long): Env<Ok>
    @GET("v1/admin/reports") suspend fun adminReports(@Query("kind") kind: String = "comment", @Query("page") page: Int = 1, @Query("limit") limit: Int = 30): Env<AdminReportsPage>
    @DELETE("v1/admin/reports/{kind}/{id}") suspend fun adminDismissReport(@Path("kind") kind: String, @Path("id") id: Long): Env<Ok>
    @GET("v1/admin/storage") suspend fun adminStorage(): Env<AdminStorage>
    @GET("v1/admin/storage/events") suspend fun adminStorageEvents(@Query("limit") limit: Int = 48, @Query("kind") kind: String? = null): Env<List<StorageEventItem>>
    @POST("v1/admin/storage/maintain") suspend fun adminStorageMaintain(@Body b: StorageMaintainReq): Env<StorageMaintainRes>
    @POST("v1/admin/storage/backups") suspend fun adminStorageBackup(): Env<StorageBackupItem>
    @Headers("Cache-Control: no-cache") @GET("v1/downloads/quota") suspend fun dlQuota(): Env<DlQuota>
    @POST("v1/downloads/reserve") suspend fun dlReserve(@Body b: DlRefs): Env<DlQuota>
    @POST("v1/downloads/refund") suspend fun dlRefund(@Body b: DlRefs): Env<DlQuota>
    @GET("v1/users/{id}/champions") suspend fun userChampions(@Path("id") id: Long): Env<ChampionHistory>
    @GET("v1/admin/push") suspend fun adminPush(): Env<AdminPush>
    @PUT("v1/admin/push") suspend fun adminPushSave(@Body b: AdminPushPatch): Env<AdminPush>
    @POST("v1/admin/push/send") suspend fun adminPushSend(@Body b: AdminPushSend): Env<AdminPushSent>
    @GET("v1/admin/announcements") suspend fun adminAnnouncements(): Env<List<Notice>>
    @POST("v1/admin/announcements") suspend fun adminCreateAnnouncement(@Body b: AdminAnnounceReq): Env<Notice>
    @DELETE("v1/admin/announcements/{id}") suspend fun adminDeleteAnnouncement(@Path("id") id: Long): Env<Ok>
    @Headers("Cache-Control: no-cache") @GET("v1/events") suspend fun events(): Env<List<KEvent>>
    @POST("v1/events/{id}/claim") suspend fun claimEvent(@Path("id") id: Long): Env<EventClaim>
    @POST("v1/admin/events") suspend fun adminCreateEvent(@Body b: NewEventReq): Env<KEvent>
    @DELETE("v1/admin/events/{id}") suspend fun adminDeleteEvent(@Path("id") id: Long): Env<Ok>
    @POST("v1/redeem") suspend fun redeem(@Body b: RedeemReq): Env<RedeemRes>
    @Headers("Cache-Control: no-cache") @GET("v1/admin/redeem") suspend fun adminCodes(): Env<List<RedeemCode>>
    @POST("v1/admin/redeem") suspend fun adminCreateCode(@Body b: NewCodeReq): Env<RedeemCode>
    @DELETE("v1/admin/redeem/{id}") suspend fun adminDeleteCode(@Path("id") id: Long): Env<Ok>
    @Headers("Cache-Control: no-cache") @GET("v1/admin/redeem/{id}/uses") suspend fun adminCodeUses(@Path("id") id: Long): Env<List<RedeemUse>>
    @GET("v1/admin/popups") suspend fun adminPopups(): Env<List<AppPopup>>
    @POST("v1/admin/popups") suspend fun adminCreatePopup(@Body b: AdminPopupReq): Env<AppPopup>
    @DELETE("v1/admin/popups/{id}") suspend fun adminDeletePopup(@Path("id") id: Long): Env<Ok>
}

object Net {
    lateinit var client: OkHttpClient
    lateinit var api: Api
    lateinit var slowApi: Api
    /** Header gambar per provider (referer), diisi sekali dari /v1/providers. */
    var hdr by mutableStateOf<Map<String, Map<String, String>>>(emptyMap())

    // ---- "sudah dibuka & masih segar" -> tidak diambil ulang; lewat batas waktu -> diambil diam-diam & diganti hanya bila ada yang baru ----
    private val freshAt = ConcurrentHashMap<String, Long>()
    fun markFresh(key: String) { freshAt[key] = System.currentTimeMillis() }
    fun isFresh(key: String, maxAgeMs: Long): Boolean {
        val t = freshAt[key] ?: return false
        return System.currentTimeMillis() - t < maxAgeMs
    }
    /** > 0 selama pull-to-refresh berjalan: GET ke API dikirim dengan `Cache-Control: no-cache` supaya tidak dijawab dari cache HTTP (max-age 60 dtk). */
    val forceNet = java.util.concurrent.atomic.AtomicInteger(0)
    const val DETAIL_FRESH_MS = 120_000L
    const val CHAPTER_FRESH_MS = 600_000L

    /** Status penuh sebuah daftar berhalaman (item + halaman terakhir + habis?) supaya membuka ulang layar tidak memuat dari nol. */
    class PageState(val items: List<Series>, val page: Int, val end: Boolean)
    val pageMem: MutableMap<String, PageState> = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, PageState>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PageState>?): Boolean = size > 40
    })

    private fun <V> lru(max: Int): MutableMap<String, V> = object : LinkedHashMap<String, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, V>?): Boolean = size > max
    }
    private val netScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inflight = ConcurrentHashMap<String, Deferred<Any?>>()
    private val bootAt = System.currentTimeMillis()

    /**
     * Permintaan identik yang sedang berjalan digabung jadi satu (Home + warm-up + prefetch + layar yang sama
     * dulu menembak URL yang sama 2-3x barengan). Lanjut walau pemanggil pertama dibatalkan; error diteruskan ke semua penunggu.
     */
    @Suppress("UNCHECKED_CAST")
    suspend fun <T> shared(key: String, call: suspend () -> T): T {
        val d = inflight.computeIfAbsent(key) {
            netScope.async(start = CoroutineStart.LAZY) { try { call() } finally { inflight.remove(key) } }
        } as Deferred<T>
        d.start()
        return d.await()
    }

    suspend fun latest(page: Int = 1, limit: Int = 12, type: String? = null): List<Series> = shared("latest:$page:$limit:$type") { api.latest(page, limit, type).data }
    suspend fun popular(page: Int = 1, limit: Int = 12): List<Series> = shared("popular:$page:$limit") { api.popular(page, limit).data }
    suspend fun recommended(page: Int = 1, limit: Int = 12): List<Series> = shared("recommended:$page:$limit") { api.recommended(page, limit).data }
    /** Hasil pencarian disimpan di memori (maks. 40 kueri, 5 menit): kueri yang sama / mengetik ulang langsung tampil tanpa menunggu jaringan. */
    private val searchMem = object : LinkedHashMap<String, Pair<Long, List<Series>>>(48, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Pair<Long, List<Series>>>?) = size > 40
    }
    suspend fun search(q: String, page: Int = 1, limit: Int = 20): List<Series> {
        val key = "${q.trim().lowercase()}:$page:$limit"
        synchronized(searchMem) { searchMem[key] }?.takeIf { System.currentTimeMillis() - it.first < 300_000L }?.let { return it.second }
        val r = shared("search:$key") { api.search(q.trim(), page, limit).data }
        if (r.isNotEmpty()) synchronized(searchMem) { searchMem[key] = System.currentTimeMillis() to r }
        return r
    }
    suspend fun browse(
        page: Int = 1, limit: Int = 30, genres: String? = null, sort: String? = null,
        type: String? = null, status: String? = null
    ): List<Series> = shared("browse:$page:$limit:$genres:$sort:$type:$status") {
        api.browse(page, limit, genres, sort, type, status).data
    }
    suspend fun detail(id: String): Detail = shared("detail:$id") { api.detail(id).data }
    suspend fun chapter(id: String): Content = shared("chapter:$id") { api.chapter(id).data }
    suspend fun unread(): NotifCount = shared("unread") { api.notifUnread().data }

    // ---- cover: diperkecil & dikompres (WebP) lewat layanan resize gambar supaya unduhan jauh lebih ringan.
    // Bila host sumber gagal lewat layanan itu (mis. butuh referer), host dicatat dan berikutnya langsung diunduh apa adanya.
    private const val COVER_PROXY = "https://wsrv.nl/"
    private val thumbBlocked = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private fun hostOf(url: String) = runCatching { java.net.URI(url.trim()).host.orEmpty() }.getOrDefault("")
    fun thumb(url: String, width: Int, q: Int = 72): String? {
        val u = url.trim()
        if (width <= 0 || !(u.startsWith("http://") || u.startsWith("https://")) || u.startsWith(COVER_PROXY) || u.endsWith(".gif", true)) return null
        val host = hostOf(u)
        if (host.isBlank() || host in thumbBlocked || u.startsWith(BuildConfig.API_BASE_URL)) return null
        return "$COVER_PROXY?url=${java.net.URLEncoder.encode(u, "UTF-8")}&w=$width&we=1&output=webp&q=$q"
    }
    fun thumbFailed(url: String) { hostOf(url).takeIf { it.isNotBlank() }?.let { thumbBlocked.add(it) } }

    // ---- ambil ulang manual (ikon refresh): maks. REFETCH_MAX kali per hari per komik / per chapter, supaya tidak membebani server ----
    const val REFETCH_MAX = 2
    private val refetchPrefs by lazy { appCtx.getSharedPreferences("refetch", Context.MODE_PRIVATE) }
    private fun dayKey() = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
    fun refetchUsed(key: String): Int {
        val (day, n) = (refetchPrefs.getString(key, null) ?: return 0).split('|').let { it[0] to it.getOrNull(1) }
        return if (day == dayKey()) n?.toIntOrNull() ?: 0 else 0
    }
    fun refetchLeft(key: String): Int = (REFETCH_MAX - refetchUsed(key)).coerceAtLeast(0)
    private fun markRefetch(key: String) {
        val today = dayKey()
        refetchPrefs.edit().apply {
            refetchPrefs.all.forEach { (k, v) -> if ((v as? String)?.substringBefore('|') != today) remove(k) }
            putString(key, "$today|${refetchUsed(key) + 1}")
        }.apply()
    }

    /** Ambil ulang gambar chapter dari sumbernya; gambar lama dibuang dari cache supaya yang rusak/diganti dimuat ulang. */
    suspend fun refetchChapter(id: String): Content {
        val c = shared("chapter!:$id") { api.chapterFresh(id, 1).data }
        markRefetch("c:$id")
        val old = (chapterCache[id] ?: readIn(chapterDir, id, Content.serializer()))?.images.orEmpty()
        withContext(Dispatchers.IO) {
            val loader = appCtx.imageLoader
            (old + c.images).distinct().forEach { u -> loader.diskCache?.remove(u); loader.memoryCache?.remove(MemoryCache.Key(u)) }
        }
        withContext(Dispatchers.Main) { storeChapter(id, c) }
        return c
    }

    @Volatile private var rankMem: Pair<String?, RankBoard>? = null
    /** Papan terakhir dari memori untuk sesi [token] (berisi `me`); null bila belum ada / akun berbeda / season-nya sudah lewat. */
    fun rankBoard(token: String?): RankBoard? = rankMem?.takeIf { it.first == token && it.second.resetAt > System.currentTimeMillis() }?.second
    @Volatile private var rankAllMem: Pair<String?, RankBoard>? = null
    /** Papan level (sepanjang waktu) terakhir dari memori untuk sesi [token]; tanpa masa berlaku karena tidak ada reset. */
    fun rankAllBoard(token: String?): RankBoard? = rankAllMem?.takeIf { it.first == token }?.second
    /** [all] = false: XP season berjalan; true: level / total XP sepanjang waktu. */
    suspend fun leaderboard(all: Boolean = false): RankBoard {
        val tk = Auth.token
        if (all) {
            val r = shared("rank-all:$tk") { api.leaderboard(scope = "all").data }
            rankAllMem = tk to r
            writeSnap("rank-all", RankBoard.serializer(), r.copy(me = null))
            return r
        }
        val r = shared("rank:$tk") { api.leaderboard().data }
        rankMem = tk to r
        writeSnap("rank-season", RankBoard.serializer(), r.copy(me = null))
        return r
    }
    /** Hangatkan papan peringkat begitu app buka (setelah layar utama jalan) supaya tab Ranking langsung terisi. */
    fun warmRanking() {
        MainScope().launch {
            delay(1200)
            if (Auth.token != null) runCatching { leaderboard() }
        }
    }

    /** Beberapa detik pertama setelah proses mulai = hanya untuk layar yang terlihat; prefetch spekulatif menunggu. */
    private const val QUIET_MS = 2500L

    /** Info dasar seri dari kartu yang diklik: dipakai untuk menampilkan halaman detail seketika. */
    val previews: MutableMap<String, Series> = lru(200)
    /** Detail lengkap yang pernah dimuat: buka ulang = langsung tampil. */
    val detailCache: MutableMap<String, Detail> = lru(40)

    // ---- cache detail di disk: bertahan setelah aplikasi ditutup, dipakai untuk tampil instan (data terbaru tetap diambil) ----
    private lateinit var detailDir: File
    private val detailJson = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
    private fun hashed(dir: File, key: String) =
        File(dir, MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) } + ".json")
    private fun detailFile(id: String) = hashed(detailDir, id)

    // ---- snapshot kecil (halaman 1 Home/Explore, genre, sorotan, pengumuman): dibaca SINKRON saat ViewModel dibuat,
    // jadi layar langsung terisi data terakhir sementara data terbaru diambil di belakang layar ----
    private lateinit var snapDir: File
    private lateinit var chapterDir: File
    private lateinit var commentDir: File
    private lateinit var appCtx: Context
    private fun <T> readIn(dir: File, key: String, ser: KSerializer<T>): T? =
        runCatching { hashed(dir, key).takeIf { it.exists() }?.let { detailJson.decodeFromString(ser, it.readText()) } }.getOrNull()
    private fun <T> writeIn(dir: File, key: String, ser: KSerializer<T>, value: T, keep: Int) {
        MainScope().launch(Dispatchers.IO) {
            runCatching {
                hashed(dir, key).writeText(detailJson.encodeToString(ser, value))
                dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(keep)?.forEach { it.delete() }
            }
        }
    }
    fun <T> readSnap(key: String, ser: KSerializer<T>): T? = readIn(snapDir, key, ser)
    /** Ukuran data cache buatan aplikasi (gambar, jaringan, detail, chapter, komentar, snapshot). Unduhan chapter ada di filesDir dan tidak dihitung. */
    fun cacheBytes(ctx: Context): Long {
        fun size(f: File): Long = if (f.isFile) f.length() else f.listFiles()?.sumOf { size(it) } ?: 0L
        return size(ctx.cacheDir)
    }
    /** Buang file sisa: unduhan gambar sementara yang terputus, dan APK pembaruan yang sudah lama. */
    fun cleanLeftovers(ctx: Context, apkAgeMs: Long = 24 * 3_600_000L) {
        val now = System.currentTimeMillis()
        ctx.cacheDir.listFiles()?.forEach { if (it.isFile && it.name.endsWith(".tmp") && now - it.lastModified() > 10 * 60_000L) it.delete() }
        File(ctx.cacheDir, "update").listFiles()?.forEach { if (now - it.lastModified() >= apkAgeMs) it.delete() }
    }
    /** Hapus data tersimpan di cache (detail, chapter, komentar, snapshot beranda). Header gambar penyedia ditulis ulang supaya cover tetap termuat. */
    fun clearDataCaches() {
        listOf(detailDir, snapDir, chapterDir, commentDir).forEach { dir -> dir.listFiles()?.forEach { it.deleteRecursively() } }
        chapterCache.clear()
        cleanLeftovers(appCtx, apkAgeMs = 0L)
        writeSnap("providers-hdr", hdrSer, hdr)
    }
    fun <T> writeSnap(key: String, ser: KSerializer<T>, value: T) = writeIn(snapDir, key, ser, value, 80)

    // ---- chapter: daftar gambar disimpan di memori + disk (150 chapter terakhir) -> chapter yang pernah dibuka tampil seketika ----
    val chapterCache: MutableMap<String, Content> = lru(30)
    fun cachedChapter(id: String): Content? = chapterCache[id] ?: readIn(chapterDir, id, Content.serializer())?.also { chapterCache[id] = it }
    fun storeChapter(id: String, c: Content) { chapterCache[id] = c; writeIn(chapterDir, id, Content.serializer(), c, 150) }

    // ---- komentar halaman pertama per target (40 terakhir): tampil instan saat tab/sheet dibuka, dibaca di thread IO ----
    suspend fun readComments(target: String): CommentPage? = withContext(Dispatchers.IO) { readIn(commentDir, target, CommentPage.serializer()) }
    fun storeComments(target: String, p: CommentPage) = writeIn(commentDir, target, CommentPage.serializer(), p, 40)

    private const val STALL_MS = 5_000L
    private const val SLOW_MS = 12_000L
    private val viewGate = Semaphore(5)
    private val bgGate = Semaphore(1)

    /**
     * Pastikan gambar ada di cache disk. Unduhan URL yang sama digabung (preload + halaman yang sedang dibaca tidak lagi
     * mengunduh dua kali) dan lanjut walau pemanggil dibatalkan karena di-scroll lewat. Error diteruskan ke penunggu.
     */
    suspend fun ensureImage(url: String, headers: Map<String, String>) {
        val key = url.trim()
        val cache = appCtx.imageLoader.diskCache ?: throw java.io.IOException("Cache gambar tidak tersedia")
        cache.openSnapshot(key)?.let { it.close(); return }
        shared("img:$key") {
            if (cache.openSnapshot(key)?.also { it.close() } == null) fetchImage(key, headers, cache)
        }
    }

    /** Persen unduhan (0..1) gambar yang sedang diambil, untuk indikator di layar baca. */
    val imageProgress = androidx.compose.runtime.mutableStateMapOf<String, Float>()

    private val pageClient by lazy {
        client.newBuilder().cache(null)
            .dispatcher(Dispatcher().apply { maxRequests = 16; maxRequestsPerHost = 8 })
            .connectTimeout(12, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).callTimeout(75, TimeUnit.SECONDS).build()
    }
    /** Jalur cadangan: koneksi baru (HTTP/1.1, pool & antrean sendiri), tidak ikut macet bersama koneksi utama. */
    private val rescueClient by lazy {
        pageClient.newBuilder().dispatcher(Dispatcher()).connectionPool(okhttp3.ConnectionPool())
            .protocols(listOf(okhttp3.Protocol.HTTP_1_1)).build()
    }

    private class Attempt(val call: okhttp3.Call, val tmp: File) : okhttp3.Callback {
        @Volatile var got = 0L
        @Volatile var total = -1L
        @Volatile var lastAt = android.os.SystemClock.elapsedRealtime()
        @Volatile var ok = false
        @Volatile var error: Throwable? = null

        override fun onFailure(call: okhttp3.Call, e: java.io.IOException) { error = e; tmp.delete() }

        override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
            try {
                response.use { r ->
                    val body = r.body
                    if (!r.isSuccessful || body == null) throw java.io.IOException("HTTP ${r.code}")
                    if (body.contentType()?.type == "text") throw java.io.IOException("Bukan gambar")
                    total = body.contentLength()
                    body.byteStream().use { input ->
                        tmp.outputStream().use { out ->
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                got += n
                                lastAt = android.os.SystemClock.elapsedRealtime()
                            }
                        }
                    }
                    if (got == 0L || (total > 0 && got < total)) throw java.io.IOException("Gambar terpotong")
                    ok = true
                }
            } catch (e: Throwable) { error = e; tmp.delete() }
        }
    }

    /**
     * Unduh satu gambar. Bila unduhan pertama gagal, diam [STALL_MS], atau terlalu lambat, unduhan kedua lewat koneksi baru
     * dijalankan berbarengan; yang selesai duluan dipakai. Satu koneksi macet tidak lagi membuat halaman berputar lama.
     */
    private suspend fun fetchImage(key: String, headers: Map<String, String>, cache: DiskCache) {
        val req = okhttp3.Request.Builder().url(key).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
        val tries = ArrayList<Attempt>(2)
        fun begin(c: OkHttpClient) {
            val a = Attempt(c.newCall(req), File.createTempFile("page", ".tmp", appCtx.cacheDir))
            tries.add(a)
            a.call.enqueue(a)
        }
        try {
            begin(pageClient)
            val start = android.os.SystemClock.elapsedRealtime()
            while (true) {
                val win = tries.firstOrNull { it.ok }
                if (win != null) {
                    val editor = cache.openEditor(key) ?: throw java.io.IOException("Cache sedang dipakai")
                    try {
                        win.tmp.copyTo(editor.data.toFile(), overwrite = true)
                        editor.metadata.toFile().writeBytes(ByteArray(0))
                        editor.commit()
                    } catch (e: Throwable) { editor.abort(); throw e }
                    return
                }
                val now = android.os.SystemClock.elapsedRealtime()
                val first = tries[0]
                if (tries.size == 1) {
                    if (first.error != null || now - first.lastAt > STALL_MS || (now - start > SLOW_MS && first.got * 2 < first.total)) begin(rescueClient)
                } else if (tries.all { it.error != null }) throw java.io.IOException("Gagal mengunduh gambar", tries.last().error)
                val pct = tries.maxOf { if (it.total > 0) it.got.toFloat() / it.total else 0f }
                if (pct - (imageProgress[key] ?: 0f) >= 0.05f) imageProgress[key] = pct.coerceAtMost(1f)
                delay(150)
            }
        } finally {
            tries.forEach { it.call.cancel(); it.tmp.delete() }
            imageProgress.remove(key)
        }
    }

    /**
     * Unduh gambar ke cache disk di belakang layar supaya saat di-scroll sudah siap. Berurutan dan dibatasi (3 sekaligus,
     * background 1 sekaligus) supaya halaman yang sedang dilihat tidak berebut bandwidth dengan puluhan unduhan lain.
     */
    fun preloadImages(urls: List<String>, headers: Map<String, String>, background: Boolean = false) {
        val gate = if (background) bgGate else viewGate
        urls.forEach { u ->
            netScope.launch { gate.withPermit { runCatching { ensureImage(u, headers) } } }
        }
    }

    /**
     * Cover di LUAR layar diunduh ke disk sedikit demi sedikit (bukan 90 sekaligus) supaya tidak merebut koneksi
     * dari cover yang sedang terlihat. [skip] = jumlah item pertama yang sudah diminta langsung oleh UI.
     */
    fun preloadCovers(list: List<Series>, skip: Int = 0) {
        val todo = list.drop(skip).filter { it.cover.isNotBlank() }.take(12)
        if (todo.isEmpty()) return
        netScope.launch {
            val wait = QUIET_MS - (System.currentTimeMillis() - bootAt)
            if (wait > 0) delay(wait)
            todo.chunked(3).forEach { chunk ->
                chunk.groupBy { it.provider }.forEach { (p, items) -> preloadImages(items.map { it.cover }, hdr[p].orEmpty(), background = true) }
                delay(1500)
            }
        }
    }

    /** Ambil chapter + 8 gambar pertamanya lebih dulu (dipanggil untuk chapter berikutnya / chapter yang kemungkinan dibuka). */
    fun prefetchChapter(id: String) {
        if (Downloads.has(id)) return // sudah ada di perangkat
        if (chapterCache.containsKey(id)) {
            chapterCache[id]?.let { preloadImages(it.images.take(if (metered()) 4 else 8), hdr[id.substringBefore(':')].orEmpty() + it.imageHeaders, background = true) }
            return
        }
        MainScope().launch {
            val wait = QUIET_MS - (System.currentTimeMillis() - bootAt)
            if (wait > 0) delay(wait)
            runCatching { chapter(id) }.onSuccess { storeChapter(id, it); preloadImages(it.images.take(if (metered()) 4 else 8), hdr[id.substringBefore(':')].orEmpty() + it.imageHeaders, background = true) }
        }
    }

    /**
     * Hangatkan snapshot Home/Explore di background begitu app buka.
     * Setelah sekali jalan, buka Home berikutnya tampil dari disk tanpa spinner (meski belum pernah scroll).
     */
    fun warmHomeSnaps() {
        val ser = ListSerializer(Series.serializer())
        MainScope().launch {
            runCatching { latest(1) }.onSuccess {
                writeSnap("home-sorotan", ser, it)
                preloadCovers(it, skip = 9) // 9 pertama diminta langsung oleh grid Home
                it.take(6).forEach { s -> prefetchDetail(s.id) }
            }
        }
        MainScope().launch {
            runCatching { popular(1) }.onSuccess {
                writeSnap("home-populer", ser, it)
                writeSnap("home-spotlight", ser, it.take(6))
                preloadCovers(it, skip = 6) // 6 pertama = sorotan Home, diminta langsung oleh UI
                it.take(4).forEach { s -> prefetchDetail(s.id) }
            }
        }
        MainScope().launch { runCatching { genres() } }
        MainScope().launch {
            runCatching { api.announcements(50).data }.onSuccess {
                writeSnap("info-notices", ListSerializer(Notice.serializer()), it)
            }
        }
    }

    /** Baca dari disk (thread IO). null bila belum ada / rusak. */
    suspend fun loadDetailDisk(id: String): Detail? = withContext(Dispatchers.IO) {
        runCatching { detailFile(id).takeIf { it.exists() }?.let { detailJson.decodeFromString(Detail.serializer(), it.readText()) } }.getOrNull()
    }

    /** Simpan ke memori (panggil dari thread utama) lalu ke disk di background; maksimal 60 seri disimpan. */
    private val warming = HashSet<String>()
    private val prefetchGate = Semaphore(2)
    /** Ambil detail (daftar chapter) di belakang layar supaya saat kartu ditekan sudah ada di cache -> terbuka instan. Maks. 2 sekaligus, menunggu layar utama selesai dulu. */
    fun prefetchDetail(id: String) {
        if (detailCache.containsKey(id) || !warming.add(id)) return
        MainScope().launch {
            try {
                val wait = QUIET_MS - (System.currentTimeMillis() - bootAt)
                if (wait > 0) delay(wait)
                prefetchGate.withPermit {
                    if (detailCache.containsKey(id)) return@withPermit
                    val d = loadDetailDisk(id) ?: runCatching { detail(id) }.getOrNull()
                    if (d != null) { detailCache[id] = d; storeDetail(id, d) }
                }
            } finally { warming.remove(id) }
        }
    }

    fun metered() = runCatching {
        (appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager).isActiveNetworkMetered
    }.getOrDefault(true)
    private val seriesWarm = HashSet<String>()
    private val chapterGate = Semaphore(1)
    /** Detail + chapter yang kemungkinan dibuka ("Lanjutkan" / chapter pertama) disiapkan diam-diam, satu per satu, supaya seri terbuka instan. */
    fun prefetchSeries(id: String) {
        if (!seriesWarm.add(id)) return
        MainScope().launch {
            val wait = QUIET_MS - (System.currentTimeMillis() - bootAt)
            if (wait > 0) delay(wait)
            val d = detailCache[id] ?: prefetchGate.withPermit {
                (detailCache[id] ?: loadDetailDisk(id) ?: runCatching { detail(id) }.getOrNull())?.also { storeDetail(id, it) }
            }
            if (d == null) { seriesWarm.remove(id); return@launch }
            val cid = Library.entries[id]?.lastChapterId ?: d.chapters.lastOrNull()?.id ?: return@launch
            if (Downloads.has(cid)) return@launch
            chapterGate.withPermit {
                val c = chapterCache[cid] ?: runCatching { chapter(cid) }.getOrNull()?.also { storeChapter(cid, it) }
                c?.let { preloadImages(it.images.take(if (metered()) 1 else 4), hdr[cid.substringBefore(':')].orEmpty() + it.imageHeaders, background = true) }
            }
        }
    }

    /** Cover yang terbukti tampil di halaman detail (id -> URL). Dipakai kartu daftar bila cover dari daftar kosong/gagal dimuat. */
    val coverFix = androidx.compose.runtime.mutableStateMapOf<String, String>()
    private val coverGate = Semaphore(4)
    private val fixing = HashSet<String>()
    private val fixTried = HashMap<String, Long>()
    private fun validCover(u: String?) = u != null && (u.startsWith("http://") || u.startsWith("https://"))

    /**
     * Cari cover untuk kartu yang covernya kosong/gagal: cache -> disk -> server. Cache yang covernya kosong/rusak TIDAK dipercaya
     * (dulu langsung dipakai lalu berhenti -> kartu kosong selamanya). [force] = abaikan cache, ambil ulang dari server
     * (dipakai saat URL cover yang ada gagal dimuat). Jeda minimal 2 dtk per seri; pemanggil mengulang dengan jeda bertahap.
     * Mengembalikan true bila sekarang ada cover yang bisa dipakai (berbeda dari [bad]); false = belum, coba lagi nanti.
     */
    suspend fun fixCover(id: String, force: Boolean = false, bad: String? = null): Boolean {
        if (!force) coverFix[id]?.let { return true }
        val now = System.currentTimeMillis()
        if (now - (fixTried[id] ?: 0L) < 2_000L) return false
        if (!fixing.add(id)) return false
        try {
            fixTried[id] = now
            coverGate.withPermit {
                var d = if (force) null else (detailCache[id] ?: loadDetailDisk(id))
                if (d == null || !validCover(d.cover) || d.cover == bad) {
                    d = try { detail(id).also { storeDetail(id, it) } }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: Exception) { null }
                }
                val url = d?.cover?.takeIf { validCover(it) && it != bad } ?: return@withPermit false
                coverFix[id] = url
                return@withPermit true
            }.let { return it }
        } finally { fixing.remove(id) }
    }

    /** URL cover di [coverFix] ternyata gagal dimuat -> buang supaya kartu bisa mencari ulang (bukan terkunci pada URL rusak). */
    fun dropCoverFix(id: String, url: String) { if (coverFix[id] == url) coverFix.remove(id) }

    fun storeDetail(id: String, d: Detail) {
        detailCache[id] = d
        d.cover.takeIf { validCover(it) }?.let { coverFix[id] = it }
        MainScope().launch(Dispatchers.IO) {
            runCatching {
                detailFile(id).writeText(detailJson.encodeToString(Detail.serializer(), d))
                detailDir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(60)?.forEach { it.delete() }
            }
        }
    }

    private var genreCache: List<Genre>? = null
    private val genreSer = ListSerializer(Genre.serializer())
    /** Genre terakhir yang tersimpan di disk (kosong bila belum pernah dimuat). */
    fun genresSnap(): List<Genre> = readSnap("genres", genreSer).orEmpty()
    suspend fun genres(): List<Genre> = genreCache ?: shared("genres") { api.genres().data }.also { genreCache = it; writeSnap("genres", genreSer, it) }

    private val hdrSer = MapSerializer(String.serializer(), MapSerializer(String.serializer(), String.serializer()))
    /** Header gambar (referer) per provider: disimpan di disk supaya cover langsung diminta dengan header benar sejak frame pertama. */
    suspend fun loadProviders() {
        val m = shared("providers") { api.providers().data }.associate { it.key to it.imageHeaders }
        hdr = m
        writeSnap("providers-hdr", hdrSer, m)
    }

    private val PUBLIC = listOf("v1/latest", "v1/popular", "v1/browse", "v1/search", "v1/genres", "v1/series/", "v1/chapters/", "v1/providers", "v1/announcements", "v1/popups", "v1/stickers")

    fun init(ctx: Context) {
        detailDir = File(ctx.cacheDir, "detail").also { it.mkdirs() }
        snapDir = File(ctx.cacheDir, "snap").also { it.mkdirs() }
        chapterDir = File(ctx.cacheDir, "chapters").also { it.mkdirs() }
        commentDir = File(ctx.cacheDir, "comments").also { it.mkdirs() }
        appCtx = ctx.applicationContext
        Thread { runCatching { cleanLeftovers(appCtx) } }.start()
        hdr = readSnap("providers-hdr", hdrSer).orEmpty()
        // Backend mengirim ETag + Cache-Control: cache HTTP lebih besar mencegah request berulang.
        // Dispatcher default hanya 5 request paralel per host -> gambar antre. Dinaikkan supaya cover/halaman chapter lebih cepat.
        val dispatcher = Dispatcher().apply { maxRequests = 96; maxRequestsPerHost = 24 }
        val apiUrl = BuildConfig.API_BASE_URL.toHttpUrl()
        val apiHost = apiUrl.host
        val basePath = apiUrl.encodedPath
        // Koneksi pertama ke server dibuat SATU kali: request lain menunggu sampai koneksi (TLS) siap lalu memakainya bersama (HTTP/2),
        // bukan 8-10 handshake TLS paralel saat aplikasi dibuka.
        val firstClaimed = AtomicBoolean(false)
        val connected = CountDownLatch(1)
        client = OkHttpClient.Builder()
            .cache(Cache(File(ctx.cacheDir, "http"), 20L * 1024 * 1024)).dispatcher(dispatcher)
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES)) // koneksi TLS dipakai ulang -> request berikutnya tanpa handshake
            .connectTimeout(5, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS).retryOnConnectionFailure(true)
            .eventListenerFactory { _ ->
                object : EventListener() {
                    override fun connectionAcquired(call: okhttp3.Call, connection: okhttp3.Connection) { if (call.request().url.host == apiHost) connected.countDown() }
                    override fun callFailed(call: okhttp3.Call, ioe: java.io.IOException) { if (call.request().url.host == apiHost) connected.countDown() }
                }
            }
            .addInterceptor { chain -> // GET yang gagal sesaat (sinyal goyang) diulang sekali, langsung
                val req = chain.request()
                try { chain.proceed(req) } catch (e: java.io.IOException) { if (req.method == "GET") chain.proceed(req) else throw e }
            }
            .addInterceptor { chain -> // pull-to-refresh: lewati cache HTTP
                val req = chain.request()
                chain.proceed(if (forceNet.get() > 0 && req.method == "GET" && req.url.host == apiHost && req.header("Cache-Control") == null) req.newBuilder().header("Cache-Control", "no-cache").build() else req)
            }
            .addInterceptor { chain -> // token login hanya ke endpoint pribadi di server API (katalog publik tanpa token = bisa di-cache CDN)
                val req = chain.request()
                val t = Auth.token
                val rel = req.url.encodedPath.removePrefix(basePath)
                val priv = req.url.host == apiHost && (rel.endsWith("/broken") || PUBLIC.none { rel.startsWith(it) })
                chain.proceed(if (t != null && priv) req.newBuilder().header("Authorization", "Bearer $t").build() else req)
            }
            .addInterceptor { chain ->
                val req = chain.request()
                if (req.url.host != apiHost) return@addInterceptor chain.proceed(req)
                if (firstClaimed.compareAndSet(false, true)) {
                    try { chain.proceed(req) } finally { connected.countDown() } // jawaban dari cache HTTP juga melepas antrean
                } else {
                    try { connected.await(3, TimeUnit.SECONDS) } catch (e: InterruptedException) { throw java.io.InterruptedIOException("dibatalkan") }
                    chain.proceed(req)
                }
            }.build()
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
        api = Retrofit.Builder().baseUrl(BuildConfig.API_BASE_URL).client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build().create(Api::class.java)
        slowApi = Retrofit.Builder().baseUrl(BuildConfig.API_BASE_URL)
            .client(client.newBuilder().readTimeout(110, TimeUnit.SECONDS).callTimeout(120, TimeUnit.SECONDS).build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build().create(Api::class.java)
    }
}

/** HP kentang (RAM <= 4 GB atau ditandai low-RAM oleh Android): efek hiasan yang jalan terus dimatikan dan gambar dibuat lebih ringan. */
object Perf {
    var low = false
        private set
    fun init(ctx: android.content.Context) {
        val am = ctx.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mem = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        low = am.isLowRamDevice || mem.totalMem <= 4L * 1024 * 1024 * 1024
    }
}

class KoyamiApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        Perf.init(this)
        Net.init(this)
        Library.init(this)
        ReadPos.init(this)
        Downloads.init(this)
        Auth.init(this)
        CoinStore.init(this)
        UserCache.init(this)
        Streak.init(this)
        ChatState.init(this)
        ChatColor.init(this); ChatShape.init(this)
        CommentHistory.init(this)
        Updates.init(this)
        StreakReminder.init(this)
        // Inisialisasi WorkManager (membuat database) cukup berat; jangan di thread utama saat start dingin.
        MainScope().launch(Dispatchers.Default) { runCatching { Updates.schedule(this@KoyamiApp); StreakReminder.schedule(this@KoyamiApp) } }
        registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: android.app.Activity) { Fg.started++ }
            override fun onActivityStopped(activity: android.app.Activity) { if (Fg.started > 0) Fg.started-- }
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) {}
            override fun onActivityResumed(activity: android.app.Activity) {}
            override fun onActivityPaused(activity: android.app.Activity) {}
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) {}
        })
        Push.init(this)
        // Urutan penting: header gambar dulu (kecil, sekaligus membuka koneksi pertama), lalu data layar utama.
        // Prefetch spekulatif (detail/chapter lanjutan) menunggu beberapa detik di dalam Net supaya tidak berebut dengan layar yang terlihat.
        MainScope().launch { runCatching { Net.loadProviders() } }
        Net.warmHomeSnaps()
        MainScope().launch { Auth.validate() }
        Net.warmRanking()
        val recent = Library.entries.values.filter { it.readAt > 0 }.sortedByDescending { it.readAt }
        recent.firstOrNull()?.lastChapterId?.let { Net.prefetchChapter(it) }
        recent.take(3).forEach { Net.prefetchDetail(it.id) }
    }

    // Memori menipis / aplikasi ke latar: buang bitmap halaman baca yang tidak sedang tampil (yang sedang dibaca tetap aman).
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) trimReaderTiles()
    }

    override fun newImageLoader() = ImageLoader.Builder(this)
        .okHttpClient(Net.client.newBuilder().cache(null)
            // Gambar punya antrean sendiri (maks. 8 paralel per host) dan timeout lebih longgar: puluhan cover paralel di jaringan lambat
            // saling berebut bandwidth sampai kena timeout 25 dtk -> kotak kosong.
            .dispatcher(Dispatcher().apply { maxRequests = 32; maxRequestsPerHost = 8 })
            .connectTimeout(12, TimeUnit.SECONDS) // handshake TLS di data seluler yang lambat sering >5 dtk
            .readTimeout(40, TimeUnit.SECONDS).callTimeout(90, TimeUnit.SECONDS).build())
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(if (Perf.low) 0.20 else 0.30).build() }
        .respectCacheHeaders(false) // gambar yang sudah ada di disk dipakai langsung, tanpa cek ulang ke server
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("img")).maxSizeBytes(150L * 1024 * 1024).build() }
        .components {
            // GIF animasi (stiker): ImageDecoder di API 28+, GifDecoder di bawahnya.
            if (android.os.Build.VERSION.SDK_INT >= 28) add(coil.decode.ImageDecoderDecoder.Factory()) else add(coil.decode.GifDecoder.Factory())
        }
        .allowRgb565(true).crossfade(false).build()
}
