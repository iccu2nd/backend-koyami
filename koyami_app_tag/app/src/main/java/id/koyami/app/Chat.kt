package id.koyami.app

import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.geometry.RoundRect
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.focus.focusRequester
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import retrofit2.HttpException

// ---------------------------------------------------------------- model
/** Kutipan pesan yang dibalas; disimpan server sebagai cuplikan sehingga tetap ada walau pesan aslinya sudah dipangkas. */
@Serializable data class ChatReply(val id: Long, val userName: String = "", val body: String = "", val userId: Long = 0, val sticker: String? = null)
@Serializable data class ChatMsg(val id: Long, val body: String = "", val createdAt: Long = 0, val user: CommentUser = CommentUser(), val replyTo: ChatReply? = null, val sticker: String? = null, val giveaway: GiveawayInfo? = null)
/** Pesan yang disematkan owner di atas Public Chat. Salinan dari server, jadi tetap ada walau pesan aslinya sudah terpangkas. */
@Serializable data class ChatPin(val messageId: Long, val body: String = "", val sticker: String? = null, val userId: Long = 0, val userName: String = "", val pinnedAt: Long = 0)
@Serializable data class ChatReq(val body: String, val replyTo: Long? = null, val stickerId: Long? = null)
@Serializable data class ChatReportReq(val reason: String = "")

/** Server hanya menyimpan (dan mengirim) sebanyak ini; klien ikut memotong tampilan ke jumlah yang sama. */
const val CHAT_LIMIT = 200
private const val CHAT_MAX_LEN = 500
/** Diameter foto profil di public chat (sebelumnya 32.dp): lebih besar supaya gerak bingkai terlihat. Bingkai selalu beranimasi di sini. */
private val CHAT_AV = 40.dp
private const val CHAT_POLL_MS = 4_000L
private const val CHAT_LIVE_POLL_MS = 30_000L
private const val CHAT_LIVE_GAP_MS = 600L

object ChatBus {
    val tick = kotlinx.coroutines.flow.MutableStateFlow(0L)
    fun notifyNew() { tick.value = tick.value + 1 }

    /** Tunggu sinyal realtime; bila socket mati, kembali ke polling biasa. */
    suspend fun await(pollMs: Long) {
        val seen = tick.value
        val woke = kotlinx.coroutines.withTimeoutOrNull(if (DmSocket.up) CHAT_LIVE_POLL_MS else pollMs) { tick.first { it != seen } } != null
        if (woke) delay(CHAT_LIVE_GAP_MS)
    }
}
private const val CHAT_PUSH_POLL_MS = 15_000L
private const val REFRESH_TIMEOUT_MS = 10_000L
private const val GROUP_GAP_MS = 5 * 60_000L

/** Cuplikan satu baris untuk banner, kutipan balasan, dan kolom tulis; pesan stiker tanpa teks tampil sebagai "Stiker". */
private val WsRe = Regex("\\s+")
fun chatPreview(m: ChatMsg): String = plainChat(m.body).replace(WsRe, " ").trim().ifEmpty { if (m.sticker != null) "Stiker" else if (m.giveaway != null) "Bagi-bagi Coins" else "" }

const val GUEST_CHAT = "Masuk dengan Google dulu untuk ikut ngobrol."

// ---------------------------------------------------------------- state
object ChatState {
    /** Pesan dari server, urut lama -> baru, maksimal [CHAT_LIMIT]. */
    var rows by mutableStateOf<List<ChatMsg>>(emptyList()); private set
    /** Pesan milik kita yang sedang dikirim (belum punya id server). */
    var pending by mutableStateOf<List<ChatMsg>>(emptyList()); private set
    var loaded by mutableStateOf(false); private set
    /** Jumlah pengguna online (dari WebSocket); null = belum tahu / WebSocket putus. */
    var online by mutableStateOf<Int?>(null)
    var error by mutableStateOf<String?>(null); private set
    var sendError by mutableStateOf<String?>(null)
    /** Pesan yang sedang dibalas (diisi lewat geser ke kiri); dikosongkan setelah terkirim atau ditutup. */
    var replying by mutableStateOf<ChatMsg?>(null)
    /** Stiker yang sudah dipilih dan menunggu dikirim (pratinjau di kolom tulis); panel pemilih stiker terbuka/tidak. */
    var draftSticker by mutableStateOf<Sticker?>(null)
    var draftComic by mutableStateOf<ComicRef?>(null)
    var flashId by mutableLongStateOf(0L)
    /** Pesan tersemat saat ini (null = tidak ada). Server yang berwenang; diperbarui tiap [refresh]. */
    var pin by mutableStateOf<ChatPin?>(null); private set
    var pickerOpen by mutableStateOf(false)
    /** Layar Chat sedang tampil (dipakai agar notifikasi balasan tidak muncul saat sedang dibaca). */
    @Volatile var visible = false

    private var seq = 0L
    private var prefs: SharedPreferences? = null
    var seenId by mutableLongStateOf(-1L); private set

    private val deleted = HashSet<Long>()
    private val cacheJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
    private val cacheSer = kotlinx.serialization.builtins.ListSerializer(ChatMsg.serializer())

    fun init(ctx: Context) {
        prefs = ctx.applicationContext.getSharedPreferences("koyami_chat", Context.MODE_PRIVATE)
        seenId = prefs?.getLong("seen", -1L) ?: -1L
        val cached = runCatching { cacheJson.decodeFromString(cacheSer, prefs?.getString("rows", null).orEmpty()) }.getOrNull().orEmpty()
        if (cached.isNotEmpty()) { rows = trim(cached); loaded = true }
    }

    private fun persist() {
        val tail = rows.takeLast(20)
        prefs?.edit()?.putString("rows", runCatching { cacheJson.encodeToString(cacheSer, tail) }.getOrDefault(""))?.apply()
    }

    fun markSeen() {
        val n = rows.maxOfOrNull { it.id } ?: return
        if (n > seenId) { seenId = n; prefs?.edit()?.putLong("seen", n)?.apply() }
    }

    val unread: Int get() {
        if (seenId < 0) return 0
        val me = Auth.user?.id
        return rows.count { it.id > seenId && it.user.id != me }
    }

    /** Pesan baru (belum dilihat) yang membalas pesan kita, untuk tanda "@" di Beranda seperti WhatsApp. */
    val unreadReplies: Int get() {
        if (seenId < 0) return 0
        val me = Auth.user?.id?.takeIf { it > 0 } ?: return 0
        return rows.count { m -> m.id > seenId && m.user.id != me && m.user.id !in FriendStore.blocked && m.replyTo?.let { chatReplyUserId(it) == me } == true }
    }

    private fun trim(l: List<ChatMsg>) = l.distinctBy { it.id }.sortedBy { it.id }.takeLast(CHAT_LIMIT)

    /** Pasang pesan yang baru dibuat server (mis. kartu giveaway) tanpa menunggu polling berikutnya. */
    fun merge(m: ChatMsg) { rows = trim(rows + m); persist() }

    /** Ambil [CHAT_LIMIT] pesan terakhir. Server yang berwenang: pesan yang sudah dihapus/dipangkas di sana ikut hilang di sini. */
    suspend fun refresh() {
        try {
            val fresh = kotlinx.coroutines.withTimeout(REFRESH_TIMEOUT_MS) { Net.api.chat().data }
            rows = trim(fresh.filter { it.id !in deleted })
            deleted.retainAll(fresh.map { it.id }.toSet())
            error = null
            if (seenId < 0) markSeen()
            persist()
            try { pin = kotlinx.coroutines.withTimeout(REFRESH_TIMEOUT_MS) { Net.api.chatPin().data } }
            catch (e: CancellationException) { throw e } catch (_: Exception) { }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            if (rows.isEmpty()) error = "Tidak ada koneksi internet"
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            if (rows.isEmpty()) error = e.friendly()
        } finally { loaded = true }
    }

