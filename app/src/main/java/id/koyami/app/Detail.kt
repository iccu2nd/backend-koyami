@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package id.koyami.app

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import kotlinx.coroutines.Job
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.graphics.graphicsLayer
import android.os.Build
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntSize
import android.view.View
import android.view.WindowInsetsController

@Composable
private fun Failed(onRetry: () -> Unit) = Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
    Text("Gagal memuat", color = Muted); TextButton(onRetry) { Text("Coba lagi", color = Accent) }
}

private fun isoMillis(iso: String?): Long? {
    if (iso == null || iso.length < 19) return null
    return runCatching {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(iso.substring(0, 19))!!.time
    }.getOrNull()
}

private fun relTime(iso: String?): String? {
    val t = isoMillis(iso) ?: return null
    val m = (System.currentTimeMillis() - t) / 60000
    return when {
        m < 1 -> "Baru saja"; m < 60 -> "$m menit lalu"; m < 1440 -> "${m / 60} jam lalu"; m < 10080 -> "${m / 1440} hari lalu"
        m < 43200 -> "${m / 10080} minggu lalu"; m < 525600 -> "${m / 43200} bulan lalu"; else -> "${m / 525600} tahun lalu"
    }
}

private fun chapterDate(iso: String?): String? {
    val rel = relTime(iso) ?: return null
    val t = isoMillis(iso) ?: return rel
    if (System.currentTimeMillis() - t < 30L * 24 * 3600 * 1000) return rel
    return "$rel (${SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date(t))})"
}

@Composable
private fun PillButton(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, filled: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val fg = if (filled) OnAccent else Accent
    // "Pop": ikon membesar dari kecil lalu memantul sedikit, hanya bila ikonnya berganti tak lama setelah tombol diketuk
    // (bukan saat status favorit selesai dimuat dari jaringan).
    val pop = remember { androidx.compose.animation.core.Animatable(1f) }
    var clickedAt by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    var shown by remember { mutableStateOf(icon) }
    androidx.compose.runtime.LaunchedEffect(icon) {
        if (icon != shown) {
            shown = icon
            if (System.currentTimeMillis() - clickedAt < 1500L) {
                pop.snapTo(0.55f)
                pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.35f, stiffness = 450f))
            }
        }
    }
    Row(modifier.alpha(if (enabled) 1f else 0.45f).height(46.dp).clip(CircleShape).then(if (filled) Modifier.background(Accent) else Modifier.border(1.5.dp, Color(0xFFEAEAEA), CircleShape))
        .clickable(enabled = enabled) { clickedAt = System.currentTimeMillis(); onClick() }.padding(horizontal = 14.dp), Arrangement.Center, Alignment.CenterVertically) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value })
        Text(text, color = fg, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp))
    }
}

private data class GenreSize(val font: Float, val padH: Int, val padV: Int, val gap: Int)
private val GenreSz = GenreSize(12f, 13, 5, 7)
private val ChipShape = RoundedCornerShape(50)
private val ChipEdge = Color(0x2EFFFFFF)

@Composable
private fun GenrePill(name: String, sz: GenreSize, onClick: () -> Unit) =
    Text(name, color = Color(0xFFD5D6DC), fontSize = sz.font.sp, lineHeight = (sz.font + 4f).sp, maxLines = 1,
        modifier = Modifier.clip(ChipShape).background(Color(0x0DFFFFFF)).clickable(onClick = onClick).padding(horizontal = sz.padH.dp, vertical = sz.padV.dp))

@Composable
private fun RoundAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, active: Boolean, enabled: Boolean = true, onClick: () -> Unit) =
    Box(Modifier.size(52.dp).clip(CircleShape).background(if (active) Color(0x40FFFFFF) else Color(0x1AFFFFFF)).clickable(enabled = enabled, onClick = onClick), Alignment.Center) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(22.dp))
    }

private val TabNames = listOf("Sinopsis", "Chapter", "Komentar")

/** Tiga tab sama lebar: teks saja, penanda aksen tipis di bawah tab aktif. */
@Composable
private fun DetailTabs(tab: Int, onTab: (Int) -> Unit, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth().height(48.dp)) {
    TabNames.forEachIndexed { i, t ->
        Box(Modifier.weight(1f).fillMaxHeight().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onTab(i) }, Alignment.Center) {
            // Garis selebar teksnya.
            Box(Modifier.width(IntrinsicSize.Max).fillMaxHeight(), Alignment.Center) {
            Text(t, fontSize = 15.sp, color = if (i == tab) Color.White else Muted, maxLines = 1)
            if (i == tab) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)).background(Accent))
            }
        }
    }
}

private val MdEscape = Regex("""\\([\\`*_{}\[\]()<>#+\-.!|~])""")

private object FavCache {
    private var owner: String? = null
    private val ids = HashSet<String>()
    fun of(token: String?): HashSet<String> { if (token != owner) { owner = token; ids.clear() }; return ids }
}

@Composable
private fun SortChip(newestFirst: Boolean, onPick: (Boolean) -> Unit) =
    Row(Modifier.height(36.dp).clip(CircleShape).background(Color(0xFF1C1C1E)).clickable { onPick(!newestFirst) }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Ic.Sort, null, tint = Color(0xFFE5E5EA), modifier = Modifier.size(18.dp))
        Text(if (newestFirst) "Terbaru" else "Terlama", color = Color(0xFFE5E5EA), fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp))
    }

/** Tiga gaya daftar chapter: 0 = Daftar (satu kolom), 1 = Kartu (dua kolom), 2 = Kisi (nomor saja, lima kolom). */
private val ChapterStyles = listOf("Daftar" to Ic.List, "Kartu" to Ic.Cards, "Kisi" to Ic.Tiles)

private fun hasOwnTitle(c: Chap) = c.title.isNotBlank() && !c.title.equals("Chapter ${c.number}", true)

/** Gaya 0 (Daftar): satu baris per chapter, tanpa kotak; penanda kiri = sedang dibaca / sudah dibaca, garis tipis antar baris. */
@Composable
private fun ChapterListRow(c: Chap, read: Boolean, current: Boolean, onClick: () -> Unit, trailing: @Composable () -> Unit) {
    val pct = ReadPos.pct(c.id)
    val date = remember(c.date) { chapterDate(c.date) }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 6.dp, top = 11.dp, bottom = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(26.dp), Alignment.CenterStart) {
            if (current) Icon(Ic.Play, null, tint = Accent, modifier = Modifier.size(14.dp))
            else if (read) Icon(Ic.Check, null, tint = Color(0xFF5B5D66), modifier = Modifier.size(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Chapter ${c.number}", color = if (read && !current) Muted else Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (current) Text("Terakhir", color = OnAccent, fontSize = 10.sp, maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp).clip(CircleShape).background(Accent).padding(horizontal = 7.dp, vertical = 2.dp))
            }
            val ownTitle = c.title.takeIf { hasOwnTitle(c) }
            if (ownTitle != null || date != null || pct != null) Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ownTitle?.let { Text(it, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)) }
                date?.let { Text(it, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)) }
                pct?.let { Text("Dibaca $it%", color = TextMain.copy(alpha = 0.75f), fontSize = 12.sp, maxLines = 1) }
            }
        }
        trailing()
        Spacer(Modifier.width(2.dp))
    }
}

/** Gaya 1 (Kartu): dua kolom; judul, tanggal, bilah kemajuan baca tipis di dasar kartu; chapter terakhir dibaca diberi bingkai putih. */
@Composable
private fun ChapterCard(c: Chap, read: Boolean, current: Boolean, modifier: Modifier, onClick: () -> Unit, trailing: @Composable () -> Unit) {
    val pct = ReadPos.pct(c.id)
    val date = remember(c.date) { chapterDate(c.date) }
    val shape = RoundedCornerShape(14.dp)
    Box(modifier.clip(shape).background(CardBg).border(1.dp, if (current) Accent.copy(alpha = 0.75f) else Color.Transparent, shape).clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(top = 11.dp, bottom = 13.dp)) {
                Text("Chapter ${c.number}", color = if (read && !current) Muted else Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (hasOwnTitle(c)) Text(c.title, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                if (date != null) Text(date, color = Color(0xFF7D7F88), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            }
            trailing()
        }
        if (pct != null) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(pct / 100f).height(3.dp).background(Accent.copy(alpha = 0.85f)))
    }
}

/** Gaya 2 (Kisi): hanya nomor; yang sedang dibaca terisi putih, yang sudah dibaca redup, titik hijau = sudah diunduh. */
@Composable
private fun ChapterTile(label: String, read: Boolean, current: Boolean, saved: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(modifier.height(48.dp).clip(shape).background(if (current) Accent else CardBg).then(if (current) Modifier else Modifier.background(CardBg, shape)).clickable(onClick = onClick), Alignment.Center) {
        Text(label, color = if (current) OnAccent else if (read) Color(0xFF6E707A) else Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Clip, modifier = Modifier.padding(horizontal = 2.dp))
        if (saved) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(5.dp).clip(CircleShape).background(Green))
    }
}

@Composable
private fun StatusLabel(label: String, status: String?) {
    val dot = when (status) { "ongoing" -> Green; "hiatus" -> Color(0xFFFFB800); else -> Color(0xFF8B8D96) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(dot))
        Text(label, color = Muted, fontSize = 13.sp, maxLines = 1, modifier = Modifier.padding(start = 6.dp))
    }
}

// ------------------------------------------------------------------ DETAIL KOMIK (mengikuti layout Siikomik)
@Composable
private fun LazyLoader() =
    LoadingIndicator(Modifier.fillMaxWidth().padding(vertical = 20.dp), 96.dp)

@Composable
private fun RetryBox(text: String, onRetry: () -> Unit) =
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, color = Muted); TextButton(onRetry) { Text("Coba lagi", color = Accent) }
    }

/** Ikon ambil ulang: dua panah melingkar (refresh); berputar saat memuat, redup bila jatah harian habis. */
@Composable
private fun RefetchIcon(busy: Boolean, left: Int, size: Dp, modifier: Modifier = Modifier) {
    val spin = if (busy) {
        val t = rememberInfiniteTransition(label = "refetch")
        t.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "rot")
    } else null
    val tint = if (left > 0 || busy) Color.White else Color(0xFF595959)
    // State dibaca di dalam graphicsLayer (fase layer): memutar ikon tidak menyusun ulang komposisi tiap frame.
    Icon(Ic.Refetch, "Ambil ulang chapter", modifier.size(size).graphicsLayer { rotationZ = spin?.value ?: 0f }, tint = tint)
}

/** Jumlah ReaderScreen yang sedang aktif; selama > 0 semua dialog/sheet ikut menyembunyikan bilah sistem. */
object Immersive { var readers = 0 }

/** Dipanggil di dalam sheet/dialog: jendelanya sendiri ikut menyembunyikan status & navigation bar, supaya tidak muncul pita warna & layar tidak bergeser. */
@Composable
fun KeepBarsHidden() {
    val v = LocalView.current
    DisposableEffect(v) {
        fun hide() {
            if (Immersive.readers <= 0) return
            val root = v.rootView
            if (Build.VERSION.SDK_INT >= 30) {
                root.windowInsetsController?.let {
                    it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    it.hide(android.view.WindowInsets.Type.systemBars())
                }
            } else {
                @Suppress("DEPRECATION")
                root.systemUiVisibility = View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            }
        }
        val l = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(x: View) = hide()
            override fun onViewDetachedFromWindow(x: View) {}
        }
        v.addOnAttachStateChangeListener(l)
        if (v.isAttachedToWindow) hide()
        onDispose {
            v.removeOnAttachStateChangeListener(l)
            if (Immersive.readers > 0) {
                var a = v.context
                while (a is ContextWrapper && a !is Activity) a = a.baseContext
                (a as? Activity)?.window?.let { w -> WindowCompat.getInsetsController(w, w.decorView).hide(WindowInsetsCompat.Type.systemBars()) }
            }
        }
    }
}


@Composable
private fun RefetchConfirm(what: String, left: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) =
    KoPopup("Ambil ulang $what?", onDismiss, "Ambil data terbaru. Sisa $left kali", "Ambil ulang", "Batal", onConfirm = onConfirm) { KeepBarsHidden() }

