package id.koyami.app

import androidx.compose.foundation.interaction.collectIsDraggedAsState
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.os.Build
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

/** Putih lembut untuk teks/ikon/permukaan terang: kontras tetap tinggi tetapi tidak menyilaukan di atas latar gelap. */
val TextMain = Color(0xFFEDEDEF)
val GoodGreen = Color(0xFF58C98A)
val Bg = Color(0xFF000000)
/** Skema layar Profil (gaya TikTok/iOS): hitam pekat + abu netral, tanpa semburat biru. */
val ProfBg = Color(0xFF000000)
val ProfCard = Color(0xFF2E2E2E) // diredupkan sedikit dari #373737
val ProfLine = Color(0xFF3A3A3A) // garis pemisah (+~12 dari isi kartu)
val ProfMuted = Color(0xFF98989D)
val CardBg = Color(0xFF2E2E2E) // abu kartu, sama dengan kartu profil
val Line = Color(0xFF3A3A3A)
val CardLine = Color(0xFF3A3A3C)
val Accent = TextMain          // aksen = putih: tombol utama, tab/chip terpilih, saklar, indikator (dulu biru langit)
val OnAccent = Color(0xFF000000)  // teks/ikon di atas permukaan Accent (kontras tinggi di atas putih)
val Star = Color(0xFFF2C94C)
val Muted = Color(0xFF8E8E93)
val R6 = RoundedCornerShape(12.dp) // nama lama; sudut tombol/chip/kartu: agak kapsul tapi tidak bulat penuh
/** Diisi saat genre di halaman detail ditekan; ExploreScreen membacanya sekali lalu mengosongkannya. */
object ExploreRequest {
    var genre by mutableStateOf<String?>(null)
    /** Diisi tombol "Show more" genre di Beranda; ExploreScreen membuka panel filter genre sekali lalu mengosongkannya. */
    var openFilter by mutableStateOf(false)
}
private val NonAlnum = Regex("[^\\p{L}\\p{N}]+")
fun genreSlug(name: String) = name.lowercase().replace(NonAlnum, "-").trim('-')

/** Dibuka dari ikon lonceng di header; diisi oleh AppScaffold. */
val LocalOpenNotif = staticCompositionLocalOf<() -> Unit> { {} }
/** Ruang bawah yang ditutupi bilah navigasi mengambang; layar tab menambahkannya ke padding daftar supaya item terakhir tidak tertutup. */
val LocalNavSpace = staticCompositionLocalOf { 0.dp }
val NavSpace = 108.dp
/** Membuka Public Chat; dipakai banner chat di Beranda. */
val LocalOpenChat = staticCompositionLocalOf<() -> Unit> { {} }

private const val COVER_RATIO = 0.5f // rasio kartu mengikuti Siikomik (1:2)
private val Dim = Color(0x99000000)
private val Shade = Brush.verticalGradient(listOf(Color.Transparent, Color(0xF2000000))) // dipakai bersama oleh semua kartu & sorotan

val Poppins = FontFamily(
    Font(R.font.poppins_bold, FontWeight.Light),
    Font(R.font.poppins_bold, FontWeight.Normal),
    Font(R.font.poppins_bold, FontWeight.Medium),
    Font(R.font.poppins_bold, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold),
    Font(R.font.poppins_bold, FontWeight.ExtraBold)
)

/** Saklar gaya iOS di seluruh app: nyala hijau, kenop putih, mati abu-abu. Parameter [colors] diabaikan supaya semua saklar seragam. */
@Composable
fun Switch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true, colors: androidx.compose.material3.SwitchColors? = null) {
    val tick = rememberTick()
    androidx.compose.material3.Switch(checked, onCheckedChange?.let { cb -> { v: Boolean -> tick(); cb(v) } }, modifier, enabled = enabled, colors = androidx.compose.material3.SwitchDefaults.colors(
        checkedThumbColor = Color.White, checkedTrackColor = GoodGreen, checkedBorderColor = Color.Transparent,
        uncheckedThumbColor = Color.White, uncheckedTrackColor = Color(0xFF4B4D55), uncheckedBorderColor = Color.Transparent))
}

/** Semua gaya teks Material memakai Poppins, sehingga Text/Button/TextField/NavigationBar ikut otomatis. */
private val AppTypography = with(Typography()) {
    copy(
        displayLarge = displayLarge.copy(fontFamily = Poppins), displayMedium = displayMedium.copy(fontFamily = Poppins),
        displaySmall = displaySmall.copy(fontFamily = Poppins),
        headlineLarge = headlineLarge.copy(fontFamily = Poppins), headlineMedium = headlineMedium.copy(fontFamily = Poppins),
        headlineSmall = headlineSmall.copy(fontFamily = Poppins),
        titleLarge = titleLarge.copy(fontFamily = Poppins), titleMedium = titleMedium.copy(fontFamily = Poppins),
        titleSmall = titleSmall.copy(fontFamily = Poppins),
        bodyLarge = bodyLarge.copy(fontFamily = Poppins), bodyMedium = bodyMedium.copy(fontFamily = Poppins),
        bodySmall = bodySmall.copy(fontFamily = Poppins),
        labelLarge = labelLarge.copy(fontFamily = Poppins), labelMedium = labelMedium.copy(fontFamily = Poppins),
        labelSmall = labelSmall.copy(fontFamily = Poppins)
    )
}

