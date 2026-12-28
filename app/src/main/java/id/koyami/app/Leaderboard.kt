package id.koyami.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable

@Serializable data class RankEntry(
    val rank: Int = 0, val id: Long = 0, val username: String = "", val displayName: String = "", val avatarV: Int = 0,
    val level: Int = 1, val xp: Long = 0, val verified: Boolean = false, val isOwner: Boolean = false, val premium: Boolean = false, val frame: String = "", val weekXp: Int = 0
) {
    val name: String get() = displayName.ifBlank { username }
    /** Nilai yang diurutkan di papan: total XP (papan Level) atau XP season ini (papan Season). */
    fun score(all: Boolean): Long = if (all) xp else weekXp.toLong()
}
@Serializable data class RankMe(val rank: Int = 0, val weekXp: Int = 0, val xp: Long = 0) { fun score(all: Boolean): Long = if (all) xp else weekXp.toLong() }
/** `GET v1/xp/leaderboard`: papan XP season berjalan, 60 hari (`scope=season`) atau level / total XP sepanjang waktu (`scope=all`, `resetAt` = 0). `resetAt`/`now` = jam server (epoch ms) supaya hitung mundur tidak bergantung jam perangkat. */
@Serializable data class RankBoard(
    val season: Int = 0, val weekStart: Long = 0, val resetAt: Long = 0, val now: Long = 0, val total: Int = 0,
    val items: List<RankEntry> = emptyList(), val me: RankMe? = null
)

private val Gold = Color(0xFFE8C972)
private val Silver = Color(0xFFCACACA)
private val Bronze = Color(0xFFC98B5B)
private val R14 = RoundedCornerShape(14.dp)
private fun medal(rank: Int) = when (rank) { 1 -> Gold; 2 -> Silver; else -> Bronze }
private fun num(n: Int): String = num(n.toLong())
private fun num(n: Long): String = java.text.NumberFormat.getIntegerInstance(Lang.locale).format(n)

/** "3 hari 4 jam" / "5 jam 12 menit" / "9 menit" — dua satuan terbesar saja supaya ringkas. */
private fun countdown(ms: Long): String {
    val min = (ms / 60_000).coerceAtLeast(0)
    val d = min / 1440; val h = (min % 1440) / 60; val m = min % 60
    return when { d > 0 -> if (h > 0) "$d hari $h jam" else "$d hari"; h > 0 -> "$h jam $m menit"; else -> "${maxOf(m, 1)} menit" }
}


/**
 * Tag juara papan XP season: kapsul emas (Top 1), perak (Top 2), perunggu (Top 3) dengan mahkota kecil.
 * Teksnya "Top N Season" supaya jelas ini juara papan Season (bukan Level); [short] = "Top N" saja (dipakai di riwayat yang sudah menyebut season). [rank] di luar 1..3 = tidak tampil. Berubah tiap season berganti (60 hari) mengikuti reset papan.
 */