@OptIn(ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun DetailScreen(id: String, onBack: () -> Unit, onGenre: (String) -> Unit, onChapter: (seriesId: String, chapterId: String) -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    // Detail yang pernah dibuka langsung tampil dari cache memori; data terbaru tetap diambil di belakang layar.
    val res by produceState<Result<Detail>?>(Net.detailCache[id]?.let { Result.success(it) }, id, tick) {
        if (tick > 0) value = null
        // Baru saja dibuka (masih segar) -> pakai yang ada, tanpa request. Sudah lewat -> ambil lagi dan ganti bila ada yang baru.
        if (tick == 0 && value != null && Net.isFresh("detail:$id", Net.DETAIL_FRESH_MS)) return@produceState
        // Belum ada di memori -> coba disk dulu (tampil instan, juga saat offline), lalu segarkan dari server.
        if (value == null) Net.loadDetailDisk(id)?.let { value = Result.success(it) }
        val r = runCatching { Net.detail(id) }
        r.getOrNull()?.let { Net.storeDetail(id, it); Net.markFresh("detail:$id") }
        if (r.isSuccess || value == null) value = r
    }
    // Info dasar dari kartu yang diklik / pustaka -> header detail muncul seketika, tanpa menunggu server.
    val pv = remember(id) { Net.previews[id] ?: Library.entries[id]?.toSeries() }
    var tab by rememberSaveable { mutableIntStateOf(1) } // 0 Synopsis, 1 Chapter, 2 Komentar
    ReaderPrefs.init(LocalContext.current.applicationContext)
    val newestFirst = ReaderPrefs.newestFirst
    // Tarik ke bawah (seperti Chrome): ambil ulang detail + komentar tanpa mengosongkan layar; hasil terbaru menggantikan yang lama.
    var fresh by remember(id) { mutableStateOf<Detail?>(null) }
    var refreshing by remember(id) { mutableStateOf(false) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val d = fresh ?: res?.getOrNull()
    val failed = res != null && d == null
    val entry = Library.entries[id]
    val readSet = remember(entry?.read) { entry?.read?.let { HashSet(it) }.orEmpty() }

    val title = d?.title?.takeIf { it.isNotBlank() } ?: pv?.title.orEmpty()
    val cover = d?.cover?.takeIf { it.isNotBlank() } ?: pv?.cover.orEmpty()
    val provider = d?.provider?.takeIf { it.isNotBlank() } ?: pv?.provider.orEmpty()
    val genres = d?.genres?.takeIf { it.isNotEmpty() } ?: pv?.genres.orEmpty()
    val rating = d?.rating ?: pv?.rating
    val type = d?.type ?: pv?.type

    val chapters = remember(d, newestFirst) { d?.let { if (newestFirst) it.chapters else it.chapters.asReversed() }.orEmpty() }
    val pairRows = remember(chapters) { chapters.chunked(2) }
    val gridRows = remember(chapters) { chapters.chunked(5) }
    val author = d?.author.orEmpty()
    val statusLabel = when (d?.status) { "ongoing" -> "OnGoing"; "completed" -> "Tamat"; "hiatus" -> "Hiatus"; else -> d?.status.orEmpty() }
    val resumeId = entry?.lastChapterId
    val resume = d?.chapters?.firstOrNull { it.id == resumeId }
    val first = d?.chapters?.lastOrNull()
    val last = d?.chapters?.firstOrNull()
    val saved = entry?.bookmarked == true
    val useResume = resumeId != null && (d == null || resume != null)
    fun open(c: Chap) { d?.let { Library.open(it, c) }; onChapter(id, c.id) }
    var dlSheet by remember { mutableStateOf(false) }
    if (dlSheet && d != null) DownloadSheet(d, resumeId) { dlSheet = false }
    var fav by remember(id) { mutableStateOf(id in FavCache.of(Auth.token)) }
    var favTouched by remember(id) { mutableStateOf(false) }
    var favJob by remember(id) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    LaunchedEffect(id, Auth.token) {
        if (Auth.token != null && !Auth.isGuest) runCatching { Net.api.myFavorites().data.items.map { it.seriesId } }.onSuccess {
            if (!favTouched) { val set = FavCache.of(Auth.token); set.clear(); set.addAll(it); fav = id in set }
        }
    }
    val tapTick = rememberTick()
    fun toggleFav() {
        if (Auth.token == null || Auth.isGuest) return toast(ctx, "Masuk dulu untuk memakai Favorit")
        tapTick()
        val on = !fav
        val set = FavCache.of(Auth.token)
        val previous = favJob
        fav = on; favTouched = true
        if (on) set.add(id) else set.remove(id)
        favJob = kotlinx.coroutines.MainScope().launch {
            previous?.join()
            try { Net.api.setFavorite(FavReq(id, on)) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { fav = !on; if (on) set.remove(id) else set.add(id); toast(ctx.applicationContext, e.friendly()) }
        }
    }
    var folderDialog by remember { mutableStateOf(false) }
    if (folderDialog) FolderPickerDialog(entry?.takeIf { saved }?.folder, saved,
        { f -> Library.setBookmark(id, title, cover, provider, f); folderDialog = false }, { Library.removeBookmark(id); folderDialog = false }, { folderDialog = false })
    var more by remember { mutableStateOf(false) }
    var shareOpen by remember { mutableStateOf(false) }
    if (shareOpen) ShareComicDialog(Series(id, provider, title, cover)) { shareOpen = false }
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    // Chapter yang kemungkinan dibuka ("Lanjutkan" / "Baca awal") disiapkan lebih dulu supaya terbuka instan.
    LaunchedEffect(d) { if (d != null) (resumeId ?: first?.id)?.let { Net.prefetchChapter(it) } }
    LaunchedEffect(d, saved) { if (d != null && saved) Updates.markSeen(id, d) }
    // Komentar seri disiapkan diam-diam sesaat setelah halaman tampil (1 request kecil, tidak berebut dengan cover/chapter),
    // jadi saat tab Komentar dibuka isinya sudah ada. Membuka tab hanya menyegarkan bila data > 30 dtk.
    val feed = remember(id) { Comments.of("s:$id") }
    LaunchedEffect(id) { delay(700); feed.refresh() }
    LaunchedEffect(d) { d?.let { feed.origin = CommentOrigin(id, it.title, it.cover, it.provider) } }
    LaunchedEffect(tab) { if (tab == 2) feed.refresh() }
    val refresh: () -> Unit = {
        if (!refreshing) {
            refreshing = true
            scope.launch {
                try {
                    val r = runCatching { Net.detail(id) }
                    val nd = r.getOrNull()
                    if (nd != null) { Net.storeDetail(id, nd); Net.markFresh("detail:$id"); fresh = nd }
                    else if (d == null) tick++
                    else toast(ctx, "Gagal memuat ulang")
                    feed.refresh(force = true)
                    Library.syncNow()
                } finally { refreshing = false }
            }
        }
    }
    // Datang dari notifikasi komentar: buka tab Komentar, cari komentarnya, gulir dan sorot.
    val listState = rememberLazyListState()
    LaunchedEffect(id) { CommentFocus.take("s:$id")?.let { (cid, pid) -> tab = 2; feed.locate(cid, pid) } }
    ScrollToFocusedComment(feed, listState, tab == 2)

    // Layar penuh: konten digambar sampai ke tepi atas & bawah (di balik status/navigation bar). Hanya tombol kembali yang tersisa di atas.
    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val imeOpen = WindowInsets.ime.getBottom(density) > 0
    val backBarH = 56.dp
    // Tab Komentar: kolom tulis menempel di dasar layar (di atas keyboard); daftar diberi ruang setinggi kolom itu.
    var composerPx by remember { mutableIntStateOf(0) }
    val composerH = with(density) { composerPx.toDp() }
    val topExtra = statusTop + backBarH
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 260 } }
    val stuck by remember { derivedStateOf { listState.firstVisibleItemIndex >= 1 } }
    val scrimA by androidx.compose.animation.core.animateFloatAsState(if (scrolled) 1f else 0f, tween(160), label = "scrim")
    Box(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
        val heroH = minOf(maxWidth * 0.75f, (maxHeight - topExtra) * 0.36f)
        val extraPx = with(density) { topExtra.roundToPx() }
        val heroPx = with(density) { heroH.roundToPx() } + extraPx
        val padPx = with(density) { 12.dp.roundToPx() }
        PullRefresh(refreshing, refresh, Modifier.fillMaxSize(), indicatorTop = (statusTop - 12.dp).coerceAtLeast(0.dp), shift = false) {
        LazyColumn(Modifier.fillMaxSize().imePadding(), listState, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 0.dp, bottom = (if (tab == 2) composerH + 8.dp else 24.dp) + if (imeOpen) 0.dp else navBottom)) {
            // Kepala = SATU item: background hero ada di dalamnya (digambar di belakang, melebar penuh sampai ke tepi atas/kiri/kanan),
            // jadi ikut bergulir bersama isi secara mulus. Dulu hero digeser manual lewat translationY dan melompat saat item pertama lewat.
            item("head") {
                Box(Modifier.fillMaxWidth().padding(top = topExtra + 12.dp)) {
                    if (cover.isNotBlank()) Box(Modifier.layout { m, c ->
                        val p = m.measure(Constraints.fixed(c.maxWidth + padPx * 2, heroPx))
                        layout(c.maxWidth, 0) { p.place(-padPx, -padPx - extraPx) }
                    }) {
                        Img(cover, provider, Modifier.fillMaxSize(), maxW = 900, q = 80, align = BiasAlignment(0f, -0.2f))
                        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(0f to Bg.copy(alpha = 0.6f), 0.35f to Bg.copy(alpha = 0.76f), 0.6f to Bg.copy(alpha = 0.92f), 0.85f to Bg.copy(alpha = 0.99f), 1f to Bg)))
                    }
                    Column {
                        if (cover.isNotBlank()) Spacer(Modifier.height(heroH * 0.06f))
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Img(cover, provider, Modifier.coverFlyTarget(id).width(124.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(14.dp)).background(CardBg, RoundedCornerShape(14.dp)), maxW = 480)
                            // Setinggi cover: semua info berkumpul rapat di bawah, sejajar dasar cover.
                            Column(Modifier.weight(1f).heightIn(min = 186.dp), verticalArrangement = Arrangement.Bottom) {
                                Text(title, color = TextMain, fontSize = 20.sp, lineHeight = 26.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                                if (author.isNotBlank()) Text(author, color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                                val kind = type?.takeIf { it.isNotBlank() }?.replaceFirstChar { c -> c.uppercase() }
                                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    rating?.takeIf { it > 0 }?.let { rt ->
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Ic.StarOn, null, tint = Star, modifier = Modifier.size(15.dp))
                                            Text("%.1f".format(rt), color = TextMain, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp))
                                        }
                                    }
                                    if (statusLabel.isNotBlank()) StatusLabel(statusLabel, d?.status)
                                }
                                if (kind != null) Text(kind, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                        // Genre: satu baris selebar layar, bisa digeser.
                        if (genres.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 14.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(GenreSz.gap.dp)) {
                            genres.forEach { gn -> GenrePill(gn, GenreSz) { onGenre(genreSlug(gn)) } }
                        }
                        // Satu baris: tombol baca (utama) + Favorit & Koleksi sebagai tombol bulat.
                        val folder = Library.folderOf(entry?.takeIf { saved })
                        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            val canRead = useResume || first != null
                            Row(Modifier.weight(1f).height(52.dp).clip(CircleShape).background(if (canRead) Color.White else Color(0x40FFFFFF))
                                .clickable(enabled = canRead) { if (useResume) { if (resume != null) open(resume) else resumeId?.let { onChapter(id, it) } } else first?.let { open(it) } }
                                .padding(horizontal = 16.dp), Arrangement.Center, Alignment.CenterVertically) {
                                Icon(Ic.Play, null, tint = Color.Black, modifier = Modifier.size(20.dp))
                                Text(if (useResume) "Lanjutkan Ch. ${entry?.lastChapterNumber.orEmpty()}" + (resumeId?.let { ReadPos.pct(it) }?.let { " ($it%)" } ?: "") else "Baca Sekarang", color = Color.Black, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp))
                            }
                            RoundAction(if (fav) Ic.FavoriteOn else Ic.Favorite, "Favorit", fav) { toggleFav() }
                            RoundAction(if (saved) Ic.Check else Ic.Plus, folder?.let { "Tersimpan di ${it.name}" } ?: if (saved) "Tersimpan" else "Koleksi", saved, enabled = title.isNotBlank()) {
                                tapTick()
                                if (Auth.token == null || Auth.isGuest) Library.toggleBookmark(id, title, cover, provider) else folderDialog = true
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
            // Tab menempel di atas saat menggulir. Saat menempel ia menutup status bar dan memberi ruang untuk tombol kembali di kirinya.
            stickyHeader(key = "tabs") {
                val topPad by androidx.compose.animation.core.animateDpAsState(if (stuck) statusTop else 0.dp, tween(160), label = "tabTop")
                val startPad by androidx.compose.animation.core.animateDpAsState(if (stuck) 52.dp else 0.dp, tween(160), label = "tabStart")
                val endPad by androidx.compose.animation.core.animateDpAsState(if (stuck) 40.dp else 0.dp, tween(160), label = "tabEnd")
                Column(Modifier.layout { m, c ->
                    val w = c.maxWidth + padPx * 2
                    val p = m.measure(Constraints(w, w, 0, c.maxHeight))
                    layout(c.maxWidth, p.height) { p.place(-padPx, 0) }
                }.background(Bg)) {
                    DetailTabs(tab, { tab = it }, Modifier.padding(top = topPad, start = startPad + 12.dp, end = endPad + 12.dp))
                    HorizontalDivider(color = Line, thickness = 1.dp)
                }
            }
            if (tab == 0) {
                item("synopsis") {
                    when {
                        d == null && !failed -> Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.fillMaxWidth().height(12.dp).background(Color(0xFF1C1C1E), R6))
                            Box(Modifier.fillMaxWidth().height(12.dp).background(Color(0xFF1C1C1E), R6))
                            Box(Modifier.fillMaxWidth(0.6f).height(12.dp).background(Color(0xFF1C1C1E), R6))
                        }
                        d == null -> RetryBox("Gagal memuat sinopsis") { tick++ }
                        d.synopsis.isBlank() -> Text("Belum ada sinopsis.", color = Muted, modifier = Modifier.padding(vertical = 18.dp))
                        else -> Column(Modifier.padding(top = 18.dp, bottom = 8.dp)) {
                            Text("Sinopsis", color = TextMain, fontSize = 17.sp)
                            val body = remember(d.synopsis) { d.synopsis.replace(MdEscape, "$1").replace(Regex(" {2,}"), "\n\n") }
                            var expanded by rememberSaveable(id) { mutableStateOf(false) }
                            var cut by remember(d.synopsis) { mutableStateOf(false) }
                            Text(body, color = Color(0xFFD4D4D4), fontSize = 15.sp, lineHeight = 23.sp, maxLines = if (expanded) Int.MAX_VALUE else 6, overflow = TextOverflow.Ellipsis,
                                onTextLayout = { if (!expanded) cut = it.hasVisualOverflow },
                                modifier = Modifier.padding(top = 10.dp).animateContentSize())
                            if (cut || expanded) Text(if (expanded) "Tutup" else "Selengkapnya", color = Accent, fontSize = 14.sp,
                                modifier = Modifier.padding(top = 6.dp).clip(CircleShape).clickable { expanded = !expanded }.padding(horizontal = 4.dp, vertical = 4.dp))
                        }
                    }
                }
            } else if (tab == 1) {
                item {
                    Column(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (d != null) "${d.chapters.size} Chapter" else "Chapter", color = TextMain, fontSize = 17.sp, modifier = Modifier.weight(1f))
                            if (d != null) {
                                // Gaya daftar chapter: satu ikon kecil, ketuk untuk berganti Daftar -> Kartu -> Kisi (ikon mengikuti gaya aktif).
                                if (d.chapters.isNotEmpty()) {
                                    val (styleName, styleIcon) = ChapterStyles[ReaderPrefs.chapterStyle.coerceIn(0, 2)]
                                    Box(Modifier.padding(end = 8.dp).size(36.dp).clip(CircleShape).background(Color(0xFF1C1C1E))
                                        .clickable { ReaderPrefs.setChapterStyle((ReaderPrefs.chapterStyle + 1) % 3) }, Alignment.Center) {
                                        Icon(styleIcon, "Tampilan: $styleName", tint = Color(0xFFE5E5EA), modifier = Modifier.size(18.dp))
                                    }
                                }
                                Box(Modifier.padding(end = 8.dp).size(36.dp).clip(CircleShape).background(Color(0xFF1C1C1E)).clickable(enabled = d.chapters.isNotEmpty()) { dlSheet = true }, Alignment.Center) {
                                    Icon(Ic.Download, "Unduh", tint = Color(0xFFE5E5EA), modifier = Modifier.size(18.dp))
                                }
                                SortChip(newestFirst) { ReaderPrefs.setNewestFirst(it) }
                            }
                        }
                    }
                }
                when {
                    d == null && failed -> item { RetryBox("Gagal memuat chapter") { tick++ } }
                    d == null -> item { LazyLoader() }
                    chapters.isEmpty() -> item { Text("Belum ada chapter.", color = Muted, modifier = Modifier.padding(vertical = 16.dp)) }
                    ReaderPrefs.chapterStyle == 0 -> items(chapters, key = { "l${it.id}" }) { c ->
                        Column {
                            ChapterListRow(c, c.id in readSet, c.id == resumeId, { open(c) }) { DownloadAction(id, title, cover, provider, c) }
                            HorizontalDivider(color = Line, thickness = 1.dp)
                        }
                    }
                    ReaderPrefs.chapterStyle == 2 -> items(gridRows, key = { "g${it.first().id}" }) { row ->
                        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { c -> ChapterTile(c.number, c.id in readSet, c.id == resumeId, c.id in Downloads.doneIds, Modifier.weight(1f)) { open(c) } }
                            repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    else -> items(pairRows, key = { "c${it.first().id}" }) { row ->
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { c ->
                                ChapterCard(c, c.id in readSet, c.id == resumeId, Modifier.weight(1f).fillMaxHeight(), { open(c) }) { DownloadAction(id, title, cover, provider, c) }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            } else {
                item("comment-head", contentType = "head") {
                    Text("Komentar (${feed.shownTotal()})", color = TextMain, fontSize = 18.sp,
                        modifier = Modifier.padding(top = 20.dp, bottom = 4.dp))
                }
                commentItems(feed)
            }
        }
        }
        }
        if (tab == 2) Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Bg).imePadding().navigationBarsPadding()
            .onSizeChanged { composerPx = it.height }) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
            androidx.activity.compose.BackHandler(enabled = feed.pickerOpen) { feed.pickerOpen = false } // Back menutup panel stiker dulu
            CommentComposer(feed, Modifier.padding(horizontal = 12.dp, vertical = 10.dp))
        }
        // Latar tipis di balik status bar saat daftar sudah tergulir, supaya ikon status tetap terbaca.
        if (scrimA > 0f) Box(Modifier.fillMaxWidth().height(statusTop).graphicsLayer { alpha = scrimA }.background(Bg.copy(alpha = 0.92f)))
        // Satu-satunya kontrol di atas: tombol kembali.
        Box(Modifier.padding(top = statusTop + 2.dp, start = 8.dp).size(44.dp).clip(CircleShape).clickable(onClick = onBack), Alignment.Center) {
            Icon(Ic.Left, "Kembali", tint = TextMain, modifier = Modifier.size(26.dp))
        }
        Row(Modifier.align(Alignment.TopEnd).padding(top = statusTop + 2.dp, end = 8.dp)) {
            if (!stuck) Box(Modifier.size(44.dp).clip(CircleShape).clickable(enabled = title.isNotBlank()) { shareOpen = true }, Alignment.Center) {
                Icon(Ic.Share, "Bagikan", tint = TextMain, modifier = Modifier.size(23.dp))
            }
            Box(Modifier.size(44.dp).clip(CircleShape).clickable { more = true }, Alignment.Center) {
                Icon(Ic.More, "Menu", tint = TextMain, modifier = Modifier.size(26.dp))
            }
            KoMenu(more, { more = false }) {
                if (stuck && title.isNotBlank()) KoMenuItem("Bagikan", Ic.Share) { more = false; shareOpen = true }
                KoMenuItem("Muat ulang", Ic.Refresh) { more = false; refresh() }
                KoMenuItem("Salin judul", Ic.Copy) {
                    more = false
                    if (title.isNotBlank()) { clip.setText(androidx.compose.ui.text.AnnotatedString(title)); toast(ctx, "Judul disalin") }
                }
            }
        }
    }
}

