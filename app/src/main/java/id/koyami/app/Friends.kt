package id.koyami.app

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable data class FriendState(val status: String = "none", val count: Int = 0)
/** lastAt > 0 = server sudah mengirim pesan terakhir (lastBody/lastSticker/lastMine/lastRead); bila tidak, aplikasi memuatnya sendiri. */
@Serializable data class Friend(
    val id: Long = 0, val username: String = "", val displayName: String = "", val avatarV: Int = 0, val unread: Int = 0,
    val lastId: Long = 0, val lastBody: String = "", val lastSticker: String? = null, val lastMine: Boolean = false, val lastRead: Boolean = false, val lastAt: Long = 0,
    /** Waktu (ms) terakhir temanmu terlihat (sekarang bila online); 0 = belum pernah tercatat. Status Online datang dari server lewat WebSocket. */
    val lastSeen: Long = 0,
    /** Server: true bila temanmu sedang tersambung (WebSocket). */
    val online: Boolean = false,
    val seenHidden: Boolean = false
) {
    val name: String get() = displayName.ifBlank { username }
    @Suppress("UNUSED_PARAMETER") fun online(now: Long): Boolean = online
}
/** friends = sudah berteman, incoming = minta berteman denganmu (menunggu jawabanmu), outgoing = permintaanmu yang belum dijawab. */
@Serializable data class FriendList(val friends: List<Friend> = emptyList(), val incoming: List<Friend> = emptyList(), val outgoing: List<Friend> = emptyList())

/** Buka halaman daftar orang yang meminta berteman denganmu (terima / tolak). */
val LocalOpenFriendReqs = staticCompositionLocalOf<() -> Unit> { {} }

/** Abu-abu yang sama dengan isi kapsul level ([LvPill]); dipakai kapsul jumlah teman dan ID member. */
private val PillGray = Color(0xFF2B2B2B)
private val PillEdge = Color(0xFF3E3E3E)

/** Selalu centang ganda (seperti WhatsApp): abu = terkirim, putih (atau [seenColor]) = sudah dibaca. Digambar sebagai ikon, bukan karakter ✓. */
@Composable
fun ReadTicks(seen: Boolean, idle: Color, modifier: Modifier = Modifier, size: Dp = 16.dp, seenColor: Color = Color.White) =
    Icon(Ic.TickDouble, if (seen) "Dibaca" else "Terkirim", tint = if (seen) seenColor else idle, modifier = modifier.size(size))

/** Kapsul abu-abu: tinggi, huruf (12sp) dan jarak sama persis dengan [LevelChip] supaya sebaris tetap rapi. */
@Composable
fun InfoPill(modifier: Modifier = Modifier, size: Int = 12, content: @Composable RowScope.() -> Unit) =
    Row(modifier.clip(CircleShape).background(PillGray).padding(horizontal = size.dp, vertical = (size * 0.18f).dp), verticalAlignment = Alignment.CenterVertically, content = content)

/** Sematan dan bisu chat: disimpan di perangkat per akun (tidak butuh server). */
object FriendPrefs {
    private var prefs: android.content.SharedPreferences? = null
    private var owner: Long? = null
    private var loaded = false
    var pinned by mutableStateOf<Set<Long>>(emptySet()); private set
    var muted by mutableStateOf<Set<Long>>(emptySet()); private set

    fun init(ctx: android.content.Context, uid: Long?) {
        if (prefs == null) prefs = ctx.applicationContext.getSharedPreferences("friend_prefs", android.content.Context.MODE_PRIVATE)
        if (loaded && owner == uid) return
        loaded = true; owner = uid
        pinned = load("pin"); muted = load("mute")
    }
    private fun load(k: String): Set<Long> =
        if (owner == null) emptySet() else prefs?.getStringSet("${k}_$owner", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
    private fun save(k: String, v: Set<Long>) { owner?.let { prefs?.edit()?.putStringSet("${k}_$it", v.map { id -> id.toString() }.toSet())?.apply() } }

    fun togglePin(id: Long) { pinned = if (id in pinned) pinned - id else pinned + id; save("pin", pinned) }
    fun toggleMute(id: Long) { muted = if (id in muted) muted - id else muted + id; save("mute", muted) }
    fun forget(id: Long) { pinned = pinned - id; muted = muted - id; save("pin", pinned); save("mute", muted) }
}

/**
 * Daftar teman milik akun yang login, disimpan di memori. Tombol Add Teman membaca status dari sini, jadi langsung tampil
 * tanpa menunggu jaringan, dan setiap aksi (tambah / terima / tolak / hapus) diterapkan dulu di layar lalu dikirim ke server
 * di latar belakang (dikembalikan bila gagal). Memakai scope sendiri supaya aksi tetap selesai walau layarnya sudah ditutup.
 */
object FriendStore {
    private var cur by mutableStateOf<FriendList?>(null)
    /** Daftar teman; disimpan per akun di perangkat, jadi tab Teman dan jumlah teman langsung tampil saat app dibuka. */
    var data: FriendList?
        get() = cur
        private set(v) {
            if (v == cur) return
            cur = v
            val uid = owner
            if (uid != null && v != null) Net.writeSnap("friends-$uid", FriendList.serializer(), v)
        }
    /** Jumlah teman pengguna lain yang pernah dimuat (untuk kapsul di profil). */
    val counts: SnapshotStateMap<Long, Int> = mutableStateMapOf()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val inflight = HashSet<Long>()
    var rev = 0; private set
    private var owner: Long? = null
    /** Id pengguna yang kamu blokir (dari server). Dimuat paling banyak 3x percobaan per akun. */
    var blocked by mutableStateOf<Set<Long>>(emptySet()); private set
    private var blockTries = 0
    /** Pesan terakhir tiap teman bila server belum mengirimnya; [checked] = nilai `unread` saat terakhir dimuat. */
    private val lastMap: SnapshotStateMap<Long, DirectMessage> = mutableStateMapOf()
    private val checked = HashMap<Long, Int>()

