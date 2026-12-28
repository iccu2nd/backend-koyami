package id.koyami.app

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.clipRect
import kotlin.math.sin
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.PI
import kotlin.math.cos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

object Levels {
    const val MAX = 10000
    fun cost(level: Int): Long { val k = (level - 1).coerceAtLeast(0).toLong(); return if (k < 499L) 20L + k else 600L + (k - 499L) * 3L / 2L }
    /** cum[L] = total XP minimum untuk mencapai level L. */
    private val cum = LongArray(MAX + 1).also { for (l in 2..MAX) it[l] = it[l - 1] + cost(l - 1) }
    val XP_MAX: Long = cum[MAX]
    fun xpFor(level: Int): Long = cum[level.coerceIn(1, MAX)]
    fun of(xp: Long): Int {
        val x = xp.coerceAtLeast(0L)
        var lo = 1; var hi = MAX
        while (lo < hi) { val mid = (lo + hi + 1) ushr 1; if (cum[mid] <= x) lo = mid else hi = mid - 1 }
        return lo
    }
}

@Serializable data class XpReq(val type: String, val ref: String? = null)
@Serializable data class XpRes(val gained: Int = 0, val coins: Long = 0, val user: AuthUser = AuthUser(), val streak: StreakRes? = null)

/**
 * Lapor aktivitas ke server untuk XP. Server yang menentukan: tiap chapter/seri hanya dihitung sekali dan ada batas harian.
 * Di sini hanya mencegah request berulang dalam satu sesi dan menelan semua error (XP tidak boleh mengganggu membaca).
 */
object Xp {
    private val sent = HashSet<String>()

    /** Ganti akun/keluar: catatan "sudah dikirim" milik akun sebelumnya dibuang. */
    fun reset() = sent.clear()

    /** [note] = keterangan di toast Coins (mis. "Chapter 12 selesai dibaca"); kosong = keterangan bawaan per jenis. */
    fun event(type: String, ref: String? = null, note: String? = null, onResult: ((coins: Long) -> Unit)? = null) {
        if (Auth.token == null || Auth.isGuest) return
        // Bonus harian: kunci per hari WIB supaya aplikasi yang terbuka berhari-hari tetap melapor tiap hari baru.
        val key = if (type == "daily") "daily|${(System.currentTimeMillis() + 7 * 3_600_000L) / 86_400_000L}" else "$type|$ref"
        if (!sent.add(key)) return
        MainScope().launch {
            try {
                val r = Net.api.xpEvent(XpReq(type, ref)).data
                if (r.gained > 0 || r.coins > 0) Auth.update(r.user)
                if (r.coins > 0) CoinStore.earned(r.coins, r.user.coins, note ?: when (type) { "daily" -> "Bonus buka aplikasi harian"; "read" -> "Bonus membaca hari ini"; else -> null })
                r.streak?.let { Streak.set(it) } // naik walau XP 0 (chapter lama / kuota harian habis)
                onResult?.invoke(r.coins)
            } catch (e: CancellationException) { throw e } catch (_: Exception) { sent.remove(key) }
        }
    }
}

/**
 * Jam animasi tunggal untuk semua LevelChip. Sebelumnya tiap chip punya 3 transisi tak-hingga sendiri, sehingga di daftar
 * komentar puluhan animasi jalan bersamaan dan terasa "kedut"/patah-patah. Sekarang hanya satu pengait frame, aktif
 * hanya selama ada chip bertema di layar, dan semua nilai dihitung dari waktu (tanpa lonjakan saat siklus berulang).
 */
object LvClock {
    private var tick by mutableLongStateOf(0L)
    /** Selalu waktu nyata, jadi putaran border tidak pernah loncat/ter-reset saat jam berhenti lalu jalan lagi. Membaca [tick] memicu gambar ulang tiap frame. */
    val ms: Long get() = if (tick >= 0L) System.nanoTime() / 1_000_000L else 0L
    var users by mutableIntStateOf(0)

    @Composable
    fun Run() {
        LaunchedEffect(Unit) {
            snapshotFlow { users > 0 && !Perf.low }.collectLatest { on ->
                if (on) { var last = 0L; while (true) withFrameNanos { val t = it / 1_000_000; if (t - last >= 33) { last = t; tick = t } } }
            }
        }
    }
}

/** Posisi 0..1 dalam satu siklus berdurasi [period] ms. */
internal fun cycle(ms: Long, period: Int): Float = (ms % period).toFloat() / period

