package id.koyami.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable

@Serializable data class DirectReply(val id: Long = 0, val mine: Boolean = false, val body: String = "", val sticker: String? = null)
@Serializable data class DirectMessage(val id: Long = 0, val mine: Boolean = false, val body: String = "", val at: Long = 0, val read: Boolean = false, val sticker: String? = null, val replyTo: DirectReply? = null)
@Serializable data class DirectRead(val readUpTo: Long = 0)
@Serializable data class DirectReq(val body: String, val stickerId: Long? = null, val replyTo: Long? = null)

/** Id teman yang chat pribadinya sedang terbuka (0 = tidak ada); dipakai agar notifikasi pesan tidak muncul untuk chat yang sedang dibaca. */
object DmState { @Volatile var openWith = 0L }

/**
 * Pemicu realtime: tiap push `dm` yang masuk (FCM, saat app terbuka maupun di latar) menaikkan [tick], dan chat yang sedang
 * terbuka langsung memuat pesan baru tanpa menunggu putaran berikutnya. Berbasis StateFlow supaya pemicu yang datang
 * ketika pemuatan sedang berjalan tidak hilang.
 */
/** Salinan pesan tiap chat (memori + disk, 60 pesan terakhir): chat yang pernah dibuka langsung tampil tanpa loading. */
object DmCache {
    private val mem = HashMap<String, List<DirectMessage>>()
    private val ser = kotlinx.serialization.builtins.ListSerializer(DirectMessage.serializer())
    private fun key(owner: Long, peer: Long) = "dm-$owner-$peer"
    fun get(owner: Long?, peer: Long): List<DirectMessage>? {
        val o = owner?.takeIf { it > 0 } ?: return null
        return mem[key(o, peer)] ?: runCatching { Net.readSnap(key(o, peer), ser) }.getOrNull()?.takeIf { it.isNotEmpty() }?.also { mem[key(o, peer)] = it }
    }
    fun put(owner: Long?, peer: Long, list: List<DirectMessage>) {
        val o = owner?.takeIf { it > 0 } ?: return
        val v = list.takeLast(60)
        mem[key(o, peer)] = v
        runCatching { Net.writeSnap(key(o, peer), ser, v) }
    }
    /** Pesan baru dari server (mis. yang baru dikirim) langsung masuk salinan, walau layar chat sudah ditutup. */
    fun add(owner: Long?, peer: Long, m: DirectMessage) {
        put(owner, peer, (get(owner, peer).orEmpty() + m).distinctBy { it.id }.sortedBy { it.id })
    }
    /** Logout: kosongkan salinan chat akun itu. */
    fun forget(owner: Long?, peers: Collection<Long>) {
        val o = owner?.takeIf { it > 0 } ?: return
        peers.forEach { p -> mem.remove(key(o, p)); runCatching { Net.writeSnap(key(o, p), ser, emptyList()) } }
    }
}

/**
 * Pesan yang sedang dikirim, disimpan di luar layar chat: bila chat ditutup lalu dibuka lagi sebelum server membalas,
 * pesan tetap tampil seketika (tidak ada jeda) dan hilang otomatis begitu pesan asli dari server tiba.
 */
class OutMsg(val owner: Long, val peer: Long, val msg: DirectMessage, val after: Long)
object DmOutbox {
    var items by mutableStateOf<List<OutMsg>>(emptyList()); private set
    private var seq = 0L
    fun nextId(): Long = -(++seq)
    fun add(o: OutMsg) { items = items + o }
    fun remove(id: Long) { items = items.filterNot { it.msg.id == id } }
}

