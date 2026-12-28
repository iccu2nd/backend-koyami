package id.koyami.app

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import androidx.compose.ui.platform.LocalContext
import retrofit2.HttpException

// ---------------------------------------------------------------- model
@Serializable data class CommentUser(val id: Long = 0, val username: String = "", val avatarV: Int = 0, val displayName: String = "", val level: Int = 1, val verified: Boolean = false, val isOwner: Boolean = false, val premium: Boolean = false,
    /** frame avatar yang boleh tampil (sudah disaring server); kosong = tanpa frame */
    val frame: String = "",
    /** 1-3 = juara papan XP season (tag emas/perak/perunggu); 0 = bukan juara */
    val topRank: Int = 0) {
    val name: String get() = (Auth.user?.takeIf { it.id == id }?.displayName ?: displayName).ifBlank { username }
}
@Serializable data class Comment(
    val id: Long, val body: String, val createdAt: Long = 0, val user: CommentUser = CommentUser(),
    /** id komentar teratas bila ini balasan; null = komentar teratas */
    val parentId: Long? = null,
    /** nama yang dibalas (hanya saat membalas sebuah balasan) */
    val replyTo: String = "",
    val likes: Int = 0, val dislikes: Int = 0,
    /** suara kita: 1 = like, -1 = dislike, 0 = belum */
    val myVote: Int = 0,
    val replyCount: Int = 0,
    /** URL stiker (https) bila komentar ini memuat stiker; teks boleh kosong */
    val sticker: String? = null
)
@Serializable data class CommentPage(val total: Int = 0, val items: List<Comment> = emptyList(), val hasMore: Boolean = false)
@Serializable data class CommentReq(val target: String, val body: String, val parentId: Long? = null, val stickerId: Long? = null)
@Serializable data class CommentRes(val data: Comment, val me: AuthUser? = null)
@Serializable data class VoteReq(val value: Int)
@Serializable data class VoteRes(val likes: Int = 0, val dislikes: Int = 0, val myVote: Int = 0)

// ---------------------------------------------------------------- potongan UI kecil
/** Dipanggil saat nama/foto penulis komentar diketuk (id pengguna); diisi oleh navigasi aplikasi. */
val LocalOpenUser = androidx.compose.runtime.staticCompositionLocalOf<(Long) -> Unit> { {} }

/** Foto profil bulat; tanpa foto = huruf pertama username. */
@Composable
fun Avatar(userId: Long, username: String, version: Int, size: Dp, modifier: Modifier = Modifier, shape: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.CircleShape) {
    val url = Auth.avatarUrl(userId, version)
    Box(modifier.size(size).clip(shape).background(Color(0xFF4A4A4F)), Alignment.Center) {
        if (url != null) Img(url, "", Modifier.fillMaxSize())
        else Text(username.take(1).uppercase(), color = TextMain, fontSize = (size.value * 0.42f).sp)
    }
}

private fun ago(ms: Long): String {
    val s = (System.currentTimeMillis() - ms) / 1000
    return when {
        s < 60 -> "baru saja"
        s < 3600 -> "${s / 60} mnt lalu"
        s < 86400 -> "${s / 3600} jam lalu"
        s < 86400L * 30 -> "${s / 86400} hari lalu"
        s < 86400L * 365 -> "${s / (86400L * 30)} bln lalu"
        else -> "${s / (86400L * 365)} thn lalu"
    }
}

/** Balasan satu komentar teratas (dimuat bertahap, lama → baru). */
data class ReplyThread(
    val items: List<Comment> = emptyList(), val expanded: Boolean = false, val loading: Boolean = false,
    val loaded: Boolean = false, val hasMore: Boolean = false, val error: Boolean = false,
    /** id balasan terakhir yang diambil dari server (penanda halaman berikutnya) */
    val cursor: Long = 0
)

/**
 * Satu "feed" komentar per target ("s:<id seri>" / "c:<id chapter>"). Hidup di luar layar (cache memori + snapshot disk),
 * jadi bisa diisi diam-diam sebelum tab/sheet dibuka -> saat dibuka datanya sudah ada dan langsung tampil.
 * Berisi komentar teratas (`rows`), balasan per komentar (`threads`), like/dislike, dan status "sedang membalas".
 */
class CommentFeed(val target: String) {
    /** Seri/chapter pemilik feed ini; diisi layar yang menampilkannya, dipakai untuk riwayat komentar. */
    var origin: CommentOrigin? = null
    var rows by mutableStateOf<List<Comment>>(emptyList()); private set
    var total by mutableIntStateOf(0); private set
    var hasMore by mutableStateOf(false); private set
    var loading by mutableStateOf(true); private set       // true hanya selama belum ada data sama sekali
    var error by mutableStateOf<String?>(null); private set
    var loadingMore by mutableStateOf(false); private set
    var moreError by mutableStateOf(false); private set
    var posting by mutableStateOf(false); private set
    var sendError by mutableStateOf<String?>(null)
    var threads by mutableStateOf<Map<Long, ReplyThread>>(emptyMap()); private set
    var replyingTo by mutableStateOf<Comment?>(null); private set
    /** Stiker yang sudah dipilih dan menunggu dikirim (tampil sebagai pratinjau di kolom tulis); panel pemilih stiker terbuka/tidak. */
    var draftSticker by mutableStateOf<Sticker?>(null)
    var pickerOpen by mutableStateOf(false)
    /** Komentar yang sedang disorot (datang dari notifikasi) dan kunci item-nya di daftar; hilang sendiri beberapa detik kemudian. */
    var focusId by mutableLongStateOf(0L); private set
    var focusKey by mutableStateOf<String?>(null); private set
    private var fetchedAt = 0L
    private var busy = false
    private var diskRead = false
    private val voting = HashSet<Long>()