/** Warna yang berganti mulus di antara [colors] menurut posisi siklus [p] (0..1, berputar kembali ke awal). */
internal fun cycleColor(colors: List<Color>, p: Float): Color {
    val n = colors.size
    val x = (p - kotlin.math.floor(p)) * n
    val i = x.toInt() % n
    return lerp(colors[i], colors[(i + 1) % n], x - x.toInt())
}

/** Angka acak stabil 0..1 dari (i, k): posisi bintang tetap sama tiap frame, tanpa menyimpan state. */
internal fun hash01(i: Int, k: Int): Float {
    var x = (i * 374761393L + k * 668265263L) xor 0x5bd1e995L
    x = (x xor (x shr 13)) * 1274126177L
    return ((x xor (x shr 16)) and 0xFFFFL) / 65535f
}

private val TAU = (2.0 * PI).toFloat()

/** Bintang berkelip: tiap bintang punya periode & fase sendiri; yang paling terang diberi kilau silang. */
internal fun DrawScope.starfield(count: Int, ms: Long, w: Float, h: Float, seed: Int, tint: Color, maxR: Float, area: Offset = Offset.Zero) {
    for (i in 0 until count) {
        val x = area.x + w * (0.08f + 0.84f * hash01(i, seed))
        val y = area.y + h * (0.14f + 0.72f * hash01(i, seed + 1))
        val per = 1700 + (hash01(i, seed + 2) * 2300).toInt()
        val tw = 0.5f - 0.5f * cos(TAU * cycle(ms + (hash01(i, seed + 3) * per).toLong(), per))
        val r = maxR * (0.55f + 0.45f * hash01(i, seed + 4)) * (0.5f + 0.5f * tw)
        val c = if (i % 3 == 0) tint else Color.White
        drawCircle(c.copy(alpha = 0.2f + 0.8f * tw), r, Offset(x, y))
        if (tw > 0.82f && hash01(i, seed + 5) > 0.45f) {
            val l = r * 3.2f * tw; val sw = maxOf(r * 0.5f, 0.6f)
            drawLine(c.copy(alpha = 0.65f * tw), Offset(x - l, y), Offset(x + l, y), sw, StrokeCap.Round)
            drawLine(c.copy(alpha = 0.65f * tw), Offset(x, y - l), Offset(x, y + l), sw, StrokeCap.Round)
        }
    }
}

/** Awan nebula: beberapa bercak cahaya berwarna yang melayang pelan (lintasan elips berbeda-beda). */
internal fun DrawScope.nebula(ms: Long, w: Float, h: Float, colors: List<Color>, layers: Int, strength: Float, origin: Offset = Offset.Zero) {
    for (i in 0 until layers) {
        val ph = cycle(ms, 11000 + i * 4300) * TAU + i * 2.1f
        val cx = origin.x + w * (0.5f + 0.4f * cos(ph)); val cy = origin.y + h * (0.5f + 0.4f * sin(ph * 1.3f))
        val col = colors[i % colors.size]
        val rad = maxOf(w, h) * (0.55f + 0.1f * i)
        drawCircle(Brush.radialGradient(listOf(col.copy(alpha = strength), Color.Transparent), Offset(cx, cy), rad), rad, Offset(cx, cy))
    }
}

/**
 * Kilatan cahaya bersama untuk pil Lv. dan Premium. Fasenya dihitung dari jam frame yang sama, jadi semua pil
 * menyapu serentak (tiap 2,4 dtk) kapan pun masing-masing muncul. Nilai hanya dibaca saat menggambar.
 */
@Composable
private fun Modifier.koyamiShine(tint: Color = Color.White): Modifier {
    if (Perf.low) return this
    val phase = remember { mutableFloatStateOf(1f) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { phase.floatValue = (it / 1_000_000L % 2400L) / 2400f } }
    return drawWithContent {
        drawContent()
        val t = phase.floatValue / 0.45f
        if (t < 1f) {
            val band = size.height * 1.3f
            val x = -band + (size.width + band * 2) * t
            drawRect(Brush.linearGradient(
                0f to Color.Transparent, 0.35f to tint.copy(alpha = 0.25f), 0.5f to Color.White.copy(alpha = 0.7f),
                0.65f to tint.copy(alpha = 0.25f), 1f to Color.Transparent,
                start = Offset(x - band / 2, 0f), end = Offset(x + band / 2, band * 0.5f)))
        }
    }
}

@Composable
fun LevelChip(level: Int, modifier: Modifier = Modifier, size: Int = 10, compact: Boolean = false, side: Dp = 0.dp) = LvPill(level, "Lv. $level", modifier, size, compact, side)

