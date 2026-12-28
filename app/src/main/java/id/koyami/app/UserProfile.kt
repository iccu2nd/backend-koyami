@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package id.koyami.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Profil pengguna lain (`GET v1/users/:id`): tanpa email atau data akun. */
@Serializable data class PublicUser(
    val id: Long = 0, val username: String = "", val displayName: String = "", val bio: String = "", val avatarV: Int = 0,
    val xp: Long = 0, val level: Int = 1, val joinedAt: Long = 0, val commentCount: Int = 0,
    val verified: Boolean = false, val isOwner: Boolean = false, val premium: Boolean = false, val locked: Boolean = false, val visibility: String = "public", val favoritesHidden: Boolean = false, val readingHidden: Boolean = false, val gender: String = "",
    /** 1-3 = juara papan XP season; 0 = bukan juara */
    val topRank: Int = 0,
    /** Tampilan profil Premium (kosong = bawaan) */
    val theme: String = "", val frame: String = "", val card: String = "",
    val memberNo: Int = 0,
    /** Streak membaca; null bila pemiliknya menyembunyikan aktivitas bacanya. */
    val streak: StreakRes? = null
) { val name: String get() = displayName.ifBlank { username } }

/** Halaman profil orang lain: foto, nama, level, ringkasan, lalu daftar komik yang dibaca + chapter terakhirnya (ketuk untuk melanjutkan baca). */
/** Profil orang lain yang baru dibuka disimpan di memori (20 terakhir): membuka lagi / kembali dari seri langsung tampil, tidak memuat dari nol. */
private object ProfileCache {
    class Entry(val user: PublicUser?, val items: List<ReadItem>, val hasMore: Boolean, val at: Long)
    const val FRESH_MS = 60_000L
    private val map = java.util.Collections.synchronizedMap(object : LinkedHashMap<Long, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Entry>?) = size > 20
    })
    operator fun get(id: Long): Entry? = map[id]
    fun put(id: Long, user: PublicUser?, items: List<ReadItem>, hasMore: Boolean) { map[id] = Entry(user, items, hasMore, System.currentTimeMillis()) }
    fun clear() = map.clear()
}

@Composable
internal fun BlurredPhoto(url: String, modifier: Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val request = remember(url) {
        coil.request.ImageRequest.Builder(context).data(url).size(48).memoryCacheKey("blur:$url").crossfade(true).build()
    }
    coil.compose.AsyncImage(
        model = request,
        contentDescription = null,
        modifier = modifier.clip(androidx.compose.ui.graphics.RectangleShape).blur(28.dp),
        contentScale = androidx.compose.ui.layout.ContentScale.Crop
    )
}