private val SheetBg = Color(0xFF1E1E1E)
private val SheetCard = Color(0xFF282828)
private val SheetChip = Color(0xFF373737)
private val SheetText = Color(0xFFDCDCDC)
private val SheetSoft = Color(0xFF282828)
private val Green = Color(0xFF58C98A)
private val speeds = listOf("Lambat" to 70, "Sedang" to 130, "Cepat" to 230)
private val pauses = listOf("Langsung" to 0, "3 dtk" to 3, "5 dtk" to 5)
private val pageDelays = listOf(8000L, 5000L, 3000L) // mode horizontal: jeda per halaman untuk Lambat / Sedang / Cepat
private var resumePlay = false
/** Petunjuk "auto-scroll tidak memberi Coins" cukup sekali per peluncuran app. */
private var autoHintShown = false

object ReaderPrefs {
    private var prefs: SharedPreferences? = null
    var speed by mutableIntStateOf(1); private set
    var pause by mutableIntStateOf(1); private set
    var autoNext by mutableStateOf(true); private set
    /** Infinite scroll: chapter berikutnya tersambung di bawah chapter ini. Hanya berlaku di mode gulir vertikal. */
    var infinite by mutableStateOf(false); private set
    var brightness by mutableStateOf(-1f); private set
    var keepOn by mutableStateOf(true); private set
    var saver by mutableStateOf(false); private set
    var fast by mutableStateOf(false); private set
    /** 0 = Daftar, 1 = Kartu, 2 = Kisi. */
    var chapterStyle by mutableIntStateOf(0); private set
    var horizontal by mutableStateOf(false); private set
    var newestFirst by mutableStateOf(true); private set
    var tapScroll by mutableStateOf(false); private set
    var coinIcon by mutableStateOf(true); private set
    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.getSharedPreferences("reader", Context.MODE_PRIVATE).also { prefs = it }
        speed = p.getInt("s", 1).coerceIn(0, 2); pause = p.getInt("p", 1).coerceIn(0, 2); infinite = p.getBoolean("inf", false); autoNext = p.getBoolean("a", true) || infinite
        brightness = p.getFloat("b", -1f); keepOn = p.getBoolean("k", true); saver = p.getBoolean("d", false); fast = p.getBoolean("f", false); chapterStyle = when { p.contains("cs") -> p.getInt("cs", 0).coerceIn(0, 2); p.contains("g") -> if (p.getBoolean("g", false)) 2 else 1; else -> 0 }; newestFirst = p.getBoolean("n", true); horizontal = p.getBoolean("h", false); tapScroll = p.getBoolean("t", false)
        coinIcon = p.getBoolean("ci", true)
    }
    @JvmName("applyBrightness") fun setBrightness(v: Float) { brightness = v }
    fun saveBrightness() { prefs?.edit()?.putFloat("b", brightness)?.apply() }
    @JvmName("applyKeepOn") fun setKeepOn(v: Boolean) { keepOn = v; prefs?.edit()?.putBoolean("k", v)?.apply() }
    @JvmName("applyNewestFirst") fun setNewestFirst(v: Boolean) { newestFirst = v; prefs?.edit()?.putBoolean("n", v)?.apply() }
    @JvmName("applyTapScroll") fun setTapScroll(v: Boolean) { tapScroll = v; prefs?.edit()?.putBoolean("t", v)?.apply() }
    @JvmName("applyHorizontal") fun setHorizontal(v: Boolean) { horizontal = v; prefs?.edit()?.putBoolean("h", v)?.apply() }
    @JvmName("applyChapterStyle") fun setChapterStyle(i: Int) { chapterStyle = i.coerceIn(0, 2); prefs?.edit()?.putInt("cs", chapterStyle)?.apply() }
    @JvmName("applyCoinIcon") fun setCoinIcon(v: Boolean) { coinIcon = v; prefs?.edit()?.putBoolean("ci", v)?.apply() }
    @JvmName("applySaver") fun setSaver(v: Boolean) { saver = v; prefs?.edit()?.putBoolean("d", v)?.apply(); if (v && fast) setFast(false) }
    // Fast Download dan Hemat data saling meniadakan.
    @JvmName("applyFast") fun setFast(v: Boolean) { fast = v; prefs?.edit()?.putBoolean("f", v)?.apply(); if (v && saver) setSaver(false) }
    @JvmName("applySpeed") fun setSpeed(i: Int) { speed = i; prefs?.edit()?.putInt("s", i)?.apply() }
    @JvmName("applyPause") fun setPause(i: Int) { pause = i; prefs?.edit()?.putInt("p", i)?.apply() }
    @JvmName("applyAutoNext") fun setAutoNext(v: Boolean) { autoNext = v; prefs?.edit()?.putBoolean("a", v)?.apply() }
    @JvmName("applyInfinite") fun setInfinite(v: Boolean) { infinite = v; prefs?.edit()?.putBoolean("inf", v)?.apply() }
    /** Infinite scroll yang benar-benar berlaku (mode horizontal tidak mendukungnya). */
    val infiniteOn: Boolean get() = autoNext && infinite && !horizontal
    val autoNextOn: Boolean get() = autoNext && !infiniteOn
}

/** Chapter yang lebih baru dari [id] menurut daftar chapter (urutan terbaru-dulu atau terlama-dulu dideteksi dari nomornya). */
private fun newerOf(list: List<Chap>, id: String): String? {
    val i = list.indexOfFirst { it.id == id }
    if (i < 0) return null
    val numRe = Regex("""\d+(\.\d+)?""")
    fun num(ch: Chap) = numRe.find(ch.number)?.value?.toDoubleOrNull()
    val a = num(list.first()); val b = num(list.last())
    val desc = if (a != null && b != null) a >= b else true
    return list.getOrNull(if (desc) i - 1 else i + 1)?.id
}

@Composable
private fun ChapterDivider(done: String, next: String) {
    Column(Modifier.fillMaxWidth().background(Color.Black).padding(horizontal = 32.dp, vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF17171A)), Alignment.Center) {
            Icon(Ic.Check, null, tint = TextMain, modifier = Modifier.size(20.dp))
        }
        Text(if (done.isBlank()) "Chapter selesai" else "Chapter $done selesai", color = TextMain, fontSize = 16.sp, modifier = Modifier.padding(top = 12.dp))
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(1.dp).background(Color(0x1FFFFFFF)))
            Text(if (next.isBlank()) "Chapter berikutnya" else "Chapter $next", color = Muted, fontSize = 13.sp, maxLines = 1, modifier = Modifier.padding(horizontal = 14.dp))
            Box(Modifier.weight(1f).height(1.dp).background(Color(0x1FFFFFFF)))
        }
    }
}