@Composable
fun RankTag(rank: Int, modifier: Modifier = Modifier, size: Int = 10, short: Boolean = false, side: Dp = 0.dp) {
    if (rank !in 1..3) return
    val c = medal(rank)
    val shape = RoundedCornerShape(50)
    Row(
        modifier.clip(shape).background(Brush.horizontalGradient(listOf(c.copy(alpha = 0.34f), c.copy(alpha = 0.10f))))
            .padding(horizontal = (size * 0.7f).dp + side, vertical = if (side > 0.dp) 0.dp else (size * 0.22f).dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Crown(c, Modifier.size(width = (size * 1.2f).dp, height = (size * 0.85f).dp))
        Text(if (short) "Top $rank" else "Top $rank Season", color = c, fontSize = size.sp, lineHeight = if (side > 0.dp) (size + 3).sp else androidx.compose.ui.unit.TextUnit.Unspecified, maxLines = 1,
            modifier = Modifier.padding(start = (size * 0.4f).dp))
    }
}

private val championMem = java.util.Collections.synchronizedMap(HashMap<Long, Pair<Long, ChampionHistory>>())

/**
 * Riwayat juara season di profil: berapa kali Top 1/2/3 + beberapa season terakhir. Memuat sendiri; tidak ada juara / gagal = tidak tampil.
 */
@Composable
fun ChampionSection(userId: Long, modifier: Modifier = Modifier) {
    var h by remember(userId) { mutableStateOf(championMem[userId]?.second) }
    LaunchedEffect(userId) {
        // Riwayat juara hanya berubah saat season berganti: cukup diminta ulang bila data memori sudah > 10 menit.
        if (championMem[userId]?.let { System.currentTimeMillis() - it.first < 600_000L } == true) return@LaunchedEffect
        try { h = Net.api.userChampions(userId).data.also { championMem[userId] = System.currentTimeMillis() to it } } catch (e: CancellationException) { throw e } catch (_: Exception) { }
    }
    val c = h ?: return
    val wins = c.first + c.second + c.third
    if (wins == 0 && c.played == 0) return
    val fmt = remember(Lang.choice) { java.text.SimpleDateFormat("d MMM", Lang.locale).apply { timeZone = java.util.TimeZone.getTimeZone("Asia/Jakarta") } }
    Column(modifier.fillMaxWidth().clip(R14).background(CardBg).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (wins > 0) "Juara season" else "Riwayat season", color = TextMain, fontSize = 15.sp, modifier = Modifier.weight(1f))
            if (c.played > 0) Text("Veteran ${c.played} season", color = Gold, fontSize = 12.sp, maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x22FFC53D)).padding(horizontal = 10.dp, vertical = 4.dp))
        }
        if (wins > 0) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf(1 to c.first, 2 to c.second, 3 to c.third).forEach { (rank, n) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${n}×", color = if (n > 0) medal(rank) else Muted, fontSize = 20.sp)
                    Text("Top $rank", color = Muted, fontSize = 12.sp)
                }
            }
        }
        if (wins > 0) c.recent.take(5).forEach { w ->
            HorizontalDivider(color = Line)
            Row(verticalAlignment = Alignment.CenterVertically) {
                RankTag(w.rank, size = 10, short = true) // baris ini sudah menulis "Season N"
                val range = "${fmt.format(java.util.Date(w.weekStart))} – ${fmt.format(java.util.Date(w.weekStart + 59 * 86_400_000L))}"
                Text(if (w.season > 0) "Season ${w.season} · $range" else range, color = Color(0xFFE5E5EA), fontSize = 13.sp, modifier = Modifier.weight(1f).padding(start = 10.dp))
                Text("${num(w.weekXp)} XP", color = Muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun Bar(fraction: Float, color: Color, modifier: Modifier = Modifier, height: androidx.compose.ui.unit.Dp = 4.dp) {
    val f = fraction.coerceIn(0f, 1f)
    Box(modifier.height(height).clip(RoundedCornerShape(50)).background(Color(0x1FFFFFFF))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(f).clip(RoundedCornerShape(50)).background(color))
    }
}


@Composable
fun LeaderboardScreen(onSearch: () -> Unit) {
    val uid = Auth.user?.id
    var all by rememberSaveable { mutableStateOf(false) }
    val mem = if (all) Net.rankAllBoard(Auth.token) else Net.rankBoard(Auth.token)
    var board by remember(all) {
        mutableStateOf(mem ?: if (all) Net.readSnap("rank-all", RankBoard.serializer())
            else Net.readSnap("rank-season", RankBoard.serializer())?.takeIf { it.resetAt > System.currentTimeMillis() })
    }
    var synced by remember(all) { mutableStateOf(mem != null) }
    var failed by remember(all) { mutableStateOf(false) }
    var skew by remember { mutableLongStateOf(0L) }
    var attempt by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    var clock by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(attempt, Auth.token, all) {
        if (Auth.token == null) return@LaunchedEffect
        failed = false
        while (true) {
            try {
                val r = Net.leaderboard(all)
                board = r; synced = true; failed = false
                if (!all) skew = r.now - System.currentTimeMillis()
            } catch (e: CancellationException) { throw e } catch (_: Exception) { if (board == null) failed = true }
            refreshing = false
            val stale = !all && board?.let { it.resetAt <= System.currentTimeMillis() + skew } == true
            delay(if (stale) 5_000 else 60_000)
        }
    }
    LaunchedEffect(Unit) { while (true) { delay(30_000); clock = System.currentTimeMillis() } }
    val openUser = LocalOpenUser.current
    var info by remember { mutableStateOf(false) }
    if (info) InfoPopup { info = false }
    var preview by remember { mutableStateOf<RankEntry?>(null) }
    preview?.let { e -> PreviewPopup(e, all, { preview = null }) { preview = null; openUser(e.id) } }
    val b = board
    val now = clock + skew
    RankNotices(b, synced, all, uid, now)
    PullRefresh(refreshing, { if (Auth.token != null) { refreshing = true; attempt++ } }, Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(8.dp))
        if (b == null) {
            if (Auth.isGuest) Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                GuestCard(Ic.Person, "Papan peringkat", "Masuk untuk mengumpulkan XP dan melihat peringkatmu.")
            } else if (failed) Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
                Text("Gagal memuat peringkat", color = Muted)
                TextButton({ attempt++ }) { Text("Coba lagi", color = Accent) }
            } else Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator(size = 120.dp) }
        } else {
            val rest = b.items.drop(3).take(7) // peringkat 4–10
            val stagger = rememberStagger(all)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp + LocalNavSpace.current)) {
                item("head") {
                    val ms = b.resetAt - now
                    val left = if (all || ms <= 0) "" else "Sisa " + if (ms >= 86_400_000L) "${ms / 86_400_000L} hari" else countdown(ms)
                    Header(b.total, left) { info = true }
                }
                item("tabs") { ScopeTabs(all, { all = it }, Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp)) }
                if (b.items.isEmpty()) item("empty") {
                    Text(if (all) "Belum ada yang mengumpulkan XP." else "Belum ada yang mengumpulkan XP season ini.", color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(32.dp))
                }
                if (b.items.isNotEmpty()) item("top3") { TopThree(b, all, uid, now) { id -> preview = b.items.firstOrNull { it.id == id } } }
                if (rest.isNotEmpty()) item("rows") { RestList(rest, uid, all, stagger) { id -> preview = b.items.firstOrNull { it.id == id } } }
                val me = b.me
                val mine = b.items.firstOrNull { it.id == uid }
                if (me != null && me.rank > 10 && uid != null) item("me") {
                    val e = mine ?: RankEntry(rank = me.rank, id = uid, weekXp = me.weekXp, xp = me.xp)
                    Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp).clip(R14).background(Color(0xFF10151F)).border(1.dp, Color(0xFF4F8EF7), R14)) {
                        RankRow(e.copy(rank = me.rank, displayName = "Kamu"), all) { if (mine != null) preview = mine }
                    }
                }
                if (b.items.isNotEmpty()) item("foot") {
                    Text(tr("Terus naik peringkat") + (mine?.let { ", ${it.name}" } ?: "") + "!", color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 18.dp, start = 16.dp, end = 16.dp))
                }
            }
        }
    }
    }
}