    /** Status online dari WebSocket langsung diterapkan, tanpa menunggu daftar teman diambil ulang. */
    fun setPresence(id: Long, online: Boolean) {
        scope.launch {
            val d = data ?: return@launch
            data = d.copy(friends = d.friends.map { if (it.id == id) it.copy(online = online, lastSeen = System.currentTimeMillis()) else it })
        }
    }

    /** Tiap kali akun berganti / logout, daftar lama dibuang. */
    fun bind(uid: Long?) {
        if (owner == uid) return
        owner = uid; counts.clear(); lastMap.clear(); checked.clear(); blocked = emptySet(); blockTries = 0
        cur = uid?.let { Net.readSnap("friends-$it", FriendList.serializer()) }
        uid?.let { Net.readSnap("friend-counts-$it", countSer) }?.let { counts.putAll(it) }
    }

    private val countSer = kotlinx.serialization.builtins.MapSerializer(kotlinx.serialization.serializer<Long>(), kotlinx.serialization.serializer<Int>())

    /** Logout: buang salinan daftar teman & jumlah teman akun itu dari perangkat. */
    fun forget(uid: Long?) {
        if (uid == null) return
        DmCache.forget(uid, cur?.friends?.map { it.id }.orEmpty())
        Net.writeSnap("friends-$uid", FriendList.serializer(), FriendList())
        Net.writeSnap("friend-counts-$uid", countSer, emptyMap())
    }

    /** Jumlah teman orang lain disimpan (maks. 200 profil terakhir) supaya kapsul di profilnya tidak "–" lagi di kunjungan berikutnya. */
    private fun putCount(id: Long, n: Int) {
        if (counts[id] == n) return
        counts[id] = n
        val uid = owner ?: return
        Net.writeSnap("friend-counts-$uid", countSer, counts.entries.toList().takeLast(200).associate { it.key to it.value })
    }

    /** Jumlah teman: untuk akunmu sendiri dari daftar, untuk orang lain dari hasil server (null = belum diketahui). */
    fun countOf(id: Long): Int? = if (id == owner) data?.friends?.size else counts[id]

    /** Minta jumlah teman saja (tanpa mengubah status), dipanggil begitu profil dibuka. */
    suspend fun loadCount(id: Long) {
        if (owner == null || Auth.isGuest || id == owner) return
        try { putCount(id, Net.api.friendState(id).data.count) } catch (e: CancellationException) { throw e } catch (_: Exception) {}
    }

    /** Pesan terakhir: yang lebih baru antara kiriman server dan yang diketahui app (kirim / terima barusan). */
    fun lastOf(f: Friend): DirectMessage? {
        val local = lastMap[f.id]
        if (f.lastAt <= 0) return local
        val server = DirectMessage(f.lastId, f.lastMine, f.lastBody, f.lastAt, f.lastRead, f.lastSticker)
        return if (local != null && local.id > server.id) local else server
    }

    fun setLast(id: Long, m: DirectMessage) { lastMap[id] = m }

    private fun setUnread(id: Long, change: (Int) -> Int) {
        scope.launch {
            val d = data ?: return@launch
            val f = d.friends.firstOrNull { it.id == id } ?: return@launch
            val n = change(f.unread).coerceAtLeast(0)
            if (n != f.unread) data = d.copy(friends = d.friends.map { if (it.id == id) it.copy(unread = n) else it })
        }
    }

    /** Pesan baru dari teman: angka belum dibaca naik seketika (tanpa menunggu muat ulang dari server). */
    fun bumpUnread(id: Long) = setUnread(id) { it + 1 }

    /** Chat dengan teman dibaca di layar: angka belum dibaca langsung hilang. */
    fun clearUnread(id: Long) = setUnread(id) { 0 }