    /** Komentar sementara (belum dikonfirmasi server) tidak ikut disimpan ke disk. */
    private fun snapshot() { val real = rows.filter { !isTemp(it.id) }; Net.storeComments(target, CommentPage(total, real.take(PAGE), hasMore || real.size > PAGE)) }

    /** Ambil halaman pertama. Data lama tetap tampil selama menunggu; UI hanya berubah bila isinya memang beda. */
    fun refresh(force: Boolean = false) {
        if (busy) return
        if (!force && rows.isNotEmpty() && System.currentTimeMillis() - fetchedAt < 30_000) return
        busy = true
        if (rows.isEmpty() && fetchedAt == 0L) { loading = true; error = null }
        MainScope().launch {
            try {
                if (rows.isEmpty() && !diskRead) {
                    diskRead = true
                    Net.readComments(target)?.let { if (rows.isEmpty()) { rows = it.items; total = it.total; hasMore = it.hasMore; loading = false } }
                }
                val p = Net.api.comments(target, limit = PAGE).data
                // Halaman lama yang sudah dimuat user (scroll ke bawah) dipertahankan supaya daftar tidak melompat.
                val tail = if (p.hasMore) rows.filter { it.id < p.items.last().id } else emptyList()
                val merged = rows.filter { isTemp(it.id) } + p.items + tail // komentar yang sedang terkirim tetap tampil
                if (merged != rows) rows = merged
                if (total != p.total) total = p.total
                hasMore = if (tail.isNotEmpty()) hasMore else p.hasMore
                fetchedAt = System.currentTimeMillis(); error = null
                snapshot()
                prefetchRest()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { if (rows.isEmpty() && fetchedAt == 0L) error = e.friendly() }
            finally { loading = false; busy = false }
        }
    }

    /** Satu halaman berikutnya; false bila gagal. Dipakai pemuat latar belakang dan `loadMore`. */
    private suspend fun fetchMore(): Boolean = try {
        val p = Net.api.comments(target, limit = PAGE, before = rows.lastOrNull { !isTemp(it.id) }?.id).data
        val seen = rows.mapTo(HashSet()) { it.id }
        val fresh = p.items.filter { it.id !in seen }
        rows = rows + fresh
        total = p.total
        hasMore = p.hasMore && fresh.isNotEmpty() // tidak ada lanjutan -> hentikan pemuat
        true
    } catch (e: CancellationException) { throw e } catch (_: Exception) { moreError = true; false }

    /** Sisa komentar diambil diam-diam sampai habis (maks. 5 halaman) supaya daftar tidak memuat-muat saat digulir. */
    private fun prefetchRest() {
        if (loadingMore || !hasMore) return
        loadingMore = true; moreError = false
        MainScope().launch {
            try { var g = 0; while (hasMore && g++ < 5) if (!fetchMore()) break } finally { loadingMore = false }
        }
    }

    fun loadMore() {
        if (loadingMore || loading || rows.isEmpty() || !hasMore) return
        loadingMore = true; moreError = false
        MainScope().launch { try { fetchMore() } finally { loadingMore = false } }
    }

    /**
     * Cari satu komentar tertentu: muat halaman sampai komentar teratasnya ketemu, buka balasannya bila yang dicari adalah balasan
     * (`parentId` = id komentar teratas), lalu sorot. Gagal/komentar sudah dihapus -> diam saja, daftar tetap normal.
     */
    fun locate(id: Long, parentId: Long?) {
        if (id <= 0) return
        val root = parentId ?: id
        MainScope().launch {
            try {
                if (rows.isEmpty()) {
                    refresh(force = true)
                    var w = 0
                    while (busy && w++ < 200) delay(50)
                }
                loadingMore = true // cegah pemuat otomatis di dasar daftar ikut berjalan
                try {
                    var guard = 0
                    while (rows.none { it.id == root } && guard++ < 25) {
                        val last = rows.lastOrNull() ?: break
                        if (!hasMore || last.id < root) break
                        val p = Net.api.comments(target, limit = PAGE, before = last.id).data
                        val seen = rows.mapTo(HashSet()) { it.id }
                        val fresh = p.items.filter { it.id !in seen }
                        rows = rows + fresh; total = p.total
                        hasMore = p.hasMore && fresh.isNotEmpty()
                    }
                } finally { loadingMore = false }
                if (rows.none { it.id == root }) return@launch
                if (parentId != null) {
                    setThread(root) { it.copy(expanded = true) }
                    var guard = 0
                    while (guard++ < 25) {
                        val t = threads[root] ?: ReplyThread()
                        if (t.items.any { it.id == id }) break
                        if (t.loaded && !t.hasMore) break
                        val p = Net.api.replies(root, after = t.cursor.takeIf { it > 0 }).data
                        setThread(root) { cur ->
                            cur.copy(items = (cur.items + p.items).distinctBy { it.id }.sortedBy { it.id }, loaded = true, hasMore = p.hasMore,
                                loading = false, cursor = p.items.lastOrNull()?.id ?: cur.cursor)
                        }
                        if (p.items.isEmpty()) break
                    }
                    if (threads[root]?.items?.any { it.id == id } != true) return@launch
                }
                focusId = id
                focusKey = if (parentId != null) "r$id" else "c$id"
                delay(3500)
                if (focusId == id) { focusId = 0; focusKey = null }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        }
    }

    // ------------------------------------------------------------ kirim, balas, hapus
    fun startReply(c: Comment) { if (Auth.isGuest) GuestGate.ask(GUEST_REPLY) else if (!isTemp(c.id)) replyingTo = c }
    fun cancelReply() { replyingTo = null }

    private var tempSeq = 0L
    private var pendingSends = 0

    private fun meAsCommentUser(): CommentUser {
        val u = Auth.user ?: return CommentUser()
        return CommentUser(u.id, u.username, u.avatarV, u.displayName, u.level, u.verified && !u.verifiedHidden, u.isOwner, u.premium, u.frame)
    }

    private fun addLocal(c: Comment) {
        val root = c.parentId
        if (root == null) rows = listOf(c) + rows
        else {
            rows = rows.map { if (it.id == root) it.copy(replyCount = it.replyCount + 1) else it }
            setThread(root) { it.copy(items = (it.items + c).distinctBy { x -> x.id }.sortedBy { x -> x.id }, expanded = true) }
        }
        total += 1
    }

    private fun removeLocal(c: Comment) {
        val root = c.parentId
        if (root == null) rows = rows.filter { it.id != c.id }
        else {
            setThread(root) { it.copy(items = it.items.filter { x -> x.id != c.id }) }
            rows = rows.map { if (it.id == root) it.copy(replyCount = maxOf(0, it.replyCount - 1)) else it }
        }
        total = maxOf(0, total - 1)
    }

    /** Ganti komentar sementara dengan versi server (id asli). */
    private fun swapLocal(tmp: Comment, c: Comment) {
        val root = c.parentId
        if (root == null) {
            rows = when {
                rows.any { it.id == tmp.id } -> rows.map { if (it.id == tmp.id) c else it }.distinctBy { it.id }
                rows.any { it.id == c.id } -> rows
                else -> listOf(c) + rows
            }
        } else {
            setThread(root) { t -> t.copy(items = (t.items.filter { it.id != tmp.id } + c).distinctBy { it.id }.sortedBy { it.id }) }
        }
    }

    /**
     * Kirim: komentar langsung tampil & kolom input langsung kosong (tanpa menunggu server). Server mengonfirmasi di latar belakang;
     * gagal -> komentar ditarik lagi dan teksnya dikembalikan lewat [onFail] supaya tidak hilang.
     */
    fun send(body: String, onFail: (String) -> Unit = {}, onSent: () -> Unit) {
        val text = body.trim()
        val sticker = draftSticker
        if (text.isEmpty() && sticker == null) return
        val reply = replyingTo
        if (reply != null && isTemp(reply.id)) return
        val root = reply?.let { it.parentId ?: it.id }
        val tmp = Comment(
            id = TEMP_BASE + (++tempSeq), body = text, createdAt = System.currentTimeMillis(), user = meAsCommentUser(),
            parentId = root, replyTo = if (reply != null && reply.parentId != null) reply.user.name else "", sticker = sticker?.url
        )
        sendError = null
        pendingSends++; posting = true
        addLocal(tmp)
        if (root != null && threads[root]?.loaded != true) loadReplies(root) // balasan lama ikut dimuat di latar belakang
        replyingTo = null
        draftSticker = null; pickerOpen = false
        onSent()
        MainScope().launch {
            try {
                val res = Net.api.addComment(CommentReq(target, text, reply?.id, sticker?.id))
                res.me?.let { Auth.update(it) } // XP/level terbaru
                origin?.let { CommentHistory.remember(target, it) }
                swapLocal(tmp, res.data)
                snapshot()
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                removeLocal(tmp)
                if (replyingTo == null) replyingTo = reply
                if (draftSticker == null) draftSticker = sticker // stiker tidak hilang bila gagal terkirim
                sendError = e.friendly()
                onFail(text)
            } finally { pendingSends--; posting = pendingSends > 0 }
        }
    }

    /** Hapus: hilang dari daftar seketika; bila server menolak, komentar dikembalikan ke tempatnya. */
    fun delete(c: Comment) {
        if (isTemp(c.id)) return
        val root = c.parentId
        val oldThread = threads[c.id]
        if (root == null) {
            rows = rows.filter { it.id != c.id }; threads = threads - c.id
            total = maxOf(0, total - 1 - c.replyCount)
        } else {
            setThread(root) { it.copy(items = it.items.filter { x -> x.id != c.id }) }
            rows = rows.map { if (it.id == root) it.copy(replyCount = maxOf(0, it.replyCount - 1)) else it }
            total = maxOf(0, total - 1)
        }
        if (replyingTo?.id == c.id) replyingTo = null
        snapshot()
        MainScope().launch {
            try { Net.api.deleteComment(c.id) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (e is HttpException && e.code() == 404) return@launch // sudah terhapus di server: hasilnya sama
                if (root == null) {
                    rows = (rows + c).distinctBy { it.id }.sortedByDescending { it.id }
                    oldThread?.let { threads = threads + (c.id to it) }
                    total += 1 + c.replyCount
                } else {
                    setThread(root) { it.copy(items = (it.items + c).distinctBy { x -> x.id }.sortedBy { x -> x.id }) }
                    rows = rows.map { if (it.id == root) it.copy(replyCount = it.replyCount + 1) else it }
                    total += 1
                }
                sendError = e.friendly(); snapshot()
            }
        }
    }

    /** Laporkan komentar orang lain ke admin, dengan alasan. */
    suspend fun report(c: Comment, reason: String) = Net.api.reportComment(c.id, ChatReportReq(reason))

    // ------------------------------------------------------------ balasan
    private fun setThread(id: Long, f: (ReplyThread) -> ReplyThread) { threads = threads + (id to f(threads[id] ?: ReplyThread())) }

    /** Buka/tutup balasan; pertama kali dibuka diambil dari server. */
    fun toggleReplies(c: Comment) {
        val t = threads[c.id]
        if (t == null || !t.loaded) { setThread(c.id) { it.copy(expanded = true) }; loadReplies(c.id) }
        else setThread(c.id) { it.copy(expanded = !it.expanded) }
    }

    fun loadReplies(root: Long) {
        val t = threads[root] ?: ReplyThread()
        if (t.loading) return
        setThread(root) { it.copy(loading = true, error = false) }
        MainScope().launch {
            try {
                val p = Net.api.replies(root, after = t.cursor.takeIf { it > 0 }).data
                setThread(root) { cur ->
                    cur.copy(items = (cur.items + p.items).distinctBy { it.id }.sortedBy { it.id }, loaded = true, hasMore = p.hasMore,
                        loading = false, cursor = p.items.lastOrNull()?.id ?: cur.cursor)
                }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { setThread(root) { it.copy(loading = false, error = true) } }
        }
    }

    // ------------------------------------------------------------ like / dislike
    private fun Comment.withVote(v: Int) = copy(
        likes = likes - (if (myVote == 1) 1 else 0) + (if (v == 1) 1 else 0),
        dislikes = dislikes - (if (myVote == -1) 1 else 0) + (if (v == -1) 1 else 0),
        myVote = v
    )

    private fun patch(id: Long, f: (Comment) -> Comment) {
        if (rows.any { it.id == id }) rows = rows.map { if (it.id == id) f(it) else it }
        else threads = threads.mapValues { (_, t) -> if (t.items.any { it.id == id }) t.copy(items = t.items.map { x -> if (x.id == id) f(x) else x }) else t }
    }

    /** Ketuk like/dislike: tampil seketika (optimistik), lalu disamakan dengan angka dari server; ketuk lagi = batal. */
    fun vote(c: Comment, tap: Int) {
        if (Auth.isGuest) { GuestGate.ask(GUEST_VOTE); return }
        if (Auth.token == null || isTemp(c.id) || !voting.add(c.id)) return
        val next = if (c.myVote == tap) 0 else tap
        patch(c.id) { it.withVote(next) }
        MainScope().launch {
            try {
                val r = Net.api.voteComment(c.id, VoteReq(next)).data
                patch(c.id) { it.copy(likes = r.likes, dislikes = r.dislikes, myVote = r.myVote) }
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                patch(c.id) { it.withVote(c.myVote) }; sendError = e.friendly()
            } finally { voting.remove(c.id) }
        }
    }
}

private const val PAGE = 50
/** id komentar yang belum dikonfirmasi server (jauh di atas id asli, jadi selalu tampil paling baru). */
private const val TEMP_BASE = Long.MAX_VALUE / 2
private fun isTemp(id: Long) = id >= TEMP_BASE

/** Titipan dari layar Notifikasi: komentar mana yang harus dicari dan disorot setelah seri/chapter-nya terbuka. Dipakai sekali. */
object CommentFocus {
    private var target = ""
    private var id = 0L
    private var parentId: Long? = null
    fun set(t: String, commentId: Long, parent: Long?) { target = t; id = commentId; parentId = parent }
    fun pending(t: String) = id > 0 && target == t
    fun take(t: String): Pair<Long, Long?>? {
        if (!pending(t)) return null
        val r = id to parentId
        target = ""; id = 0L; parentId = null
        return r
    }
}

/** Registri feed komentar per target ("s:<id seri>" / "c:<id chapter>"); feed disimpan di memori (LRU) supaya bisa di-prefetch. */
object Comments {
    private const val MAX = 24
    private val feeds = object : LinkedHashMap<String, CommentFeed>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CommentFeed>?) = size > MAX
    }

    @Synchronized
    fun of(target: String): CommentFeed = feeds.getOrPut(target) { CommentFeed(target) }

    /** Isi diam-diam sebelum sheet/tab dibuka. */
    fun prefetch(target: String) = of(target).refresh()
}


@Composable
private fun CommentRow(c: Comment, mine: Boolean, feed: CommentFeed, isReply: Boolean = false) {
    val whenText = remember(c.createdAt) { ago(c.createdAt) }
    val openUser = LocalOpenUser.current
    val ctx = LocalContext.current
    val openAuthor: () -> Unit = { UserPreview.show(c.user) }
    val bg by animateColorAsState(if (feed.focusId == c.id) Color(0x24FFFFFF) else Color.Transparent, tween(400), label = "focus")
    // Avatar 38/30 dp di dalam slot 50/40 dp: ruang 6/5 dp tiap sisi untuk ornamen frame, jarak ke teks 4 dp -> teks mulai 54/44 dp.
    val av = if (isReply) 30.dp else 38.dp
    val slot = if (isReply) 40.dp else 50.dp
    val room = (slot - av) / 2
    Row(Modifier.fillMaxWidth().background(bg, R6).padding(top = 10.dp - room), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        FramedAvatarSlot(c.user.id, c.user.name, c.user.avatarV, av, slot, c.user.frame, Modifier.clickable(onClick = openAuthor), animate = true)
        Column(Modifier.weight(1f).padding(top = room)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.user.name, color = TextMain, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).clickable(onClick = openAuthor))
                StatusBadges(c.user.verified, c.user.isOwner, size = 14.dp)
                if (c.user.isOwner) AdminPill(Modifier.padding(start = 8.dp).then(ChatPill)) else if (c.user.premium) PlusPill(Modifier.padding(start = 8.dp).then(ChatPill))
            }
            Row(Modifier.padding(top = 6.dp, bottom = 3.dp).heightIn(min = 15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                LevelChip(c.user.level, ChatPill, size = 10, side = 2.dp)
                RankTag(c.user.topRank, ChatPill, size = 10, side = 2.dp)
                Text(whenText, color = Muted, fontSize = 11.sp, maxLines = 1)
            }
            if (c.replyTo.isNotBlank()) Text("Membalas ${c.replyTo}", color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            if (c.body.isNotBlank()) EmojiText(c.body, TextMain, 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 3.dp))
            c.sticker?.let { StickerImage(it, Modifier.padding(top = 6.dp, bottom = 2.dp).size(if (isReply) 96.dp else 120.dp), px = 320) }
            // Baris aksi: like · dislike · balas. Salin / Laporkan / Hapus ada di menu titik tiga di kanan atas komentar. Digeser kiri sebesar padding chip supaya ikon sejajar dengan teks di atasnya.
            Row(Modifier.offset(x = (-8).dp).padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                VoteChip(up = true, active = c.myVote == 1, count = c.likes) { feed.vote(c, 1) }
                VoteChip(up = false, active = c.myVote == -1, count = c.dislikes) { feed.vote(c, -1) }
                ActionChip({ Icon(painterResource(R.drawable.ic_reply), null, tint = Muted, modifier = Modifier.size(16.dp)) }, "Balas") { feed.startReply(c) }
            }
        }
        CommentMenu(c, mine, feed)
    }
}