@Composable
private fun RankNotices(b: RankBoard?, synced: Boolean, all: Boolean, uid: Long?, nowMs: Long) {
    val ctx = LocalContext.current
    val p = remember { ctx.applicationContext.getSharedPreferences("koyami_rank", android.content.Context.MODE_PRIVATE) }
    val ending = b != null && !all && b.resetAt - nowMs in 1..86_400_000L
    LaunchedEffect(synced, all, uid, b?.season, b?.me?.rank, ending) {
        if (!synced || b == null || uid == null) return@LaunchedEffect
        val me = b.me
        if (!all && b.season > 0) {
            val seen = p.getInt("season_$uid", 0)
            if (seen in 1 until b.season) Popups.show(PopupSpec("Season ${b.season} dimulai", "XP direset dan papan mulai dari nol. Top 3 season lalu dapat Frame Juara dan Coins (300 / 200 / 100).", key = "season_${b.season}"))
            if (seen != b.season) p.edit().putInt("season_$uid", b.season).apply()
            if (ending && !p.getBoolean("end_${uid}_${b.season}", false)) {
                Popups.show(PopupSpec("Season segera berakhir", tr("Berakhir ${countdown(b.resetAt - nowMs)} lagi.") + (if (me != null) " " + tr("Posisimu sekarang #${me.rank}.") else ""), key = "end_${b.season}"))
                p.edit().putBoolean("end_${uid}_${b.season}", true).apply()
            }
        }
        if (me != null && me.rank > 0) {
            val rk = "rank_${uid}_${if (all) "a" else "s${b.season}"}"
            val old = p.getInt(rk, 0)
            if (old > 0 && me.rank < old) Popups.show(PopupSpec("Naik ke #${me.rank}", "Sebelumnya #$old.", key = "${rk}_${me.rank}"))
            if (old != me.rank) p.edit().putInt(rk, me.rank).apply()
        }
    }
}