@Composable
fun LvPill(level: Int, text: String, modifier: Modifier = Modifier, size: Int = 10, compact: Boolean = false, side: Dp = 0.dp) {
    val cols = remember(level) { roleFor(level).colors }
    val light = cols.first()
    val mid = cols[cols.size / 2]
    val ink = lerp(Color.White, light, 0.2f)
    Row(
        modifier.clip(RoundedCornerShape(50))
            .background(Brush.horizontalGradient(listOf(lerp(mid, Color.Black, 0.15f), lerp(mid, Color.Black, 0.62f))))
            .then(if (level >= 500) Modifier.koyamiShine(light) else Modifier)
            // compact: tinggi pill = tinggi baris teks di sebelahnya (14sp), tanpa ruang atas-bawah.
            .padding(start = (if (compact) 1.dp else (size * 0.2f).dp) + side, end = (if (compact) 5.dp else (size * 0.7f).dp) + side,
                top = if (compact || side > 0.dp) 0.dp else (size * 0.15f).dp, bottom = if (compact || side > 0.dp) 0.dp else (size * 0.15f).dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        RoleBadge(roleFor(level), if (compact) 12.dp else (size * 1.45f).dp)
        Text(text, color = ink, fontSize = size.sp, lineHeight = if (compact) 14.sp else if (side > 0.dp) (size + 3).sp else androidx.compose.ui.unit.TextUnit.Unspecified, maxLines = 1,
            modifier = Modifier.padding(start = if (compact) 3.dp else (size * 0.4f).dp))
    }
}

/** Centang verifikasi: lingkaran biru polos + centang putih gading berujung bulat. */
@Composable
fun VerifiedBadge(modifier: Modifier = Modifier, size: Dp = 16.dp) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val d = s * 0.96f // diameter lingkaran
        val o = (s - d) / 2f
        drawCircle(Color(0xFF408DFB), d / 2f, Offset(s / 2f, s / 2f))
        val p = Path().apply {
            moveTo(o + d * 0.306f, o + d * 0.483f); lineTo(o + d * 0.45f, o + d * 0.622f); lineTo(o + d * 0.70f, o + d * 0.367f)
        }
        drawPath(p, Color(0xFFF9F9EC), style = Stroke(d * 0.128f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Mahkota (bentuk sama untuk Owner dan Premium; beda warna). Digambar sendiri, tanpa paket ikon tambahan. */
private fun DrawScope.crown(fill: Brush) {
    val s = size.minDimension
    val body = Path().apply {
        moveTo(s * 0.10f, s * 0.74f); lineTo(s * 0.06f, s * 0.30f); lineTo(s * 0.32f, s * 0.50f); lineTo(s * 0.50f, s * 0.18f)
        lineTo(s * 0.68f, s * 0.50f); lineTo(s * 0.94f, s * 0.30f); lineTo(s * 0.90f, s * 0.74f); close()
    }
    drawPath(body, fill)
    drawRoundRect(fill, Offset(s * 0.10f, s * 0.79f), Size(s * 0.80f, s * 0.12f), CornerRadius(s * 0.03f))
    for (p in listOf(Offset(s * 0.06f, s * 0.27f), Offset(s * 0.50f, s * 0.15f), Offset(s * 0.94f, s * 0.27f))) drawCircle(fill, s * 0.06f, p)
}

/** Mahkota Owner Koyami: gradasi prisma ungu-biru-pink supaya beda dari mahkota emas Premium. */
@Composable
fun OwnerBadge(modifier: Modifier = Modifier, size: Dp = 16.dp) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        crown(Brush.linearGradient(listOf(Color(0xFFC4B0FF), Color(0xFF7EEBFF), Color(0xFFFFA0D8)), Offset(0f, 0f), Offset(s, s)))
    }
}


private fun sparkle(cx: Float, cy: Float, r: Float): Path {
    val k = r * 0.30f
    return Path().apply {
        moveTo(cx, cy - r)
        quadraticBezierTo(cx + k, cy - k, cx + r, cy)
        quadraticBezierTo(cx + k, cy + k, cx, cy + r)
        quadraticBezierTo(cx - k, cy + k, cx - r, cy)
        quadraticBezierTo(cx - k, cy - k, cx, cy - r)
        close()
    }
}

/** Ikon Koyami Premium: berlian dengan potongan faset. */
@Composable
fun PremiumBadge(modifier: Modifier = Modifier, size: Dp = 16.dp) {
    // Dua bintang berkilau bergantian. Nilai hanya dibaca saat menggambar (tanpa recomposition).
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "gem").animateFloat(
        0f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(3600, easing = androidx.compose.animation.core.LinearEasing)),
        label = "twinkle"
    )
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        fun facet(color: Long, vararg v: Float) {
            val p = Path().apply {
                moveTo(s * v[0], s * v[1])
                for (i in 2 until v.size step 2) lineTo(s * v[i], s * v[i + 1])
                close()
            }
            drawPath(p, Color(color))
        }
        // mahkota berlian (bagian atas)
        facet(0xFF8FE3FF, 0.25f, 0.14f, 0.04f, 0.39f, 0.29f, 0.39f)
        facet(0xFFE6FAFF, 0.25f, 0.14f, 0.50f, 0.14f, 0.29f, 0.39f)
        facet(0xFFB5EEFF, 0.50f, 0.14f, 0.71f, 0.39f, 0.29f, 0.39f)
        facet(0xFFD4F6FF, 0.50f, 0.14f, 0.75f, 0.14f, 0.71f, 0.39f)
        facet(0xFF6FD3FA, 0.75f, 0.14f, 0.96f, 0.39f, 0.71f, 0.39f)
        // ujung bawah
        facet(0xFF45BDF2, 0.04f, 0.39f, 0.29f, 0.39f, 0.50f, 0.92f)
        facet(0xFFA6E9FF, 0.29f, 0.39f, 0.71f, 0.39f, 0.50f, 0.92f)
        facet(0xFF2196DC, 0.71f, 0.39f, 0.96f, 0.39f, 0.50f, 0.92f)
        // Bergantian dan halus: sin² membuat awal serta akhir tiap kilau melambat, tidak muncul mendadak.
        fun twinkle(x: Float, y: Float, r: Float, start: Float) {
            val k = (t.value - start) / 0.5f
            if (k <= 0f || k >= 1f) return
            val w = kotlin.math.sin(k * Math.PI.toFloat())
            val a = w * w
            // ukuran tidak mulai dari nol supaya yang terasa adalah pudarnya, bukan "meletup"
            drawPath(sparkle(s * x, s * y, s * r * (0.6f + 0.4f * a)), Color.White, alpha = a)
        }
        twinkle(0.82f, 0.16f, 0.15f, 0f)
        twinkle(0.20f, 0.64f, 0.12f, 0.5f)
    }
}