/** Titik tiga di kanan atas komentar: Salin (bila ada teks), lalu Laporkan (komentar orang lain) atau Hapus (komentar sendiri). */
@Composable
private fun CommentMenu(c: Comment, mine: Boolean, feed: CommentFeed) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var reporting by remember(c.id) { mutableStateOf(false) }
    if (reporting) ReportDialog("Laporkan komentar?", "impersonation", { reporting = false }) { feed.report(c, it) }
    Box(Modifier.padding(top = 4.dp)) {
        Box(Modifier.size(36.dp).clip(CircleShape).clickable { open = true }, Alignment.Center) {
            Icon(Ic.More, "Menu komentar", tint = Muted, modifier = Modifier.size(20.dp).rotate(90f))
        }
        KoMenu(open, { open = false }) {
            if (c.body.isNotBlank()) KoMenuItem(tr("Salin"), Ic.Copy) {
                open = false
                val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("komentar", c.body))
                toast(ctx, "Komentar disalin")
            }
            if (mine) KoMenuItem(tr("Hapus"), Ic.Trash, danger = true) { open = false; feed.delete(c) }
            else KoMenuItem(tr("Laporkan"), Ic.Flag, danger = true) {
                open = false
                if (Auth.isGuest) GuestGate.ask(GUEST_REPORT) else if (c.id > 0) reporting = true
            }
        }
    }
}