    private fun me(): CommentUser {
        val u = Auth.user ?: return CommentUser()
        return CommentUser(u.id, u.username, u.avatarV, u.displayName, u.level, u.verified && !u.verifiedHidden, u.isOwner, u.premium, u.frame, Net.rankBoard(Auth.token)?.me?.rank?.takeIf { it in 1..3 } ?: 0)
    }

    fun send(text: String, onFail: (String) -> Unit) {
        val body = text.trim()
        val sticker = draftSticker
        val comic = draftComic
        if (body.isEmpty() && sticker == null && comic == null) return
        val full = if (comic == null) body else "$body\n${comicTag(comic)}".trim()
        val target = replying?.takeIf { it.id > 0 }
        val ref = target?.let { ChatReply(it.id, it.user.name, chatPreview(it).take(120), it.user.id, it.sticker) }
        val tmp = ChatMsg(id = -(++seq), body = full, createdAt = System.currentTimeMillis(), user = me(), replyTo = ref, sticker = sticker?.url)
        replying = null
        draftSticker = null; draftComic = null; pickerOpen = false
        sendError = null
        pending = pending + tmp
        MainScope().launch {
            try {
                val res = Net.api.sendChat(ChatReq(full, ref?.id, sticker?.id)).data
                rows = trim(rows + res)
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                sendError = e.friendly()
                if (replying == null && !(e is HttpException && e.code() == 404)) replying = target
                if (draftSticker == null) draftSticker = sticker
                if (draftComic == null) draftComic = comic
                onFail(body)
            } finally { pending = pending.filter { it.id != tmp.id } }
        }
    }

    fun delete(m: ChatMsg) {
        if (m.id <= 0) return
        val before = rows
        deleted += m.id
        rows = rows.filter { it.id != m.id }
        if (pin?.messageId == m.id) pin = null
        persist()
        MainScope().launch {
            try { Net.api.deleteChat(m.id) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (e is HttpException && e.code() == 404) return@launch
                deleted -= m.id
                rows = trim(before.filter { it.id !in deleted } + rows)
                sendError = e.friendly()
                persist()
            }
        }
    }

    /** Sematkan pesan (khusus owner; server menolak yang lain). Tampil langsung, dikembalikan bila gagal. */
    fun pinMessage(m: ChatMsg, onDone: (String) -> Unit) {
        if (m.id <= 0) return
        val before = pin
        pin = ChatPin(m.id, chatPreview(m).take(500), m.sticker, m.user.id, m.user.name, System.currentTimeMillis())
        MainScope().launch {
            try { pin = Net.api.pinChat(m.id).data; onDone("Pesan disematkan") }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { pin = before; onDone(if (e is HttpException && e.code() == 404) "Pesan sudah tidak ada" else e.friendly()) }
        }
    }

    /** Lepas sematan (khusus owner). */
    fun unpinMessage(onDone: (String) -> Unit) {
        val before = pin ?: return
        pin = null
        MainScope().launch {
            try { Net.api.unpinChat(); onDone("Sematan dilepas") }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { pin = before; onDone(e.friendly()) }
        }
    }

    /** Laporkan pesan orang lain ke admin, dengan alasan. */
    suspend fun report(m: ChatMsg, reason: String) = Net.api.reportChat(m.id, ChatReportReq(reason))

    fun clear() {
        rows = emptyList(); pending = emptyList(); pin = null; replying = null; draftSticker = null; draftComic = null; pickerOpen = false; loaded = false; error = null; sendError = null
        deleted.clear(); seenId = -1L; prefs?.edit()?.remove("seen")?.remove("rows")?.apply()
    }
}

// ---------------------------------------------------------------- banner di Beranda
private val chatNamePalette = listOf(
    Color(0xFFFF8A80), Color(0xFFFFB86B), Color(0xFFFFD54F), Color(0xFF9CCC65), Color(0xFF4DD0A8),
    Color(0xFF4FC3F7), Color(0xFF7C9CFF), Color(0xFFB388FF), Color(0xFFF48FB1), Color(0xFFA1887F)
)
/** Warna khas untuk diri sendiri: dipakai di nama dan di kutipan saat pesan kita dibalas orang lain. Biru langit lembut (dulu pink) supaya nyaman di atas gelembung biru-slate. */
val ChatOwnColor = Color(0xFFE5E5EA)

// Warna gelembung chat publik: redup & sedikit kebiruan, tidak ada putih/abu terang yang menyilaukan di mode gelap.
private val BubbleMine = Color(0xFF3A3A3C)
private val BubbleMineSending = Color(0xB33A3A3C)
private val BubbleOther = Color(0xFF262628)
private val RowFlash = Color(0x3375A6FF)           // sorotan saat lompat ke pesan: menyapu satu baris penuh (avatar + gelembung), bukan hanya kotak gelembung
private val BubbleText = Color(0xFFE6E8EE)         // putih lembut (bukan putih murni) biar tidak tajam di mata

/** Satu warna per user, dipakai sama persis untuk nama di gelembung dan garis/nama di kutipan balasan. */
fun chatNameColor(userId: Long): Color {
    if (userId > 0 && Auth.user?.id == userId) return ChatOwnColor
    return chatNamePalette[((userId * 2654435761L) ushr 8).toInt().and(0x7fffffff) % chatNamePalette.size]
}

/** Cari id pengirim pesan yang dibalas: dari data balasan, lalu dari pesan yang sudah dimuat, terakhir lewat nama. */
fun chatReplyUserId(r: ChatReply): Long {
    if (r.userId > 0) return r.userId
    val all = ChatState.rows + ChatState.pending
    all.firstOrNull { it.id == r.id }?.let { return it.user.id }
    return all.firstOrNull { it.user.name == r.userName && it.user.id > 0 }?.user?.id ?: 0L
}

private fun chatReplySticker(r: ChatReply): String? = r.sticker ?: (ChatState.rows + ChatState.pending).firstOrNull { it.id == r.id }?.sticker