@Composable
fun KoyamiTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(primary = Accent, onPrimary = OnAccent, background = Bg, surface = Bg, onBackground = TextMain, onSurface = TextMain),
    typography = AppTypography,
    content = content
)

@Composable
fun Img(url: String, provider: String, modifier: Modifier, scale: ContentScale = ContentScale.Crop, extra: Map<String, String>? = null, retries: Int = 4, onFail: (() -> Unit)? = null, maxW: Int = 0, q: Int = 72, maxH: Int = 0, align: Alignment = Alignment.Center) {
    val ctx = LocalContext.current
    // Gagal muat (mis. header referer belum siap saat app baru dibuka, atau koneksi goyang) -> coba lagi sampai 2x
    // dengan header yang dibaca ulang saat itu juga (supaya tidak memakai header lama).
    var attempt by remember(url) { mutableIntStateOf(0) }
    var failed by remember(url) { mutableStateOf(false) }
    // Jaringan lambat -> request timeout lalu kotak tetap kosong. Coba lagi dengan jeda bertahap (1,5 dtk, 3 dtk, ...) sampai 4x.
    LaunchedEffect(failed) { if (failed) { if (attempt < retries) { delay(1500L * (attempt + 1)); attempt++; failed = false } else onFail?.invoke() } }
    // maxW > 0 = cover: coba versi kecil/terkompres dulu; gagal -> unduh gambar asli.
    val small = remember(url, maxW, q) { if (maxW > 0) Net.thumb(url, if (Perf.low) maxW * 3 / 4 else maxW, if (Perf.low) minOf(q, 60) else q) else null }
    var direct by remember(url) { mutableStateOf(false) }
    val viaThumb = small != null && !direct
    val src = if (viaThumb) small!! else url
    val h = if (viaThumb) emptyMap() else extra ?: Net.hdr[provider].orEmpty()
    // Kunci memori eksplisit: gambar yang sudah tampil di kartu langsung dipakai sebagai placeholder di detail (tanpa kotak kosong).
    val req = remember(src, h, attempt) {
        ImageRequest.Builder(ctx).data(src.trim()).memoryCacheKey(url).placeholderMemoryCacheKey(url)
            .apply { if (maxH > 0) size(ctx.resources.displayMetrics.widthPixels, maxH).scale(coil.size.Scale.FIT) }
            .apply { h.forEach { (k, v) -> addHeader(k, v) } }
            .apply { if (maxW > 0 && !Perf.low) crossfade(180) }.build()
    }
    // Cover (maxW > 0): cahaya lewat selama memuat, berhenti begitu gambar tampil.
    var loaded by remember(url) { mutableStateOf(false) }
    val glow = if (maxW > 0 && !loaded && url.isNotBlank()) Modifier.shimmer() else Modifier
    AsyncImage(model = req, contentDescription = null, modifier = modifier.background(CardBg).then(glow), contentScale = scale, alignment = align,
        onSuccess = { loaded = true },
        onError = { if (viaThumb) { Net.thumbFailed(url); direct = true } else if (url.isNotBlank()) failed = true })
}

/** Loading standar seluruh app: spinner 12 batang yang sama dengan loading komentar (WaitSpinner). Animasi buku lama dihapus. */
@Composable
fun LoadingIndicator(modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 110.dp, label: String? = null) {
    // [size] dulunya ukuran animasi buku (72–150dp); dipetakan ke ukuran spinner (30–48dp, 44dp seperti di komentar).
    val sp = (size.value * 0.37f).coerceIn(28f, 48f).dp
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        WaitSpinner(size = sp, color = Color(0xFFE6E6E8))
        if (label != null) Text(label, color = Color(0xFFB8B9BF), fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
    }
}

private val ShelfGap = 7.dp // sama dengan jarak grid di Explore

/**
 * Rak horizontal: kartu PERSIS sama dengan grid Explore (lebar = 1/3 layar, rasio 1:2), satu baris.
 * Geser ke kiri untuk melihat lebih banyak; halaman berikutnya dimuat otomatis menjelang ujung.
 */