@Composable
fun ReaderScreen(seriesId: String, chapterId: String, onBack: () -> Unit, onSeries: () -> Unit, onChapter: (String) -> Unit) {
    ReaderPrefs.init(LocalContext.current.applicationContext)
    CoinClaims.init(LocalContext.current.applicationContext)
    var tick by remember { mutableIntStateOf(0) }
    // Chapter yang sudah diunduh dibaca dari file lokal (tanpa internet); selain itu dari server seperti biasa.
    val local = remember(chapterId) { Downloads.content(chapterId) }
    val res by produceState<Result<Content>?>((local ?: Net.cachedChapter(chapterId))?.let { Result.success(it) }, chapterId, tick) {
        if (local != null) return@produceState
        if (tick > 0) value = null
        // Chapter yang baru dibaca tidak perlu diambil ulang (daftar gambarnya tetap); lewat 10 menit -> cek yang terbaru.
        if (tick == 0 && value != null && Net.isFresh("chapter:$chapterId", Net.CHAPTER_FRESH_MS)) return@produceState
        val r = runCatching { Net.chapter(chapterId) }
        r.getOrNull()?.let { Net.storeChapter(chapterId, it); Net.markFresh("chapter:$chapterId") }
        if (r.isSuccess) { if (value?.getOrNull() != r.getOrNull()) value = r } else if (value == null) value = r
    }
    val ctx = LocalContext.current
    var fresh by remember(chapterId) { mutableStateOf<Content?>(null) }
    var refetching by remember(chapterId) { mutableStateOf(false) }
    var reloadNonce by remember(chapterId) { mutableIntStateOf(0) }
    var left by remember(chapterId) { mutableIntStateOf(Net.refetchLeft("c:$chapterId")) }
    val c = fresh ?: res?.getOrNull()
    val detail by produceState<Detail?>(Net.detailCache[seriesId], seriesId, c != null) {
        if (value == null && c != null) value = Net.loadDetailDisk(seriesId) ?: runCatching { Net.detail(seriesId) }.getOrNull()?.also { Net.storeDetail(seriesId, it) }
    }
    // prev/next dari server bisa kosong/basah: chapter yang tersimpan (cache/unduhan) dibuat saat chapter itu masih yang terbaru, jadi next = null
    // padahal chapter berikutnya sudah terbit. Bila next kosong, ambil daftar chapter terbaru; lalu cari tetangga chapter ini di daftar itu.
    var freshDetail by remember(chapterId) { mutableStateOf<Detail?>(null) }
    LaunchedEffect(chapterId, c != null, c?.next) {
        if (c != null && c.next == null) runCatching { Net.detail(seriesId) }.getOrNull()?.let { Net.storeDetail(seriesId, it); freshDetail = it }
    }
    val chapters = (freshDetail ?: detail)?.chapters.orEmpty()
    val (prevId, nextId) = remember(chapters, chapterId, c?.prev, c?.next) {
        var p = c?.prev
        var n = c?.next
        if ((p == null || n == null) && chapters.isNotEmpty()) {
            val i = chapters.indexOfFirst { it.id == chapterId }
            if (i >= 0) {
                val numRe = Regex("""\d+(\.\d+)?""")
                fun num(ch: Chap) = numRe.find(ch.number)?.value?.toDoubleOrNull()
                val a = num(chapters.first()); val b = num(chapters.last())
                val desc = if (a != null && b != null) a >= b else true // daftar terbaru-dulu (umumnya) atau terlama-dulu
                val older = chapters.getOrNull(if (desc) i + 1 else i - 1)?.id
                val newer = chapters.getOrNull(if (desc) i - 1 else i + 1)?.id
                if (p == null) p = older
                if (n == null) n = newer
            }
        }
        p to n
    }
    var bars by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(resumePlay.also { resumePlay = false }) }
    var showList by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showComments by remember { mutableStateOf(CommentFocus.pending("c:$chapterId")) }
    var leaving by remember(chapterId) { mutableStateOf(false) }
    var sawNotEnd by remember(chapterId) { mutableStateOf(false) }
    var dismissed by remember(chapterId) { mutableStateOf(false) }
    var countdown by remember(chapterId) { mutableStateOf<Int?>(null) }
    val ring = remember(chapterId) { Animatable(1f) }
    var lastSec by remember(chapterId) { mutableIntStateOf(0) }
    countdown?.let { if (it != lastSec) lastSec = it }
    val listState = rememberLazyListState()
    val zoom = remember(chapterId) { ZoomState() }
    val glide = remember { GlideFling() }
    val pz = remember(chapterId) { PageZoomState() }
    val pagerState = rememberPagerState { c?.images?.size ?: 0 }
    val scope = rememberCoroutineScope()
    // Infinite scroll: chapter berikutnya disambung di bawah chapter ini (hanya mode gulir vertikal). Lanjut otomatis dimatikan selama aktif.
    val infiniteOn = ReaderPrefs.infiniteOn
    var extras by remember(chapterId) { mutableStateOf<List<Pair<String, Content>>>(emptyList()) }
    val ex = if (infiniteOn) extras else emptyList()
    val tailId = ex.lastOrNull()?.first ?: chapterId
    val tailNext = if (ex.isEmpty()) nextId else (ex.last().second.next ?: newerOf(chapters, tailId))
    val tailNextNow by rememberUpdatedState(tailNext)
    // Coins chapter sambungan: tiap chapter punya ReadGuard sendiri; waktu baca hanya berjalan saat halamannya tampil.
    val extraGuards = remember(chapterId) { HashMap<String, ReadGuard>() }
    val extraDone = remember(chapterId) { mutableStateListOf<String>() }
    val extraGone = remember(chapterId) { mutableStateListOf<String>() }
    var extraP by remember(chapterId) { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val segStarts = remember(c?.images?.size, ex) {
        val l = ArrayList<Int>(); var st = c?.images?.size ?: 0; l.add(0)
        ex.forEach { l.add(st); st += 1 + it.second.images.size }
        l
    }
    var segState by remember(chapterId) { mutableIntStateOf(0) }
    val curSeg = segState.coerceIn(0, ex.size)
    val segIds = listOf(chapterId) + ex.map { it.first }
    val curId = segIds.getOrElse(curSeg) { chapterId }
    val curNumber = if (curSeg == 0) c?.number else ex.getOrNull(curSeg - 1)?.second?.number
    // Muat chapter berikutnya begitu daftar tinggal beberapa item lagi dari ujung bawah.
    LaunchedEffect(chapterId, tailId, tailNext, infiniteOn, c != null) {
        val n = tailNext ?: return@LaunchedEffect
        if (!infiniteOn || c == null) return@LaunchedEffect
        snapshotFlow { val li = listState.layoutInfo; li.totalItemsCount - 1 - (li.visibleItemsInfo.lastOrNull()?.index ?: 0) }.first { it <= 4 }
        while (true) {
            val r = Downloads.content(n) ?: Net.cachedChapter(n) ?: runCatching { Net.chapter(n) }.getOrNull()?.also { Net.storeChapter(n, it); Net.markFresh("chapter:$n") }
            if (r != null) { if (r.images.isNotEmpty() && extras.none { it.first == n }) extras = extras + (n to r); break }
            delay(3000)
        }
    }
    // Chapter yang sedang terlihat: judul bilah atas, progres "Lanjutkan Membaca" dan posisi baca chapter sambungan ikut berpindah.
    LaunchedEffect(chapterId, ex, segStarts) {
        if (ex.isEmpty()) { segState = 0; return@LaunchedEffect }
        var adv = -1
        var flushJob: Job? = null
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }.collect { (idx, _) ->
            val k = segStarts.indexOfLast { it <= idx }.coerceAtLeast(0)
            segState = k
            if (k != adv) {
                adv = k
                if (k == 0) c?.let { Library.advance(seriesId, chapterId, it.number) }
                else ex.getOrNull(k - 1)?.let { Library.advance(seriesId, it.first, it.second.number) }
            }
            if (k > 0) {
                val e = ex[k - 1]; val n = e.second.images.size
                val local = (idx - segStarts[k] - 1).coerceIn(0, maxOf(n - 1, 0))
                val end = !listState.canScrollForward && tailNextNow == null
                ReadPos.put(e.first, local, if (idx > segStarts[k]) listState.firstVisibleItemScrollOffset else 0, if (end) 100 else scrollPct(listState, segStarts[k] + 1, n).coerceIn(1, 99))
                if (flushJob?.isActive != true) flushJob = launch { delay(1500); ReadPos.flush() }
            }
        }
    }
    // Bar navigasi hanya dimunculkan dengan ketuk 1x. Menggulir (ke arah mana pun, termasuk balik ke atas) tidak pernah memunculkannya,
    // dan bila sedang tampil, menggulir cukup jauh akan menyembunyikannya lagi supaya tidak mengganggu bacaan.
    val barsByScroll = remember {
        object : NestedScrollConnection {
            var acc = 0f
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && playing) playing = false
                if (source != NestedScrollSource.UserInput || !bars) { acc = 0f; return Offset.Zero }
                acc += if (ReaderPrefs.horizontal) available.x else available.y
                if (kotlin.math.abs(acc) > 48f) { bars = false; acc = 0f }
                return Offset.Zero
            }
        }
    }
    var confirm by remember(chapterId) { mutableStateOf(false) }
    var autoTried by remember(chapterId) { mutableStateOf(false) }
    var deadPages by remember(chapterId) { mutableIntStateOf(0) }
    var reported by remember(chapterId) { mutableStateOf(false) }
    val doRefetch: () -> Unit = {
        refetching = true
        scope.launch {
            val r = try { runCatching { Net.refetchChapter(chapterId) } } finally { refetching = false }
            left = Net.refetchLeft("c:$chapterId")
            r.getOrNull()?.let { fresh = it; deadPages = 0; reloadNonce++; toast(ctx, "Diperbarui: ${it.images.size} halaman (sisa $left hari ini)") } ?: toast(ctx, "Gagal mengambil ulang")
        }
    }
    val refetch = {
        if (!refetching) {
            if (left <= 0) toast(ctx, "Batas ambil ulang hari ini habis (${Net.REFETCH_MAX}x per hari)") else confirm = true
        }
    }
    if (confirm) RefetchConfirm("chapter", left, { confirm = false; doRefetch() }, { confirm = false })
    val density = LocalDensity.current
    val onChapterNow by rememberUpdatedState(onChapter)
    val imgHeaders = remember(c?.imageHeaders, seriesId, Net.hdr) { Net.hdr[seriesId.substringBefore(':')].orEmpty() + c?.imageHeaders.orEmpty() }
    val nextNow by rememberUpdatedState(nextId)
    val advance = { id: String, keep: Boolean -> if (!leaving) { leaving = true; resumePlay = keep; onChapterNow(id) } }
    val view = LocalView.current
    DisposableEffect(view) {
        var ctx = view.context
        while (ctx is ContextWrapper && ctx !is Activity) ctx = ctx.baseContext
        val window = (ctx as? Activity)?.window
        val ctl = window?.let { WindowCompat.getInsetsController(it, view) }
        ctl?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        Immersive.readers++
        ctl?.hide(WindowInsetsCompat.Type.systemBars())
        val focus = android.view.ViewTreeObserver.OnWindowFocusChangeListener { f -> if (f && Immersive.readers > 0) ctl?.hide(WindowInsetsCompat.Type.systemBars()) }
        val vto = view.viewTreeObserver
        vto.addOnWindowFocusChangeListener(focus)
        onDispose {
            if (vto.isAlive) vto.removeOnWindowFocusChangeListener(focus)
            Immersive.readers--
            view.post { if (Immersive.readers <= 0) ctl?.show(WindowInsetsCompat.Type.systemBars()) }
        }
    }
    DisposableEffect(view) {
        var a = view.context
        while (a is ContextWrapper && a !is Activity) a = a.baseContext
        val window = (a as? Activity)?.window
        onDispose { window?.let { w -> w.attributes = w.attributes.also { it.screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } } }
    }
    LaunchedEffect(ReaderPrefs.brightness) {
        var a = view.context
        while (a is ContextWrapper && a !is Activity) a = a.baseContext
        (a as? Activity)?.window?.let { w -> w.attributes = w.attributes.also { it.screenBrightness = if (ReaderPrefs.brightness < 0f) android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else ReaderPrefs.brightness } }
    }
    DisposableEffect(view, ReaderPrefs.keepOn) {
        view.keepScreenOn = ReaderPrefs.keepOn
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(c) { if (c != null) Library.advance(seriesId, chapterId, c.number) }
    // Posisi baca disimpan lokal saja (ReadPos, tidak dikirim ke server): lanjut dari terakhir dibaca, dan tersimpan saat keluar/ganti chapter.
    var posReady by remember(chapterId) { mutableStateOf(false) }
    val totalPages = c?.images?.size ?: 0
    // Coins chapter hanya untuk chapter yang benar-benar dibaca (lihat ReadGuard); dikirim ke server sebagai `readdone`.
    val guard = remember(chapterId, totalPages) { ReadGuard(totalPages) }
    // Lingkaran progres Coins: terisi seiring chapter dibaca; penuh = Coins otomatis masuk. Tidak muncul di chapter yang sudah diklaim.
    val coinWasClaimed = remember(chapterId) { CoinClaims.has(chapterId) }
    var coinP by remember(chapterId) { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var coinClaimed by remember(chapterId) { mutableStateOf(false) }
    var coinGone by remember(chapterId) { mutableStateOf(false) }
    LaunchedEffect(coinClaimed) { if (coinClaimed) { delay(1800); coinGone = true } }
    val numNow by rememberUpdatedState(c?.number.orEmpty())
    LaunchedEffect(chapterId, totalPages) {
        if (totalPages <= 0 || posReady) return@LaunchedEffect
        val p = ReadPos.get(chapterId)
        if (p != null && p.pct in 1 until ReadPos.DONE) {
            runCatching {
                if (ReaderPrefs.horizontal) pagerState.scrollToPage(p.index.coerceIn(0, totalPages - 1))
                else listState.scrollToItem(p.index.coerceIn(0, totalPages - 1), p.offset.coerceAtLeast(0))
            }
            toast(ctx, "Lanjut dari ${p.pct}%")
        }
        posReady = true
    }
    LaunchedEffect(chapterId, posReady, totalPages) {
        if (!posReady || totalPages <= 0) return@LaunchedEffect
        snapshotFlow {
            if (ReaderPrefs.horizontal) Triple(pagerState.currentPage, 0, pagerState.currentPage >= totalPages - 1)
            else Triple(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, !listState.canScrollForward)
        }.collect { (i0, o0, end0) ->
            val past = i0 >= totalPages // sudah menggulir ke chapter sambungan (Infinite scroll)
            val i = i0.coerceAtMost(totalPages - 1); val o = if (past) 0 else o0; val end = end0 || past
            val pct = if (end) 100 else
                (if (ReaderPrefs.horizontal) (i + 1) * 100 / totalPages else scrollPct(listState, 0, totalPages)).coerceIn(1, 99)
            ReadPos.put(chapterId, i, o, pct)
            delay(1500); ReadPos.flush()
        }
    }
    DisposableEffect(chapterId, posReady, totalPages) {
        onDispose {
            if (posReady && totalPages > 0) {
                val h = ReaderPrefs.horizontal
                val i = if (h) pagerState.currentPage else listState.firstVisibleItemIndex
                val end = if (h) pagerState.currentPage >= totalPages - 1 else !listState.canScrollForward
                ReadPos.put(chapterId, i, if (h) 0 else listState.firstVisibleItemScrollOffset, if (end) 100 else (if (h) (i + 1) * 100 / totalPages else scrollPct(listState, 0, totalPages)).coerceIn(1, 99))
            }
            ReadPos.flush()
        }
    }
    LaunchedEffect(chapterId, c != null) { if (c != null) { delay(8000); Xp.event("read", chapterId) } }
    // Toast Coins turun sedikit supaya tidak menutup bilah atas layar baca.
    DisposableEffect(Unit) { Toasts.holdTop(); onDispose { Toasts.releaseTop() } }
    LaunchedEffect(playing) {
        if (playing && !autoHintShown && Auth.token != null && !Auth.isGuest) {
            autoHintShown = true
            Toasts.show(tr("Auto-scroll aktif"), tr("Coins chapter hanya untuk baca manual"))
        }
    }
    LaunchedEffect(chapterId, totalPages) {
        if (totalPages <= 0 || Auth.token == null || Auth.isGuest) return@LaunchedEffect
        var last = android.os.SystemClock.elapsedRealtime()
        var lastTry = 0L
        while (true) {
            delay(250)
            val now = android.os.SystemClock.elapsedRealtime()
            val dt = (now - last).coerceIn(0L, 1000L); last = now
            if (view.windowVisibility != android.view.View.VISIBLE) continue // app di latar belakang: waktu baca tidak jalan
            val h = ReaderPrefs.horizontal
            val vis = if (h) listOf(pagerState.currentPage) else listState.layoutInfo.visibleItemsInfo.map { it.index }.filter { it < totalPages }
            val end = if (h) pagerState.currentPage >= totalPages - 1 else if (ReaderPrefs.infiniteOn) (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= totalPages - 1 else !listState.canScrollForward
            if (!end) guard.autoEnd = false
            guard.tick(vis, dt, playing)
            if (!coinWasClaimed && !coinClaimed) coinP = guard.progress()
            if (guard.qualifies(end) && now - lastTry >= 5_000L) {
                lastTry = now // Xp.event menolak duplikat; jeda ini hanya supaya gagal-jaringan tidak diulang tiap 250 ms
                coinP = 1f
                Xp.event("readdone", chapterId, if (numNow.isBlank()) "Chapter selesai dibaca" else "Chapter $numNow selesai dibaca", onResult = { CoinClaims.add(chapterId); coinClaimed = true })
            }
        }
    }
    // Infinite scroll: Coins juga berlaku untuk tiap chapter sambungan (syarat sama seperti chapter utama, dinilai per chapter).
    LaunchedEffect(chapterId, ex) {
        if (ex.isEmpty() || Auth.token == null || Auth.isGuest) return@LaunchedEffect
        var last = android.os.SystemClock.elapsedRealtime()
        val lastTry = HashMap<String, Long>()
        while (true) {
            delay(250)
            val now = android.os.SystemClock.elapsedRealtime()
            val dt = (now - last).coerceIn(0L, 1000L); last = now
            if (view.windowVisibility != android.view.View.VISIBLE) continue
            val info = listState.layoutInfo.visibleItemsInfo.map { it.index }
            val lastVis = info.lastOrNull() ?: 0
            ex.forEachIndexed { k, (eid, ec) ->
                if (CoinClaims.has(eid)) return@forEachIndexed
                val n = ec.images.size
                val first = segStarts.getOrElse(k + 1) { return@forEachIndexed } + 1
                val vis = info.map { it - first }.filter { it in 0 until n }
                if (vis.isEmpty()) return@forEachIndexed
                val g = extraGuards.getOrPut(eid) { ReadGuard(n) }
                g.tick(vis, dt, playing)
                val end = lastVis >= first + n - 1
                if (!end) g.autoEnd = false
                if (k + 1 == segState) extraP = g.progress()
                if (g.qualifies(end) && now - (lastTry[eid] ?: 0L) >= 5_000L) {
                    lastTry[eid] = now
                    if (k + 1 == segState) extraP = 1f
                    Xp.event("readdone", eid, if (ec.number.isBlank()) "Chapter selesai dibaca" else "Chapter ${ec.number} selesai dibaca", onResult = {
                        CoinClaims.add(eid); extraDone.add(eid)
                        scope.launch { delay(1800); extraGone.add(eid) }
                    })
                }
            }
        }
    }
    LaunchedEffect(nextId) { nextId?.let { if (!(ReaderPrefs.saver && Net.metered())) Net.prefetchChapter(it) } }
    LaunchedEffect(prevId) { prevId?.let { if (!(ReaderPrefs.saver && Net.metered())) Net.prefetchChapter(it) } }
    LaunchedEffect(chapterId) { Comments.prefetch("c:$chapterId") } // langsung saat chapter mulai dimuat, jadi komentar sudah siap sebelum sheet dibuka
    val preloaded = remember(chapterId) { mutableIntStateOf(0) }
    val hdrNow by rememberUpdatedState(imgHeaders)
    // Posisi baca dipantau lewat snapshotFlow (bukan dibaca di komposisi): layar baca tidak lagi disusun ulang tiap ganti halaman saat scroll.
    LaunchedEffect(c, ReaderPrefs.fast) {
        val cc = c ?: return@LaunchedEffect
        val isLocal = cc.images.firstOrNull()?.startsWith("file:") == true // gambar lokal tidak perlu diunduh dulu
        if (!isLocal) {
            // Mulai dari posisi baca terakhir, bukan selalu halaman 1 (supaya tidak berebut jaringan dengan halaman yang tampil).
            val start = (ReadPos.get(chapterId)?.takeIf { it.pct < ReadPos.DONE }?.index ?: 0).coerceIn(0, maxOf(cc.images.size - 1, 0))
            val to = minOf(start + if (ReaderPrefs.saver && Net.metered()) 4 else 10, cc.images.size)
            if (ReaderPrefs.fast) {
                // Unduh seluruh chapter: mulai dari posisi baca ke bawah, lalu halaman sebelumnya.
                Net.preloadImages(cc.images.drop(start) + cc.images.take(start), hdrNow); preloaded.intValue = cc.images.size
            } else if (to > start) { Net.preloadImages(cc.images.subList(start, to), hdrNow); preloaded.intValue = to }
        }
        snapshotFlow { if (ReaderPrefs.horizontal) pagerState.currentPage else listState.firstVisibleItemIndex }.collect { fv ->
            val n = cc.images.size
            if (!isLocal) {
                val ahead = if (ReaderPrefs.saver && Net.metered()) 3 else 10
                val from = maxOf(preloaded.intValue, fv + 2)
                val to = minOf(fv + ahead, n)
                if (from < to) { Net.preloadImages(cc.images.subList(from, to), hdrNow); preloaded.intValue = to }
            }
            // Dekode 5 halaman berikutnya lebih awal -> sudah siap (dan tingginya sudah pasti) sebelum masuk layar, juga saat gulir cepat.
            val a = minOf(fv + 1, n); val b = minOf(fv + if (ReaderPrefs.fast) 10 else 6, n)
            if (a < b) warmReaderImages(ctx, cc.images.subList(a, b), hdrNow)
        }
    }
    LaunchedEffect(playing, ReaderPrefs.speed, ReaderPrefs.horizontal, c != null, guard) {
        if (!playing || c == null) return@LaunchedEffect
        if (ReaderPrefs.horizontal) {
            // Mode horizontal: pindah halaman tiap beberapa detik (sesuai pilihan kecepatan); di halaman terakhir lanjut chapter / berhenti.
            val last = c.images.size - 1
            while (true) {
                delay(pageDelays[ReaderPrefs.speed])
                if (pagerState.currentPage >= last) {
                    // Auto-scroll berhenti di akhir chapter; tidak pernah membuka chapter berikutnya sendiri, dan akhir ini tidak memberi Coins.
                    guard.autoEnd = true
                    playing = false; dismissed = true
                    break
                }
                pagerState.animateScrollToPage(pagerState.currentPage + 1)
            }
            return@LaunchedEffect
        }
        val pxPerSec = with(density) { speeds[ReaderPrefs.speed].second.dp.toPx() }
        var last = withFrameNanos { it }
        var stuck = 0
        while (true) {
            val now = withFrameNanos { it }
            val consumed = listState.scrollBy(pxPerSec * (now - last) / 1_000_000_000f)
            last = now
            if (consumed == 0f) {
                if (++stuck > 10 && !(ReaderPrefs.infiniteOn && tailNextNow != null)) {
                    // Auto-scroll berhenti di akhir chapter; tidak pernah membuka chapter berikutnya sendiri, dan akhir ini tidak memberi Coins.
                    guard.autoEnd = true
                    extraGuards[tailId]?.autoEnd = true
                    playing = false; dismissed = true
                    break
                }
            } else stuck = 0
        }
    }
    // Ganti mode di tengah chapter: posisi halaman dibawa ikut.
    var lastHorizontal by remember { mutableStateOf(ReaderPrefs.horizontal) }
    LaunchedEffect(ReaderPrefs.horizontal) {
        val h = ReaderPrefs.horizontal
        if (h == lastHorizontal) return@LaunchedEffect
        lastHorizontal = h
        val n = c?.images?.size ?: return@LaunchedEffect
        if (n == 0) return@LaunchedEffect
        pz.reset()
        runCatching { if (h) pagerState.scrollToPage(listState.firstVisibleItemIndex.coerceIn(0, n - 1)) else listState.scrollToItem(pagerState.currentPage.coerceIn(0, n - 1)) }
    }
    LaunchedEffect(pagerState.currentPage) { pz.reset() }
    val seriesTitle = (detail?.title ?: Library.entries[seriesId]?.title).orEmpty()
    val prevNum = chapters.firstOrNull { it.id == prevId }?.number
    val nextNum = chapters.firstOrNull { it.id == nextId }?.number
    val total = c?.images?.size ?: 0
    val curTotal = if (curSeg == 0) total else (ex.getOrNull(curSeg - 1)?.second?.images?.size ?: total)
    val curPrevId = if (curSeg == 0) prevId else segIds.getOrNull(curSeg - 1)
    val curNextId = if (curSeg == 0) nextId else if (curSeg - 1 == ex.lastIndex) tailNext else ex.getOrNull(curSeg)?.first
    val curPrevNum = chapters.firstOrNull { it.id == curPrevId }?.number
    val curNextNum = chapters.firstOrNull { it.id == curNextId }?.number
    val atEnd = total > 0 && (if (ReaderPrefs.horizontal) pagerState.currentPage >= total - 1 else if (infiniteOn) (!listState.canScrollForward && tailNext == null) else !listState.canScrollForward)
    LaunchedEffect(atEnd) { if (atEnd) bars = true }
    LaunchedEffect(atEnd, total) { if (total > 0 && !atEnd) { sawNotEnd = true; dismissed = false } }
    LaunchedEffect(atEnd, sawNotEnd, dismissed, playing, leaving, nextId, ReaderPrefs.autoNextOn, ReaderPrefs.pause, ReaderPrefs.horizontal) {
        val n = nextId
        if (ReaderPrefs.horizontal || !atEnd || !sawNotEnd || dismissed || playing || leaving || n == null || !ReaderPrefs.autoNextOn) { countdown = null; return@LaunchedEffect }
        val sec = pauses[ReaderPrefs.pause].second
        if (sec == 0) { advance(n, false); return@LaunchedEffect }
        ring.snapTo(1f)
        launch { ring.animateTo(0f, tween(sec * 1000, easing = LinearEasing)) }
        for (s in sec downTo 1) { countdown = s; delay(1000) }
        countdown = null
        advance(n, false)
    }

    LaunchedEffect(c?.images?.size, deadPages, refetching) {
        val cc = c ?: return@LaunchedEffect
        if (reported || local != null || refetching) return@LaunchedEffect
        if (cc.images.isEmpty() || deadPages * 10 >= cc.images.size * 6) {
            reported = true
            runCatching { Net.api.chapterBroken(chapterId, BrokenReq(seriesId)) }
        }
    }

    val backdrop = remember { Backdrop() }
    backdrop.active = bars
    Box(Modifier.fillMaxSize()) {
      Box(Modifier.fillMaxSize().recordBackdrop(backdrop)) {
        when {
            res == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { ComicLoader(0f, label = "Memuat chapter…") }
            c == null -> Failed { tick++ }
            c.images.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Chapter belum tersedia", color = Muted) }
            ReaderPrefs.horizontal -> PagerZoomLayer(pz) {
                val wantPage = remember { intArrayOf(-1) }
                HorizontalPager(
                    pagerState,
                    Modifier.fillMaxSize().nestedScroll(barsByScroll).quickTap(total, { pagerState.isScrollInProgress }, { wantPage[0] = -1 }) { o, moving ->
                        // Ketuk tepi kiri/kanan = halaman sebelum/berikut; ketuk tengah = tampil/sembunyi bilah. Di halaman terakhir, ketuk kanan = chapter berikut (bila "Lanjut otomatis" aktif).
                        val edge = size.width * 0.28f
                        // Ketuk lagi saat halaman masih bergeser -> hitung dari halaman tujuan.
                        val i = if (moving && wantPage[0] >= 0) wantPage[0] else pagerState.currentPage
                        fun go(page: Int) { wantPage[0] = page; scope.launch { pagerState.animateScrollToPage(page) } }
                        when {
                            pz.scale > 1f || o.x in edge..(size.width - edge) -> { bars = !bars; if (moving) go(i) }
                            o.x < edge -> if (i > 0) go(i - 1) else bars = !bars
                            i < total - 1 -> go(i + 1)
                            else -> { val n = nextNow; if (ReaderPrefs.autoNextOn && n != null) advance(n, false) else bars = !bars }
                        }
                    },
                    beyondViewportPageCount = 1, userScrollEnabled = pz.scale <= 1f,
                    key = { i -> "$i|${c.images.getOrNull(i)}" }
                ) { i ->
                    // Gambar panjang (strip webtoon) otomatis diperkecil agar muat utuh di layar (fit), tidak terpotong; gambar pendek tetap selebar layar. Cubit untuk zoom.
                    Box(Modifier.fillMaxSize(), Alignment.Center) {
                        c.images.getOrNull(i)?.let { url ->
                            ReaderPage(url, imgHeaders, reloadNonce, fit = true) {
                                deadPages++
                                if (i == 0 && !autoTried && left > 0 && local == null && !refetching) { autoTried = true; doRefetch() }
                            }
                        }
                    }
                }
            }
            else -> ZoomLayer(zoom, listState) {
                // Ketukan beruntun TIDAK dijumlahkan: tiap ketukan hanya menetapkan tujuan satu langkah dari posisi sekarang.
                // Kecepatan terakhir diteruskan (spring) supaya gerakan tidak berhenti lalu mulai lagi dari nol.
                val tapVelocity = remember { FloatArray(1) }
                val tapJob = remember { arrayOfNulls<Job>(1) }
                fun tapStep(d: Float) {
                    // Kecepatan lama hanya dipakai bila masih meluncur dan arahnya sama.
                    val v0 = if (tapJob[0]?.isActive == true && tapVelocity[0] * d > 0f) tapVelocity[0] else 0f
                    tapJob[0]?.cancel()
                    tapJob[0] = scope.launch {
                        // dispatchRawDelta (bukan scroll { }) supaya sentuhan jari tidak menghentikan animasi: layar tetap bisa diketuk sambil bergerak.
                        var last = 0f
                        animate(0f, d, v0, androidx.compose.animation.core.spring(stiffness = 700f, visibilityThreshold = 2f)) { v, velocity ->
                            listState.dispatchRawDelta(v - last); last = v; tapVelocity[0] = velocity
                        }
                        tapVelocity[0] = 0f
                    }
                }
                LazyColumn(Modifier.fillMaxSize().nestedScroll(barsByScroll).quickTap(Unit, { listState.isScrollInProgress }, { tapJob[0]?.cancel() }) { o, moving ->
                    // Ketuk untuk gulir (opsional di Pengaturan baca): ketuk area bawah = gulir turun, area atas = gulir naik, tengah = tampil/sembunyi bilah.
                    val h = size.height.toFloat()
                    when {
                        // Tanpa ketuk-gulir, ketukan saat halaman meluncur cukup menghentikannya.
                        !ReaderPrefs.tapScroll || zoom.scale > 1f -> if (!moving) bars = !bars
                        o.y > h * 0.7f -> { bars = false; tapStep(h * 0.7f) }
                        o.y < h * 0.3f -> { bars = false; tapStep(-h * 0.7f) }
                        else -> { tapJob[0]?.cancel(); bars = !bars }
                    }
                }, listState, flingBehavior = glide) {
                    itemsIndexed(c.images, key = { i, u -> "$i|$u" }, contentType = { _, _ -> "page" }) { i, url ->
                        ReaderPage(url, imgHeaders, reloadNonce) {
                            deadPages++
                            if (i == 0 && !autoTried && left > 0 && local == null && !refetching) { autoTried = true; doRefetch() }
                        }
                    }
                    // Infinite scroll: chapter berikutnya disambung langsung di bawah, dipisah penanda chapter.
                    ex.forEachIndexed { k, (eid, ec) ->
                        item(key = "sep|$eid", contentType = "sep") { ChapterDivider(if (k == 0) c.number else ex[k - 1].second.number, ec.number) }
                        val eh = Net.hdr[seriesId.substringBefore(':')].orEmpty() + ec.imageHeaders
                        itemsIndexed(ec.images, key = { i, u -> "$eid|$i|$u" }, contentType = { _, _ -> "page" }) { _, url -> ReaderPage(url, eh, reloadNonce) { } }
                    }
                }
            }
        }
      }
      CompositionLocalProvider(LocalBackdrop provides backdrop) {
        AnimatedVisibility(bars, Modifier.align(Alignment.TopCenter), fadeIn(tween(120)), fadeOut(tween(120))) {
            FadeWithBlur {
                ReaderTopBar(seriesTitle, curNumber?.let { "Chapter $it" } ?: "Baca", onSeries, { showList = true }, refetching, left, refetch)
            }
        }
        // Lingkaran progres Coins (pojok kanan atas, di bawah bilah atas): tampil hanya saat navigasi/pengaturan reader tampil (bars), tanpa saklar. Bisa diketuk untuk melihat progres.
        var coinInfo by remember(curId) { mutableStateOf(false) }
        val onExtra = curSeg > 0
        val extraHide = curId in extraGone || (CoinClaims.has(curId) && curId !in extraDone)
        val coinShow = bars && ReaderPrefs.coinIcon && (if (onExtra) !extraHide else !coinWasClaimed && !coinGone) && c != null && Auth.token != null && !Auth.isGuest
        val coinTop = WindowInsets.systemBarsIgnoringVisibility.asPaddingValues().calculateTopPadding() + 76.dp
        AnimatedVisibility(coinShow, Modifier.align(Alignment.TopEnd).padding(top = coinTop - 6.dp, end = 8.dp), fadeIn(tween(200)), fadeOut(tween(200))) {
            val badgeP = if (onExtra) extraP else coinP
            val badgeDone = if (onExtra) curId in extraDone else coinClaimed
            Box {
                CoinProgressBadge(badgeP, badgeDone, Modifier.padding(top = 6.dp, end = 6.dp).clip(CircleShape).clickable { coinInfo = !coinInfo })
            }
        }
        // Popup info Coins (tanpa pindah halaman); ketuk di luar kartu untuk menutup.
        LaunchedEffect(coinShow) { if (!coinShow) coinInfo = false }
        if (coinInfo && coinShow) {
            Box(Modifier.fillMaxSize().clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) { coinInfo = false })
            val done = if (onExtra) curId in extraDone else coinClaimed
            val pct = if (done) 100 else ((if (onExtra) extraP else coinP).coerceIn(0f, 1f) * 100).toInt()
            val card = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)
            androidx.compose.foundation.layout.Column(
                Modifier.align(Alignment.TopEnd).padding(top = coinTop + 56.dp, end = 14.dp, start = 14.dp)
                    .widthIn(max = 280.dp).fillMaxWidth().clip(card).background(SheetBg)
                    .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) { }
                    .padding(16.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)
            ) {
                Text(if (done) "Coins sudah didapat" else "Coins chapter ini: $pct%", color = Color.White, fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color(0x33FFFFFF))) {
                    Box(Modifier.fillMaxWidth(pct / 100f).height(6.dp).clip(CircleShape).background(CoinGold))
                }
                if (!done) {
                    Text("Cara mendapatkannya:", color = Muted, fontSize = 13.sp)
                    Text("• Baca sampai halaman terakhir", color = Color.White, fontSize = 13.sp)
                    Text("• Minimal 85% halaman terbaca", color = Color.White, fontSize = 13.sp)
                    Text("• Minimal 25 detik membaca", color = Color.White, fontSize = 13.sp)
                    Text("• Baca manual, bukan auto-scroll", color = Color.White, fontSize = 13.sp)
                }
            }
        }
        // Kartu akhir chapter: muncul di akhir bacaan (saat bilah tampil dan tidak sedang hitung mundur) menggantikan bilah bawah biasa.
        val showEnd = c != null && atEnd && sawNotEnd && !playing && !leaving
        if (showEnd) AnimatedVisibility(bars && countdown == null, Modifier.align(Alignment.BottomCenter),
            slideInVertically(tween(220)) { it / 2 } + fadeIn(tween(220)), slideOutVertically(tween(160)) { it / 2 } + fadeOut(tween(160))) {
            EndCard(curNumber.orEmpty(), seriesTitle, if (infiniteOn) null else nextNum, nextId != null && !infiniteOn, { if (!infiniteOn) nextId?.let { advance(it, false) } },
                { showComments = true }, { showList = true }, onSeries)
        }
        if (c != null && total > 0 && !showEnd) AnimatedVisibility(bars && countdown == null, Modifier.align(Alignment.BottomCenter), fadeIn(tween(120)), fadeOut(tween(120))) {
            FadeWithBlur {
                BottomBar(((if (ReaderPrefs.horizontal) pagerState.currentPage else (listState.firstVisibleItemIndex - segStarts.getOrElse(curSeg) { 0 } - (if (curSeg > 0) 1 else 0)).coerceAtLeast(0)) + 1).coerceIn(1, maxOf(curTotal, 1)), curTotal, ReaderPrefs.horizontal, { f -> scope.launch { if (ReaderPrefs.horizontal) pagerState.scrollToPage((f * (curTotal - 1)).roundToInt()) else listState.seekPages(segStarts.getOrElse(curSeg) { 0 } + (if (curSeg > 0) 1 else 0), curTotal, f) } }, playing, curPrevNum?.let { "Ch. $it" } ?: "Sebelum", curNextNum?.let { "Ch. $it" } ?: "Lanjut", curPrevId != null, curNextId != null,
                    onPrev = { curPrevId?.let { advance(it, false) } }, onNext = { curNextId?.let { advance(it, false) } },
                    onPlay = { playing = !playing; if (playing) bars = false }, onSettings = { showSettings = true }, onComments = { showComments = true },
                    percent = {
                        if (ReaderPrefs.horizontal) (pagerState.currentPage + 1) * 100 / maxOf(total, 1)
                        else scrollPct(listState, segStarts.getOrElse(curSeg) { 0 } + (if (curSeg > 0) 1 else 0), curTotal)
                    })
            }
        }
      }
        AnimatedVisibility(countdown != null, Modifier.align(Alignment.BottomCenter), slideInVertically(tween(220)) { it } + fadeIn(tween(220)), slideOutVertically(tween(160)) { it } + fadeOut(tween(160))) {
            NextCard(c?.number.orEmpty(), nextNum, lastSec, ring.value, onCancel = { dismissed = true }, onNow = { nextId?.let { advance(it, false) } })
        }
    }

    if (showComments) {
        val lib = Library.entries[seriesId]
        val origin = detail?.let { CommentOrigin(seriesId, it.title, it.cover, it.provider, curId, curNumber) }
            ?: lib?.let { CommentOrigin(seriesId, it.title, it.cover, it.provider, curId, curNumber) }
        CommentsSheet("c:$curId", curNumber?.let { "Chapter $it" }.orEmpty(), origin) { showComments = false }
    }
    if (showList) ChapterSheet(detail, curId, onDismiss = { showList = false }, onDetail = { showList = false; onSeries() }) { id -> showList = false; if (id != curId) onChapter(id) }
    if (showSettings) SettingsSheet { showSettings = false }
}