    /** Temanmu membaca pesanmu sampai [upTo]: pesan terakhirmu di daftar langsung bertanda dibaca (tanpa request). */
    fun markRead(id: Long, upTo: Long) {
        val cur = lastMap[id]
        if (cur != null) { if (cur.mine && !cur.read && cur.id <= upTo) lastMap[id] = cur.copy(read = true); return }
        data?.friends?.firstOrNull { it.id == id }?.takeIf { it.lastMine && !it.lastRead && it.lastId in 1..upTo }
            ?.let { lastMap[id] = DirectMessage(it.lastId, true, it.lastBody, it.lastAt, true, it.lastSticker) }
    }

    /** Pesan masuk dari push: langsung jadi pesan terakhir (milik temanmu) tanpa menunggu muat ulang daftar. */
    fun setLastIncoming(id: Long, msgId: Long, body: String) {
        if (id <= 0 || msgId <= 0) return
        val cur = lastMap[id]
        if (cur != null && cur.id >= msgId) return
        lastMap[id] = DirectMessage(msgId, false, body, System.currentTimeMillis(), false, null)
    }

    /** Muat pesan terakhir teman yang belum diketahui / berubah (unread berganti) / pesanmu yang belum dibaca. Paling banyak 8 per putaran. */
    suspend fun refreshLast() {
        val d = data ?: return
        var n = 0
        for (f in d.friends) {
            if (f.lastAt > 0) continue
            val cur = lastMap[f.id]
            val stale = checked[f.id] != f.unread || (cur != null && cur.mine && !cur.read)
            if (!stale) continue
            if (++n > 8) break
            try {
                val m = Net.api.directMessages(f.id).data.maxByOrNull { it.id }
                checked[f.id] = f.unread
                if (m != null) lastMap[f.id] = m
            } catch (e: CancellationException) { throw e } catch (_: Exception) {}
        }
    }

    fun status(id: Long): String? = data?.let { d ->
        when {
            d.friends.any { it.id == id } -> "friends"
            d.incoming.any { it.id == id } -> "incoming"
            d.outgoing.any { it.id == id } -> "outgoing"
            else -> "none"
        }
    }

    val requests: Int get() = data?.incoming?.size ?: 0
    val unreadChats: Int get() = data?.friends?.filter { it.id !in FriendPrefs.muted && it.id !in blocked }?.sumOf { it.unread } ?: 0

    suspend fun refresh() {
        if (owner == null) return
        try { val r = rev; val fresh = Net.api.friends().data; if (r == rev && inflight.isEmpty()) data = fresh } catch (e: CancellationException) { throw e } catch (_: Exception) {}
        if (blockTries < 3 && !Auth.isGuest) {
            try { blocked = Net.api.blocks().data.toSet(); blockTries = 3 } catch (e: CancellationException) { throw e } catch (_: Exception) { blockTries++ }
        }
    }

    fun block(id: Long) = setBlocked(id, true)

    fun unblock(id: Long) = setBlocked(id, false)

    private fun setBlocked(id: Long, on: Boolean) {
        if (!inflight.add(id)) return
        val before = data
        blocked = if (on) blocked + id else blocked - id
        if (on) data = data?.without(id)
        rev++
        scope.launch {
            var ok = false
            try {
                (if (on) Net.api.blockUser(id) else Net.api.unblockUser(id)).close()
                ok = true
                if (on) FriendPrefs.forget(id)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                blocked = if (on) blocked - id else blocked + id
                if (on) data = before
                Popups.info(if (on) "Gagal memblokir" else "Gagal membuka blokir", e.friendly())
                try { blocked = Net.api.blocks().data.toSet() } catch (c: CancellationException) { throw c } catch (_: Exception) {}
            } finally { inflight.remove(id); rev++ }
            if (!ok || !on) refresh()
        }
    }

    /** Jawaban server tentang satu orang (status terbaru + jumlah temannya). */
    fun sync(id: Long, st: FriendState, who: Friend?) {
        putCount(id, st.count)
        if (status(id) == st.status) return
        val d = data ?: FriendList()
        val f = who ?: d.friends.firstOrNull { it.id == id } ?: d.incoming.firstOrNull { it.id == id } ?: d.outgoing.firstOrNull { it.id == id } ?: Friend(id)
        val rest = d.without(id)
        data = when (st.status) {
            "friends" -> rest.copy(friends = listOf(f) + rest.friends)
            "incoming" -> rest.copy(incoming = listOf(f) + rest.incoming)
            "outgoing" -> rest.copy(outgoing = listOf(f) + rest.outgoing)
            else -> rest
        }
    }

    private fun FriendList.without(id: Long) = copy(friends = friends.filterNot { it.id == id }, incoming = incoming.filterNot { it.id == id }, outgoing = outgoing.filterNot { it.id == id })