@Composable
fun SeriesShelf(vm: PagedVm, onOpen: (Series) -> Unit, upCount: Int = 0) {
    val st = androidx.compose.foundation.lazy.rememberLazyListState()
    val near by remember { derivedStateOf { val l = st.layoutInfo; (l.visibleItemsInfo.lastOrNull()?.index ?: 0) >= l.totalItemsCount - 10 } }
    LaunchedEffect(near, vm.items.size) { if (near) vm.more() }
    // Hitungan sama dengan SeriesGrid: padding 12dp kiri-kanan, jarak 7dp, 3 kolom.
    val cardW = ((androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp - 24 - 14) / 3f).dp
    val cardH = cardW / COVER_RATIO
    // LazyRow (bukan LazyHorizontalGrid 1 baris): lebih ringan disusun & di-scroll, tampilan sama.
    LazyRow(Modifier.fillMaxWidth().height(cardH), st,
        PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(ShelfGap)) {
        if (vm.items.isEmpty() && vm.loading) items(3) { Box(Modifier.width(cardW).aspectRatio(COVER_RATIO).background(CardBg, R6).clip(R6).shimmer()) }
        itemsIndexed(vm.items, key = { _, s -> s.id }, contentType = { _, _ -> "card" }) { i, s -> Box(Modifier.width(cardW)) { SeriesCard(s, i < upCount, showRating = false) { onOpen(s) } } }
        if (vm.loading && vm.items.isNotEmpty()) item {
            Box(Modifier.width(88.dp).fillMaxHeight(), Alignment.Center) { LoadingIndicator(size = 72.dp) }
        }
        vm.error?.let { e -> item {
            Column(Modifier.width(120.dp).fillMaxHeight(), Arrangement.Center, Alignment.CenterHorizontally) {
                Text(e, color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
                TextButton(vm::retry) { Text("Coba lagi", color = Accent) }
            }
        } }
        // Rak yang benar-benar kosong (bukan loading/error) -> beri tahu, jangan biarkan area kosong tanpa penjelasan.
        if (vm.items.isEmpty() && !vm.loading && vm.error == null) item {
            Box(Modifier.width(cardW * 3).fillMaxHeight(), Alignment.Center) { Text("Belum ada data", color = Muted, fontSize = 13.sp) }
        }
    }
}

/** Rak "Lanjutkan Membaca": maks. 10 komik terakhir dibaca (dari Library.entries, urut readAt terbaru). Disembunyikan bila belum ada riwayat. */
private const val CONTINUE_MAX = 10

@Composable
fun ContinueReadingShelf(onOpen: (LibEntry) -> Unit, onAll: (() -> Unit)? = null) {
    // Library.entries adalah state Compose: otomatis berubah saat Library.open/advance dipanggil (selesai/ganti chapter di reader).
    val entries = Library.entries
    val list = remember(entries) {
        entries.values.filter { it.readAt > 0 && it.lastChapterId != null }.sortedByDescending { it.readAt }.take(CONTINUE_MAX)
    }
    if (list.isEmpty()) return
    val state = rememberLazyListState()
    // Komik yang baru saja dibaca pindah ke urutan pertama -> geser rak kembali ke awal supaya langsung terlihat.
    LaunchedEffect(list.first().id) { state.scrollToItem(0) }
    // Lebar kartu sama dengan rak lain di Home (3 kolom).
    val cardW = ((androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp - 24 - 14) / 3f).dp
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.padding(horizontal = 12.dp)) { SectionTitle("Lanjutkan Membaca", onAll) }
        LazyRow(Modifier.fillMaxWidth(), state, PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(ShelfGap)) {
            items(list, key = { it.id }) { e -> ContinueCard(e, Modifier.width(cardW)) { onOpen(e) } }
        }
    }
}

@Composable
private fun ContinueCard(e: LibEntry, modifier: Modifier, onClick: () -> Unit) {
    val pct = e.lastChapterId?.let { ReadPos.pct(it) } ?: 0
    Column(modifier.pressScale().clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(16.dp)).background(CardBg)) {
            Img(Net.coverFix[e.id] ?: e.cover, e.provider, Modifier.matchParentSize(), maxW = 420)
            // Bar progres hanya ada bila chapter terakhir belum selesai dibaca.
            if (pct > 0) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(8.dp).height(4.dp).clip(RoundedCornerShape(50)).background(Color(0x99000000))) {
                Box(Modifier.fillMaxWidth((pct / 100f).coerceIn(0.04f, 1f)).fillMaxHeight().background(Color.White))
            }
        }
        Text(e.title, color = TextMain, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Text("Ch. ${e.lastChapterNumber.orEmpty()}", color = Muted, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
    }
}