@Composable
private fun ReaderPage(url: String, headers: Map<String, String>, nonce: Int, fit: Boolean = false, onDead: () -> Unit) {
    var dead by remember(url, nonce) { mutableStateOf(false) }
    var round by remember(url, nonce) { mutableIntStateOf(0) }
    val dead0 by rememberUpdatedState(onDead)
    key(nonce, round) {
        Box(if (fit) Modifier.fillMaxSize() else Modifier.fillMaxWidth(), contentAlignment = if (fit) Alignment.Center else Alignment.TopStart) {
            ReaderImage(url, headers, fit) { dead = true; dead0() }
            if (dead) Column(Modifier.matchParentSize().clickable { dead = false; round++ }, Arrangement.Center, Alignment.CenterHorizontally) {
                Text("Gagal memuat gambar", color = TextMain, fontSize = 14.sp)
                Text("Ketuk untuk coba lagi", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun Modifier.noTap(): Modifier = clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}

// Dark Smoky Glass sesuai referensi: charcoal netral, terang-gelapnya datang dari halaman buram di belakang.
internal val GlassTint = Brush.verticalGradient(listOf(Color(0xB8262626), Color(0xB8202020)))
// Tanpa blur (Android < 12, kartu akhir chapter, hitung mundur): jauh lebih pekat supaya isinya tetap terbaca.
internal val GlassTintSolid = Brush.verticalGradient(listOf(Color(0xEB2C2C2C), Color(0xEB222222)))
// Kilau dan garis tepi dibuat sangat tipis, seperti di referensi.
internal val GlassSheen = Brush.verticalGradient(0f to Color(0x0DFFFFFF), 0.45f to Color.Transparent)
internal val GlassLine = Brush.verticalGradient(listOf(Color(0x24FFFFFF), Color(0x0FFFFFFF)))
internal fun Modifier.glass(shape: Shape) = clip(shape).background(GlassTintSolid).background(GlassSheen)
private val PillLine = Color(0x2EFFFFFF)

/** Posisi satu bilah kaca relatif terhadap halaman bacaan (rect + radius sudut), supaya halaman bisa menggambar salinan buramnya tepat di bawah bilah itu. */
internal class GlassSlot(val rect: Rect, val radius: Float, val alpha: State<Float>?, val xform: BarXform? = null)
/** Skala animasi bilah (mis. menciut jadi satu ikon) dan titik pusatnya di koordinat root, supaya salinan buram di halaman ikut menciut, tidak tertinggal. */
internal class BarXform(val scale: State<Float>, val pivot: State<Offset>)
internal val LocalBarXform = compositionLocalOf<BarXform?> { null }
internal class Backdrop {
    var origin by mutableStateOf(Offset.Zero)
    var active by mutableStateOf(false)
    val slots = mutableStateMapOf<Int, GlassSlot>()
}
internal val LocalBackdrop = compositionLocalOf<Backdrop?> { null }
/** Alpha bilah saat muncul/hilang, supaya salinan buramnya memudar bersamaan (bukan muncul/hilang mendadak). */
internal val LocalBarAlpha = compositionLocalOf<State<Float>?> { null }

@OptIn(ExperimentalAnimationApi::class)
@Composable
private fun AnimatedVisibilityScope.FadeWithBlur(content: @Composable () -> Unit) {
    // Durasi harus sama dengan fadeIn/fadeOut pada AnimatedVisibility bilah.
    val alpha = transition.animateFloat({ tween(120) }, label = "barAlpha") { if (it == EnterExitState.Visible) 1f else 0f }
    CompositionLocalProvider(LocalBarAlpha provides alpha, content = content)
}
internal val CanBlur = Build.VERSION.SDK_INT >= 31
internal val GlassBlur = 28.dp

/**
 * Halaman bacaan menggambar sendiri salinan buram dirinya di bawah tiap bilah kaca: isi halaman digambar ulang ke layer kecil
 * seukuran bilah (digeser ke posisi bilah) dengan renderEffect blur, lalu ditempel dipotong mengikuti sudut bilah.
 * Semuanya di satu node gambar, tanpa membagi layer antar-node. Bilah hanya menambahkan tint abu + garis tepi di atasnya.
 */
@Composable
internal fun Modifier.recordBackdrop(bd: Backdrop): Modifier {
    if (!CanBlur) return this
    val l0 = rememberGraphicsLayer()
    val l1 = rememberGraphicsLayer()
    val r = with(LocalDensity.current) { GlassBlur.toPx() }
    return this.onGloballyPositioned { bd.origin = it.positionInRoot() }.drawWithContent {
        drawContent()
        val layers = arrayOf(l0, l1)
        bd.slots.entries.sortedBy { it.key }.take(2).forEachIndexed { i, e ->
            val sl = e.value
            val w = sl.rect.width.roundToInt().coerceAtLeast(1)
            val h = sl.rect.height.roundToInt().coerceAtLeast(1)
            val g = layers[i]
            g.alpha = sl.alpha?.value ?: 1f
            // Layer blur digambar setengah resolusi (1/4 piksel, radius separuh) lalu diperbesar: blur tetap halus tetapi jauh lebih ringan.
            g.renderEffect = BlurEffect(r / 2f, r / 2f, TileMode.Clamp)
            // Wajib pakai record milik DrawScope: hanya versi ini yang mengalihkan canvas, sehingga drawContent() masuk ke layer.
            g.record(IntSize((w / 2).coerceAtLeast(1), (h / 2).coerceAtLeast(1))) {
                scale(0.5f, 0.5f, Offset.Zero) { translate(-sl.rect.left, -sl.rect.top) { this@drawWithContent.drawContent() } }
            }
            val xf = sl.xform
            val sc = xf?.scale?.value ?: 1f
            val pv = if (xf != null) xf.pivot.value - bd.origin else Offset.Zero
            scale(sc, sc, pv) {
                translate(sl.rect.left, sl.rect.top) {
                    val clipShape = Path().apply { addRoundRect(RoundRect(0f, 0f, w.toFloat(), h.toFloat(), CornerRadius(sl.radius, sl.radius))) }
                    clipPath(clipShape) { scale(2f, 2f, Offset.Zero) { drawLayer(g) } }
                }
            }
        }
    }
}

/** Latar bilah kaca: tint abu + garis tepi di atas salinan buram yang digambar halaman (lihat [recordBackdrop]). Tanpa blur (Android < 12) pakai abu lebih pekat. [slot] harus unik per bilah (0, 1). */
@Composable
internal fun FrostedBackdrop(modifier: Modifier, shape: Shape, slot: Int, radius: Dp, tint: Brush = GlassTint, sheen: Brush = GlassSheen, line: Brush = GlassLine) {
    val bd = LocalBackdrop.current
    if (!CanBlur || bd == null) { Box(modifier.glass(shape)); return }
    val corner = with(LocalDensity.current) { radius.toPx() }
    val alpha = LocalBarAlpha.current
    val xform = LocalBarXform.current
    DisposableEffect(slot) { onDispose { bd.slots.remove(slot) } }
    Box(modifier.clip(shape).onGloballyPositioned { c ->
        val p = c.positionInRoot() - bd.origin
        bd.slots[slot] = GlassSlot(Rect(p, Size(c.size.width.toFloat(), c.size.height.toFloat())), corner, alpha, xform)
    }) {
        Box(Modifier.fillMaxSize().background(tint).background(sheen))
    }
}

@Composable
private fun ReaderTopBar(series: String, chapter: String, onBack: () -> Unit, onTitle: () -> Unit, refetching: Boolean, left: Int, onRefetch: () -> Unit) {
    Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.systemBarsIgnoringVisibility.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp)
        .height(52.dp).noTap()) {
        FrostedBackdrop(Modifier.matchParentSize(), CircleShape, 0, 26.dp)
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(56.dp).fillMaxHeight().clickable(onClick = onBack), Alignment.Center) { Icon(Ic.Left, "Kembali", tint = Color.White, modifier = Modifier.size(24.dp)) }
        Box(Modifier.width(1.dp).height(24.dp).background(PillLine))
        Column(Modifier.weight(1f).fillMaxHeight().clickable(onClick = onTitle).padding(horizontal = 12.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            if (series.isNotBlank()) Text(series, color = Color.White, fontSize = 14.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(chapter, color = Color(0xCCFFFFFF), fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                Icon(Ic.Down, "Daftar chapter", tint = Color(0xCCFFFFFF), modifier = Modifier.padding(start = 2.dp).size(16.dp))
            }
        }
        Box(Modifier.width(1.dp).height(24.dp).background(PillLine))
        Box(Modifier.width(56.dp).fillMaxHeight().clickable(onClick = onRefetch), Alignment.Center) { RefetchIcon(refetching, left, 22.dp) }
        }
    }
}

@Composable
private fun PauseIcon(color: Color = Color.White) = Canvas(Modifier.size(22.dp)) {
    val w = size.width; val h = size.height; val r = CornerRadius(1.5.dp.toPx())
    drawRoundRect(color, Offset(w * 0.18f, h * 0.12f), Size(w * 0.24f, h * 0.76f), r)
    drawRoundRect(color, Offset(w * 0.58f, h * 0.12f), Size(w * 0.24f, h * 0.76f), r)
}

@Composable
private fun SlidersIcon(tint: Color, dp: Dp) = Canvas(Modifier.size(dp)) {
    val w = size.width; val h = size.height; val sw = 2.dp.toPx(); val r = w * 0.11f
    listOf(0.32f to 0.64f, 0.68f to 0.36f).forEach { (y, x) ->
        val cy = h * y
        drawLine(tint, Offset(w * 0.08f, cy), Offset(w * x - r * 1.7f, cy), sw, StrokeCap.Round)
        drawLine(tint, Offset(w * x + r * 1.7f, cy), Offset(w * 0.92f, cy), sw, StrokeCap.Round)
        drawCircle(tint, r, Offset(w * x, cy), style = Stroke(sw))
    }
}

@Composable
private fun BarButton(label: String, enabled: Boolean = true, onClick: () -> Unit, icon: @Composable () -> Unit) =
    Column(Modifier.widthIn(min = 56.dp).alpha(if (enabled) 1f else 0.35f).clip(RoundedCornerShape(16.dp)).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 6.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(44.dp), Alignment.Center) { icon() }
        Text(label, color = Color(0xCCFFFFFF), fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

private suspend fun androidx.compose.foundation.lazy.LazyListState.seekPages(base: Int, count: Int, fraction: Float) {
    if (count <= 0) return
    val view = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
    val shown = layoutInfo.visibleItemsInfo.firstOrNull { it.index >= base && it.index < base + count && it.size > 0 }
    val screens = if (shown != null) view.toFloat() / shown.size else 0f
    val target = fraction * (count - screens).coerceAtLeast(0f)
    val page = target.toInt().coerceIn(0, count - 1)
    scrollToItem(base + page)
    val size = layoutInfo.visibleItemsInfo.firstOrNull { it.index == base + page }?.size ?: return
    scrollToItem(base + page, ((target - page) * size + layoutInfo.viewportStartOffset).roundToInt().coerceAtLeast(0))
}

/**
 * Persen baca mode gulir berdasarkan jarak yang benar-benar digulir (bukan nomor halaman), jadi naiknya halus.
 * [base] = indeks item halaman pertama chapter di daftar, [count] = jumlah halaman chapter itu.
 */
private fun scrollPct(state: androidx.compose.foundation.lazy.LazyListState, base: Int, count: Int): Int {
    val offset = state.firstVisibleItemScrollOffset // dibaca supaya pemanggil ikut diperbarui tiap digulir
    val index = state.firstVisibleItemIndex
    if (count <= 0) return 0
    val info = state.layoutInfo
    val pages = info.visibleItemsInfo.filter { it.index >= base && it.index < base + count && it.size > 0 }
    if (pages.isEmpty()) return if (index >= base + count || (index == base + count - 1 && offset > 0)) 100 else 0
    val first = pages.first()
    val last = pages.last()
    // Posisi tepi atas & bawah layar, dalam satuan halaman.
    val top = first.index - base + ((info.viewportStartOffset - first.offset).toFloat() / first.size).coerceIn(0f, 1f)
    val bottom = last.index - base + ((info.viewportEndOffset - last.offset).toFloat() / last.size).coerceIn(0f, 1f)
    return readPercent(top, bottom, count)
}

@Composable
private fun BottomBar(
    page: Int, total: Int, paged: Boolean, onSeek: (Float) -> Unit, playing: Boolean, prevLabel: String, nextLabel: String, canPrev: Boolean, canNext: Boolean,
    onPrev: () -> Unit, onNext: () -> Unit, onPlay: () -> Unit, onSettings: () -> Unit, onComments: () -> Unit, percent: () -> Int
) {
    val percentNow by rememberUpdatedState(percent)
    val target by remember { derivedStateOf { percentNow().coerceIn(1, 100) } }
    // Angka dihitung naik/turun satu per satu (1%, 2%, 3%), tidak melompat.
    val shownPct by androidx.compose.animation.core.animateIntAsState(target, tween(350, easing = LinearEasing), label = "readPct")
    var drag by remember { mutableStateOf<Float?>(null) }
    val held = drag
    val frac = held ?: if (paged) (if (total > 1) (page - 1).toFloat() / (total - 1) else 0f) else shownPct / 100f
    val label = if (held != null && !paged) (held * 100).roundToInt() else shownPct
    val shape = RoundedCornerShape(30.dp)
    Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.systemBarsIgnoringVisibility.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(start = 12.dp, end = 12.dp, bottom = 12.dp).noTap()) {
    FrostedBackdrop(Modifier.matchParentSize(), shape, 1, 30.dp)
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 10.dp)) {
        // Baris 1: posisi halaman + slider (lebih tinggi supaya mudah digeser)
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Text(buildAnnotatedString {
                withStyle(SpanStyle(color = TextMain)) { append("$page") }
                withStyle(SpanStyle(color = Color(0xD9FFFFFF))) { append(" / $total") }
            }, fontSize = 13.sp, modifier = Modifier.widthIn(min = 56.dp))
            PageSlider(frac, total, { drag = it; onSeek(it) }, { drag = null }, Modifier.weight(1f).padding(horizontal = 10.dp))
            Text("${if (total > 0) label else 0}%", color = Color(0xD9FFFFFF), fontSize = 12.sp, modifier = Modifier.widthIn(min = 40.dp), textAlign = TextAlign.End)
        }
        // Baris 2: 5 tombol sama jarak. Kiri-kanan = pindah chapter, tengah = auto-scroll.
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            BarButton(prevLabel, canPrev, onPrev) { Icon(Ic.Left, "Chapter sebelumnya", tint = TextMain, modifier = Modifier.size(26.dp)) }
            BarButton("Atur", true, onSettings) { SlidersIcon(Color.White, 26.dp) }
            Box(Modifier.padding(horizontal = 2.dp).size(64.dp).clip(CircleShape).background(TextMain).clickable(onClick = onPlay), Alignment.Center) {
                if (playing) PauseIcon(Color.Black) else Icon(Ic.Play, "Auto-scroll", tint = Color.Black, modifier = Modifier.size(32.dp))
            }
            BarButton("Komentar", true, onComments) { Icon(Ic.Comment, "Komentar", tint = TextMain, modifier = Modifier.size(26.dp)) }
            BarButton(nextLabel, canNext, onNext) { Icon(Ic.Right, "Chapter berikutnya", tint = TextMain, modifier = Modifier.size(26.dp)) }
        }
    }
    }
}