/** Baris ringkas Public Chat di Beranda: pesan terbaru dan jumlah pesan yang belum dibaca. */
@Composable
fun ChatPromo(onClick: () -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(Unit) { while (true) { ChatState.refresh(); ChatBus.await(CHAT_PUSH_POLL_MS) } }
    val last = ChatState.rows.lastOrNull { it.user.id !in FriendStore.blocked }
    val unread = ChatState.unread
    Row(
        modifier.fillMaxWidth().glass(18.dp).clickable(onClick = onClick).height(52.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GlobalChatIcon(TextMain, Modifier.size(24.dp))
        Text("Chat Global", color = TextMain, fontSize = 14.sp, maxLines = 1, modifier = Modifier.padding(start = 12.dp, end = 10.dp))
        if (last != null) Box(Modifier.padding(end = 6.dp)) { FramedAvatar(last.user.id, last.user.name, last.user.avatarV, 20.dp, last.user.frame, animate = true) }
        androidx.compose.material3.Text(
            when {
                last != null -> "${last.user.name}: ${chatPreview(last)}"
                ChatState.error != null -> "Ketuk untuk membuka obrolan"
                else -> "Belum ada pesan"
            },
            color = if (unread > 0) Color(0xFFE5E5EA) else Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (unread > 0) {
            val count = if (unread > 99) "99+" else "$unread"
            ChatPill(if (ChatState.unreadReplies > 0) "@ $count" else count, Modifier.padding(start = 8.dp))
        }
    }
}

/** Pil merah penghitung di baris Public Chat Beranda (dipakai untuk pesan Public Chat dan pesan pribadi teman). */
@Composable
private fun ChatPill(text: String, modifier: Modifier = Modifier) {
    Box(modifier.height(20.dp).widthIn(min = 20.dp).clip(CircleShape).background(Color(0xFFF0706A)).padding(horizontal = 7.dp), Alignment.Center) {
        Text(text, color = TextMain, fontSize = 11.sp, lineHeight = 11.sp, maxLines = 1)
    }
}

// ---------------------------------------------------------------- layar
@Composable
fun ChatScreen(onBack: () -> Unit) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val jumpJob = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    var jumping by remember { mutableStateOf(false) }
    var viewportHeight by remember { mutableIntStateOf(0) }
    var resizing by remember { mutableStateOf(false) }
    LaunchedEffect(viewportHeight) { resizing = true; delay(360); resizing = false }
    val calm = !jumping && !resizing
    val jumpRef = remember { arrayOfNulls<(Long) -> Unit>(1) }

    var giving by remember { mutableStateOf(false) }
    val onGive: () -> Unit = {
        when {
            Auth.isGuest -> GuestGate.ask(GUEST_CHAT)
            Auth.user?.premium != true -> Popups.info("Khusus Koyami Premium", "Bagi-bagi Coins hanya untuk pengguna Koyami Premium.")
            else -> giving = true
        }
    }
    val ctxTop = LocalContext.current
    val pager = rememberPagerState { 1 }
    val tab = pager.currentPage
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    DisposableEffect(tab) { ChatState.visible = tab == 0; onDispose { ChatState.visible = false; ChatState.pickerOpen = false } }
    LaunchedEffect(tab) { if (tab != 0) { keyboard?.hide(); focusManager.clearFocus() } }
    LaunchedEffect(Unit) { FriendStore.refresh() }
    LaunchedEffect(Unit) { while (true) { ChatState.refresh(); ChatBus.await(CHAT_POLL_MS) } }

    val chrono = remember(ChatState.rows, ChatState.pending, FriendStore.blocked) { (ChatState.rows + ChatState.pending).filter { it.user.id !in FriendStore.blocked } }
    val newestId = chrono.lastOrNull()?.id
    val lastIsMine = chrono.lastOrNull()?.user?.id == Auth.user?.id && Auth.user != null

    LaunchedEffect(newestId) {
        if (newestId != null && (listState.firstVisibleItemIndex <= 1 || lastIsMine)) listState.animateScrollToItem(0)
    }
    val showJump by remember { derivedStateOf { listState.firstVisibleItemIndex > 3 } }
    val nearBottom by remember { derivedStateOf { listState.firstVisibleItemIndex <= 2 } }
    LaunchedEffect(newestId, tab) { if (tab == 0) ChatState.markSeen() }

    Column(Modifier.fillMaxSize()) {
        ChatTabs(pager, onBack)
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), beyondViewportPageCount = 1, userScrollEnabled = false, key = { it }) { _ ->
            Column(Modifier.fillMaxSize()) {
                ChatState.pin?.takeIf { it.userId !in FriendStore.blocked }?.let { p ->
                    PinnedBar(p, canUnpin = Auth.user?.isOwner == true, onClick = {
                        val inList = ChatState.rows.any { it.id == p.messageId }
                        val go = jumpRef[0]
                        if (inList && go != null) go(p.messageId) else Popups.info(p.userName.ifBlank { "Pesan tersemat" }, plainChat(p.body).ifBlank { "Stiker" })
                    }, onUnpin = { ChatState.unpinMessage { msg -> toast(ctxTop, msg) } })
                }
                Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black).onSizeChanged { viewportHeight = it.height }) {
                    when {
                        !ChatState.loaded && chrono.isEmpty() ->
                            CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp), color = TextMain, strokeWidth = 2.5.dp)
                        chrono.isEmpty() && ChatState.error != null ->
                            Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(ChatState.error.orEmpty(), color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
                                Text("Coba lagi", color = Color.Black, fontSize = 14.sp,
                                    modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(TextMain)
                                        .clickable { scope.launch { ChatState.refresh() } }.padding(horizontal = 20.dp, vertical = 9.dp))
                            }
                        chrono.isEmpty() ->
                            Text("Belum ada pesan. Jadi yang pertama menyapa!", color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center,
                                modifier = Modifier.align(Alignment.Center).padding(32.dp))
                        else -> {
                            val shown = remember(chrono) {
                                chrono.mapIndexed { i, m ->
                                    val prev = chrono.getOrNull(i - 1)
                                    val head = prev == null || prev.user.id != m.user.id || m.createdAt - prev.createdAt > GROUP_GAP_MS
                                    m to head
                                }.asReversed()
                            }
                            val ctx = LocalContext.current
                            val jump: (Long) -> Unit = { id ->
                                val i = shown.indexOfFirst { it.first.id == id }
                                if (i < 0) toast(ctx, "Pesan sudah tidak ada")
                                else {
                                    jumpJob[0]?.cancel()
                                    jumpJob[0] = scope.launch {
                                        jumping = true
                                        try {
                                            // Kilau mulai begitu pesan tujuan terlihat (bukan menunggu gulir selesai total).
                                            listState.smoothScrollToCenter(i) { ChatState.flashId = id }
                                        } finally { jumping = false }
                                        ChatState.flashId = id; delay(1300); if (ChatState.flashId == id) ChatState.flashId = 0L
                                    }
                                }
                            }
                            jumpRef[0] = jump
                            LazyColumn(Modifier.fillMaxSize(), state = listState, reverseLayout = true, contentPadding = PaddingValues(vertical = 10.dp)) {
                                items(shown, key = { it.first.id }) { (m, head) ->
                                    val flashing by remember(m.id) { derivedStateOf { ChatState.flashId == m.id } }
                                    val hl by androidx.compose.animation.core.animateFloatAsState(if (flashing) 1f else 0f, tween(if (flashing) 160 else 700), label = "rowflash")
                                    Box(
                                        Modifier.fillMaxWidth()
                                            // Tanpa fade: begitu daftar disegarkan (mis. WebSocket baru tersambung) semua baris dianggap
                                            // item baru, fade-in mulai dari alpha 0 sehingga seluruh daftar kosong sesaat lalu muncul pelan.
                                            // Geser posisi hanya dianimasikan saat sedang di dasar chat (pesan baru masuk), bukan saat membaca riwayat.
                                            .animateItem(
                                                fadeInSpec = null,
                                                fadeOutSpec = null,
                                                placementSpec = if (calm && nearBottom) spring<androidx.compose.ui.unit.IntOffset>(stiffness = 400f) else null
                                            )
                                            .drawBehind { if (hl > 0f) drawRect(RowFlash, alpha = hl) }
                                            .padding(horizontal = 12.dp)
                                    ) {
                                        ChatBubble(m, head, animateAv = !jumping, mine = Auth.user?.id == m.user.id && m.user.id > 0,
                                            onReply = { if (Auth.isGuest) GuestGate.ask(GUEST_CHAT) else ChatState.replying = it }, onJump = jump)
                                    }
                                }
                            }
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(showJump, Modifier.align(Alignment.BottomEnd).padding(14.dp), enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                        Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF262626)).clickable { scope.launch { listState.animateScrollToItem(0) } }, Alignment.Center) {
                            Icon(Ic.Down, "Ke pesan terbaru", tint = TextMain, modifier = Modifier.size(22.dp))
                        }
                    }
                }
                HorizontalDivider(color = Line, thickness = 1.dp)
                ChatComposer(Modifier.background(CardBg).imePadding().padding(horizontal = 12.dp, vertical = 10.dp), onGive)
            }
        }
        if (giving) GiveDialog { giving = false }
        GiveawayDetailHost()
    }
}