    /** add = kirim permintaan / terima; !add = batalkan / tolak / hapus teman. Tampilan berubah seketika. */
    fun act(id: Long, add: Boolean, who: Friend? = null) {
        if (!inflight.add(id)) return
        rev++
        val before = data
        val cur = status(id) ?: "none"
        val d = before ?: FriendList()
        val f = who ?: d.friends.firstOrNull { it.id == id } ?: d.incoming.firstOrNull { it.id == id } ?: d.outgoing.firstOrNull { it.id == id } ?: Friend(id)
        val rest = d.without(id)
        data = when {
            !add -> rest
            cur == "friends" -> d
            cur == "incoming" -> rest.copy(friends = listOf(f) + rest.friends)
            else -> rest.copy(outgoing = listOf(f) + rest.outgoing)
        }
        scope.launch {
            try {
                val st = if (add) Net.api.addFriend(id).data else Net.api.removeFriend(id).data
                sync(id, st, f)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { data = before; Popups.info("Gagal", e.friendly()) }
            finally { inflight.remove(id); rev++ }
            refresh()
            NotifState.refresh()
        }
    }
}

@Composable
private fun ActionBtn(text: String, icon: ImageVector, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Row(
        modifier.height(48.dp).clip(CircleShape)
            .then(if (primary) Modifier.background(Accent) else Modifier.background(CardBg))
            .clickable(onClick = onClick).padding(horizontal = 18.dp),
        Arrangement.Center, Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (primary) OnAccent else Color.White, modifier = Modifier.size(22.dp))
        Text(text, color = if (primary) OnAccent else Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp))
    }

/** Kapsul jumlah teman di samping level (ikon dua orang + angka): langsung tampil, angkanya "–" sampai server menjawab. */
@Composable
fun FriendCountChip(userId: Long, modifier: Modifier = Modifier, size: Int = 12) {
    val n = FriendStore.countOf(userId)
    if (n == null && Auth.isGuest) return
    InfoPill(modifier, size) {
        Icon(Ic.Users, null, tint = Color(0xFFCACACA), modifier = Modifier.size((size + 1).dp))
        Text(n?.toString() ?: "–", color = TextMain, fontSize = size.sp, maxLines = 1, modifier = Modifier.padding(start = 5.dp))
    }
}

/** Tombol pertemanan di profil orang lain: langsung tampil (tanpa loading), status dikoreksi diam-diam dari server. */
@Composable
fun FriendActions(userId: Long, who: Friend? = null, modifier: Modifier = Modifier) {
    if (Auth.isGuest || Auth.user?.id == userId) return
    var confirmRemove by remember(userId) { mutableStateOf(false) }
    val openDm = LocalOpenDm.current
    LaunchedEffect(userId) {
        try { val r = FriendStore.rev; val st = Net.api.friendState(userId).data; if (r == FriendStore.rev) FriendStore.sync(userId, st, who) } catch (e: CancellationException) { throw e } catch (_: Exception) {}
    }
    val status = FriendStore.status(userId) ?: "none"
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (userId in FriendStore.blocked) ActionBtn("Buka Blokir", Ic.Block, false, Modifier.fillMaxWidth()) { FriendStore.unblock(userId) } else when (status) {
            "none" -> ActionBtn("Add Teman", Ic.PersonAdd, true, Modifier.fillMaxWidth()) { FriendStore.act(userId, true, who) }
            "outgoing" -> ActionBtn("Batalkan Permintaan", Ic.Clock, false, Modifier.fillMaxWidth()) { FriendStore.act(userId, false, who) }
            "incoming" -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionBtn("Terima", Ic.Check, true, Modifier.weight(1f)) { FriendStore.act(userId, true, who) }
                ActionBtn("Tolak", Ic.Close, false, Modifier.weight(1f)) { FriendStore.act(userId, false, who) }
            }
            else -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionBtn("Chat", Ic.Comment, true, Modifier.weight(1f)) { openDm(userId) }
                ActionBtn("Berteman", Ic.Users, false, Modifier.weight(1f)) { confirmRemove = true }
            }
        }
    }
    if (confirmRemove) KoPopup("Hapus teman?", { confirmRemove = false }, confirm = "Hapus", dismiss = "Batal", danger = true, onConfirm = { confirmRemove = false; FriendStore.act(userId, false, who) })
}