@Composable
private fun NextCard(current: String, nextNum: String?, seconds: Int, progress: Float, onCancel: () -> Unit, onNow: () -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.systemBarsIgnoringVisibility.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(start = 12.dp, end = 12.dp, bottom = 12.dp).glass(shape).noTap().padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp), Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val sw = 4.dp.toPx(); val tl = Offset(sw / 2, sw / 2); val sz = Size(size.width - sw, size.height - sw)
                    drawArc(Color.White.copy(alpha = 0.18f), 0f, 360f, false, tl, sz, style = Stroke(sw))
                    drawArc(Color.White, -90f, 360f * progress, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
                }
                Text("$seconds", color = TextMain, fontSize = 20.sp)
            }
            Column(Modifier.padding(start = 14.dp)) {
                Text(if (current.isNotBlank()) "Chapter $current selesai" else "Chapter selesai", color = Muted, fontSize = 13.sp)
                Text(nextNum?.let { "Lanjut ke Chapter $it" } ?: "Lanjut ke chapter berikutnya", color = TextMain, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(0.8f).height(50.dp).clip(CircleShape).background(SheetChip).clickable(onClick = onCancel), Alignment.Center) { Text("Batal", color = TextMain, fontSize = 16.sp) }
            Box(Modifier.weight(1.2f).height(50.dp).clip(CircleShape).background(TextMain).clickable(onClick = onNow), Alignment.Center) { Text("Lanjut sekarang", color = Color.Black, fontSize = 16.sp) }
        }
    }
}