@Composable
private fun ChatTabs(pager: PagerState, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val pos = pager.currentPage + pager.currentPageOffsetFraction
    // Tinggi ditambah + jarak atas agar judul & "online" tidak menempel ke status bar.
    Row(Modifier.fillMaxWidth().background(ChatTop).height(68.dp).padding(start = 4.dp, end = 4.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack) { Icon(Ic.Left, "Kembali", tint = TextMain) }
        ChatTab("Chat Global", (1f - kotlin.math.abs(pos)).coerceIn(0f, 1f), 0, Modifier.weight(1f), ChatState.online?.let { "$it online" }, reserveSub = true) { scope.launch { pager.animateScrollToPage(0) } }
        Spacer(Modifier.width(48.dp))
    }
}

@Composable
private fun ChatTab(label: String, progress: Float, count: Int, modifier: Modifier, sub: String? = null, reserveSub: Boolean = false, onClick: () -> Unit) {
    Column(modifier.fillMaxHeight().clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = androidx.compose.ui.graphics.lerp(Muted, Color.White, progress), fontSize = 17.sp, maxLines = 1)
            RedPill(count, Modifier.padding(start = 6.dp))
        }
        // Baris "online" selalu menempati ruangnya (transparan bila belum ada angka) agar judul tidak bergeser saat WebSocket tersambung/putus.
        if (sub != null || reserveSub) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 1.dp).alpha(if (sub != null) 1f else 0f)) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF58C98A)))
            Text(sub ?: "0 online", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp))
        }
        Box(Modifier.padding(top = 3.dp).width(40.dp).height(3.dp).alpha(progress).clip(CircleShape).background(TextMain))
    }
}

/**
 * Geser pesan ke kiri atau kanan untuk membalas (seperti WhatsApp). Pesan mengikuti jari hampir 1:1 dan sedikit bergetar saat
 * melewati ambang; lepaskan di sana untuk membalas, lepaskan sebelum itu untuk membatalkan.
 */
@Composable
fun SwipeReplyRow(enabled: Boolean, key: Any?, onReply: () -> Unit, modifier: Modifier = Modifier, horizontalAlignment: Alignment.Horizontal = Alignment.Start, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val triggerPx = with(LocalDensity.current) { 56.dp.toPx() }
    val maxPx = triggerPx * 1.4f
    val shift = remember(key) { mutableFloatStateOf(0f) }
    val job = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    val reply by rememberUpdatedState(onReply)
    val swipe = Modifier.pointerInput(key, enabled) {
        if (!enabled) return@pointerInput
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            // Dipantau di pass Initial (lebih dulu dari list, pager, dan tekan-lama) supaya geser horizontal tidak "dicuri" komponen lain;
            // baru diambil alih setelah jelas gerakannya horizontal, jadi scroll vertikal dan tekan-lama tetap normal.
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var crossed = false
            fun move(dx: Float) {
                // Makin jauh makin berat, supaya terasa ada tahanan dan tidak melewati batas.
                val k = 0.9f * (1f - 0.5f * (kotlin.math.abs(shift.floatValue) / maxPx).coerceIn(0f, 1f))
                shift.floatValue = (shift.floatValue + dx * k).coerceIn(-maxPx, maxPx)
                val now = kotlin.math.abs(shift.floatValue) >= triggerPx
                if (now && !crossed) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                crossed = now
            }
            var tx = 0f; var ty = 0f
            var started = false
            while (!started) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                val ch = ev.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                if (!ch.pressed || ch.isConsumed) return@awaitEachGesture
                val d = ch.positionChange(); tx += d.x; ty += d.y
                if (kotlin.math.abs(ty) > slop && kotlin.math.abs(ty) > kotlin.math.abs(tx)) return@awaitEachGesture
                if (kotlin.math.abs(tx) > slop && kotlin.math.abs(tx) > kotlin.math.abs(ty)) {
                    started = true; ch.consume(); job[0]?.cancel(); move(tx - slop * kotlin.math.sign(tx))
                }
            }
            var done = false
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                if (!ch.pressed) { done = true; break }
                move(ch.positionChange().x); ch.consume()
            }
            if (done && kotlin.math.abs(shift.floatValue) >= triggerPx) reply()
            val from = shift.floatValue
            job[0] = scope.launch { animate(from, 0f, animationSpec = spring(stiffness = 500f)) { v, _ -> shift.floatValue = v } }
        }
    }
    Box(modifier) {
        // Ikon balas muncul di sisi yang berlawanan dengan arah geser, membesar sampai ambang tercapai.
        Box(
            Modifier.align(if (shift.floatValue > 0f) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 8.dp).size(30.dp)
                .graphicsLayer { val p = (kotlin.math.abs(shift.floatValue) / triggerPx).coerceIn(0f, 1f); alpha = p; scaleX = 0.6f + 0.4f * p; scaleY = scaleX }
                .clip(CircleShape).background(Line),
            Alignment.Center
        ) { Icon(Ic.Reply, "Balas", tint = TextMain, modifier = Modifier.size(15.dp)) }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = horizontalAlignment) {
            Box(Modifier.then(swipe).offset { IntOffset(shift.floatValue.roundToInt(), 0) }) { content() }
        }
    }
}

/** Pita pesan tersemat di atas daftar chat: ketuk = lompat ke pesannya (atau tampilkan isinya bila sudah terpangkas); owner punya tombol X untuk melepas. */
@Composable
private fun PinnedBar(p: ChatPin, canUnpin: Boolean, onClick: () -> Unit, onUnpin: () -> Unit) {
    val c = chatNameColor(p.userId)
    Column(Modifier.fillMaxWidth().background(CardBg)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).height(androidx.compose.foundation.layout.IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp).width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(c))
            Icon(Ic.Pin, null, tint = Muted, modifier = Modifier.padding(start = 10.dp).size(16.dp))
            Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text("Pesan tersemat", color = Muted, fontSize = 11.sp, maxLines = 1)
                androidx.compose.material3.Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = c)) { append(p.userName.ifBlank { "Pengguna" }) }
                        append(": ${plainChat(p.body).replace(WsRe, " ").trim().ifEmpty { "Stiker" }}")
                    },
                    color = Color(0xFFE5E5EA), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            p.sticker?.let { StickerImage(it, Modifier.padding(end = 6.dp).size(34.dp), px = 120) }
            if (canUnpin) IconButton(onUnpin, Modifier.size(40.dp)) { Icon(Ic.Close, "Lepas sematan", tint = Muted, modifier = Modifier.size(16.dp)) }
            else Spacer(Modifier.width(8.dp))
        }
        HorizontalDivider(color = Line, thickness = 1.dp)
    }
}