@Composable
private fun SmallBtn(text: String, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(
        modifier.height(36.dp).clip(CircleShape)
            .then(if (primary) Modifier.background(Accent) else Modifier.background(CardBg, CircleShape))
            .clickable(onClick = onClick).padding(horizontal = 16.dp),
        Alignment.Center
    ) { Text(text, color = if (primary) OnAccent else Color.White, fontSize = 13.sp, maxLines = 1) }

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FriendRow(f: Friend, onClick: () -> Unit, onAvatar: () -> Unit, online: Boolean = false, onLong: (() -> Unit)? = null, subtitle: @Composable () -> Unit = {}, actions: @Composable RowScope.() -> Unit) {
    val buzzCtx = androidx.compose.ui.platform.LocalContext.current
    Row(Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLong?.let { act -> { buzz(buzzCtx); act() } }).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box {
            Avatar(f.id, f.name, f.avatarV, 46.dp, Modifier.clickable(onClick = onAvatar))
            // Titik hijau = sedang online.
            if (online) Box(Modifier.align(Alignment.BottomEnd).size(14.dp).clip(CircleShape).background(Bg).padding(2.5.dp).clip(CircleShape).background(Color(0xFF58C98A)))
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(f.name, color = TextMain, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            subtitle()
        }
        actions()
    }
}

/** Pesan terakhir di bawah nama teman: centang (terkirim / dibaca) hanya untuk pesanmu; pesan masuk yang belum dibaca ditebalkan. */
@Composable
private fun LastLine(f: Friend, m: DirectMessage?) {
    if (m == null) return
    val fresh = f.unread > 0 && !m.mine
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (m.mine) ReadTicks(m.read, Muted, Modifier.padding(end = 4.dp), 16.dp)
        Text(dmPreview(m),
            color = if (fresh) Color.White else Muted, fontSize = 13.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
    }
}

private fun lastTime(ms: Long): String {
    val c = java.util.Calendar.getInstance().apply { timeInMillis = ms }
    val t = java.util.Calendar.getInstance()
    val days = (t.get(java.util.Calendar.YEAR) - c.get(java.util.Calendar.YEAR)) * 366 + t.get(java.util.Calendar.DAY_OF_YEAR) - c.get(java.util.Calendar.DAY_OF_YEAR)
    return when {
        days <= 0 -> java.text.SimpleDateFormat("HH:mm", Lang.locale).format(java.util.Date(ms))
        days == 1 -> "Kemarin"
        else -> java.text.SimpleDateFormat("dd/MM/yy", Lang.locale).format(java.util.Date(ms))
    }
}

@Composable
private fun RequestRow(f: Friend) {
    val openUser = LocalOpenUser.current
    FriendRow(f, { openUser(f.id) }, { openUser(f.id) }) {
        SmallBtn("Terima", true) { FriendStore.act(f.id, true, f) }
        SmallBtn("Tolak", false, Modifier.padding(start = 8.dp)) { FriendStore.act(f.id, false, f) }
    }
}

/** Isi tab "Teman" di layar Chat: permintaan masuk (terima / tolak) lalu daftar teman; ketuk teman = buka chat pribadi. */
@Composable
fun FriendsPane(modifier: Modifier = Modifier, active: Boolean = true) {
    val openUser = LocalOpenUser.current
    val openDm = LocalOpenDm.current
    var failed by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    // Segarkan berkala selama tab ini tampil (jumlah pesan belum dibaca & permintaan baru).
    LaunchedEffect(reload, active) {
        while (true) {
            if (Auth.isGuest) break
            if (active && Fg.started > 0) { FriendStore.refresh(); failed = FriendStore.data == null; FriendStore.refreshLast() }
            delay(5000)
        }
    }
    val d = FriendStore.data
    val pinned = FriendPrefs.pinned
    val muted = FriendPrefs.muted
    val blocked = FriendStore.blocked
    // Teman yang disematkan di atas (urutan lain tetap), yang diblokir disembunyikan.
    val shown = remember(d, pinned, blocked) { d?.friends.orEmpty().filter { it.id !in blocked }.let { l -> l.filter { it.id in pinned } + l.filter { it.id !in pinned } } }
    var menuFor by remember { mutableStateOf<Friend?>(null) }
    val now = System.currentTimeMillis()
    Box(modifier.background(Bg)) {
        when {
            Auth.isGuest -> GuestCard(Ic.Person, "Cari teman baca", "Masuk untuk berteman dan chat pribadi.", Modifier.align(Alignment.Center).padding(24.dp))
            d != null -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 100.dp)) {
                item("hf") { Text("Teman (${shown.size})", color = TextMain, fontSize = 15.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 2.dp)) }
                if (shown.isEmpty()) item("empty") { Text("Belum ada teman. Buka profil seseorang lalu ketuk Add Teman.", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) }
                items(shown, key = { "f${it.id}" }) { f ->
                    val m = FriendStore.lastOf(f)
                    val pin = f.id in pinned
                    val mute = f.id in muted
                    FriendRow(f, { openDm(f.id) }, { openUser(f.id) }, online = f.online(now), onLong = { menuFor = f }, subtitle = { LastLine(f, m) }) {
                        Column(horizontalAlignment = Alignment.End) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (pin) Icon(Ic.Pin, null, tint = Muted, modifier = Modifier.size(12.dp))
                                if (mute) Icon(Ic.BellOff, null, tint = Muted, modifier = Modifier.size(12.dp))
                                if (m != null) Text(lastTime(m.at), color = if (f.unread > 0 && !mute) Color.White else Muted, fontSize = 11.sp)
                            }
                            if (f.unread > 0) {
                                if (mute) Box(Modifier.padding(top = 4.dp).clip(RoundedCornerShape(50)).background(Color(0xFF3C3C3C)).padding(horizontal = 6.dp, vertical = 1.dp)) {
                                    Text(if (f.unread > 99) "99+" else "${f.unread}", color = TextMain, fontSize = 11.sp)
                                } else RedPill(f.unread, Modifier.padding(top = 4.dp))
                            } else if (m == null && !pin && !mute) Icon(Ic.Comment, null, tint = Muted, modifier = Modifier.size(22.dp))
                        }
                    }
                }
            }
            failed -> TextButton({ failed = false; reload++ }, Modifier.align(Alignment.Center)) { Text("Gagal memuat. Coba lagi", color = Muted) }
            else -> CircularProgressIndicator(Modifier.align(Alignment.Center).size(26.dp), Color.White, strokeWidth = 2.dp)
        }
        // Permintaan pertemanan dipindah ke tombol di pojok kanan bawah; titik merah menandakan ada permintaan masuk.
        if (!Auth.isGuest) {
            val openReqs = LocalOpenFriendReqs.current
            val pending = d?.incoming?.size ?: 0
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 24.dp)) {
                Box(
                    Modifier.size(56.dp).clip(CircleShape).background(TextMain).clickable(onClick = openReqs),
                    Alignment.Center
                ) { Icon(Ic.PersonAdd, "Permintaan pertemanan", tint = Color.Black, modifier = Modifier.size(26.dp)) }
                if (pending > 0) Box(Modifier.align(Alignment.TopEnd).size(16.dp).clip(CircleShape).background(Bg).padding(2.dp).clip(CircleShape).background(Color(0xFFF0706A)))
            }
        }
        menuFor?.let { FriendMenu(it) { menuFor = null } }
    }
}