/** Tombol like/dislike: ikon garis = belum, ikon penuh + putih = sudah dipilih; angka tampil bila > 0. */
@Composable
private fun VoteChip(up: Boolean, active: Boolean, count: Int, onClick: () -> Unit) {
    val tint = if (active) Color.White else Muted
    val pop = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(1f) }
    val was = androidx.compose.runtime.remember { booleanArrayOf(active) }
    androidx.compose.runtime.LaunchedEffect(active) {
        val turnedOn = active && !was[0]
        was[0] = active
        pop.snapTo(1f)
        if (turnedOn) {
            pop.animateTo(1.4f, tween(110))
            pop.animateTo(1f, tween(160))
        }
    }
    Row(Modifier.clip(R6).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(if (active) R.drawable.ic_thumb_up_filled else R.drawable.ic_thumb_up), if (up) "Suka" else "Tidak suka", tint = tint,
            modifier = Modifier.size(17.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }.rotate(if (up) 0f else 180f))
        if (count > 0) Text("$count", color = tint, fontSize = 13.sp, modifier = Modifier.padding(start = 5.dp))
    }
}

@Composable
private fun ActionChip(icon: (@Composable () -> Unit)?, label: String, onClick: () -> Unit) {
    Row(Modifier.clip(R6).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        icon?.invoke()
        Text(label, color = Muted, fontSize = 13.sp, modifier = Modifier.padding(start = if (icon != null) 5.dp else 0.dp))
    }
}