@Composable
private fun ChatBubble(m: ChatMsg, head: Boolean, animateAv: Boolean, mine: Boolean, onReply: (ChatMsg) -> Unit, onJump: (Long) -> Unit) {
    val openUser = LocalOpenUser.current
    val sending = m.id <= 0
    val whenText = remember(m.createdAt) { clock(m.createdAt) }
    var menu by remember { mutableStateOf(false) }
    var reporting by remember(m.id) { mutableStateOf(false) }
    if (reporting) ReportDialog("Laporkan pesan?", "impersonation", { reporting = false }) { ChatState.report(m, it) }
    val canDelete = !sending && (mine || Auth.user?.isOwner == true)
    val buzzCtx = androidx.compose.ui.platform.LocalContext.current
    val press = Modifier.pointerInput(m.id, sending) { if (!sending) detectTapGestures(onLongPress = { buzz(buzzCtx); menu = true }) }
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    val menuUi: @Composable () -> Unit = {
        KoMenu(menu, { menu = false }) {
            if (!sending) KoMenuItem("Balas", Ic.Reply) { menu = false; onReply(m) }
            if (m.body.isNotBlank()) KoMenuItem("Salin", Ic.Copy) {
                menu = false
                clip.setText(AnnotatedString(plainChat(m.body)))
                toast(ctx, "Pesan disalin")
            }
            if (!sending && Auth.user?.isOwner == true) {
                val buzz = rememberBuzz()
                val pinned = ChatState.pin?.messageId == m.id
                KoMenuItem(if (pinned) "Lepas sematan" else "Sematkan", Ic.Pin) {
                    menu = false
                    buzz()
                    if (pinned) ChatState.unpinMessage { toast(ctx, it) } else ChatState.pinMessage(m) { toast(ctx, it) }
                }
            }
            if ((!mine && !sending) || canDelete) KoMenuDivider()
            if (!mine && !sending) KoMenuItem("Laporkan", Ic.Flag, danger = true) {
                menu = false
                if (Auth.isGuest) GuestGate.ask("Masuk dengan Google dulu untuk melaporkan pesan.")
                else if (m.id > 0) reporting = true
            }
            if (canDelete) KoMenuItem("Hapus", Ic.Trash, danger = true) { menu = false; ChatState.delete(m) }
        }
    }

    SwipeReplyRow(!sending, m.id, { onReply(m) }, Modifier.fillMaxWidth().padding(top = if (head) 12.dp else 2.dp), if (mine) Alignment.End else Alignment.Start) {
        if (mine) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                Box(Modifier.weight(1f, fill = false)) {
                    BubbleBody(m, mine = true, head = head, whenText = if (sending) "…" else whenText, modifier = Modifier.then(press), onUser = { UserPreview.show(m.user) }, onQuote = onJump, onHold = { if (!sending) { buzz(buzzCtx); menu = true } })
                    menuUi()
                }
                if (head) FramedAvatar(m.user.id, m.user.name, m.user.avatarV, CHAT_AV, m.user.frame, Modifier.clickable { UserPreview.show(m.user) }, animate = animateAv)
                else Spacer(Modifier.width(CHAT_AV))
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                if (head) FramedAvatar(m.user.id, m.user.name, m.user.avatarV, CHAT_AV, m.user.frame, Modifier.clickable { UserPreview.show(m.user) }, animate = animateAv)
                else Spacer(Modifier.width(CHAT_AV))
                Box(Modifier.weight(1f, fill = false)) {
                    BubbleBody(m, mine = false, head = head, whenText = whenText, modifier = Modifier.then(press), onUser = { UserPreview.show(m.user) }, onQuote = onJump, onHold = { if (!sending) { buzz(buzzCtx); menu = true } })
                    menuUi()
                }
            }
        }
    }
}

/**
 * Gelembung ala WhatsApp iOS: rapat, sudut membulat, sudut atas yang menghadap pengirim lancip pada pesan pertama dalam kelompok,
 * dan jam menempel di ujung baris terakhir (bukan baris tersendiri) supaya pesan pendek tetap pendek.
 */
@Composable
private fun BubbleBody(m: ChatMsg, mine: Boolean, head: Boolean, whenText: String, modifier: Modifier = Modifier, onUser: () -> Unit = {}, onQuote: (Long) -> Unit = {}, onHold: () -> Unit = {}) {
    val shape = ChatShape.shape(mine, head) // bentuk pilihan sendiri (Profil > Chat)
    val tailSide = ChatShape.tailSide()
    val custom = if (mine && Auth.user?.premium == true) ChatColor.custom else null // warna bubble pilihan sendiri (Profil > Chat)
    val light = custom != null && ChatColor.isLight(custom)
    val fg = if (custom != null) ChatColor.fg(custom) else BubbleText
    val timeColor = if (mine) (if (custom != null) fg.copy(alpha = 0.65f) else Color(0xFFAEAEB2)) else Muted
    val sending = m.id <= 0
    val baseBg = if (mine) (custom?.let { if (sending) it.copy(alpha = 0.7f) else it } ?: if (sending) BubbleMineSending else BubbleMine) else BubbleOther
    val bg = baseBg
    Column(modifier.widthIn(min = 64.dp, max = 290.dp).width(androidx.compose.foundation.layout.IntrinsicSize.Max).background(bg, shape).padding(start = 12.dp + (if (mine) 0.dp else tailSide), end = 12.dp + (if (mine) tailSide else 0.dp), top = 8.dp, bottom = 6.dp)) {
        if (head) {
            // baris 1: nama + centang verified (kalau ada)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(m.user.name, color = chatNameColor(m.user.id).let { if (light) androidx.compose.ui.graphics.lerp(it, Color.Black, 0.45f) else it }, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).clickable(onClick = onUser))
                if (m.user.verified || m.user.isOwner) VerifiedBadge(Modifier.padding(start = 3.dp), 14.dp)
                if (m.user.isOwner) AdminPill(Modifier.padding(start = 8.dp).then(ChatPill)) else if (m.user.premium) PlusPill(Modifier.padding(start = 8.dp).then(ChatPill))
            }
            // baris 2: level dan peringkat season
            Row(Modifier.padding(top = 6.dp, bottom = 8.dp).heightIn(min = 15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                LevelChip(m.user.level, ChatPill, size = 10, side = 2.dp)
                RankTag(m.user.topRank, ChatPill, size = 10, side = 2.dp)
            }
        }
        m.replyTo?.takeIf { chatReplyUserId(it) !in FriendStore.blocked }?.let { ReplyQuote(it, if (custom != null) fg.copy(alpha = 0.8f) else Color(0xFFD5D5D5), light) { onQuote(it.id) } }
        m.giveaway?.let { GiveawayCard(m, it, Modifier.padding(vertical = 4.dp)) }
        val (caption, comic) = remember(m.body) { splitComic(m.body) }
        comic?.let { ComicCard(it, mine, fg, Modifier.padding(vertical = 2.dp)) }
        if (caption.isNotBlank()) ChatText(caption, fg, onHold, modifier = if (mine && !head && m.replyTo == null) Modifier.align(Alignment.End) else Modifier)
        m.sticker?.let { StickerImage(it, Modifier.padding(vertical = 2.dp).size(130.dp), px = 360) }
        Text(whenText, color = timeColor, fontSize = 10.sp, maxLines = 1, modifier = Modifier.align(Alignment.End).padding(top = 2.dp))
    }
}

/** Kutipan pesan yang dibalas: garis + nama berwarna sama dengan nama pengirimnya; pesan kita sendiri pakai warna khas. */
@Composable
private fun ReplyQuote(r: ChatReply, textColor: Color = Color(0xFFD5D5D5), darken: Boolean = false, onClick: () -> Unit) {
    val uid = chatReplyUserId(r)
    val mine = uid > 0 && Auth.user?.id == uid
    val c0 = if (uid > 0) chatNameColor(uid) else Muted
    val c = if (darken) androidx.compose.ui.graphics.lerp(c0, Color.Black, 0.45f) else c0
    QuoteBlock(if (mine) "Kamu" else r.userName.ifBlank { "Pengguna" }, plainChat(r.body).ifBlank { "Stiker" }, c, chatReplySticker(r), Modifier.padding(bottom = 6.dp), textColor = textColor, onClick = onClick)
}