/** Posisi pill chapter di dalam kartu, supaya cover bisa menggambar salinan buramnya tepat di bawah pill (efek kaca seperti bilah reader). */
private class PillSlot { var rect by mutableStateOf<Rect?>(null) }
private val CanBlurPill = Build.VERSION.SDK_INT >= 31
private val PillBlur = 12.dp
private val PillTint = Brush.verticalGradient(listOf(Color(0x8C262626), Color(0x8C202020)))
private val PillSheen = Brush.verticalGradient(0f to Color(0x14FFFFFF), 0.6f to Color.Transparent)
private val PillEdge = Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color(0x14FFFFFF)))

/** Sama seperti recordBackdrop di reader: isi cover digambar ulang ke layer sebesar pill dengan renderEffect blur, lalu ditempel dipotong kapsul. Hanya Android 12+. */
@Composable
private fun Modifier.pillBackdrop(slot: PillSlot): Modifier {
    if (!CanBlurPill) return this
    val layer = rememberGraphicsLayer()
    val r = with(LocalDensity.current) { PillBlur.toPx() }
    return drawWithContent {
        drawContent()
        val rc = slot.rect ?: return@drawWithContent
        val w = rc.width.roundToInt().coerceAtLeast(1)
        val h = rc.height.roundToInt().coerceAtLeast(1)
        layer.renderEffect = BlurEffect(r, r, TileMode.Clamp)
        layer.record(IntSize(w, h)) {
            translate(-rc.left, -rc.top) { this@drawWithContent.drawContent() }
        }
        translate(rc.left, rc.top) {
            val clip = Path().apply { addRoundRect(RoundRect(0f, 0f, w.toFloat(), h.toFloat(), CornerRadius(h / 2f, h / 2f))) }
            clipPath(clip) { drawLayer(layer) }
        }
    }
}

/** Dibuat sekali: mengompilasi Regex tiap kartu tiap komposisi membuat gulir daftar komik berat. */
private val ChapterNumRe = Regex("\\d+(\\.\\d+)?")

@Composable
fun SeriesCard(s: Series, up: Boolean, sub: String? = null, showRating: Boolean = true, badge: Int = 0, showTitle: Boolean = true, progress: Float = 0f, titleAtStart: Boolean = false, onClick: () -> Unit) {
    val box = remember { CoverBox() }
    val pillSlot = remember { PillSlot() }
    // Bingkai berkilau di tepi cover dihapus (tanpa cahaya di sudut kartu komik).
    Box(Modifier.pressScale().fillMaxWidth().aspectRatio(COVER_RATIO).clip(RoundedCornerShape(16.dp))
        .onGloballyPositioned { if (box.coords == null) box.coords = it }.clickable {
        // Efek cover melayang ke halaman detail: catat posisi cover kartu ini, lalu buka tujuan seperti biasa.
        val c = box.coords; val u = Net.coverFix[s.id] ?: s.cover
        if (c != null && c.isAttached && u.isNotBlank()) CoverFly.start(CoverFly.Src(s.id, u, s.provider, 420, c.boundsInRoot()))
        onClick()
    }) {
        // Cover dari daftar kosong / gagal dimuat -> pakai cover dari detail seri (diambil sekali dari server, bukan dari cache yang bisa kosong).
        var bad by remember(s.id, s.cover) { mutableStateOf(false) }
        // Putaran perbaikan: tiap gagal naik 1 (jeda makin lama, maks. 4x) dan gambar dimuat ulang dari awal.
        var round by remember(s.id, s.cover) { mutableIntStateOf(0) }
        val fixed by remember(s.id) { derivedStateOf { Net.coverFix[s.id] } }
        val url = fixed ?: s.cover
        // Dapat URL cover baru -> beri kesempatan memuat lagi.
        LaunchedEffect(fixed) { if (fixed != null) bad = false }
        // Kosong: cari cover. Gagal dimuat: ambil ulang dari server (force). Belum berhasil (jaringan lambat, server sibuk, URL sama) ->
        // coba lagi dengan jeda bertahap, bukan menyerah dan membiarkan kartu hitam selamanya.
        LaunchedEffect(s.id, url.isBlank(), bad, round) {
            if (!(url.isBlank() || bad)) return@LaunchedEffect
            if (round > 0) delay(2500L * round)
            val found = Net.fixCover(s.id, force = bad, bad = url.takeIf { bad && it.isNotBlank() })
            if (!found && round < 4) { round++; bad = false }
        }
        androidx.compose.runtime.key(round) {
            // Pembungkus khusus cover (tanpa pill/judul) supaya salinan buram pill hanya berisi gambar cover.
            Box(Modifier.fillMaxSize().pillBackdrop(pillSlot)) {
                Img(url, s.provider, Modifier.fillMaxSize(), retries = 2, onFail = { bad = true; Net.dropCoverFix(s.id, url) }, maxW = 420)
            }
        }
        if (showTitle) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.38f)
            .background(Shade))
        if (progress > 0f) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp).height(4.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0x66000000))) {
            Box(Modifier.fillMaxWidth(progress.coerceIn(0.04f, 1f)).fillMaxHeight().clip(androidx.compose.foundation.shape.CircleShape).background(Color.White))
        }
        s.rating?.takeIf { showRating && it > 0 }?.let {
            Row(Modifier.align(Alignment.TopStart).padding(5.dp).background(Dim, androidx.compose.foundation.shape.CircleShape).padding(horizontal = 7.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Ic.StarOn, null, tint = Star, modifier = Modifier.size(12.dp)); Spacer(Modifier.width(3.dp))
                Text(remember(it) { "%.1f".format(it) }, color = TextMain, fontSize = 11.sp)
            }
        }
        if (badge > 0) Text("$badge baru", color = OnAccent, fontSize = 11.sp,
            modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).background(Accent, RoundedCornerShape(2.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
        else {
            val ch = remember(s.latestChapter) { s.latestChapter?.let { ChapterNumRe.find(it)?.value } }
            if (ch != null || up) {
                val pillShape = androidx.compose.foundation.shape.CircleShape
                val glassPill = CanBlurPill && !up
                Text(ch?.let { "Ch. $it" } ?: "Up", color = if (up) OnAccent else Color.White, fontSize = 11.sp, maxLines = 1,
                    modifier = Modifier.align(Alignment.TopEnd).padding(5.dp)
                        .onGloballyPositioned { if (glassPill) { val b = it.boundsInParent(); if (pillSlot.rect != b) pillSlot.rect = b } }
                        .clip(pillShape)
                        .then(if (glassPill) Modifier.background(PillTint).background(PillSheen)
                              else Modifier.background(if (up) Accent else Dim))
                        .padding(horizontal = 8.dp, vertical = 2.dp))
            }
        }
        if (showTitle) Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(start = if (titleAtStart) 8.dp else 6.dp, end = 6.dp, top = 8.dp, bottom = if (progress > 0f) 18.dp else 8.dp),
            horizontalAlignment = if (titleAtStart) Alignment.Start else Alignment.CenterHorizontally
        ) {
            Text(s.title, color = TextMain, fontSize = 12.sp, lineHeight = 15.sp, textAlign = if (titleAtStart) TextAlign.Start else TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            sub?.let { Text(it, color = Muted, fontSize = 10.sp, maxLines = 1) }
        }
    }
}