/** Kartu akhir chapter: tanda selesai, tombol utama ke chapter berikutnya, dan aksi cepat (komentar, daftar chapter, detail komik). */
@Composable
private fun EndCard(current: String, series: String, nextNum: String?, hasNext: Boolean, onNext: () -> Unit, onComments: () -> Unit, onList: () -> Unit, onDetail: () -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    // Cincin hijau menutup halus saat kartu muncul.
    val ring = remember { Animatable(0f) }
    LaunchedEffect(Unit) { ring.animateTo(1f, tween(600, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
    Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.systemBarsIgnoringVisibility.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(start = 12.dp, end = 12.dp, bottom = 12.dp).glass(shape).noTap().padding(horizontal = 18.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp), Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val sw = 4.dp.toPx(); val tl = Offset(sw / 2, sw / 2); val sz = Size(size.width - sw, size.height - sw)
                drawArc(Color.White.copy(alpha = 0.14f), 0f, 360f, false, tl, sz, style = Stroke(sw))
                drawArc(GoodGreen, -90f, 360f * ring.value, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
            }
            Icon(Ic.Check, null, tint = GoodGreen, modifier = Modifier.size(28.dp).graphicsLayer { alpha = ring.value })
        }
        Text(if (current.isNotBlank()) "Chapter $current selesai" else "Chapter selesai", color = TextMain, fontSize = 18.sp, modifier = Modifier.padding(top = 10.dp))
        if (series.isNotBlank()) Text(series, color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        Box(Modifier.padding(top = 16.dp).pressScale(0.97f).fillMaxWidth().height(52.dp).clip(CircleShape).background(if (hasNext) TextMain else SheetChip).then(if (hasNext) Modifier.clickable(onClick = onNext) else Modifier), Alignment.Center) {
            Text(if (hasNext) (nextNum?.let { "Lanjut Chapter $it" } ?: "Lanjut ke chapter berikutnya") else "Sudah chapter terbaru",
                color = if (hasNext) OnAccent else Muted, fontSize = 16.sp)
        }
        Row(Modifier.padding(top = 12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            EndAction("Komentar", onComments) { Icon(Ic.Comment, null, tint = TextMain, modifier = Modifier.size(22.dp)) }
            EndAction("Daftar chapter", onList) { Icon(Ic.List, null, tint = TextMain, modifier = Modifier.size(22.dp)) }
            EndAction("Detail komik", onDetail) { Icon(Ic.Info, null, tint = TextMain, modifier = Modifier.size(22.dp)) }
        }
    }
}

@Composable
private fun EndAction(label: String, onClick: () -> Unit, icon: @Composable () -> Unit) =
    Column(Modifier.pressScale(0.93f).widthIn(min = 76.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(46.dp).clip(CircleShape).background(SheetChip), Alignment.Center) { icon() }
        Text(label, color = Muted, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
    }

@Composable
private fun PageSlider(frac: Float, total: Int, onSeek: (Float) -> Unit, onRelease: () -> Unit, modifier: Modifier = Modifier) {
    val seek by rememberUpdatedState(onSeek)
    val release by rememberUpdatedState(onRelease)
    fun at(x: Float, w: Int) = if (w > 0) (x / w).coerceIn(0f, 1f) else 0f
    Canvas(
        modifier.height(40.dp)
            .pointerInput(total) { detectTapGestures { o -> seek(at(o.x, size.width)); release() } }
            .pointerInput(total) {
                detectHorizontalDragGestures(onDragStart = { o -> seek(at(o.x, size.width)) }, onDragEnd = { release() }, onDragCancel = { release() }) { change, _ ->
                    change.consume(); seek(at(change.position.x, size.width))
                }
            }
    ) {
        val th = 4.dp.toPx(); val cy = size.height / 2; val r = 8.dp.toPx()
        val x = (size.width * frac).coerceIn(r, size.width - r)
        drawRoundRect(Color(0x33FFFFFF), Offset(0f, cy - th / 2), Size(size.width, th), CornerRadius(th / 2))
        drawRoundRect(Color.White, Offset(0f, cy - th / 2), Size(x, th), CornerRadius(th / 2))
        drawCircle(Color.White, r, Offset(x, cy))
    }
}

@Composable
private fun Segmented(options: List<String>, selected: Int, enabled: Boolean = true, onSelect: (Int) -> Unit) =
    Row(Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.4f).clip(RoundedCornerShape(12.dp)).background(SheetChip).padding(3.dp)) {
        options.forEachIndexed { i, t ->
            val on = i == selected
            Box(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp)).then(if (on) Modifier.background(TextMain) else Modifier).clickable(enabled = enabled) { onSelect(i) }, Alignment.Center) {
                Text(t, color = if (on) Color.Black else Color(0xFFE5E5EA), fontSize = 15.sp, maxLines = 1)
            }
        }
    }

@Composable
private fun SectionLabel(text: String) =
    Text(text, color = Color(0xFFCECECE), fontSize = 14.sp, modifier = Modifier.padding(start = 6.dp, top = 14.dp, bottom = 2.dp))

@Composable
private fun SettingSwitch(checked: Boolean, onChange: (Boolean) -> Unit) = Switch(checked, onChange, colors = SwitchDefaults.colors(
    checkedThumbColor = Color.White, checkedTrackColor = Green, checkedBorderColor = Color.Transparent,
    uncheckedThumbColor = Color.White, uncheckedTrackColor = Color(0xFF484848), uncheckedBorderColor = Color.Transparent))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSheet(onDismiss: () -> Unit) {
    val sheetH = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.75f).dp
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), containerColor = SheetBg, contentColor = Color.White) {
        KeepBarsHidden()
        Column(Modifier.height(sheetH).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 20.dp)) {
            Text("Pengaturan baca", color = TextMain, fontSize = 18.sp, modifier = Modifier.padding(start = 6.dp))

            SetHeader("Membaca")
            SetCard {
                ChoiceRow("Arah baca", listOf("Gulir", "Geser"), if (ReaderPrefs.horizontal) 1 else 0) { ReaderPrefs.setHorizontal(it == 1) }
                SetDivider()
                ChoiceRow("Kecepatan auto-scroll", speeds.map { it.first }, ReaderPrefs.speed, onSelect = ReaderPrefs::setSpeed)
                SetDivider()
                ToggleRow("Ketuk untuk gulir", "Ketuk layar untuk pindah", ReaderPrefs.tapScroll, ReaderPrefs::setTapScroll)
            }

            SetHeader("Pindah chapter")
            SetCard {
                ToggleRow("Lanjut chapter otomatis", null, ReaderPrefs.autoNext, ReaderPrefs::setAutoNext)
                SetDivider()
                ToggleRow("Infinite scroll", if (ReaderPrefs.horizontal) "Hanya untuk mode Gulir" else "Chapter berikutnya tersambung saat menggulir",
                    ReaderPrefs.infiniteOn, ReaderPrefs::setInfinite, enabled = ReaderPrefs.autoNext && !ReaderPrefs.horizontal)
                SetDivider()
                ChoiceRow("Jeda sebelum lanjut", pauses.map { it.first }, ReaderPrefs.pause, enabled = ReaderPrefs.autoNext && !ReaderPrefs.infiniteOn, onSelect = ReaderPrefs::setPause)
            }

            SetHeader("Layar")
            SetCard {
                BrightnessRow()
                SetDivider()
                ToggleRow("Layar tetap menyala", null, ReaderPrefs.keepOn, ReaderPrefs::setKeepOn)
                SetDivider()
                ToggleRow("Ikon Coins", "Progres Coins saat membaca", ReaderPrefs.coinIcon, ReaderPrefs::setCoinIcon)
            }

            SetHeader("Data")
            SetCard {
                ToggleRow("Fast Download", "Memakai lebih banyak kuota.", ReaderPrefs.fast, ReaderPrefs::setFast)
                SetDivider()
                ToggleRow("Hemat data", "Kurangi pemakaian data seluler", ReaderPrefs.saver, ReaderPrefs::setSaver)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrightnessRow() {
    val sys = ReaderPrefs.brightness < 0f
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Kecerahan", color = TextMain, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Box(Modifier.clip(CircleShape).background(if (sys) TextMain else SheetChip)
                .clickable { ReaderPrefs.setBrightness(if (sys) 0.5f else -1f); ReaderPrefs.saveBrightness() }
                .padding(horizontal = 14.dp, vertical = 6.dp)) {
                Text("Ikut sistem", color = if (sys) Color.Black else Color(0xFFE5E5EA), fontSize = 12.sp, maxLines = 1)
            }
        }
        Slider(if (sys) 0.5f else ReaderPrefs.brightness, { ReaderPrefs.setBrightness(it.coerceAtLeast(0.02f)) },
            Modifier.alpha(if (sys) 0.4f else 1f), valueRange = 0.02f..1f, onValueChangeFinished = ReaderPrefs::saveBrightness,
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color(0xFF484848)))
    }
}