@Composable
fun QuoteBlock(name: String, text: String, color: Color, sticker: String?, modifier: Modifier = Modifier, textColor: Color = Color(0xFFD5D5D5), onClick: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(color.copy(alpha = 0.14f)).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(color))
        Column(Modifier.weight(1f).padding(start = 8.dp, end = 10.dp, top = 5.dp, bottom = 5.dp)) {
            Text(name, color = color, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            EmojiText(tr(text), textColor, 12.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        sticker?.let { StickerImage(it, Modifier.align(Alignment.CenterVertically).padding(top = 4.dp, bottom = 4.dp, end = 6.dp).size(36.dp), px = 120) }
    }
}

private class ReplyHolder<T>(var value: T? = null)

@Composable
fun <T : Any> ReplySlot(target: T?, content: @Composable (T) -> Unit) {
    val holder = remember { ReplyHolder<T>() }
    if (target != null) holder.value = target
    AnimatedVisibility(
        visible = target != null,
        enter = expandVertically(tween(170)) + fadeIn(tween(170)),
        exit = shrinkVertically(tween(150)) + fadeOut(tween(110))
    ) {
        holder.value?.let { shown -> Box(Modifier.padding(bottom = 8.dp)) { content(shown) } }
    }
}

suspend fun androidx.compose.ui.focus.FocusRequester.focusAfterPopup() {
    androidx.compose.runtime.withFrameNanos { }
    androidx.compose.runtime.withFrameNanos { }
    runCatching { requestFocus() }
}

@Composable
fun ReplyBanner(title: String, text: String, color: Color, sticker: String?, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(color.copy(alpha = 0.12f)).height(androidx.compose.foundation.layout.IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(color))
        Column(Modifier.weight(1f).padding(start = 10.dp, top = 6.dp, bottom = 6.dp)) {
            Text(title, color = color, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(text, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        sticker?.let { StickerImage(it, Modifier.padding(vertical = 4.dp).size(36.dp), px = 120) }
        IconButton(onClose, Modifier.size(36.dp)) { Icon(Ic.Close, "Batal membalas", tint = Muted, modifier = Modifier.size(16.dp)) }
    }
}

@Composable
private fun ChatComposer(modifier: Modifier = Modifier, onGive: (() -> Unit)? = null) {
    var text by rememberSaveable { mutableStateOf("") }
    // nama yang dipilih dari daftar saran -> id akun
    val picked = remember { mutableStateMapOf<String, Long>() }
    Column(modifier) {
        if (Auth.isGuest) {
            GuestBar("Masuk untuk ikut ngobrol")
            return@Column
        }
        val mutedUntil = Auth.user?.mutedUntil ?: 0L
        val muted = mutedUntil > System.currentTimeMillis()
        if (muted) Text("Kamu dibisukan ${muteUntilText(mutedUntil)} dan tidak bisa mengirim pesan.", color = Color(0xFFFFB86B), fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
        ChatState.sendError?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp)) }
        val focus = remember { androidx.compose.ui.focus.FocusRequester() }
        val target = ChatState.replying
        LaunchedEffect(target?.id) { if (target != null) focus.focusAfterPopup() }
        ReplySlot(target) { t ->
            val tc = chatNameColor(t.user.id)
            ReplyBanner(
                if (Auth.user?.id == t.user.id) "Membalas dirimu" else "Membalas ${t.user.name}",
                chatPreview(t), tc, t.sticker, { ChatState.replying = null }
            )
        }
        val keyboard = LocalSoftwareKeyboardController.current
        val focusManager = LocalFocusManager.current
        val draft = ChatState.draftSticker
        val comic = ChatState.draftComic
        var picking by remember { mutableStateOf(false) }
        val draftContent: (@Composable () -> Unit)? = if (draft == null && comic == null) null else ({
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                comic?.let { ComicDraft(it) { ChatState.draftComic = null } }
                draft?.let { StickerDraft(it) { ChatState.draftSticker = null } }
            }
        })
        if (picking) ComicPicker({ ChatState.draftComic = it; picking = false }) { picking = false }
        val maxLen = CHAT_MAX_LEN - (comic?.let { comicTag(it).length + 1 } ?: 0) - picked.size * 16
        // Ketik "@" untuk menandai orang yang pesannya ada di chat.
        val tail = MENTION_TAIL.find(text)
        val suggestions = if (tail == null) emptyList() else ChatState.rows.asReversed().map { it.user }
            .filter { it.id > 0 && it.id != Auth.user?.id && it.name.startsWith(tail.groupValues[1], ignoreCase = true) }
            .distinctBy { it.id }.take(5)
        if (suggestions.isNotEmpty()) Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF2C2C2E))) {
            suggestions.forEach { u ->
                Row(Modifier.fillMaxWidth().clickable {
                    val clean = u.name.replace(TAG_UNSAFE, "").take(40)
                    picked[clean] = u.id
                    val at = text.lastIndexOf('@')
                    if (at >= 0) text = text.substring(0, at) + "@" + clean + " "
                }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(u.id, u.username, u.avatarV, 30.dp)
                    Text(u.name, color = TextMain, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp))
                }
            }
        }
        val emoji = remember { EmojiTarget() }
        ComposerBar(text, { text = it }, "Tulis pesan…", maxLen, !muted, focus,
            emoji = emoji,
            attachment = draftContent,
            onSticker = {
                if (ChatState.pickerOpen) { ChatState.pickerOpen = false; runCatching { focus.requestFocus() } }
                else { keyboard?.hide(); focusManager.clearFocus(); ChatState.pickerOpen = true }
            },
            stickerActive = ChatState.pickerOpen,
            onGive = onGive,
            onComic = { keyboard?.hide(); focusManager.clearFocus(); ChatState.pickerOpen = false; picking = true },
            onFocused = { if (it) ChatState.pickerOpen = false }
        ) {
            var t = text
            // nama terpanjang dulu supaya "@Al" tidak memotong "@Alip"
            picked.entries.sortedByDescending { it.key.length }.forEach { (name, id) ->
                t = Regex("@" + Regex.escape(name) + "(?![\\p{L}\\p{N}_])").replace(t) { "@[$name|$id]" }
            }
            text = ""
            ChatState.send(t) { failed -> if (text.isBlank()) text = plainTags(failed) }
        }
        if (ChatState.pickerOpen) MediaPanel(emoji, draft?.id, { ChatState.draftSticker = it }, Modifier.padding(top = 8.dp))
    }
}

private fun clock(ms: Long): String {
    if (ms <= 0) return ""
    val f = java.text.SimpleDateFormat("HH.mm", Lang.locale)
    val d = java.util.Date(ms)
    val sameDay = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).let { it.format(d) == it.format(java.util.Date()) }
    return if (sameDay) f.format(d) else java.text.SimpleDateFormat("d MMM HH.mm", Lang.locale).format(d)
}

val ChatTop = Color(0xFF000000)

private val URL_RE = Regex("""(?i)\b((?:https?://|www\.)[^\s<>"]+)""")
private val LINK_COLOR = Color(0xFF6CB6FF)

/** Tag orang lain: ketik "@" lalu pilih dari saran. */
private const val MENTION_TAG = "mention"
private val MENTION_TAIL = Regex("""(?:^|\s)@([^@\n]{0,20})$""")
private val TAG_UNSAFE = Regex("""[\[\]|\n]""")
private val MENTION_COLOR = Color(0xFF58B0EA)
private val MENTION_PILL = Color(0x3858B0EA)
private val MENTION_INPUT_RE = Regex("(?!)") // mention dimatikan: tidak ada username
/** Warnai @tag jadi biru langsung di kolom ketik (posisi karakter tidak berubah, jadi kursor aman). */
private val MentionTransformation = androidx.compose.ui.text.input.VisualTransformation { t ->
    val raw = t.text
    if (raw.indexOf('@') < 0) androidx.compose.ui.text.input.TransformedText(t, androidx.compose.ui.text.input.OffsetMapping.Identity)
    else androidx.compose.ui.text.input.TransformedText(
        buildAnnotatedString {
            append(raw)
            for (m in MENTION_INPUT_RE.findAll(raw)) addStyle(SpanStyle(color = MENTION_COLOR), m.range.first, m.range.last + 1)
        },
        androidx.compose.ui.text.input.OffsetMapping.Identity
    )
}

private class TextSpan(val s: Int, val e: Int, val url: String?, val tag: String = "")