object DmBus {
    val tick = kotlinx.coroutines.flow.MutableStateFlow(0L)
    fun notifyNew() { tick.value = tick.value + 1 }
    /** Pesan baru yang dikirim server lewat WebSocket (id teman, pesan): layar chat langsung menampilkannya tanpa request. */
    val incoming = kotlinx.coroutines.flow.MutableSharedFlow<Pair<Long, DirectMessage>>(extraBufferCapacity = 32)
    /** Temanmu membaca pesanmu (id teman, id pesan terakhir yang dibaca): centang biru langsung berubah. */
    val reads = kotlinx.coroutines.flow.MutableSharedFlow<Pair<Long, Long>>(extraBufferCapacity = 32)
}

val LocalOpenDm = staticCompositionLocalOf<(Long) -> Unit> { {} }
/** Buka halaman detail komik (dipakai kartu komik yang dibagikan di chat). */
val LocalOpenComic = staticCompositionLocalOf<(String) -> Unit> { {} }

class SharedComic(val id: String, val provider: String, val title: String, val cover: String, val caption: String)

/**
 * Komik yang dibagikan dikirim sebagai pesan biasa berisi satu tautan `koyami://komik?id=..&p=..&t=..&c=..` (baris pertama) dan
 * teks pendamping opsional di baris berikutnya, jadi server tidak perlu diubah. Cover (c) dibuang bila pesan terlalu panjang;
 * penerima lalu memakai cover dari cache aplikasi.
 */
private val ProfileLink = Regex("""https://koyami\.web\.id/u/(\d{1,15})""")

private class SharedProfile(val id: Long, val name: String, val note: String)

private fun splitProfile(body: String): SharedProfile? {
    val lines = body.lines()
    val i = lines.indexOfLast { ProfileLink.matches(it.trim()) }
    if (i < 0) return null
    val id = ProfileLink.matchEntire(lines[i].trim())?.groupValues?.get(1)?.toLongOrNull() ?: return null
    val label = lines.getOrNull(i - 1)?.takeIf { it.startsWith("Profil ") }
    val note = lines.filterIndexed { k, _ -> k != i && (label == null || k != i - 1) }.joinToString("\n").trim()
    return SharedProfile(id, label?.removePrefix("Profil ").orEmpty(), note)
}

object ComicShare {
    private const val MAX = 480
    private fun enc(v: String) = android.net.Uri.encode(v)
    private fun link(s: Series, title: String, withCover: Boolean) =
        "koyami://komik?id=${enc(s.id)}&p=${enc(s.provider)}&t=${enc(title)}" + if (withCover && s.cover.isNotBlank()) "&c=${enc(s.cover)}" else ""

    fun encode(s: Series, max: Int = MAX): String {
        var title = s.title.take(80)
        var out = link(s, title, true)
        if (out.length > max) out = link(s, title, false)
        while (out.length > max && title.length > 10) { title = title.dropLast(10); out = link(s, title, false) }
        return out
    }

    fun decode(body: String): SharedComic? {
        val first = body.lineSequence().firstOrNull()?.trim() ?: return null
        if (!first.startsWith("koyami://komik?")) return null
        val u = android.net.Uri.parse(first)
        val id = u.getQueryParameter("id")?.takeIf { it.isNotBlank() } ?: return null
        return SharedComic(id, u.getQueryParameter("p").orEmpty(), u.getQueryParameter("t").orEmpty(), u.getQueryParameter("c").orEmpty(), body.substringAfter('\n', "").trim())
    }
}

/** Teks pratinjau satu pesan untuk daftar teman. */
fun dmText(body: String, sticker: String?): String {
    ComicShare.decode(body)?.let { return "Komik: ${it.title.ifBlank { "tanpa judul" }}" }
    if (body.isBlank() && sticker != null) return "Stiker"
    splitProfile(body)?.let { return "Profil: ${it.name.ifBlank { "pengguna" }}" }
    return body.replace(DmWsRe, " ").trim()
}
private val DmWsRe = Regex("\\s+")
fun dmPreview(m: DirectMessage): String = dmText(m.body, m.sticker)