@OptIn(ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun UserProfileScreen(userId: Long, onBack: () -> Unit, showBack: Boolean = true, onMenu: (() -> Unit)? = null, preview: Boolean = false, onOpen: (ReadItem) -> Unit) {
    // Dipakai juga untuk tab Profil sendiri (onMenu != null): tampilannya sama persis dengan yang dilihat orang lain; titik tiga membuka pengaturan.
    // preview = melihat profil sendiri persis seperti orang lain: tanpa tanda private, daftar yang disembunyikan ikut tersembunyi, tanpa menu pengaturan.
    val own = userId == Auth.user?.id && !preview
    val cached = remember(userId, preview) { if (preview) null else ProfileCache[userId] }
    var user by remember(userId) { mutableStateOf(cached?.user) }
    var userErr by remember(userId) { mutableStateOf<String?>(null) }
    var items by remember(userId) { mutableStateOf(cached?.items.orEmpty()) }
    var hasMore by remember(userId) { mutableStateOf(cached?.hasMore ?: false) }
    var loading by remember(userId) { mutableStateOf(cached == null) }
    var listErr by remember(userId) { mutableStateOf(false) }
    var reload by remember(userId) { mutableIntStateOf(0) }

    // Jumlah teman diminta bersamaan dengan profilnya (bukan menunggu tombol Add Teman tampil), supaya kapsulnya cepat terisi.
    LaunchedEffect(userId) { FriendStore.loadCount(userId) }

    var tab by androidx.compose.runtime.saveable.rememberSaveable(userId) { mutableIntStateOf(0) }
    var favs by remember(userId) { mutableStateOf<List<ReadItem>?>(null) }
    var favErr by remember(userId) { mutableStateOf(false) }
    var favReload by remember(userId) { mutableIntStateOf(0) }
    LaunchedEffect(userId, tab, favReload) {
        if (tab != 1) return@LaunchedEffect
        favErr = false
        try { favs = if (preview && Auth.user?.favoritesHidden == true) emptyList() else (if (own) Net.api.myFavorites() else Net.api.userFavorites(userId)).data.items }
        catch (e: CancellationException) { throw e } catch (_: Exception) { favErr = true }
    }
    suspend fun loadReading(before: Long?) {
        loading = true; listErr = false
        try {
            val p = Net.api.userReading(userId, before = before, asPublic = if (preview) true else null).data
            items = if (before == null) p.items else (items + p.items).distinctBy { it.seriesId }
            hasMore = p.hasMore && p.items.isNotEmpty()
        } catch (e: CancellationException) { throw e } catch (_: Exception) { listErr = true } finally { loading = false; if (!listErr && !preview) ProfileCache.put(userId, user, items, hasMore) }
    }
    LaunchedEffect(userId) { FriendStore.refresh() }
    val friendStatus = FriendStore.status(userId)
    var seenStatus by remember(userId) { mutableStateOf(friendStatus) }
    LaunchedEffect(userId, reload, friendStatus) {
        if (seenStatus != friendStatus) { seenStatus = friendStatus; favs = null; favReload++ }
        else if (!own && reload == 0 && cached != null && cached.user?.locked != true && System.currentTimeMillis() - cached.at < ProfileCache.FRESH_MS) return@LaunchedEffect // baru dimuat: tidak diminta lagi
        userErr = null
        try { user = Net.api.user(userId).data } catch (e: CancellationException) { throw e } catch (e: Exception) { if (user == null) userErr = e.friendly() }
        if (user?.readingHidden == true && !own) { items = emptyList(); hasMore = false; loading = false } else loadReading(null)
    }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    Box(Modifier.fillMaxSize().background(Bg)) {
    Column(Modifier.fillMaxSize()) {
        val u = user?.let { s ->
            Auth.user?.takeIf { it.id == s.id }?.let { me ->
                s.copy(displayName = me.displayName, bio = me.bio, avatarV = me.avatarV, gender = me.gender, theme = me.theme, frame = me.frame, card = me.card)
            } ?: s
        }
        when {
            u == null && userErr != null -> Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Text(userErr!!, color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
                TextButton({ reload++ }) { Text("Coba lagi", color = TextMain) }
            }
            u == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(Modifier.size(26.dp), Color.White, strokeWidth = 2.dp) }
            else -> LazyColumn(Modifier.fillMaxSize(), state = listState) {
                // pemilik akun tidak pernah terkunci di profilnya sendiri (termasuk dari menu lihat profil)
                val mine = u.id == Auth.user?.id
                val locked = !mine && u.locked
                item("head") {
                    val frame = shownFrame(u.frame, u.premium)
                    val top = if (preview) 24.dp else 0.dp
                    Box(Modifier.fillMaxWidth()) {
                        Box(Modifier.fillMaxWidth().height(260.dp + top).background(CardBg)) {
                            val photo = Auth.avatarUrl(u.id, u.avatarV)
                            if (photo != null) BlurredPhoto(photo, Modifier.matchParentSize())
                            if (u.theme.isNotEmpty()) ProfileBackdrop(u.theme, androidx.compose.ui.unit.Dp.Unspecified, Modifier.matchParentSize(), fade = if (photo == null) Bg else null)
                            Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.5f), 1f to Bg)))
                        }
                        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 52.dp + top), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(if (isBigArt(frame)) 128.dp else 100.dp), Alignment.Center) {
                                Box {
                                    ZoomableAvatar(u.id, u.avatarV) { FramedAvatar(u.id, u.name, u.avatarV, 96.dp, frame) }
                                    // Status hanya tersedia untuk teman; server sudah menyembunyikannya kalau "terakhir dilihat" dimatikan.
                                    if (FriendStore.data?.friends?.any { it.id == u.id && it.online } == true) OnlineDot(Modifier.align(Alignment.BottomEnd).padding(6.dp))
                                }
                            }
                            Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                Text(u.name, color = TextMain, fontSize = 21.sp, lineHeight = 26.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.weight(1f, fill = false))
                                if (u.verified) VerifiedBadge(Modifier.padding(start = 5.dp), 17.dp)
                                GenderMark(u.gender, Modifier.padding(start = 6.dp), 17.dp)
                            }
                            }
                            val joined = if (u.joinedAt > 0) remember(u.joinedAt, Lang.choice) { SimpleDateFormat("MMM yyyy", Lang.locale).format(Date(u.joinedAt)) } else null
                            val meta = listOfNotNull(
                                if (u.memberNo > 0) "#${u.memberNo}" else null,
                                joined?.let { tr("Bergabung") + " " + it }
                            )
                            if (meta.isNotEmpty()) Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                meta.forEachIndexed { i, text ->
                                    if (i > 0) Box(Modifier.size(1.dp, 11.dp).background(Color(0xFF54545A)))
                                    Text(text, color = Muted, fontSize = 12.sp, maxLines = 1)
                                }
                            }
                            if (mine && Auth.user?.profileVisibility != "public") Row(Modifier.padding(top = 8.dp).clip(RoundedCornerShape(50)).background(Color(0xFF2E2E2E)).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Ic.Lock, null, tint = TextMain, modifier = Modifier.size(14.dp))
                                Text("Akun privat · hanya teman", color = TextMain, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp))
                            }
                            ProfileTags(u.isOwner, u.premium, u.topRank, Modifier.fillMaxWidth().padding(top = 12.dp)) {
                                LevelChip(u.level, ProfilePill, size = 12)
                                u.streak?.takeIf { it.current > 0 }?.let { StreakPill(it.current) }
                            }
                            if (!locked && u.bio.isNotBlank()) Text(u.bio, color = Color(0xFFD1D1D6), fontSize = 13.sp, lineHeight = 19.sp, maxLines = 4, overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
                            StatsRow(
                                if (locked) listOf((FriendStore.countOf(u.id)?.toString() ?: "–") to "Teman") else listOf(
                                    "${u.xp}" to "XP",
                                    (FriendStore.countOf(u.id)?.toString() ?: "–") to "Teman",
                                    "${u.commentCount}" to "Komentar"
                                ),
                                Modifier.padding(top = 16.dp)
                            )
                            FriendActions(u.id, Friend(u.id, u.username, u.displayName, u.avatarV), Modifier.padding(top = 12.dp))
                        }
                    }
                    if (!locked) ChampionSection(u.id, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
                    Spacer(Modifier.height(9.dp))
                }
                if (locked) item("locked") {
                    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Akun ini privat", color = TextMain, fontSize = 16.sp)
                        Text("Tambahkan sebagai teman untuk melihat isi profilnya.", color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                if (!locked) stickyHeader("tabs") {
                    Row(Modifier.fillMaxWidth().background(Bg).padding(start = 52.dp, end = 52.dp, top = 5.dp)) {
                        listOf("History", "Favorit").forEachIndexed { i, name ->
                            val on = tab == i
                            val tint = if (on) Color.White else Muted
                            Column(Modifier.weight(1f).clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { tab = i }, horizontalAlignment = Alignment.CenterHorizontally) {
                                // Garis selebar teksnya.
                                Column(Modifier.width(IntrinsicSize.Max), horizontalAlignment = Alignment.CenterHorizontally) {
                                Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    val isPrivate = own && (if (i == 0) Auth.user?.readingHidden else Auth.user?.favoritesHidden) == true
                                    if (isPrivate) Icon(Ic.Lock, "Private", tint = tint, modifier = Modifier.padding(end = 6.dp).size(15.dp))
                                    Text(name, color = tint, fontSize = 16.sp, maxLines = 1)
                                }
                                Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(if (on) Color.White else Color.Transparent))
                                }
                            }
                        }
                    }
                }
                if (own && (if (tab == 0) Auth.user?.readingHidden else Auth.user?.favoritesHidden) == true) item("privateHint") {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Ic.Lock, null, tint = Muted, modifier = Modifier.padding(end = 6.dp).size(14.dp))
                        Text(if (tab == 0) "Private: daftar bacaan hanya terlihat olehmu, orang lain tidak bisa melihat" else "Private: favorit hanya terlihat olehmu, orang lain tidak bisa melihat", color = Muted, fontSize = 12.sp)
                    }
                }
                if (!locked && tab == 1) {
                    val list = favs
                    if (list.isNullOrEmpty()) item("favEmpty") {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 32.dp), Alignment.Center) {
                            when {
                                favErr -> TextButton({ favReload++ }) { Text("Gagal memuat favorit. Coba lagi", color = Muted) }
                                list == null -> CircularProgressIndicator(Modifier.size(22.dp), Color.White, strokeWidth = 2.dp)
                                u.favoritesHidden && !own -> Text("Favorit disembunyikan oleh pemilik akun.", color = Muted, fontSize = 14.sp)
                                else -> Text("Belum ada favorit.", color = Muted, fontSize = 14.sp)
                            }
                        }
                    }
                    items(list.orEmpty().chunked(3), key = { "f" + it.first().seriesId }) { row -> PosterRow(row, onOpen) }
                }
                if (!locked && tab == 0 && items.isEmpty()) item("empty") {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 32.dp), Alignment.Center) {
                        when {
                            loading -> CircularProgressIndicator(Modifier.size(22.dp), Color.White, strokeWidth = 2.dp)
                            u.readingHidden && !own -> Text("Daftar bacaan disembunyikan oleh pemilik akun.", color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
                            listErr -> TextButton({ reload++ }) { Text("Gagal memuat daftar baca. Coba lagi", color = Muted) }
                            else -> Text("Belum ada komik yang dibaca.", color = Muted, fontSize = 14.sp)
                        }
                    }
                }
                if (!locked && tab == 0) items(items, key = { it.seriesId }) { r -> HistoryRow(r) { onOpen(r) } }
                if (!locked && tab == 0 && hasMore) item("more") {
                    LaunchedEffect(items.size) { loadReading(items.lastOrNull()?.readAt) }
                    Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), Color.White, strokeWidth = 2.dp) }
                }
                item("end") { Spacer(Modifier.height(24.dp + LocalNavSpace.current)) }
            }
        }
    }
    // Kontrol di atas: tombol kembali (kiri) dan menu titik tiga (kanan, hanya di profil orang lain & sudah login).
    if (showBack) Box(Modifier.padding(top = 2.dp, start = 8.dp).size(44.dp).clip(CircleShape).clickable(onClick = onBack), Alignment.Center) {
        Icon(Ic.Left, "Kembali", tint = TextMain, modifier = Modifier.size(26.dp))
    }
    // Profil sendiri: titik tiga membuka halaman pengaturan (Pengaturan Profil, Privasi, Pengaturan Akun, Keluar, dst).
    if (onMenu != null && userId == Auth.user?.id) Box(Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 8.dp).size(44.dp).clip(CircleShape).clickable(onClick = onMenu), Alignment.Center) {
        Icon(Ic.More, "Pengaturan", tint = TextMain, modifier = Modifier.size(26.dp))
    }
    val shownUser = user
    if (shownUser != null) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val hasMenu = (onMenu != null && userId == Auth.user?.id) || (!Auth.isGuest && Auth.user?.id != userId)
        Box(Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = if (hasMenu) 52.dp else 8.dp).size(44.dp).clip(CircleShape).clickable {
            val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                .putExtra(android.content.Intent.EXTRA_TEXT, "${shownUser.name}\n${BuildConfig.SHARE_BASE_URL}u/$userId")
            runCatching { ctx.startActivity(android.content.Intent.createChooser(i, null)) }
        }, Alignment.Center) {
            Icon(Ic.Share, "Bagikan profil", tint = TextMain, modifier = Modifier.size(24.dp))
        }
    }
    if (shownUser != null && !Auth.isGuest && Auth.user?.id != userId) {
        var menu by remember(userId) { mutableStateOf(false) }
        var confirmBlock by remember(userId) { mutableStateOf(false) }
        var report by remember(userId) { mutableStateOf(false) }
        val isBlocked = userId in FriendStore.blocked
        Box(Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 8.dp)) {
            Box(Modifier.size(44.dp).clip(CircleShape).clickable { menu = true }, Alignment.Center) {
                Icon(Ic.More, "Menu", tint = TextMain, modifier = Modifier.size(26.dp))
            }
            KoMenu(menu, { menu = false }) {
                KoMenuItem(if (isBlocked) "Buka blokir" else "Blokir", Ic.Block, danger = !isBlocked) {
                    menu = false
                    if (isBlocked) FriendStore.unblock(userId) else confirmBlock = true
                }
                KoMenuItem("Laporkan", Ic.Flag) { menu = false; report = true }
            }
        }
        if (confirmBlock) BlockConfirm(userId, shownUser.name) { confirmBlock = false }
        if (report) ReportUserDialog(userId, shownUser.name) { report = false }
    }
    }
}