/** "— Lihat 3 balasan" / "— Sembunyikan balasan", sejajar dengan teks komentar. */
@Composable
private fun ReplyToggle(c: Comment, t: ReplyThread?, feed: CommentFeed) {
    val expanded = t != null && t.expanded
    val count = maxOf(c.replyCount, t?.items?.size ?: 0)
    Row(Modifier.padding(start = 42.dp).clip(R6).clickable { feed.toggleReplies(c) }.padding(horizontal = 8.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(22.dp).height(1.dp).background(Color(0xFF3A3A3C)))
        Text(if (expanded) "  Sembunyikan balasan" else "  Lihat $count balasan", color = Color(0xFFE5E5EA), fontSize = 13.sp)
    }
}

/** Spinner 12 batang ala iOS: satu batang paling terang berputar, sisanya memudar di belakangnya. */
@Composable
fun WaitSpinner(modifier: Modifier = Modifier, size: Dp = 20.dp, color: Color = Color.White) {
    val t = rememberInfiniteTransition(label = "wait")
    val head by t.animateFloat(0f, 12f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "h")
    Canvas(modifier.size(size)) {
        val c = androidx.compose.ui.geometry.Offset(this.size.width / 2f, this.size.height / 2f)
        val bw = this.size.width * 0.085f; val len = this.size.width * 0.26f
        val cur = head.toInt() % 12
        for (i in 0 until 12) {
            val behind = ((cur - i) % 12 + 12) % 12
            val a = (1f - behind / 12f * 0.85f).coerceIn(0.15f, 1f)
            rotate(i * 30f, c) {
                drawRoundRect(color.copy(alpha = a), androidx.compose.ui.geometry.Offset(c.x - bw / 2f, 0f),
                    androidx.compose.ui.geometry.Size(bw, len), androidx.compose.ui.geometry.CornerRadius(bw / 2f))
            }
        }
    }
}