@Composable
private fun MenuRow(icon: ImageVector, text: String, tint: Color = Color.White, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Text(text, color = tint, fontSize = 15.sp, modifier = Modifier.padding(start = 14.dp))
    }

/** Menu tekan-lama pada teman: sematkan, bisukan, blokir. */
@Composable
private fun FriendMenu(f: Friend, onDismiss: () -> Unit) {
    var confirmBlock by remember { mutableStateOf(false) }
    if (confirmBlock) { BlockConfirm(f.id, f.name, onDismiss); return }
    val pin = f.id in FriendPrefs.pinned
    val mute = f.id in FriendPrefs.muted
    KoPopup(f.name, onDismiss, confirm = null, dismiss = "Tutup", content = {
        Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            MenuRow(Ic.Pin, if (pin) "Lepas sematan" else "Sematkan ke atas") { FriendPrefs.togglePin(f.id); onDismiss() }
            MenuRow(Ic.BellOff, if (mute) "Aktifkan suara" else "Bisukan chat") { FriendPrefs.toggleMute(f.id); onDismiss() }
            MenuRow(Ic.Block, "Blokir", Color(0xFFF0706A)) { confirmBlock = true }
        }
    })
}

@Composable
fun BlockConfirm(id: Long, name: String, onDismiss: () -> Unit) =
    KoPopup("Blokir $name?", onDismiss, "Kalau diblokir:\n• Ia dihapus dari daftar temanmu\n• Kalian tidak bisa saling kirim pesan\n• Ia tidak bisa mengirim permintaan teman\n\nBlokir bisa dibuka lagi lewat menu ⋮ di profilnya.", "Blokir", "Batal", danger = true, onConfirm = { onDismiss(); FriendStore.block(id) })

/** Alasan laporan: kode dikirim ke server; judul dan penjelasan ditampilkan. */
private val ReportReasons = listOf(
    Triple("spam", "Spam", "Iklan, promosi, atau pesan berulang"),
    Triple("harassment", "Pelecehan atau perundungan", "Menghina, mengancam, atau mengganggu"),
    Triple("inappropriate", "Konten tidak pantas", "Vulgar, kekerasan, atau ujaran kebencian"),
    Triple("spoiler", "Spoiler", "Membocorkan cerita tanpa peringatan"),
    Triple("impersonation", "Menyamar sebagai orang lain", "Pakai nama atau foto orang lain"),
    Triple("other", "Lainnya", "Alasan di luar pilihan di atas")
)

@Composable
fun ReportUserDialog(userId: Long, name: String, onDismiss: () -> Unit) =
    ReportDialog("Laporkan $name?", "spoiler", onDismiss) { Net.api.reportUser(userId, ChatReportReq(it)) }