/** Satu baris grid: tiga poster dengan judul dan chapter terakhir. */
@Composable
private fun PosterRow(row: List<ReadItem>, onOpen: (ReadItem) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        row.forEach { r ->
            Column(Modifier.weight(1f).clickable { onOpen(r) }) {
                Box {
                    Img(r.cover, r.provider, Modifier.fillMaxWidth().aspectRatio(5f / 7f).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)), maxW = 400)
                    r.chapterNumber?.let {
                        Text("Ch. $it", color = Color.White, fontSize = 11.sp, maxLines = 1,
                            modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).clip(CircleShape).background(Color(0xCC000000)).padding(horizontal = 8.dp, vertical = 2.dp))
                    }
                }
                Text(r.title.ifBlank { "Seri" }, color = Color(0xFFD1D1D6), fontSize = 12.sp, lineHeight = 16.sp, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            }
        }
        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun HistoryRow(r: ReadItem, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Img(r.cover, r.provider, Modifier.width(76.dp).aspectRatio(5f / 7f).clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp)), maxW = 400)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(r.title.ifBlank { "Seri" }, color = TextMain, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            r.chapterNumber?.let {
                Text("Chapter $it", color = Color.White, fontSize = 13.sp, maxLines = 1,
                    modifier = Modifier.padding(top = 6.dp))
            }
            if (r.readAt > 0) Text(agoText(r.readAt), color = Muted, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
        }
        Icon(Ic.Right, null, tint = Muted, modifier = Modifier.padding(start = 8.dp).size(20.dp))
    }
}

@Composable
private fun StreakPill(days: Int) = Row(
    ProfilePill.clip(CircleShape).background(Color(0xFF2B2B2B)),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically
) {
    Flame(15.dp, lit = true)
    Text("$days", color = Color(0xFFFFB02E), fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(start = 4.dp))
}

@Composable
private fun StatsRow(stats: List<Pair<String, String>>, modifier: Modifier) = Row(
    modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
) {
    stats.forEach { (value, label) ->
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, color = Color.White, fontSize = 17.sp, maxLines = 1)
            Text(label, color = Muted, fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
private fun OnlineDot(modifier: Modifier) {
    Box(modifier.size(18.dp).background(Color.Black, androidx.compose.foundation.shape.CircleShape).padding(3.dp).background(Color(0xFF34C759), androidx.compose.foundation.shape.CircleShape))
}