/** "hari ini 14.05", "kemarin 21.30", atau tanggal. */
fun seenText(ms: Long): String {
    val c = java.util.Calendar.getInstance().apply { timeInMillis = ms }
    val t = java.util.Calendar.getInstance()
    val days = (t.get(java.util.Calendar.YEAR) - c.get(java.util.Calendar.YEAR)) * 366 + t.get(java.util.Calendar.DAY_OF_YEAR) - c.get(java.util.Calendar.DAY_OF_YEAR)
    val loc = Lang.locale
    val hm = java.text.SimpleDateFormat("HH:mm", loc).format(java.util.Date(ms))
    return when { days <= 0 -> "hari ini $hm"; days == 1 -> "kemarin $hm"; else -> java.text.SimpleDateFormat("dd/MM/yy", loc).format(java.util.Date(ms)) + " $hm" }
}

/** Status teman di bawah namanya (seperti WhatsApp): Online (hijau), Terakhir dilihat …, atau Offline bila belum pernah tercatat. */
@Composable
private fun PeerStatus(userId: Long) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(userId) { while (true) { delay(20_000); now = System.currentTimeMillis(); FriendStore.refresh() } }
    val f = FriendStore.data?.friends?.firstOrNull { it.id == userId } ?: return
    if (f.seenHidden) return
    val on = f.online(now)
    Text(if (on) "Online" else if (f.lastSeen > 0) "Terakhir dilihat ${seenText(f.lastSeen)}" else "Offline",
        color = if (on) Color(0xFF58C98A) else Muted, fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
}

@Composable
private fun BlockedBar(userId: Long) =
    Column(Modifier.fillMaxWidth().background(CardBg).navigationBarsPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Kamu memblokir pengguna ini.", color = Muted, fontSize = 14.sp)
        TextButton({ FriendStore.unblock(userId) }) { Text("Buka blokir", color = TextMain) }
    }

@Composable
private fun ProfileCard(p: SharedProfile) {
    val open = LocalOpenUser.current
    var user by remember(p.id) { mutableStateOf(UserCache[p.id]) }
    LaunchedEffect(p.id) { if (user == null) try { user = Net.api.user(p.id).data.also(UserCache::put) } catch (e: CancellationException) { throw e } catch (_: Exception) {} }
    val u = user
    val name = u?.name ?: p.name.ifBlank { "Pengguna" }
    Row(Modifier.width(260.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF2B2B2B)).clickable { open(p.id) }.padding(horizontal = 12.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp), Alignment.Center) { FramedAvatar(p.id, name, u?.avatarV ?: 0, 44.dp, u?.let { shownFrame(it.frame, it.premium) }.orEmpty()) }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(name, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (u != null && u.memberNo > 0) Text("#${u.memberNo}", color = Muted, fontSize = 12.sp, maxLines = 1)
        }
        Text("View", color = Color.White, fontSize = 15.sp, modifier = Modifier.padding(start = 4.dp, end = 4.dp))
    }
}