fun LazyGridScope.full(content: @Composable () -> Unit) = item(span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
fun SectionTitle(text: String, onMore: (() -> Unit)? = null, top: androidx.compose.ui.unit.Dp = 14.dp) =
    Row(Modifier.fillMaxWidth().padding(top = top, bottom = 10.dp).then(if (onMore != null) Modifier.clickable(onClick = onMore) else Modifier),
        verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (onMore != null) Row(Modifier.glass(50.dp).clickable(onClick = onMore).padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Semua", color = TextMain, fontSize = 12.sp)
            Icon(Ic.Right, null, tint = TextMain, modifier = Modifier.padding(start = 2.dp).size(16.dp))
        }
    }

/** Naik setiap ikon tab yang sedang aktif diketuk lagi. */
object NavRefresh { var tick by androidx.compose.runtime.mutableIntStateOf(0) }

/**
 * Tarik ke bawah untuk menyegarkan (gaya iOS): seluruh isi ikut turun, spinner garis muncul di celah atas, bertahan
 * selama memuat, lalu isi naik lagi. Hanya aktif saat isi sudah di posisi paling atas.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PullRefresh(refreshing: Boolean, onRefresh: () -> Unit, modifier: Modifier = Modifier, indicatorTop: androidx.compose.ui.unit.Dp = 0.dp, shift: Boolean = true, content: @Composable BoxScope.() -> Unit) {
    val state = rememberPullToRefreshState()
    val refresh by androidx.compose.runtime.rememberUpdatedState(onRefresh)
    val start = androidx.compose.runtime.remember { NavRefresh.tick }
    androidx.compose.runtime.LaunchedEffect(NavRefresh.tick) { if (NavRefresh.tick != start) refresh() }
    val gap = 72.dp // jarak turun isi saat memuat
    PullToRefreshBox(
        isRefreshing = refreshing, onRefresh = onRefresh, modifier = modifier, state = state,
        indicator = {
            RefreshSpokes(refreshing, { state.distanceFraction },
                Modifier.align(Alignment.TopCenter).padding(top = indicatorTop + (gap - 22.dp) / 2).size(22.dp))
        }
    ) {
        // distanceFraction dibaca di graphicsLayer: gerakan tarik tidak memicu recomposition.
        Box(Modifier.fillMaxSize().graphicsLayer { if (shift) translationY = state.distanceFraction * gap.toPx() }, content = content)
    }
}

/** Spinner 8 garis: bertambah satu per satu saat ditarik, lalu berputar selama memuat. */
@Composable
private fun RefreshSpokes(refreshing: Boolean, pull: () -> Float, modifier: Modifier) {
    val spin = androidx.compose.animation.core.rememberInfiniteTransition(label = "spokes").animateFloat(
        0f, 8f,
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(800, easing = androidx.compose.animation.core.LinearEasing)),
        label = "step"
    )
    androidx.compose.foundation.Canvas(modifier) {
        val f = pull().coerceIn(0f, 1f)
        if (f <= 0.02f) return@Canvas
        val shown = if (refreshing) 8 else (f * 8f).toInt()
        val head = spin.value.toInt()
        val r = size.minDimension / 2f
        for (i in 0 until shown) {
            // Saat memuat: garis "kepala" paling terang, di belakangnya memudar.
            val alpha = if (refreshing) 1f - ((head - i + 8) % 8) * 0.11f else 0.8f
            rotate(i * 45f) {
                drawLine(Color.White, Offset(center.x, center.y - r * 0.48f), Offset(center.x, center.y - r * 0.92f),
                    strokeWidth = r * 0.2f, cap = StrokeCap.Round, alpha = alpha * f)
            }
        }
    }
}