/** Judul di atas, pilihan di bawahnya, supaya jelas pilihan itu untuk apa. */
@Composable
private fun ChoiceRow(title: String, options: List<String>, selected: Int, enabled: Boolean = true, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = TextMain, fontSize = 15.sp, modifier = Modifier.alpha(if (enabled) 1f else 0.4f))
        Segmented(options, selected, enabled, onSelect)
    }
}

@Composable
private fun ToggleRow(title: String, desc: String?, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.4f).clickable(enabled = enabled) { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = TextMain, fontSize = 15.sp)
            if (desc != null) Text(desc, color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Switch(checked, onChange, enabled = enabled)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChapterSheet(detail: Detail?, current: String, onDismiss: () -> Unit, onDetail: () -> Unit, onPick: (String) -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismiss, sheetState = sheet, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), containerColor = SheetBg, contentColor = Color.White, dragHandle = null) {
        KeepBarsHidden()
        val hold = remember {
            object : NestedScrollConnection {
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = available
                override suspend fun onPostFling(consumed: Velocity, available: Velocity) = available
            }
        }
        var query by remember { mutableStateOf("") }
        var oldestFirst by remember { mutableStateOf(false) }
        var searching by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.72f)) {
            val chapters = detail?.chapters.orEmpty()
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 18.dp, bottom = 14.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                if (searching) {
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { focus.requestFocus() }
                    BasicTextField(
                        query, { query = it.take(8) }, singleLine = true,
                        textStyle = TextStyle(color = SheetText, fontSize = 15.sp), cursorBrush = SolidColor(SheetText),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f).focusRequester(focus),
                        decorationBox = { field ->
                            Box(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 12.dp), Alignment.CenterStart) {
                                if (query.isEmpty()) Text("Cari nomor chapter", color = Muted, fontSize = 15.sp, maxLines = 1)
                                field()
                            }
                        }
                    )
                    SheetLine()
                    SheetIcon(Ic.Close, "Tutup") { searching = false; query = "" }
                } else {
                    SheetIcon(Ic.Left, "Ke detail komik", onClick = onDetail)
                    SheetLine()
                    Column(Modifier.weight(1f).pressScale(0.98f).clickable(interactionSource = null, indication = null, onClick = onDetail).padding(horizontal = 12.dp)) {
                        androidx.compose.material3.Text(detail?.title.orEmpty(), color = SheetText, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (chapters.isNotEmpty()) {
                        SheetLine()
                        SheetIcon(Ic.Search, "Cari nomor chapter") { searching = true }
                        SheetLine()
                        val turn by androidx.compose.animation.core.animateFloatAsState(if (oldestFirst) 180f else 0f, tween(250), label = "sort")
                        SheetIcon(Ic.Sort, if (oldestFirst) "Terlama" else "Terbaru", { turn }) { oldestFirst = !oldestFirst }
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = ProfLine)
            if (chapters.isEmpty()) Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), Alignment.Center) {
                if (detail == null) LoadingIndicator(size = 90.dp) else Text("Belum ada chapter.", color = Muted)
            } else {
                val shown = remember(chapters, query, oldestFirst) {
                    chapters.filter { it.number.contains(query.trim()) }.let { if (oldestFirst) it.asReversed() else it }
                }
                val st = rememberLazyListState()
                LaunchedEffect(oldestFirst, query) {
                    st.scrollToItem((shown.indexOfFirst { it.id == current } - 1).coerceAtLeast(0))
                }
                LazyColumn(Modifier.weight(1f).nestedScroll(hold), st, contentPadding = PaddingValues(bottom = 16.dp)) {
                    if (shown.isEmpty()) item("none") { Text("Chapter tidak ditemukan.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(20.dp)) }
                    items(shown, key = { it.id }) { ch -> SheetChapterRow(ch, ch.id == current) { onPick(ch.id) } }
                }
            }
        }
    }
}

@Composable
private fun SheetIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, turn: () -> Float = { 0f }, onClick: () -> Unit) =
    Box(Modifier.size(44.dp).pressScale(0.82f).clickable(interactionSource = null, indication = null, onClick = onClick), Alignment.Center) {
        Icon(icon, label, tint = SheetText, modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = turn() })
    }

@Composable
private fun SheetLine() = Box(Modifier.width(1.dp).height(32.dp).background(Color.White.copy(alpha = 0.14f)))

@Composable
private fun SheetChapterRow(ch: Chap, on: Boolean, onClick: () -> Unit) {
    val pct = ReadPos.pct(ch.id)
    val done = pct == null && (ReadPos.get(ch.id)?.pct ?: 0) >= ReadPos.DONE
    val date = remember(ch.date) { chapterDate(ch.date) }
    Column(Modifier.fillMaxWidth().background(if (on) SheetSoft else Color.Transparent).clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Chapter ${ch.number}", color = if (done && !on) Muted else SheetText, fontSize = 14.sp, fontWeight = if (on) FontWeight.Medium else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (date != null) Text(date, color = Muted, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
            when {
                on -> {}
                pct != null -> Text("$pct%", color = Muted, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(start = 10.dp))
                done -> Icon(Ic.Check, "Selesai", tint = Muted, modifier = Modifier.padding(start = 10.dp).size(16.dp))
            }
        }
        HorizontalDivider(Modifier.padding(start = 20.dp), thickness = 0.5.dp, color = SheetSoft)
    }
}

/**
 * Ketukan yang tetap terhitung walau halaman sedang meluncur. detectTapGestures mengabaikannya, karena sentuhan itu
 * sudah dipakai daftar untuk menghentikan gerakan. [onTap] menerima posisi dan apakah halaman sedang bergerak saat disentuh.
 */
private fun Modifier.quickTap(key: Any?, isMoving: () -> Boolean, onDrag: () -> Unit, onTap: PointerInputScope.(Offset, Boolean) -> Unit) =
    pointerInput(key) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val moving = isMoving()
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Final)
                if (ev.changes.size > 1) break // cubit dua jari
                val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                if ((c.position - down.position).getDistance() > viewConfiguration.touchSlop) { onDrag(); break }
                if (!c.pressed) {
                    // Saat diam, ketukan yang sudah dipakai tombol di dalam halaman tidak diulang di sini.
                    if ((moving || !c.isConsumed) && c.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) onTap(c.position, moving)
                    break
                }
            }
        }
    }