@Composable
private fun Header(total: Int, left: String, onInfo: () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Leaderboard", color = TextMain, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("Peringkat komunitas Koyami", color = Muted, fontSize = 13.sp)
        }
        if (left.isNotEmpty()) Text(left, color = Muted, fontSize = 13.sp, maxLines = 1, modifier = Modifier.padding(end = 2.dp))
        Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onInfo), Alignment.Center) {
            Icon(Ic.Info, "Info peringkat", tint = Muted, modifier = Modifier.size(24.dp))
        }
    }

@Composable
private fun ScopeTabs(all: Boolean, onSelect: (Boolean) -> Unit, modifier: Modifier = Modifier) =
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        @Composable
        fun Pill(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean, m: Modifier) =
            Row(m.height(42.dp).clip(RoundedCornerShape(50)).background(if (on) TextMain else Color(0xFF161618)).then(Modifier.padding(horizontal = 6.dp)),
                Arrangement.Center, Alignment.CenterVertically) {
                val tint = if (on) Color(0xFF131313) else Muted
                Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
                Text(label, color = tint, fontSize = 13.sp, maxLines = 1, modifier = Modifier.padding(start = 6.dp))
            }
        Pill(Ic.Trophy, "XP", !all, Modifier.weight(1f).clip(RoundedCornerShape(50)).clickable { onSelect(false) })
        Pill(Ic.Star, "Level", all, Modifier.weight(1f).clip(RoundedCornerShape(50)).clickable { onSelect(true) })
    }

@Composable
private fun RestList(rest: List<RankEntry>, meId: Long?, all: Boolean, stagger: Stagger, onOpen: (Long) -> Unit) =
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
        .background(Color(0xFF0E0E10))) {
        rest.forEachIndexed { i, e ->
            Box(Modifier.staggerIn(stagger, e.id, i).background(if (e.id == meId) Color(0x264F8EF7) else Color.Transparent)) {
                RankRow(e, all, onOpen)
            }
            if (i < rest.lastIndex) HorizontalDivider(Modifier.padding(start = 98.dp, end = 16.dp), color = Color(0x12FFFFFF))
        }
    }

@Composable
private fun PreviewPopup(e: RankEntry, all: Boolean, onDismiss: () -> Unit, onOpen: () -> Unit) =
    UserPreviewPopup(e.id, e.username, e.name, e.avatarV, e.level, e.verified, e.isOwner, e.premium, 0, e.rank, e.score(all), if (all) "Total XP" else "XP season", e.frame, onDismiss, onOpen)