@Composable
fun Header(onSearch: () -> Unit, onBack: (() -> Unit)? = null) =
    // Profil hanya di Beranda (tanpa onBack). Dengan onBack (halaman detail) = bilah polos: kembali + cari + notifikasi.
    if (onBack == null) Row(Modifier.fillMaxWidth().height(68.dp).padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        HeaderProfile(Modifier.weight(1f))
        HeaderActions(onSearch, streak = true)
    } else Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack) { Icon(Ic.Left, "Kembali", tint = TextMain) }
        Spacer(Modifier.weight(1f))
        HeaderActions(onSearch, streak = false)
    }

/** Api streak (opsional), cari, dan notifikasi: sama di header profil dan bilah ringkas. */
@Composable
private fun HeaderActions(onSearch: () -> Unit, streak: Boolean) {
    val ic = if (streak) 28.dp else 26.dp // Beranda sedikit lebih besar daripada bilah halaman detail
    if (streak && !Auth.isGuest) StreakChip()
    IconButton(onSearch) { Icon(Ic.Search, "Cari", tint = Muted, modifier = Modifier.size(ic)) }
    val openNotif = LocalOpenNotif.current
    IconButton(openNotif) {
        val n = NotifState.unread
        if (n > 0) BadgedBox({
            Badge(containerColor = Color(0xFFF0706A), contentColor = Color.White) { Text(if (n > 99) "99+" else "$n") }
        }) { Icon(Ic.Bell, "Notifikasi", tint = Muted, modifier = Modifier.size(ic)) }
        else Icon(Ic.Bell, "Notifikasi", tint = Muted, modifier = Modifier.size(ic))
    }
}

/** Posisi gulir Beranda (px) untuk menggeser cahaya latar di belakang status bar bersama header profil. */
object HomeGlow { var offset by mutableFloatStateOf(0f); var compact by mutableStateOf(false) }
val HeaderGlow = Brush.verticalGradient(listOf(Color(0xFF2F2F2F), Color(0xFF242424), Bg))