/** Latar biru diamond untuk semua pil Plus. */
internal val PlusBlue = Brush.horizontalGradient(listOf(Color(0xFF0B66C2), Color(0xFF1689DB)))

/** Tinggi seragam pil nama di chat dan komentar (Premium, Admin, Level, Top Season). */
internal val ChatPill = Modifier.height(20.dp)

@Composable
fun PlusPill(modifier: Modifier = Modifier, scale: Float = 1f) {
    val shape = RoundedCornerShape(50)
    Row(modifier.clip(shape).clickable(onClick = LocalOpenPlus.current).background(PlusBlue)
        .koyamiShine()
        .padding(start = 6.dp * scale, end = 9.dp * scale, top = 3.dp * scale, bottom = 3.dp * scale), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        PremiumBadge(size = 13.dp * scale)
        Text("Premium", color = Color.White, fontSize = 9.sp * scale, lineHeight = 11.sp * scale, maxLines = 1, modifier = Modifier.padding(start = 5.dp * scale))
    }
}

@Composable
fun AdminPill(modifier: Modifier = Modifier) =
    Row(modifier.clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(listOf(Color(0xFF4A0B13), Color(0xFF1C0B0D))))
        .padding(start = 5.dp, end = 9.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        AdminSeal(13.dp)
        Text("Admin", color = AdminInk, fontSize = 9.sp, lineHeight = 11.sp, maxLines = 1, modifier = Modifier.padding(start = 5.dp))
    }