/** Loading komentar: spinner + "Please wait..." langsung di atas latar, tanpa kotak, di tengah daftar. */
@Composable
fun PleaseWaitBox(modifier: Modifier = Modifier) {
    Column(modifier, Arrangement.Center, Alignment.CenterHorizontally) {
        WaitSpinner(size = 44.dp, color = Color(0xFFE6E6E8))
        Text("Please wait...", color = Color(0xFFB8B9BF), fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
    }
}

/** Kolom tulis komentar (dipakai di tab detail seri dan di sheet chapter). Saat membalas, muncul bilah "Membalas …". */
@Composable
fun CommentComposer(feed: CommentFeed, modifier: Modifier = Modifier) {
    var text by rememberSaveable(feed.target) { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val reply = feed.replyingTo
    LaunchedEffect(reply?.id) { if (reply != null) runCatching { focus.requestFocus() } }
    Column(modifier) {
        if (Auth.isGuest) {
            GuestBar("Masuk untuk ikut berkomentar")
            return@Column
        }
        if (reply != null) Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(R6).background(Color(0xFF1C1C1E)).padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_reply), null, tint = Muted, modifier = Modifier.size(14.dp))
            Text("  Membalas ${reply.user.name}", color = TextMain, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            IconButton({ feed.cancelReply() }, Modifier.size(36.dp)) { Icon(Ic.Close, "Batal membalas", tint = Muted, modifier = Modifier.size(16.dp)) }
        }
        val mutedUntil = Auth.user?.mutedUntil ?: 0L
        if (mutedUntil > System.currentTimeMillis()) Text("Kamu dibisukan ${muteUntilText(mutedUntil)} dan tidak bisa berkomentar.", color = Color(0xFFFFB86B), fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
        feed.sendError?.let { Text(it, color = TextMain, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp)) }
        val keyboard = LocalSoftwareKeyboardController.current
        val focusManager = LocalFocusManager.current
        val draft = feed.draftSticker
        val draftContent: (@Composable () -> Unit)? = if (draft != null) ({ StickerDraft(draft) { feed.draftSticker = null } }) else null
        val emoji = remember { EmojiTarget() }
        ComposerBar(text, { text = it }, if (reply != null) "Tulis balasan…" else "Tambahkan komentar…", 1000, true, focus,
            emoji = emoji,
            attachment = draftContent,
            onSticker = {
                if (feed.pickerOpen) { feed.pickerOpen = false; runCatching { focus.requestFocus() } }
                else { keyboard?.hide(); focusManager.clearFocus(); feed.pickerOpen = true }
            },
            stickerActive = feed.pickerOpen,
            onFocused = { if (it) feed.pickerOpen = false }
        ) { feed.send(text, { failed -> if (text.isBlank()) text = failed }) { text = "" } }
        if (feed.pickerOpen) MediaPanel(emoji, draft?.id, { feed.draftSticker = it }, Modifier.padding(top = 8.dp))
    }
}