/** Kiri header: foto profil berbingkai cincin progres XP, nama + lencana status, lalu lencana level dan EXP sekarang/maks. Ketuk = buka menu akun. */
@Composable
private fun HeaderProfile(modifier: Modifier = Modifier) {
    if (Auth.isGuest) {
        Row(modifier.clip(R6).clickable { Auth.menuOpen = true }.padding(vertical = 4.dp, horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(androidx.compose.foundation.shape.CircleShape).background(CardBg), Alignment.Center) {
                Icon(Ic.Person, "Akun", tint = Muted, modifier = Modifier.size(26.dp))
            }
            Column(Modifier.padding(start = 12.dp)) {
                Text("Pengunjung", color = TextMain, fontSize = 17.sp)
                Text("Ketuk untuk masuk", color = Muted, fontSize = 12.sp)
            }
        }
        return
    }
    val u = Auth.user
    val frac by animateFloatAsState(if (u == null) 0f else (u.levelXp.toFloat() / u.levelNeed.coerceAtLeast(1)).coerceIn(0f, 1f), tween(700), label = "xp")
    Row(modifier.clip(R6).clickable { Auth.menuOpen = true }.padding(vertical = 4.dp, horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(54.dp).drawBehind {
            val w = 3.dp.toPx(); val box = Size(size.width - w, size.height - w); val at = Offset(w / 2, w / 2)
            drawArc(Color(0xFF2C2C2E), 0f, 360f, false, at, box, style = Stroke(w))
            if (frac > 0f) drawArc(Color.White, -90f, 360f * frac, false, at, box, style = Stroke(w, cap = StrokeCap.Round))
        }, Alignment.Center) {
            if (u != null && u.avatarV > 0) Avatar(u.id, u.username, u.avatarV, 45.dp)
            else Box(Modifier.size(45.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xFF2C2C2E)), Alignment.Center) {
                Icon(Ic.Person, "Akun", tint = Muted, modifier = Modifier.size(26.dp))
            }
        }
        Column(Modifier.weight(1f, fill = false).padding(start = 12.dp), verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(u?.name ?: "Masuk", color = TextMain, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = 21.sp, modifier = Modifier.weight(1f, fill = false))
                if (u != null) {
                    StatusBadges(u.verified && !u.verifiedHidden, u.isOwner, size = 15.dp)
                    if (u.isOwner) AdminPill(Modifier.padding(start = 6.dp)) else if (u.premium) PlusPill(Modifier.padding(start = 6.dp))
                }
            }
            if (u != null) Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                LaunchedEffect(u.id) { CoinStore.refresh() }
                CoinIcon(13.dp)
                Text(java.text.NumberFormat.getIntegerInstance(Lang.locale).format(CoinStore.balance ?: u.coins), color = TextMain, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1, modifier = Modifier.padding(start = 4.dp))
                Box(Modifier.padding(horizontal = 6.dp).width(1.dp).height(10.dp).background(Color(0xFF3A3A3C)))
                LevelChip(u.level, size = 10, compact = true)
                Text("${u.levelXp}/${u.levelNeed} XP", color = Muted, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 5.dp))
            }
        }
    }
}

@Composable
fun Chip(text: String, on: Boolean, onClick: () -> Unit) =
    Text(text, fontSize = 14.sp, color = if (on) OnAccent else Muted, maxLines = 1,
        modifier = Modifier.clip(R6).then(if (on) Modifier.background(Accent) else Modifier.border(1.dp, Color(0xFF3E3E3E), R6))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp))

val SPOTLIGHT_HEIGHT = 208.dp

/**
 * Sorotan beranda. Lebih lebar dan tinggi dari sebelumnya, dengan efek khas:
 *  - parallax: latar & sampul bergeser beda kecepatan saat digeser, halaman lain memudar halus
 *  - indikator halaman yang terisi sebagai hitung mundur ke halaman berikutnya
 */
@Composable
fun Spotlight(items: List<Series>, onOpen: (Series) -> Unit) {
    val pager = rememberPagerState { items.size }
    val ctx = LocalContext.current
    // Geser otomatis. Dihentikan selagi disentuh, lalu mulai lagi. Animasi yang terpotong (sentuhan, pindah layar)
    // dirapikan ke halaman terdekat supaya sorotan tidak nyangkut di tengah atau berhenti bergeser.
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged, items.size) {
        if (dragged || items.size < 2) return@LaunchedEffect
        while (true) {
            delay(400)
            while (pager.isScrollInProgress) delay(100)
            if (kotlin.math.abs(pager.currentPageOffsetFraction) > 0.001f) {
                runCatching { pager.animateScrollToPage(pager.currentPage) }
                currentCoroutineContext().ensureActive()
                continue
            }
            delay(4600)
            if (!pager.isScrollInProgress) {
                runCatching { pager.animateScrollToPage((pager.currentPage + 1) % items.size) }
                currentCoroutineContext().ensureActive()
            }
        }
    }
    val corner = 20.dp
    // Sudut tumpul ada di bingkai luar, bukan di tiap halaman, supaya saat digeser tidak ada celah hitam atau sudut lancip.
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(corner)).background(CardBg)) {
        HorizontalPager(pager, Modifier.fillMaxWidth().height(SPOTLIGHT_HEIGHT), key = { items[it].id }) { i ->
            val s = items[i]
            Box(
                Modifier.fillMaxSize().clipToBounds().background(CardBg).clickable { onOpen(s) }
            ) {
                // sampul penuh di sisi kanan (parallax), melebur ke gelap di kiri tempat judul
                Img(
                    s.cover, s.provider,
                    Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.74f).graphicsLayer {
                        val o = (pager.currentPage - i) + pager.currentPageOffsetFraction
                        translationX = -o * size.width * 0.18f
                        scaleX = 1.08f; scaleY = 1.08f
                    },
                    maxW = 720, align = Alignment.TopCenter
                )
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
                    0f to Color(0xFF111215), 0.28f to Color(0xFF111215), 0.40f to Color(0xE6111215), 0.52f to Color(0x99111215),
                    0.64f to Color(0x52111215), 0.76f to Color(0x1F111215), 0.88f to Color.Transparent)))
                // peredup tipis + gelap di bawah, supaya sampul yang putih tidak menyilaukan di tema hitam
                Box(Modifier.fillMaxSize().background(Color(0x26000000)))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color(0x99111215))))
                Column(Modifier.fillMaxWidth(0.68f).fillMaxHeight().padding(start = 16.dp, top = 12.dp, bottom = 24.dp), verticalArrangement = Arrangement.Center) {
                    Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0x99202024)).padding(start = 7.dp, end = 10.dp, top = 3.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("🔥", fontSize = 11.sp, lineHeight = 13.sp)
                        Text("Trending #${i + 1}", color = TextMain, fontSize = 10.sp, lineHeight = 13.sp, maxLines = 1, modifier = Modifier.padding(start = 4.dp))
                    }
                    Text(s.title, color = TextMain, fontSize = 17.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                    if (s.genres.isNotEmpty()) Text(s.genres.take(3).joinToString(" • "), color = Color(0xFFC7C7CC), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                    Row(Modifier.padding(top = 9.dp).clip(RoundedCornerShape(50)).background(Color.White).padding(start = 16.dp, end = 10.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Baca Sekarang", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Icon(Ic.Right, null, tint = Color.Black, modifier = Modifier.padding(start = 6.dp).size(16.dp))
                    }
                }
            }
        }
        Row(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(items.size) { i ->
                val on = i == pager.currentPage
                val w by animateDpAsState(if (on) 14.dp else 6.dp, tween(220), label = "dotw")
                Box(Modifier.width(w).height(6.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (on) Color.White else Color(0xFF5A5A5E)))
            }
        }
    }
}