@Composable
fun PlusTag(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Row(modifier.clip(shape).clickable(onClick = LocalOpenPlus.current).background(PlusBlue).padding(horizontal = 7.dp, vertical = 3.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        PremiumBadge(size = 13.dp)
        Text("Premium", color = Color.White, fontSize = 10.sp, maxLines = 1, modifier = Modifier.padding(start = 4.dp))
    }
}

/** Ikon status kecil di samping nama (komentar, daftar admin): centang verified, mark Owner Koyami, ikon Koyami Premium. Yang tidak punya = tidak tampil. */
@Composable
fun StatusBadges(verified: Boolean, isOwner: Boolean, premium: Boolean = false, modifier: Modifier = Modifier, size: Dp = 16.dp) {
    Row(modifier, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        // owner otomatis terverifikasi: centang biru yang sama seperti akun verified
        if (verified || isOwner) VerifiedBadge(Modifier.padding(start = 3.dp), size)
        if (isOwner) OwnerBadge(Modifier.padding(start = 4.dp), size)
        if (premium) PremiumBadge(Modifier.padding(start = 3.dp), size)
    }
}

private val AdminInk = Color(0xFFFFE0A0)

@Composable
private fun AdminSeal(size: Dp) {
    val phase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { while (!Perf.low) withFrameNanos { phase.floatValue = (it / 1_000_000L % 3200L) / 3200f } }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val u = this.size.minDimension / 22f; val r = 10f * u
            drawCircle(Brush.radialGradient(listOf(Color(0x80E61E2D), Color.Transparent), center, 16f * u), 16f * u)
            drawCircle(Color.Black, r)
            drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFE296), Color(0xFFE6463C), Color(0xFF8C0818)), center.y - 11f * u, center.y + 11f * u), r, style = Stroke(2f * u))
            rotate(phase.floatValue * 360f) {
                drawCircle(Brush.sweepGradient(0f to Color.Transparent, 0.75f to Color.Transparent, 0.92f to Color.White.copy(alpha = 0.85f), 1f to Color.Transparent, center = center), r, style = Stroke(2f * u))
            }
        }
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.ic_notif), null, Modifier.requiredSize(size * (14.0f / 22f)), colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(AdminInk))
    }
}

@Composable
private fun OwnerChip(iconSize: Dp, textSize: Int, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(androidx.compose.foundation.shape.CircleShape)
            .background(Brush.horizontalGradient(listOf(Color(0xFF34080E), Color(0xFF10090A))))
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        AdminSeal(iconSize + 6.dp)
        Text("Admin", color = AdminInk, fontSize = textSize.sp, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 7.dp))
    }
}

private val PremiumGradient = androidx.compose.ui.graphics.Brush.horizontalGradient(
    0f to Color(0xFF174A9C),
    0.55f to Color(0xFF2A7FD4),
    1f to Color(0xFF8FD3FF)
)

@Composable
private fun PlusChip(iconSize: Dp, textSize: Int, modifier: Modifier = Modifier) =
    Row(modifier.clip(androidx.compose.foundation.shape.CircleShape).clickable(onClick = LocalOpenPlus.current).background(PremiumGradient).koyamiShine()
        .padding(horizontal = 6.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        PremiumBadge(size = iconSize)
        Text("Premium", color = Color.White, fontSize = textSize.sp, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 6.dp))
    }

/** Label status di halaman profil: "Owner Koyami" dan/atau "Koyami Premium" sebagai kapsul berdampingan (turun baris hanya bila tidak muat). Tidak punya = tidak tampil. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatusLabels(isOwner: Boolean, premium: Boolean, modifier: Modifier = Modifier, iconSize: Dp = 18.dp, textSize: Int = 13, center: Boolean = true) {
    if (!isOwner && !premium) return
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp, if (center) Alignment.CenterHorizontally else Alignment.Start), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isOwner) OwnerChip(iconSize - 2.dp, textSize)
        if (premium) PlusChip(iconSize - 2.dp, textSize)
    }
}

/** Ukuran seragam semua pil di halaman profil. */
internal val ProfilePill = Modifier.width(104.dp).height(30.dp)

/** Semua label di bawah nama dalam satu blok rapi: Owner, Plus, dan Top N Season berdampingan (turun baris hanya bila tidak muat). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileTags(isOwner: Boolean, premium: Boolean, rank: Int, modifier: Modifier = Modifier, iconSize: Dp = 18.dp, textSize: Int = 12, extra: (@Composable FlowRowScope.() -> Unit)? = null) {
    if (!isOwner && !premium && rank !in 1..3 && extra == null) return
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isOwner) OwnerChip(iconSize - 2.dp, textSize, ProfilePill)
        if (premium) PlusChip(iconSize - 2.dp, textSize, ProfilePill)
        RankTag(rank, ProfilePill, size = textSize, short = true)
        extra?.invoke(this)
    }
}

/** Bilah progres XP menuju level berikutnya + keterangan sisa XP. */
@Composable
fun XpBar(user: AuthUser, modifier: Modifier = Modifier) {
    val frac by androidx.compose.animation.core.animateFloatAsState((user.levelXp.toFloat() / user.levelNeed.coerceAtLeast(1)).coerceIn(0f, 1f), androidx.compose.animation.core.tween(600), label = "xpBar")
    val xpShown = rememberCountUp(user.levelXp.toLong()).toInt()
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(6.dp).clip(R6).background(Color(0xFF2C2C2E))) {
            Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(TextMain))
        }
        Text("$xpShown / ${user.levelNeed} XP  ·  ${user.levelNeed - xpShown} XP lagi ke Lv. ${user.level + 1}",
            color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
    }
}