@Composable
private fun InfoPopup(onDismiss: () -> Unit) = KoPopup("Tentang peringkat", onDismiss) {
    Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(
            "Season" to "Reset tiap 60 hari. Top 3 dapat frame",
            "Level" to "Total XP sepanjang waktu. Tidak pernah direset.",
            "Dapat XP dari" to "Membaca chapter, berkomentar, dan membuka aplikasi tiap hari."
        ).forEach { (t, d) ->
            Column(Modifier.fillMaxWidth()) {
                Text(t, color = TextMain, fontSize = 14.sp)
                Text(d, color = Color(0xFFC7C7CC), fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

@Composable
private fun YouPill(modifier: Modifier = Modifier) =
    Text("Kamu", color = TextMain, fontSize = 10.sp, maxLines = 1, softWrap = false,
        modifier = modifier.clip(RoundedCornerShape(50)).background(Color(0x26FFFFFF)).padding(horizontal = 7.dp, vertical = 2.dp))

@Composable
private fun Crown(color: Color, modifier: Modifier = Modifier) = Canvas(modifier.size(width = 26.dp, height = 18.dp)) {
    val w = size.width; val h = size.height
    val p = Path().apply {
        moveTo(w * 0.04f, h * 0.92f); lineTo(w * 0.0f, h * 0.22f); lineTo(w * 0.27f, h * 0.55f); lineTo(w * 0.5f, h * 0.0f)
        lineTo(w * 0.73f, h * 0.55f); lineTo(w * 1.0f, h * 0.22f); lineTo(w * 0.96f, h * 0.92f); close()
    }
    drawPath(p, color)
}

/** 9800 -> "9.8K" supaya angka XP tetap ringkas. */

@Composable
private fun RankRow(e: RankEntry, all: Boolean, onOpen: (Long) -> Unit) =
    Row(Modifier.fillMaxWidth().clickable { onOpen(e.id) }.padding(start = 8.dp, end = 16.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${e.rank}", color = Muted, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, modifier = Modifier.width(36.dp))
        FramedAvatar(e.id, e.username, e.avatarV, 42.dp, e.frame)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(e.name, color = TextMain, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                StatusBadges(e.verified, e.isOwner, e.premium, size = 14.dp)
            }
            if (e.username.isNotBlank()) LevelTag(e.level, Modifier.padding(top = 3.dp))
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(num(e.score(all)), color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text("XP", color = Muted, fontSize = 11.sp)
        }
    }

@Composable
private fun LevelTag(level: Int, modifier: Modifier = Modifier) =
    Text("Lv. $level", color = Color(0xFFC7C7CC), fontSize = 11.sp, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(50)).background(Color(0x17FFFFFF)).padding(horizontal = 9.dp, vertical = 2.dp))

/** Bintang empat sudut. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.sparkAt(o: Offset, r: Float, color: Color) {
    drawPath(Path().apply {
        moveTo(o.x, o.y - r); quadraticBezierTo(o.x, o.y, o.x + r, o.y); quadraticBezierTo(o.x, o.y, o.x, o.y + r)
        quadraticBezierTo(o.x, o.y, o.x - r, o.y); quadraticBezierTo(o.x, o.y, o.x, o.y - r); close()
    }, color)
}

@Composable
private fun Spark(color: Color, size: androidx.compose.ui.unit.Dp) = Canvas(Modifier.size(size)) { sparkAt(center, this.size.width / 2, color) }

/** Juara 1–3: mahkota, foto bercincin, medali angka, dan balok gelap berisi nama, level, XP. */
@Composable
private fun TopThree(b: RankBoard, all: Boolean, meId: Long?, nowMs: Long, onOpen: (Long) -> Unit) =
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
        listOf(1, 0, 2).forEach { i ->
            val slot = Modifier.weight(if (i == 0) 1.15f else 1f)
            val e = b.items.getOrNull(i)
            if (e == null) Spacer(slot) else Champion(e, i + 1, all, onOpen, slot)
        }
    }

@Composable
private fun Champion(e: RankEntry, place: Int, all: Boolean, onOpen: (Long) -> Unit, modifier: Modifier) {
    val c = medal(place)
    val first = place == 1
    val av = if (first) 82.dp else 64.dp
    Column(modifier.clickable { onOpen(e.id) }, horizontalAlignment = Alignment.CenterHorizontally) {
        Crown(c, Modifier.padding(bottom = 4.dp).size(width = if (first) 30.dp else 26.dp, height = if (first) 21.dp else 18.dp))
        // Foto digambar di atas balok supaya medali menimpa tepi atas balok.
        Box(Modifier.zIndex(1f).size(av + 8.dp).drawBehind {
            val r = size.width * 0.78f
            drawCircle(Brush.radialGradient(listOf(c.copy(alpha = if (first) 0.45f else 0.18f), Color.Transparent), radius = r), radius = r)
        }, Alignment.Center) {
            if (isArtFrame(e.frame)) FramedAvatarSlot(e.id, e.username, e.avatarV, av, av * 1.42f, e.frame)
            else if (e.frame.isNotEmpty()) FramedAvatar(e.id, e.username, e.avatarV, av, e.frame)
            else Box(Modifier.border(3.dp, c, CircleShape).padding(4.dp)) { Avatar(e.id, e.username, e.avatarV, av) }
            Box(Modifier.align(Alignment.BottomCenter).offset(y = 9.dp).size(if (first) 28.dp else 24.dp).clip(CircleShape).background(c), Alignment.Center) {
                Text("$place", color = Color(0xFF15120A), fontSize = 13.sp)
            }
        }
        Column(
            Modifier.offset(y = (-6).dp).fillMaxWidth().height(when (place) { 1 -> 128.dp; 2 -> 116.dp; else -> 106.dp }).clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                .background(Brush.verticalGradient(listOf(if (place == 3) Color(0xFF2E2118) else Color(0xFF29292C), Color(0xFF141416))))
                .border(1.dp, c.copy(alpha = 0.35f), RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                .padding(top = 22.dp, start = 4.dp, end = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(e.name, color = TextMain, fontSize = if (first) 14.sp else 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                StatusBadges(e.verified, e.isOwner, e.premium, size = 12.dp)
            }
            LevelTag(e.level, Modifier.padding(top = 5.dp))
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${num(e.score(all))} XP", color = c, fontSize = if (first) 14.sp else 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier)
            }
        }
    }
}