/** Dialog lapor bersama (profil & komentar): wajib pilih alasan dulu, baru tombol Kirim muncul. */
@Composable
fun ReportDialog(title: String, hide: String, onDismiss: () -> Unit, send: suspend (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<String?>(null) }
    KoPopup(title, onDismiss, "Kenapa kamu melaporkan ini?", confirm = if (picked != null) "Kirim" else null, dismiss = "Batal", onConfirm = {
        val code = picked
        if (code != null && !sending) {
            sending = true
            scope.launch {
                try { send(code); toast(ctx, "Laporan terkirim. Terima kasih!") }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { toast(ctx, e.friendly()) }
                onDismiss()
            }
        }
    }, content = {
        Column(Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
            ReportReasons.filter { it.first != hide }.forEach { (code, label, hint) ->
                val on = picked == code
                Row(Modifier.fillMaxWidth()
                    .clickable(interactionSource = null, indication = null, enabled = !sending) { picked = code }.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(label, color = TextMain, fontSize = 15.sp)
                        Text(hint, color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
                    }
                    Box(Modifier.padding(start = 10.dp).size(20.dp).border(2.dp, if (on) Color.White else Muted, androidx.compose.foundation.shape.CircleShape), Alignment.Center) {
                        if (on) Box(Modifier.size(10.dp).background(Color.White, androidx.compose.foundation.shape.CircleShape))
                    }
                }
            }
        }
    })
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ShareProfileDialog(userId: Long, name: String, avatarV: Int, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var picked by remember { mutableStateOf(emptySet<Long>()) }
    var note by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val member = Auth.token != null && !Auth.isGuest
    LaunchedEffect(Unit) { if (member) FriendStore.refresh() }
    val friends = FriendStore.data?.friends.orEmpty().filter { it.id !in FriendStore.blocked && it.id != userId }
    val link = BuildConfig.SHARE_BASE_URL + "u/" + userId
    fun toggle(id: Long) { if (!sending) picked = if (id in picked) picked - id else picked + id }
    fun send() {
        sending = true; error = null
        scope.launch {
            val body = listOf(note.trim(), "Profil $name", link).filter { it.isNotEmpty() }.joinToString("\n")
            for (id in picked.toList()) {
                try {
                    val m = Net.api.sendDirect(id, DirectReq(body)).data
                    FriendStore.setLast(id, m)
                    picked = picked - id
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { error = "Gagal mengirim. ${e.friendly()}" }
            }
            sending = false
            if (picked.isEmpty()) { toast(ctx, "Profil terkirim"); onDismiss() }
        }
    }
    androidx.compose.material3.ModalBottomSheet(
        onDismiss, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), containerColor = Color(0xFF1E1E1E), contentColor = Color.White
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(userId, name, avatarV, 54.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("Bagikan profil", color = Muted, fontSize = 12.sp)
                    androidx.compose.material3.Text(name, color = TextMain, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (member) androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().padding(top = 18.dp), contentPadding = PaddingValues(horizontal = 10.dp)) {
                items(friends, key = { it.id }) { f -> ShareTarget(f.name, f.id in picked, { toggle(f.id) }) { Avatar(f.id, f.name, f.avatarV, 54.dp) } }
            } else Text("Masuk untuk mengirim ke teman.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, top = 18.dp))
            error?.let { Text(it, color = Color(0xFFFF6B61), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
            if (picked.isEmpty()) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ShareAction(Ic.Copy, "Salin tautan", Modifier.weight(1f)) {
                    val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("profil", link))
                    toast(ctx, "Tautan disalin")
                    onDismiss()
                }
                ShareAction(Ic.Share, "Aplikasi lain", Modifier.weight(1f)) {
                    val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(android.content.Intent.EXTRA_TEXT, "$name\n$link")
                    runCatching { ctx.startActivity(android.content.Intent.createChooser(i, null)) }
                    onDismiss()
                }
            } else Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
                Box(Modifier.fillMaxWidth().clip(CircleShape).background(CardBg).padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (note.isEmpty()) Text("Tulis pesan (opsional)", color = Muted, fontSize = 14.sp)
                    androidx.compose.foundation.text.BasicTextField(
                        note, { note = it.take(100) }, Modifier.fillMaxWidth(), singleLine = true,
                        textStyle = androidx.compose.material3.LocalTextStyle.current.copy(color = TextMain, fontSize = 14.sp),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(Accent)
                    )
                }
                Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(46.dp).clip(CircleShape).background(Color.White).clickable(enabled = !sending) { send() }, Alignment.Center) {
                    if (sending) CircularProgressIndicator(Modifier.size(18.dp), Color.Black, strokeWidth = 2.dp)
                    else Text("Kirim (${picked.size})", color = Color.Black, fontSize = 14.sp)
                }
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ShareComicDialog(s: Series, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var picked by remember { mutableStateOf(emptySet<Long>()) }
    var note by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val member = Auth.token != null && !Auth.isGuest
    LaunchedEffect(Unit) { if (member) FriendStore.refresh() }
    val friends = FriendStore.data?.friends.orEmpty().filter { it.id !in FriendStore.blocked }
    val link = BuildConfig.SHARE_BASE_URL + "s/" + android.net.Uri.encode(s.id)
    fun toggle(id: Long) { if (!sending) picked = if (id in picked) picked - id else picked + id }
    fun send() {
        sending = true; error = null
        scope.launch {
            val text = note.trim()
            for (id in picked.toList()) {
                try {
                    if (id == -1L) {
                        val tag = comicTag(ComicRef(s.id, s.provider, s.title, s.cover))
                        Net.api.sendChat(ChatReq(if (text.isEmpty()) tag else "$text\n$tag"))
                    } else {
                        val tag = ComicShare.encode(s, 380)
                        val m = Net.api.sendDirect(id, DirectReq(if (text.isEmpty()) tag else "$tag\n$text")).data
                        FriendStore.setLast(id, m)
                    }
                    picked = picked - id
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { error = "Gagal mengirim. ${e.friendly()}" }
            }
            sending = false
            if (picked.isEmpty()) { toast(ctx, "Komik terkirim"); onDismiss() }
        }
    }
    androidx.compose.material3.ModalBottomSheet(
        onDismiss, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), containerColor = Color(0xFF1E1E1E), contentColor = Color.White
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(48.dp).height(68.dp).clip(RoundedCornerShape(8.dp)).background(CardBg)) {
                    if (s.cover.isNotBlank()) Img(s.cover, s.provider, Modifier.fillMaxSize())
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("Bagikan komik", color = Muted, fontSize = 12.sp)
                    Text(s.title.ifBlank { "Komik" }, color = TextMain, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (member) androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().padding(top = 18.dp), contentPadding = PaddingValues(horizontal = 10.dp)) {
                item(key = -1L) { ShareTarget("Chat Global", -1L in picked, { toggle(-1L) }) { Box(Modifier.size(54.dp).clip(CircleShape).background(CardBg), Alignment.Center) { GlobalChatIcon(TextMain, Modifier.size(30.dp)) } } }
                items(friends, key = { it.id }) { f -> ShareTarget(f.name, f.id in picked, { toggle(f.id) }) { Avatar(f.id, f.name, f.avatarV, 54.dp) } }
            } else Text("Masuk untuk mengirim ke teman atau Chat Global.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, top = 18.dp))
            error?.let { Text(it, color = Color(0xFFFF6B61), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
            if (picked.isEmpty()) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ShareAction(Ic.Copy, "Salin tautan", Modifier.weight(1f)) {
                    val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("komik", link))
                    toast(ctx, "Tautan disalin")
                    onDismiss()
                }
                ShareAction(Ic.Share, "Aplikasi lain", Modifier.weight(1f)) {
                    val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(android.content.Intent.EXTRA_TEXT, "${s.title}\n$link")
                    runCatching { ctx.startActivity(android.content.Intent.createChooser(i, null)) }
                    onDismiss()
                }
            } else Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
                Box(Modifier.fillMaxWidth().clip(CircleShape).background(CardBg).padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (note.isEmpty()) Text("Tulis pesan (opsional)", color = Muted, fontSize = 14.sp)
                    androidx.compose.foundation.text.BasicTextField(
                        note, { note = it.take(100) }, Modifier.fillMaxWidth(), singleLine = true,
                        textStyle = androidx.compose.material3.LocalTextStyle.current.copy(color = TextMain, fontSize = 14.sp),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(Accent)
                    )
                }
                Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(46.dp).clip(CircleShape).background(Color.White).clickable(enabled = !sending) { send() }, Alignment.Center) {
                    if (sending) CircularProgressIndicator(Modifier.size(18.dp), Color.Black, strokeWidth = 2.dp)
                    else Text("Kirim (${picked.size})", color = Color.Black, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun ShareTarget(name: String, on: Boolean, onClick: () -> Unit, icon: @Composable () -> Unit) =
    Column(Modifier.width(76.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(58.dp), Alignment.Center) {
            icon()
            if (on) Box(Modifier.align(Alignment.BottomEnd).size(20.dp).clip(CircleShape).background(Color.White), Alignment.Center) {
                Icon(Ic.Check, "Dipilih", tint = Color.Black, modifier = Modifier.size(14.dp))
            }
        }
        Text(name, color = if (on) TextMain else Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp, start = 4.dp, end = 4.dp))
    }

@Composable
private fun ShareAction(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) =
    Row(modifier.height(46.dp).clip(CircleShape).background(CardBg).clickable(onClick = onClick), Arrangement.Center, Alignment.CenterVertically) {
        Icon(icon, null, tint = TextMain, modifier = Modifier.size(18.dp))
        Text(label, color = TextMain, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
    }

/** Halaman tujuan notifikasi "ingin berteman": daftar orang yang menambahkanmu, tiap baris bisa diterima atau ditolak. */
@Composable
fun FriendRequestsScreen(onBack: () -> Unit) {
    val openUser = LocalOpenUser.current
    var failed by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(reload) { FriendStore.refresh(); failed = FriendStore.data == null }
    val d = FriendStore.data
    Column(Modifier.fillMaxSize().background(Bg)) {
        SubTopBar("Permintaan Teman", onBack)
        when {
            Auth.isGuest -> Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) { GuestCard(Ic.Person, "Perlu masuk", "Masuk untuk memakai fitur pertemanan.") }
            d != null && d.incoming.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Tidak ada permintaan pertemanan.", color = Muted, fontSize = 14.sp) }
            d != null -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                items(d.incoming, key = { it.id }) { RequestRow(it) }
            }
            failed -> Box(Modifier.fillMaxSize(), Alignment.Center) { TextButton({ failed = false; reload++ }) { Text("Gagal memuat. Coba lagi", color = Muted) } }
            else -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(Modifier.size(26.dp), Color.White, strokeWidth = 2.dp) }
        }
    }
}