@Composable
fun ComicCard(c: SharedComic, mine: Boolean, onMine: Color = OnAccent, modifier: Modifier = Modifier) {
    val open = LocalOpenComic.current
    val cover = c.cover.ifBlank { Net.previews[c.id]?.cover ?: Net.detailCache[c.id]?.cover.orEmpty() }
    val fg = if (mine) onMine else Color.White
    val shape = RoundedCornerShape(14.dp)
    val inner = RoundedCornerShape(10.dp)
    Row(modifier.width(250.dp).clip(shape).background(if (mine) Color(0x14000000) else Color(0x33000000))
        .border(1.dp, fg.copy(alpha = 0.08f), shape).clickable { open(c.id) }.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(72.dp, 108.dp).clip(inner).background(Color(0xFF2C2C2E))) {
            if (cover.isNotBlank()) Img(cover, c.provider, Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f).height(108.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text(c.title.ifBlank { "Komik" }, color = fg, fontSize = 14.sp, lineHeight = 19.sp,
                maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text("Ketuk untuk detail", color = fg.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1)
        }
    }
}

@Composable
fun DirectChatScreen(userId: Long, onBack: () -> Unit) {
    val me = Auth.user?.id
    val cached = remember(userId) { DmCache.get(me, userId) }
    // Buka dari daftar teman: pesan terbaru yang sudah diketahui app langsung tampil (tidak menunggu salinan / server).
    val seeded = remember(userId) {
        val last = FriendStore.data?.friends?.firstOrNull { it.id == userId }?.let { FriendStore.lastOf(it) }
        // Hanya bila salinan chat sudah ada: salinan 1 pesan tidak boleh tersimpan sebagai riwayat.
        if (cached != null && last != null && last.id > 0 && (cached.maxOfOrNull { it.id } ?: 0L) < last.id) (cached + last).distinctBy { it.id }.sortedBy { it.id } else cached
    }
    var items by remember(userId) { mutableStateOf<List<DirectMessage>?>(seeded) }
    val outbox = DmOutbox.items.filter { it.owner == (me ?: 0L) && it.peer == userId }
    val pending = outbox.map { it.msg }
    val pendingAfter = outbox.associate { it.msg.id to it.after }
    var error by remember(userId) { mutableStateOf<String?>(null) }
    var text by remember(userId) { mutableStateOf("") }
    var older by remember(userId) { mutableStateOf((cached?.size ?: 0) >= 50) }
    var loadingOlder by remember { mutableStateOf(false) }
    var cursor by remember(userId) { mutableLongStateOf(cached?.maxOfOrNull { it.id } ?: 0L) }
    // Pesan milikmu dengan id <= readUpTo sudah dibaca teman (centang ganda biru).
    var readUpTo by remember(userId) { mutableLongStateOf(cached?.filter { it.mine && it.read }?.maxOfOrNull { it.id } ?: 0L) }
    var draft by remember(userId) { mutableStateOf<Sticker?>(null) }
    var picker by remember(userId) { mutableStateOf(false) }
    var toDelete by remember(userId) { mutableStateOf<DirectMessage?>(null) }
    var replying by remember(userId) { mutableStateOf<DirectMessage?>(null) }
    var flashId by remember(userId) { mutableLongStateOf(0L) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(replying?.id) { if (replying != null) focus.focusAfterPopup() }
    val focusManager = LocalFocusManager.current
    val ctx = LocalContext.current
    var peer by remember(userId) { mutableStateOf(UserCache[userId]) }
    LaunchedEffect(userId) { if (peer == null) try { peer = Net.api.user(userId).data.also(UserCache::put) } catch (e: CancellationException) { throw e } catch (_: Exception) {} }
    LaunchedEffect(Unit) { FriendPrefs.init(ctx.applicationContext, Auth.user?.id) }
    LaunchedEffect(userId) { Updates.clearDirectMessage(ctx, userId); FriendStore.clearUnread(userId) }
    DisposableEffect(userId) { DmState.openWith = userId; onDispose { if (DmState.openWith == userId) DmState.openWith = 0L } }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    fun merge(new: List<DirectMessage>) { items = (items.orEmpty() + new).distinctBy { it.id }.sortedBy { it.id } }

    // Realtime tanpa HTTP: isi pesan & posisi baca dikirim server lewat WebSocket. Kursor sengaja tidak dimajukan di sini,
    // supaya muat-ulang berikutnya (yang menandai pesan sebagai dibaca di server) tetap mengambilnya.
    LaunchedEffect(userId) {
        DmBus.incoming.collect { (from, m) -> if (from == userId && items != null) { merge(listOf(m)); Updates.clearDirectMessage(ctx, userId); FriendStore.clearUnread(userId); if (Fg.on) DmSocket.sendRead(from, m.id) } }
    }
    LaunchedEffect(userId) {
        DmBus.reads.collect { (from, upTo) -> if (from == userId && upTo > readUpTo) readUpTo = upTo }
    }
    LaunchedEffect(userId) {
        var tick = 0
        while (true) {
            val seen = DmBus.tick.value
            if (Fg.started > 0) try {
                // Cocokkan 50 pesan terbaru dengan server: pesan yang dihapus temanmu ikut hilang dari layar. Dipicu event hapus/baca
                // dari WebSocket (sebelum ambil pesan baru) atau tiap ±10 dtk (SESUDAH ambil pesan baru, supaya pesan terbaru tidak tertahan).
                suspend fun reconcile() {
                    val latest = Net.api.directMessages(userId).data
                    if (latest.isNotEmpty()) {
                        val ids = latest.map { it.id }.toSet(); val floor = ids.min()
                        items = items?.filter { it.id < floor || it.id in ids }
                    }
                }
                val forced = DmSocket.resync.getAndSet(false)
                val periodic = tick++ % 5 == 0
                if (items != null && forced) reconcile()
                val first = items == null || cursor == 0L
                val new = Net.api.directMessages(userId, after = cursor).data
                // Salinan lama terlalu jauh tertinggal (>= 50 pesan baru): pakai muatan server saja supaya tidak ada celah.
                if (!first && new.size >= 50) items = new else merge(new)
                new.lastOrNull()?.let { cursor = it.id }
                if (first || new.size >= 50) older = new.size >= 50
                items?.filter { it.mine && it.read }?.maxOfOrNull { it.id }?.let { if (it > readUpTo) readUpTo = it }
                // Hanya bila masih ada pesanmu yang belum bertanda dibaca: tanya server sampai id mana temanmu sudah membaca.
                if (items.orEmpty().any { it.mine && it.id > readUpTo }) Net.api.directRead(userId).data.readUpTo.let { if (it > readUpTo) readUpTo = it }
                error = null
                if (items != null && periodic && !forced) reconcile()
                if (new.isNotEmpty()) { Updates.clearDirectMessage(ctx, userId); FriendStore.clearUnread(userId) } // dibaca di app: notifikasinya ikut hilang
            } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.friendly() }
            // Realtime: bangun seketika saat push pesan baru tiba; tanpa push tetap cek tiap 2 dtk.
            withTimeoutOrNull(if (DmSocket.up) 15_000L else 1500L) { DmBus.tick.first { it != seen } }
        }
    }
    LaunchedEffect(items?.lastOrNull()?.id, pending.size) { if (!items.isNullOrEmpty() || pending.isNotEmpty()) list.scrollToItem(0) }
    LaunchedEffect(items) { val l = items; if (!l.isNullOrEmpty()) { delay(500); DmCache.put(me, userId, l.map { it.copy(read = it.read || (it.mine && it.id <= readUpTo)) }) } }
    // Pesan terakhir (dan status dibacanya) langsung tampil di daftar teman tanpa menunggu muat ulang.
    LaunchedEffect(items?.lastOrNull()?.id, readUpTo) {
        items?.lastOrNull()?.let { FriendStore.setLast(userId, it.copy(read = it.read || (it.mine && it.id <= readUpTo))) }
    }

    fun send() {
        val body = text.trim()
        val sticker = draft
        if (body.isEmpty() && sticker == null) return
        val target = replying
        val after = items?.maxOfOrNull { it.id } ?: 0L
        // Tampil seketika (tanpa loading): pesan sementara muncul di layar, dikirim di latar, lalu diganti pesan server.
        val temp = DirectMessage(DmOutbox.nextId(), true, body, System.currentTimeMillis(), false, sticker?.url,
            target?.let { DirectReply(it.id, it.mine, it.body, it.sticker) })
        DmOutbox.add(OutMsg(me ?: 0L, userId, temp, after))
        text = ""; draft = null; picker = false; replying = null
        FriendStore.setLast(userId, temp)
        kotlinx.coroutines.MainScope().launch {
            try {
                val sent = Net.api.sendDirect(userId, DirectReq(body, sticker?.id, target?.id?.takeIf { it > 0 })).data
                FriendStore.setLast(userId, sent)
                DmCache.add(me, userId, sent)
                merge(listOf(sent)); DmBus.notifyNew()
            }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                // Gagal: pesan sementara dibuang dan isinya dikembalikan ke kolom ketik supaya bisa dikirim ulang.
                if (text.isEmpty() && draft == null) { text = body; draft = sticker; if (target != null && !(e is retrofit2.HttpException && e.code() == 404)) replying = target }
                Popups.info("Gagal mengirim", e.friendly())
                FriendStore.refresh()
            }
            finally { DmOutbox.remove(temp.id) }
        }
    }
    fun deleteMsg(m: DirectMessage) {
        items = items?.filterNot { it.id == m.id }
        kotlinx.coroutines.MainScope().launch {
            try { Net.api.deleteDirect(userId, m.id) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (!(e is retrofit2.HttpException && e.code() == 404)) {
                    merge(listOf(m))
                    Popups.info("Gagal menghapus", e.friendly())
                }
            }
            FriendStore.refresh()
        }
    }
    fun loadOlder() {
        val firstId = items?.firstOrNull()?.id ?: return
        loadingOlder = true
        scope.launch {
            try { val p = Net.api.directMessages(userId, before = firstId).data; merge(p); older = p.size >= 50 }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { Popups.info("Gagal memuat", e.friendly()) }
            finally { loadingOlder = false }
        }
    }

    Column(Modifier.fillMaxSize().background(Bg)) {
        // Bilah atas: kembali, foto profil teman (ketuk = buka profilnya), lalu nama.
        val openUser = LocalOpenUser.current
        Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Ic.Left, "Kembali", tint = TextMain) }
            Avatar(userId, peer?.username.orEmpty(), peer?.avatarV ?: 0, 38.dp, Modifier.clickable { openUser(userId) })
            Column(Modifier.padding(start = 12.dp, end = 4.dp).weight(1f), verticalArrangement = Arrangement.Center) {
                Text(peer?.name ?: "Chat", color = TextMain, fontSize = 18.sp, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                PeerStatus(userId)
            }
            // Senyapkan chat ini: tidak ada notifikasi HP dari teman ini (pesan tetap masuk).
            val muted = userId in FriendPrefs.muted
            IconButton({
                FriendPrefs.toggleMute(userId)
                toast(ctx, if (userId in FriendPrefs.muted) "Chat disenyapkan, tanpa notifikasi" else "Notifikasi chat diaktifkan")
            }) { Icon(if (muted) Ic.BellOff else Ic.Bell, if (muted) "Aktifkan notifikasi" else "Senyapkan", tint = TextMain) }
        }
        HorizontalDivider(color = Line)
        val data = items ?: if (pending.isNotEmpty()) emptyList() else null
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            when {
                data == null && error != null -> Text(error!!, color = Muted, fontSize = 14.sp, modifier = Modifier.padding(32.dp))
                data == null -> Unit
                data.isEmpty() && pending.isEmpty() -> Text("Belum ada pesan.", color = Muted, fontSize = 14.sp)
                else -> {
                    val shown = remember(data, pending) {
                        // Pesan sementara disembunyikan begitu salinan dari server sudah tiba (poll bisa lebih cepat dari balasan kirim).
                        val waiting = pending.filter { p -> val a = pendingAfter[p.id] ?: 0L; data.none { it.mine && it.id > a && it.body == p.body && it.sticker == p.sticker } }
                        (data + waiting).asReversed()
                    }
                    val canReply = userId !in FriendStore.blocked
                    val jump: (Long) -> Unit = { id ->
                        val i = shown.indexOfFirst { it.id == id }
                        if (i < 0) toast(ctx, "Pesan sudah tidak ada")
                        else scope.launch { list.animateScrollToItem(i); flashId = id; delay(1300); if (flashId == id) flashId = 0L }
                    }
                    LazyColumn(Modifier.fillMaxSize(), list, reverseLayout = true, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(shown, key = { _, m -> m.id }) { i, m ->
                        // pesan pertama dalam kelompok = pesan di bawahnya (lebih lama, daftar terbalik) dari pengirim berbeda; hanya dipakai gaya Flick
                        val head = shown.getOrNull(i + 1)?.mine != m.mine
                        Box(Modifier.fillMaxWidth().animateItem(fadeInSpec = null, fadeOutSpec = null)) {
                        Bubble(m, m.id > 0 && m.mine && (m.read || m.id <= readUpTo), canReply, flashId == m.id, peerId = userId, peerName = peer?.name.orEmpty(), head = head, onReply = { replying = m }, onJump = jump) { if (m.id > 0) toDelete = m }
                        }
                    }
                    if (older) item("older") {
                        Box(Modifier.fillMaxWidth(), Alignment.Center) { TextButton(::loadOlder, enabled = !loadingOlder) { Text(if (loadingOlder) "Memuat..." else "Pesan sebelumnya", color = Muted) } }
                    }
                    }
                }
            }
        }
        toDelete?.let { m ->
            KoPopup("Hapus pesan?", { toDelete = null }, "Pesan ini akan dihapus untukmu dan temanmu.", "Hapus", "Batal", danger = true, onConfirm = { toDelete = null; deleteMsg(m) })
        }
        if (userId in FriendStore.blocked) BlockedBar(userId) else Column(Modifier.fillMaxWidth().background(CardBg).imePadding().padding(horizontal = 12.dp, vertical = 10.dp)) {
            ReplySlot(replying) { r ->
                val c = if (r.mine) ChatOwnColor else chatNameColor(userId)
                ReplyBanner(if (r.mine) "Membalas dirimu" else "Membalas ${peer?.name ?: "teman"}", dmPreview(r), c, r.sticker, { replying = null })
            }
            // Kolom tulis sama dengan chat publik; posisi foto profil diisi ikon stiker.
            val draftContent: (@Composable () -> Unit)? = draft?.let { s -> { StickerDraft(s) { draft = null } } }
            val emoji = remember { EmojiTarget() }
            ComposerBar(text, { text = it.take(500) }, "Tulis pesan", 500, true, focus,
                attachment = draftContent,
                onSticker = {
                    if (picker) { picker = false; runCatching { focus.requestFocus() } }
                    else { focusManager.clearFocus(); picker = true }
                },
                stickerActive = picker,
                onFocused = { if (it) picker = false },
                stickerAsAvatar = true,
                emoji = emoji,
                onSend = { send() }
            )
            if (picker) MediaPanel(emoji, draft?.id, { draft = it }, Modifier.padding(top = 8.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(m: DirectMessage, seen: Boolean, canReply: Boolean, flash: Boolean, peerId: Long, peerName: String, head: Boolean = false, onReply: () -> Unit, onJump: (Long) -> Unit, onDelete: () -> Unit) =
    SwipeReplyRow(canReply, m.id, onReply, Modifier.fillMaxWidth(), if (m.mine) Alignment.End else Alignment.Start) {
        val profile = remember(m.body) { splitProfile(m.body) }
        val stickerOnly = (m.sticker != null && m.body.isBlank()) || (profile != null && profile.note.isBlank() && m.replyTo == null && m.sticker == null)
        var menu by remember(m.id) { mutableStateOf(false) }
        val clip = LocalClipboardManager.current
        val ctx = LocalContext.current
        val copyable = m.body.isNotBlank() && ComicShare.decode(m.body) == null
        val custom = if (m.mine && Auth.user?.premium == true) ChatColor.custom else null // warna bubble pilihan sendiri (Profil > Chat)
        val onMine = if (custom != null) ChatColor.fg(custom) else Color(0xFFF2F2F7)
        val base = if (m.mine) (custom ?: Color(0xFF3A3A3C)) else Color(0xFF262628)
        val flashMine = if (custom != null) androidx.compose.ui.graphics.lerp(custom, Color.Black, 0.25f) else Color(0xFF545458)
        val bg by animateColorAsState(if (flash) (if (m.mine) flashMine else Color(0xFF414141)) else base, tween(300), label = "dmflash")
        val buzzCtx = androidx.compose.ui.platform.LocalContext.current
        Column(Modifier.widthIn(max = 280.dp).then(if (m.replyTo != null) Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Max) else Modifier).clip(if (stickerOnly) RoundedCornerShape(16.dp) else ChatShape.shape(m.mine, head && ChatShape.style == BubbleStyle.TopTail)).combinedClickable(onClick = {}, onLongClick = { buzz(buzzCtx); menu = true }).then(if (stickerOnly) Modifier else Modifier.background(bg)).padding(start = (if (stickerOnly) 4.dp else 12.dp) + (if (m.mine || stickerOnly) 0.dp else ChatShape.tailSide()), end = (if (stickerOnly) 4.dp else 12.dp) + (if (m.mine && !stickerOnly) ChatShape.tailSide() else 0.dp), top = if (stickerOnly) 2.dp else 8.dp, bottom = if (stickerOnly) 2.dp else 8.dp), horizontalAlignment = Alignment.End) {
            KoMenu(menu, { menu = false }) {
                if (canReply) KoMenuItem("Balas", Ic.Reply) { menu = false; onReply() }
                if (copyable) KoMenuItem("Salin", Ic.Copy) {
                    menu = false
                    clip.setText(AnnotatedString(m.body))
                    toast(ctx, "Pesan disalin")
                }
                if (m.mine) {
                    if (canReply || copyable) KoMenuDivider()
                    KoMenuItem("Hapus", Ic.Trash, danger = true) { menu = false; onDelete() }
                }
            }
            m.replyTo?.let { r ->
                val c = if (m.mine) onMine else if (r.mine) ChatOwnColor else chatNameColor(peerId)
                QuoteBlock(if (r.mine) "Kamu" else peerName.ifBlank { "Teman" }, dmText(r.body, r.sticker), c, r.sticker, Modifier.padding(bottom = 6.dp),
                    textColor = if (m.mine) onMine.copy(alpha = 0.75f) else Color(0xFFD5D5D5), onClick = { onJump(r.id) })
            }
            val comic = remember(m.body) { ComicShare.decode(m.body) }
            if (comic != null) {
                ComicCard(comic, m.mine, onMine)
                if (comic.caption.isNotBlank()) EmojiText(comic.caption, if (m.mine) onMine else Color.White, 15.sp, modifier = Modifier.align(Alignment.Start).padding(top = 6.dp))
            } else if (profile != null) {
                if (profile.note.isNotBlank()) EmojiText(profile.note, if (m.mine) onMine else Color.White, 15.sp, modifier = Modifier.align(Alignment.Start).padding(bottom = 6.dp))
                ProfileCard(profile)
            } else if (m.body.isNotBlank()) EmojiText(m.body, if (m.mine) onMine else Color.White, if (isJumboEmoji(m.body)) 34.sp else 15.sp, modifier = Modifier.align(Alignment.Start))
            m.sticker?.let { StickerImage(it, Modifier.padding(vertical = 2.dp).size(130.dp), px = 360) }
            val sub = if (m.mine && !stickerOnly) onMine.copy(alpha = 0.6f) else Muted
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(remember(m.at, Lang.choice) { java.text.SimpleDateFormat("HH:mm", Lang.locale).format(java.util.Date(m.at)) }, color = sub, fontSize = 10.sp)
                if (m.mine) ReadTicks(seen, sub, Modifier.padding(start = 4.dp), 15.dp, seenColor = if (!stickerOnly) onMine else Color.White)
            }
        }
    }