/** Teks isi pesan. Ketukan pada @tag ditangani sendiri, bukan lewat LinkAnnotation, supaya tidak muncul sorotan kotak. */
@Composable
private fun ChatText(text: String, color: Color, onHold: () -> Unit, modifier: Modifier = Modifier) {
    val body = linkified(text)
    val hold by rememberUpdatedState(onHold)
    var layout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
    val tags = remember(body) { body.getStringAnnotations(MENTION_TAG, 0, body.length) }
    val tap = if (tags.isEmpty()) Modifier else Modifier.pointerInput(body) {
        detectTapGestures(onLongPress = { hold() }) { pos ->
            val l = layout ?: return@detectTapGestures
            tags.firstOrNull { t -> (t.start until t.end).any { l.getBoundingBox(it).contains(pos) } }?.let { openMention(it.item) }
        }
    }
    // Tag akunmu sendiri diberi latar pil biru seperti di WhatsApp; tag orang lain cukup teks biru.
    val me = Auth.user?.id
    val mine = remember(tags, me) { tags.filter { it.item.substringBefore('|').toLongOrNull() == me } }
    val pill = if (mine.isEmpty()) Modifier else Modifier.drawBehind {
        val l = layout ?: return@drawBehind
        val side = 5.dp.toPx()
        for (t in mine) {
            if (t.end > l.layoutInput.text.length) continue
            // Satu pil per baris, jaga-jaga kalau tag terpotong ke baris berikutnya.
            for ((line, chars) in (t.start until t.end).groupBy { l.getLineForOffset(it) }) {
                val left = l.getBoundingBox(chars.first()).left - side
                val right = l.getBoundingBox(chars.last()).right + side
                val top = l.getLineTop(line)
                val height = l.getLineBottom(line) - top
                drawRoundRect(MENTION_PILL, Offset(left, top), Size(right - left, height), CornerRadius(height / 2f))
            }
        }
    }
    val (shown, inline) = emojify(body)
    val jumbo = remember(text) { isJumboEmoji(text) }
    androidx.compose.material3.Text(shown, color = color, fontSize = if (jumbo) 32.sp else 13.5.sp, lineHeight = if (jumbo) 42.sp else 18.sp, inlineContent = inline, onTextLayout = { layout = it }, modifier = modifier.then(pill).then(tap))
}

/** Ketuk @tag: tampilkan pop up profil. [tag] = "id|nama". */
private fun openMention(tag: String) {
    val id = tag.substringBefore('|').toLongOrNull() ?: return
    val name = tag.substringAfter('|')
    UserPreview.show(ChatState.rows.asReversed().map { it.user }.firstOrNull { it.id == id } ?: CommentUser(id = id, username = name, displayName = name))
}

/** Ubah URL jadi tautan yang bisa diketuk dan warnai @mention. Tanda baca di ujung URL tidak ikut. */
@Composable
private fun linkified(raw: String): AnnotatedString {
    val uri = LocalUriHandler.current
    return remember(raw) {
        val tags = ArrayList<TextSpan>()
        val shown = StringBuilder()
        var from = 0
        for (m in TAG_RE.findAll(raw)) {
            shown.append(raw, from, m.range.first)
            val start = shown.length
            shown.append('@').append(m.groupValues[1])
            tags += TextSpan(start, shown.length, null, m.groupValues[2] + "|" + m.groupValues[1])
            from = m.range.last + 1
        }
        shown.append(raw.substring(from))
        val text = shown.toString()
        val spans = ArrayList<TextSpan>(tags)
        for (m in URL_RE.findAll(text)) {
            var link = m.value
            while (link.isNotEmpty() && link.last() in ".,;:!?)]}'\"") link = link.dropLast(1)
            if (link.length < 4) continue
            val st = m.range.first
            if (tags.none { st < it.e && st + link.length > it.s }) spans += TextSpan(st, st + link.length, if (link.startsWith("www.", true)) "https://$link" else link)
        }
        if (spans.isEmpty()) return@remember AnnotatedString(text)
        spans.sortBy { it.s }
        buildAnnotatedString {
            var last = 0
            for (sp in spans) {
                append(text.substring(last, sp.s))
                val part = text.substring(sp.s, sp.e)
                if (sp.url != null) {
                    val url = sp.url
                    withLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = LINK_COLOR, textDecoration = TextDecoration.Underline))) { runCatching { uri.openUri(url) } }) { append(part) }
                } else {
                    pushStringAnnotation(MENTION_TAG, sp.tag)
                    withStyle(SpanStyle(color = MENTION_COLOR)) { append(part) }
                    pop()
                }
                last = sp.e
            }
            append(text.substring(last))
        }
    }
}

@Composable
private fun ComposerIcon(icon: ImageVector, onClick: () -> Unit, active: Boolean = false) =
    Icon(icon, null, tint = if (icon === Ic.Give) Color.Unspecified else if (active) Color.White else Color(0xFF8E8E93),
        modifier = Modifier.size(40.dp).clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = onClick).padding(8.dp))