/** Isi daftar komentar sebagai item LazyColumn (satu scroll, tanpa list bersarang) - dipakai tab detail dan sheet. */
fun LazyListScope.commentItems(feed: CommentFeed) {
    val rows = feed.rows.filter { it.user.id !in FriendStore.blocked }
    val meId = Auth.user?.id
    when {
        rows.isEmpty() && feed.error != null -> item("c-err", contentType = "msg") {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(feed.error.orEmpty(), color = Muted, fontSize = 14.sp)
                Text("Coba lagi", color = TextMain, modifier = Modifier.padding(top = 10.dp).clip(R6)
                    .border(1.dp, Color.White, R6).clickable { feed.refresh(force = true) }.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
        rows.isEmpty() && feed.loading -> item("c-load", contentType = "skeleton") { Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), Alignment.Center) { PleaseWaitBox() } }
        rows.isEmpty() -> item("c-empty", contentType = "msg") {
            Text("Belum ada komentar.\nJadilah yang pertama!", color = Muted, fontSize = 14.sp, modifier = Modifier.fillMaxWidth().padding(24.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        else -> {
            rows.forEach { c ->
                item("c${c.id}", contentType = "row") { Box(Modifier.animateItem()) { CommentRow(c, c.user.id == meId, feed) } }
                val t = feed.threads[c.id]
                if (c.replyCount > 0 || (t != null && t.items.isNotEmpty())) item("t${c.id}", contentType = "toggle") { Box(Modifier.animateItem()) { ReplyToggle(c, t, feed) } }
                if (t != null && t.expanded) {
                    t.items.filter { it.user.id !in FriendStore.blocked }.forEach { r ->
                        item("r${r.id}", contentType = "reply") { Box(Modifier.animateItem().padding(start = 54.dp)) { CommentRow(r, r.user.id == meId, feed, isReply = true) } }
                    }
                    if (t.loading || t.error || t.hasMore) item("m${c.id}", contentType = "rmore") {
                        Box(Modifier.padding(start = 54.dp).fillMaxWidth().padding(vertical = 6.dp), Alignment.CenterStart) {
                            when {
                                t.loading -> WaitSpinner(Modifier.padding(start = 8.dp), 18.dp, Color(0xFFB8B9BF))
                                t.error -> Text("Gagal memuat • ketuk untuk ulangi", color = Muted, fontSize = 13.sp, modifier = Modifier.clip(R6).clickable { feed.loadReplies(c.id) }.padding(8.dp))
                                else -> Text("Lihat balasan lainnya", color = Color(0xFFE5E5EA), fontSize = 13.sp, modifier = Modifier.clip(R6).clickable { feed.loadReplies(c.id) }.padding(8.dp))
                            }
                        }
                    }
                }
            }
            if (feed.hasMore) item("c-more", contentType = "more") {
                LaunchedEffect(rows.size, feed.moreError) { if (!feed.moreError) feed.loadMore() }
                Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) {
                    if (feed.moreError) Text("Gagal memuat • ketuk untuk ulangi", color = Muted, fontSize = 13.sp,
                        modifier = Modifier.clip(R6).clickable { feed.loadMore() }.padding(8.dp))
                    else WaitSpinner(size = 22.dp, color = Color(0xFFB8B9BF))
                }
            }
        }
    }
}

/** Kunci item yang dikeluarkan `commentItems`, berurutan. Harus selalu selaras dengan fungsi itu (dipakai untuk mencari posisi scroll). */
fun commentKeys(feed: CommentFeed): List<String> {
    val rows = feed.rows.filter { it.user.id !in FriendStore.blocked }
    if (rows.isEmpty()) return listOf(if (feed.error != null) "c-err" else if (feed.loading) "c-load" else "c-empty")
    val out = ArrayList<String>()
    rows.forEach { c ->
        out += "c${c.id}"
        val t = feed.threads[c.id]
        if (c.replyCount > 0 || (t != null && t.items.isNotEmpty())) out += "t${c.id}"
        if (t != null && t.expanded) {
            t.items.filter { it.user.id !in FriendStore.blocked }.forEach { out += "r${it.id}" }
            if (t.loading || t.error || t.hasMore) out += "m${c.id}"
        }
    }
    if (feed.hasMore) out += "c-more"
    return out
}

/** Gulir ke komentar yang disorot. `commentItems` selalu item terakhir di daftar, jadi posisi awalnya = jumlah item − jumlah kunci komentar. */
@Composable
fun ScrollToFocusedComment(feed: CommentFeed, state: LazyListState, active: Boolean = true) {
    LaunchedEffect(Unit) { FriendStore.refresh() } // muat daftar blokir
    val key = feed.focusKey
    LaunchedEffect(key, active) {
        if (key == null || !active) return@LaunchedEffect
        withFrameNanos { }; withFrameNanos { } // beri waktu daftar tersusun ulang dengan item yang baru dimuat
        val keys = commentKeys(feed)
        val i = keys.indexOf(key)
        if (i < 0) return@LaunchedEffect
        val total = snapshotFlow { state.layoutInfo.totalItemsCount }.first { it >= keys.size }
        state.animateScrollToItem((total - keys.size + i).coerceAtLeast(0))
    }
}

/**
 * Sheet komentar (dipakai pembaca chapter): daftar langsung dari feed yang sudah di-prefetch, kolom tulis menempel di bawah.
 *
 * Dibuat sendiri di atas Dialog (bukan ModalBottomSheet) supaya:
 *  - tingginya TETAP setengah layar, tidak melebar ke atas saat keyboard muncul; sheet cuma ikut terangkat di atas keyboard;
 *  - tidak ada mesin state "Hidden/Expanded" yang bisa meluncur turun lalu naik lagi saat keyboard ditutup (Back).
 */
@Composable
fun CommentsSheet(target: String, title: String, origin: CommentOrigin? = null, onDismiss: () -> Unit) {
    val feed = remember(target) { Comments.of(target) }
    LaunchedEffect(feed, origin) { if (origin != null) feed.origin = origin }
    LaunchedEffect(target) { feed.refresh() }
    val listState = rememberLazyListState()
    LaunchedEffect(target) { CommentFocus.take(target)?.let { (cid, pid) -> feed.locate(cid, pid) } }
    ScrollToFocusedComment(feed, listState)

    var shown by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    LaunchedEffect(closing) { if (closing) { kotlinx.coroutines.delay(220); onDismiss() } }
    // Back / ketuk latar: tutup panel stiker dulu, lalu keyboard, baru sheet. (Back saat keyboard terbuka biasanya sudah dimakan keyboard sendiri.)
    val handler = remember { arrayOf<() -> Unit>({}) }
    val openPlus = LocalOpenPlus.current

    androidx.compose.ui.window.Dialog(
        onDismissRequest = { handler[0]() },
        properties = androidx.compose.ui.window.DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val density = LocalDensity.current
        val focusManager = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        val imeInsets = androidx.compose.foundation.layout.WindowInsets.ime // @Composable getter: harus dibaca di luar lambda
        SideEffect {
            handler[0] = {
                if (feed.pickerOpen) { feed.pickerOpen = false }
                else if (imeInsets.getBottom(density) > 0) { keyboard?.hide(); focusManager.clearFocus() }
                else { closing = true }
            }
        }
        // Tanpa peredam latar: halaman komik di belakang tetap terlihat.
        val win = (androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        SideEffect {
            win?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND); win?.setDimAmount(0f)
            // Jendela dialog JANGAN ikut di-resize sistem saat keyboard muncul: posisi sheet sudah diangkat oleh imePadding().
            // Kalau dua-duanya aktif, tinggi keyboard terhitung dobel dan sheet melonjak ke atas (celah kosong di bawah komposer).
            win?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING or android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED)
        }
        KeepBarsHidden()

        CompositionLocalProvider(LocalOpenPlus provides { onDismiss(); openPlus() }) {
            var drag by remember { mutableFloatStateOf(0f) }
            BoxWithConstraints(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { handler[0]() }) {
                val sheetH = maxHeight * 0.56f // sedikit lebih tinggi dari setengah layar, tepi atas sheet kira-kira di tengah layar, tetap baik keyboard terbuka maupun tertutup
                Box(Modifier.fillMaxSize().imePadding().navigationBarsPadding(), contentAlignment = Alignment.BottomCenter) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = shown && !closing,
                        enter = androidx.compose.animation.slideInVertically(tween(260)) { it },
                        exit = androidx.compose.animation.slideOutVertically(tween(200)) { it }
                    ) {
                        Column(Modifier.fillMaxWidth().height(sheetH)
                            .offset { IntOffset(0, drag.roundToInt()) }
                            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(CardBg)
                            .pointerInput(Unit) { detectTapGestures { } } // ketukan di dalam sheet jangan tembus ke latar
                        ) {
                            // Pegangan + judul: area untuk menggeser sheet ke bawah agar tertutup.
                            Column(Modifier.fillMaxWidth().draggable(
                                rememberDraggableState { drag = (drag + it).coerceAtLeast(0f) }, Orientation.Vertical,
                                onDragStopped = { v ->
                                    if (drag > with(density) { 90.dp.toPx() } || v > 1400f) closing = true
                                    else androidx.compose.animation.core.animate(drag, 0f, animationSpec = tween(160)) { x, _ -> drag = x }
                                })
                            ) {
                                Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), Alignment.Center) {
                                    Box(Modifier.size(width = 32.dp, height = 4.dp).clip(CircleShape).background(Color(0xFF55575F)))
                                }
                                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Komentar (${feed.shownTotal()})", color = TextMain, fontSize = 17.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                    if (title.isNotBlank()) Text(title, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                }
                            }
                            LazyColumn(Modifier.weight(1f).fillMaxWidth(), listState, contentPadding = PaddingValues(horizontal = 16.dp)) { commentItems(feed) }
                            HorizontalDivider(color = Line)
                            CommentComposer(feed, Modifier.padding(12.dp))
                        }
                    }
                }
            }
        }
    }
}