/** Grid 3 kolom (jarak 7dp seperti referensi) + infinite scroll. `header` = item full-width di atas grid. */
@Composable
fun SeriesGrid(vm: PagedVm, onOpen: (Series) -> Unit, upCount: Int = 0, modifier: Modifier = Modifier, warm: Boolean = false, showRating: Boolean = true,
               state: LazyGridState = rememberLazyGridState(), header: LazyGridScope.() -> Unit = {}) {
    val st = state
    if (warm) LaunchedEffect(st) {
        snapshotFlow { st.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String } }
            .distinctUntilChanged()
            .collectLatest { ids ->
                delay(300)
                val list = vm.items
                val last = ids.lastOrNull()?.let { id -> list.indexOfFirst { it.id == id } } ?: -1
                if (last >= 0) list.subList(maxOf(0, last - 8), minOf(list.size, last + 7)).forEach { Net.prefetchSeries(it.id) }
            }
    }
    val near by remember { derivedStateOf { val l = st.layoutInfo; (l.visibleItemsInfo.lastOrNull()?.index ?: 0) >= l.totalItemsCount - 15 } }
    LaunchedEffect(near, vm.items.size) { if (near) vm.more() }
    LazyVerticalGrid(GridCells.Fixed(3), modifier, st, PaddingValues(12.dp, 0.dp, 12.dp, 16.dp + LocalNavSpace.current),
        verticalArrangement = Arrangement.spacedBy(7.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        header()
        if (vm.items.isEmpty() && vm.loading) items(9) { Box(Modifier.aspectRatio(COVER_RATIO).background(CardBg, R6).clip(R6).shimmer()) }
        itemsIndexed(vm.items, key = { _, s -> s.id }, contentType = { _, _ -> "card" }) { i, s -> SeriesCard(s, i < upCount, showRating = showRating) { onOpen(s) } }
        if (vm.loading && vm.items.isNotEmpty()) full {
            LoadingIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp), 84.dp)
        }
        vm.error?.let { e -> full {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(e, color = Muted, textAlign = TextAlign.Center)
                TextButton(vm::retry) { Text("Coba lagi", color = Accent) }
            }
        } }
    }
}

@Composable
fun GenderMark(gender: String, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 18.dp) {
    val male = gender == "male"
    if (!male && gender != "female") return
    Icon(if (male) Ic.Male else Ic.Female, if (male) "Cowok" else "Cewek", tint = if (male) Color(0xFF7FB0F0) else Color(0xFFF2799F), modifier = modifier.size(size))
}


/**
 * Kartu abu ala menu iOS (diukur dari gambar referensi): isi datar #373737 yang sedikit transparan di aslinya, tanpa gradasi dan tanpa bingkai.
 * Kesan "bercahaya" datang dari abu yang lebih terang daripada latar hitam; pemisah antar baris digambar terpisah (lihat menuDividers/SetDivider).
 */
fun Modifier.glowCard(shape: androidx.compose.ui.graphics.Shape): Modifier = this
    .clip(shape)
    .background(ProfCard)