/** Kolom tulis ala komentar YouTube: ringkas (foto + pil + ikon stiker) saat idle, melebar dengan ikon stiker dan tombol kirim saat diketuk. Dipakai chat publik dan komentar. */
@Composable
fun ComposerBar(
    text: String, onText: (String) -> Unit, hint: String, maxLen: Int, enabled: Boolean, focus: androidx.compose.ui.focus.FocusRequester,
    /** Lampiran (mis. pratinjau stiker) di bawah teks, di dalam pil; null = tanpa lampiran. */
    attachment: (@Composable () -> Unit)? = null,
    /** Aksi ikon stiker; null = "Segera hadir". */
    onSticker: (() -> Unit)? = null, stickerActive: Boolean = false, onFocused: (Boolean) -> Unit = {},
    /** Ikon bagi-bagi Coins di samping ikon stiker; null = tidak ditampilkan (mis. kolom komentar). */
    onGive: (() -> Unit)? = null,
    onComic: (() -> Unit)? = null,
    /** true: ikon stiker menempati posisi foto profil (chat pribadi). */
    stickerAsAvatar: Boolean = false,
    /** Tujuan emoji dari picker; disisipkan di posisi kursor. */
    emoji: EmojiTarget? = null,
    onSend: () -> Unit
) {
    val tick = rememberTick()
    val ctx = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    // Keyboard tertutup (mis. lewat Back) -> lepas fokus supaya kolom tulis otomatis kembali ringkas.
    val focusManager = LocalFocusManager.current
    val imeVisible = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
    var imeWasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible) {
        if (imeWasVisible && !imeVisible && focused) focusManager.clearFocus()
        imeWasVisible = imeVisible
    }
    // imeVisible baru false setelah animasi tutup keyboard SELESAI, jadi kolom mengecil telat. Pantau tinggi keyboard per frame:
    // begitu mulai turun (bukan sekadar ganti layout), lepas fokus saat itu juga supaya kolom ikut mengecil bersamaan.
    val imeInsets = WindowInsets.ime
    val density = androidx.compose.ui.platform.LocalDensity.current
    val focusedNow by rememberUpdatedState(focused)
    LaunchedEffect(Unit) {
        val minDrop = with(density) { 24.dp.roundToPx() }
        var peak = 0
        snapshotFlow { imeInsets.getBottom(density) }.collect { b ->
            if (b > peak) peak = b
            if (b == 0) peak = 0
            else if (focusedNow && peak - b > maxOf(minDrop, peak / 5)) { focusManager.clearFocus(); peak = b }
        }
    }
    // Teks dipegang sebagai TextFieldValue supaya kursor bisa dikontrol: saat teks berubah dari luar (mis. memilih saran @tag),
    // kursor dipindah ke AKHIR teks (ala WhatsApp: "@tag |"), bukan tertinggal di posisi lama.
    var tfv by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(text, androidx.compose.ui.text.TextRange(text.length))) }
    if (tfv.text != text) tfv = androidx.compose.ui.text.input.TextFieldValue(text, androidx.compose.ui.text.TextRange(text.length))
    SideEffect {
        emoji?.insert = { e ->
            val from = tfv.selection.min
            val next = tfv.text.replaceRange(from, tfv.selection.max, e)
            if (enabled && next.length <= maxLen) {
                tfv = androidx.compose.ui.text.input.TextFieldValue(next, androidx.compose.ui.text.TextRange(from + e.length))
                onText(next)
            }
        }
    }
    val hasAttachment = attachment != null
    val open = focused || text.isNotEmpty() || hasAttachment || stickerActive
    val me = Auth.user
    val soon = { toast(ctx, "Segera hadir") }
    val ready = (text.isNotBlank() || hasAttachment) && enabled
    val stickerClick = onSticker ?: soon
    // Avatar digambar di Box luar, bukan di dalam Column ber-animateContentSize: animateContentSize memotong semua yang keluar dari
    // batasnya, sehingga ornamen bingkai (menjorok ~9.dp ke atas & kiri) terpotong. Di sini Spacer menahan tempatnya.
    Box(Modifier.fillMaxWidth()) {
    if (stickerAsAvatar) Box(Modifier.padding(top = 4.dp).size(40.dp), Alignment.Center) { ComposerIcon(Ic.Sticker, stickerClick, stickerActive) }
    else FramedAvatar(me?.id ?: 0L, me?.username.orEmpty(), me?.avatarV ?: 0, 40.dp, me?.frame.orEmpty(), Modifier.padding(top = 4.dp))
    Column(Modifier.fillMaxWidth().animateContentSize(tween(170))) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Spacer(Modifier.width(40.dp))
            Column(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF3A3A3C)).padding(start = 16.dp, end = if (open) 16.dp else 6.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    BasicTextField(tfv, { if (it.text.length <= maxLen) { tfv = it; onText(it.text) } }, Modifier.weight(1f).padding(vertical = 14.dp).focusRequester(focus).onFocusChanged { focused = it.isFocused; onFocused(it.isFocused) },
                        enabled = enabled, maxLines = 6, textStyle = TextStyle(color = TextMain, fontFamily = Poppins, fontSize = 15.sp, lineHeight = 20.sp), cursorBrush = SolidColor(Color.White),
                        visualTransformation = MentionTransformation,
                        decorationBox = { inner -> Box { if (text.isEmpty()) Text(hint, color = Muted, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 1); inner() } })
                    if (!open) Row(Modifier.height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (onGive != null) ComposerIcon(Ic.Give, onGive)
                        if (onComic != null) ComposerIcon(Ic.Bookmark, onComic)
                        if (!stickerAsAvatar) ComposerIcon(Ic.Sticker, stickerClick)
                    }
                }
                if (attachment != null) Box(Modifier.padding(bottom = 12.dp)) { attachment() }
            }
            if (stickerAsAvatar) Box(Modifier.align(Alignment.Bottom).pressScale(0.82f).size(48.dp).clip(CircleShape).clickable(enabled = ready) { tick(); onSend() }, Alignment.Center) {
                Icon(Ic.Send, "Kirim", tint = if (ready) Color.White else Muted, modifier = Modifier.size(26.dp))
            }
        }
        if (open && !stickerAsAvatar) Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (!stickerAsAvatar) ComposerIcon(Ic.Sticker, stickerClick, stickerActive)
            if (onGive != null) ComposerIcon(Ic.Give, onGive)
            if (onComic != null) ComposerIcon(Ic.Bookmark, onComic)
            Spacer(Modifier.weight(1f))
            Box(Modifier.pressScale(0.86f).width(72.dp).height(40.dp).clip(CircleShape).background(if (ready) Color.White else Color(0xFF2C2C2E)).clickable(enabled = ready) { tick(); onSend() }, Alignment.Center) {
                Icon(Ic.ArrowUp, "Kirim", tint = if (ready) Color.Black else Color(0xFF707070), modifier = Modifier.size(22.dp))
            }
        }
    }
    }
}

/**
 * Gulir ke pesan [index] lalu taruh di tengah layar dalam SATU gerakan beruntun.
 * animateScrollToItem + animateScrollBy lama berhenti sebentar di antara dua tahap dan melompat saat ukuran item yang belum
 * terukur ternyata beda dari perkiraan, itu yang terlihat sebagai kedipan. Di sini kecepatan naik perlahan, begitu pesan tujuan
 * terlihat sisa jaraknya diselesaikan pegas yang MELANJUTKAN kecepatan terakhir, jadi tidak ada berhenti ataupun lompatan.
 */
private suspend fun androidx.compose.foundation.lazy.LazyListState.smoothScrollToCenter(index: Int, onReached: () -> Unit = {}) {
    fun target() = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    scroll {
        var v = 0f
        var dir = if (index > firstVisibleItemIndex) 1f else -1f
        if (target() == null) {
            var last = androidx.compose.runtime.withFrameNanos { it }
            var guard = 0
            while (target() == null && guard++ < 3000) {
                val now = androidx.compose.runtime.withFrameNanos { it }
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f); last = now
                v = (v + 80000f * dt).coerceAtMost(22000f)
                val used = scrollBy(dir * v * dt)
                if (used == 0f && dt > 0f) break // sudah mentok di ujung daftar
            }
        }
        val t = target() ?: return@scroll
        onReached()
        val li = layoutInfo
        val delta = (t.offset + t.size / 2f) - (li.viewportStartOffset + li.viewportEndOffset) / 2f
        if (kotlin.math.abs(delta) > 1f) {
            if (v > 0f && kotlin.math.sign(delta) != dir) v = 0f // sudah kebablasan: jangan lanjutkan arah lama
            var prev = 0f
            androidx.compose.animation.core.animate(
                0f, delta, initialVelocity = dir * v,
                animationSpec = spring(dampingRatio = 1f, stiffness = 650f)
            ) { value, _ -> scrollBy(value - prev); prev = value }
        }
    }
}

/** Ikon Chat Global: dua balon obrolan bertumpuk (grid 24x24). */
@Composable
internal fun GlobalChatIcon(color: Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val k = size.minDimension / 24f
        fun box(l: Float, t: Float, r: Float, b: Float, rad: Float) = Path().apply { addRoundRect(RoundRect(l * k, t * k, r * k, b * k, CornerRadius(rad * k))) }
        fun tail(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) = Path().apply { moveTo(x1 * k, y1 * k); lineTo(x2 * k, y2 * k); lineTo(x3 * k, y3 * k); close() }
        // Balon belakang (isi transparan), dipotong di sekitar balon depan supaya ada celah.
        val back = Path.combine(androidx.compose.ui.graphics.PathOperation.Union, box(8f, 2.5f, 22.5f, 14.5f, 5f), tail(19.5f, 12f, 19.5f, 18f, 14f, 14f))
        clipPath(box(0.4f, 6.4f, 17.6f, 20.6f, 6.6f), ClipOp.Difference) {
            drawPath(back, color.copy(alpha = color.alpha * 0.45f))
        }
        // Balon depan (isi penuh) dengan tiga titik berlubang.
        val front = box(2f, 8f, 16f, 19f, 5f).apply {
            fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
            listOf(5.8f, 9f, 12.2f).forEach { addOval(androidx.compose.ui.geometry.Rect(Offset(it * k, 13.5f * k), 1.1f * k)) }
        }
        drawPath(tail(4.5f, 17f, 4.5f, 22.3f, 10f, 18.5f), color)
        drawPath(front, color)
    }
}