/** Pratinjau stiker yang akan dikirim, di dalam kolom tulis; tombol silang membatalkannya. */
@Composable
fun StickerDraft(s: Sticker, onRemove: () -> Unit) {
    Box(Modifier.size(92.dp)) {
        StickerImage(s.url, Modifier.fillMaxSize().padding(end = 6.dp), px = 256)
        Icon(Ic.Close, "Hapus stiker", tint = TextMain, modifier = Modifier.align(Alignment.TopEnd).size(30.dp)
            .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = onRemove).padding(7.dp))
    }
}

// ---------------------------------------------------------------- profil
/** "sampai 20 Nov 2026 14.05" atau "tanpa batas waktu" untuk bisu permanen. */
fun muteUntilText(ms: Long): String =
    if (ms > 32_503_680_000_000L) "tanpa batas waktu"
    else "sampai ${java.text.SimpleDateFormat("d MMM yyyy HH.mm", Lang.locale).format(java.util.Date(ms))}"

/** Jumlah komentar tanpa milik pengguna yang diblokir (hanya yang sudah dimuat yang bisa dikurangi). */
fun CommentFeed.shownTotal(): Int =
    (total - rows.count { it.user.id in FriendStore.blocked } - threads.values.sumOf { t -> t.items.count { it.user.id in FriendStore.blocked } }).coerceAtLeast(0)
