package id.koyami.app

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun TopBar(title: String, onBack: (() -> Unit)?, action: @Composable () -> Unit = {}) =
    Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onBack) { Icon(Ic.Left, "Kembali", tint = TextMain) } else Spacer(Modifier.width(16.dp))
        Text(title, color = TextMain, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        action()
    }

// ------------------------------------------------------------------ HOME
/** 24 item per halaman = 6 kolom x 4 baris (kartu seukuran Explore, geser horizontal); backend membatasi limit maks. 50. */
private const val SHELF_PAGE = 24

@Composable
fun HomeScreen(onOpen: (Series) -> Unit, onSearch: () -> Unit, onMore: () -> Unit, onChat: () -> Unit = {}, onContinue: (LibEntry) -> Unit = {}, onGenre: (String) -> Unit = {}, onAllGenres: () -> Unit = {}, onShop: () -> Unit = {}, onEvents: () -> Unit = {}, onRanking: () -> Unit = {}, onFriends: () -> Unit = {}, onAllContinue: (() -> Unit)? = null, onAllRec: (() -> Unit)? = null, onMissions: () -> Unit = {}) {
    val hv: HomeVm = viewModel()
    // Header ikut menggulir bersama konten dan tidak menempel di atas.
    val st = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(st) { snapshotFlow { if (st.firstVisibleItemIndex > 0) 100000f else st.firstVisibleItemScrollOffset.toFloat() }.collect { HomeGlow.offset = it } }
    Box(Modifier.fillMaxSize()) {
        run {
            // Kunci snapshot "home-sorotan" / "home-populer" sama seperti sebelumnya, jadi cache lama tetap terpakai.
            // Rekomendasi & Populer diacak dari kumpulan teratas (lihat HomeMix) supaya isi Beranda berbeda tiap dibuka.
            val taste = Taste.genres
            val recKey = if (taste.isEmpty()) "home-rec" else "home-rec-${taste.joinToString("-")}"
            val rec = keyedVm(recKey) { PagedVm(recKey) { p ->
                if (taste.isNotEmpty()) Taste.page(taste, p, SHELF_PAGE) else HomeMix.page("rec", p, SHELF_PAGE) { pg, lim ->
                    // Server belum punya data rekomendasi (mis. belum ada rating) -> jangan kosong, pakai urutan populer.
                    Net.recommended(pg, lim).ifEmpty { if (pg == 1) Net.popular(pg, lim) else emptyList() }
                }
            } }
            val upd = keyedVm("home-sorotan") { PagedVm("home-sorotan") { p -> Net.latest(p, SHELF_PAGE) } }
            val pop = keyedVm("home-populer") { PagedVm("home-populer") { p -> HomeMix.page("pop", p, SHELF_PAGE) { pg, lim -> Net.popular(pg, lim) } } }
            PullRefresh(rec.refreshing || upd.refreshing || pop.refreshing, { rec.refresh(); upd.refresh(); pop.refresh(); hv.refresh() }, Modifier.fillMaxSize()) {
            val scope = rememberCoroutineScope()
            val events = EventStore.list().orEmpty()
            // Top Pembaca langsung terisi dari papan yang sudah ada di memori / disk (tanpa menunggu jaringan), jadi tidak kosong lalu muncul tiba-tiba.
            var readers by remember(Auth.token) { mutableStateOf(topReadersCached()) }
            val reloading = rec.refreshing
            LaunchedEffect(Auth.token, reloading) { EventStore.refresh() }
            LaunchedEffect(Auth.token, reloading) {
                if (Auth.token == null) { readers = emptyList(); return@LaunchedEffect }
                // Gagal memuat = tetap pakai yang sedang tampil (jangan dikosongkan); coba lagi beberapa kali bila belum ada data sama sekali.
                var tries = 0
                while (true) {
                    val r = runCatching { Net.leaderboard() }.getOrNull()
                    if (r != null) { readers = r.items.take(3); break }
                    if (readers.isNotEmpty() || ++tries >= 3) break
                    delay(3_000)
                }
            }
            val hasHistory by remember { derivedStateOf { Library.entries.values.any { it.readAt > 0 && it.lastChapterId != null } } }
            LazyColumn(Modifier.fillMaxSize(), st, contentPadding = PaddingValues(bottom = 16.dp + LocalNavSpace.current)) {
                item("top", "top") { Header(onSearch); Spacer(Modifier.height(12.dp)) }
                item("spot", "spot") {
                    Box(Modifier.padding(horizontal = 12.dp)) {
                        if (hv.spotlight.isEmpty()) Box(Modifier.fillMaxWidth().height(SPOTLIGHT_HEIGHT).glass().shimmer())
                        else Spotlight(hv.spotlight, onOpen)
                    }
                }
                item("menu", "menu") {
                    HomeMenu(onEvents, onFriends, onShop, onMissions)
                }
                item("chat", "chat") { ChatPromo(onChat, Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp)) }
                // Rak hanya muncul bila ada riwayat baca; ContinueReadingShelf tidak menggambar apa pun saat kosong.
                if (hasHistory) item("continue", "continue") { ContinueReadingShelf(onContinue, onAllContinue) }
                item("t-rec", "title") { Box(Modifier.padding(horizontal = 12.dp)) { SectionTitle("Rekomendasi", onAllRec) } }
                item("s-rec", "shelf") { SeriesShelf(rec, onOpen) }
                events.firstOrNull { !it.claimed }?.let { ev -> item("event", "event") { EventCard(ev, Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp), onClick = onEvents) } }
                item("t-upd", "title") { Box(Modifier.padding(horizontal = 12.dp)) { SectionTitle("Update Komik", onMore) } }
                item("s-upd", "shelf") { SeriesShelf(upd, onOpen, upCount = 9) }
                item("t-pop", "title") { Box(Modifier.padding(horizontal = 12.dp)) { SectionTitle("Populer") } }
                item("s-pop", "shelf") { SeriesShelf(pop, onOpen) }
                if (readers.isNotEmpty()) item("readers", "readers") { TopReaders(readers, onRanking) }
                if (hv.genres.isNotEmpty()) {
                    item("t-genre", "title") { Box(Modifier.padding(horizontal = 12.dp)) { SectionTitle("Genre") } }
                    item("s-genre", "genre") { GenreChips(hv.genres, onGenre, onAllGenres) }
                }
                if (hv.topManhwa.isNotEmpty()) {
                    item("t-top", "title") { Box(Modifier.padding(horizontal = 12.dp)) { SectionTitle("Top Manhwa") } }
                    item("s-top", "shelf") { TopRankShelf(hv.topManhwa, onOpen) }
                }
                item("s-gacha", "gacha") { ComicGacha(onOpen, Modifier.padding(horizontal = 12.dp)) }
            }
            }
        }
    }
}

/** Tiga teratas papan Season dari memori, atau salinan di disk bila season-nya belum lewat; kosong bila belum masuk / belum pernah dimuat. */
private fun topReadersCached(): List<RankEntry> {
    if (Auth.token == null) return emptyList()
    val board = Net.rankBoard(Auth.token)
        ?: Net.readSnap("rank-season", RankBoard.serializer())?.takeIf { it.resetAt > System.currentTimeMillis() }
    return board?.items?.take(3).orEmpty()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GenreChips(genres: List<Genre>, onGenre: (String) -> Unit, onAll: () -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        genres.forEach { g -> GenreChip(g.name) { onGenre(g.slug) } }
        ShowMore(onAll)
    }
}

@Composable
private fun GenreChip(text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Text(text, color = TextMain, fontSize = 13.sp, maxLines = 1,
        modifier = Modifier.clip(shape).background(CardBg)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp))
}

/** Tombol "Show more" genre: teks polos + panah (bukan pil), membuka panel filter genre di Jelajah. */
@Composable
private fun ShowMore(onClick: () -> Unit) {
    Row(Modifier.clip(R6).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Show more", color = TextMain, fontSize = 13.sp, maxLines = 1)
        Icon(Ic.Down, null, tint = TextMain, modifier = Modifier.padding(start = 2.dp).size(16.dp))
    }
}

/** Rak berperingkat: kartu cover biasa + lencana nomor urut; tiga teratas berlencana putih. */
@Composable
private fun TopRankShelf(list: List<Series>, onOpen: (Series) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        itemsIndexed(list, key = { _, s -> s.id }) { i, s ->
            Box(Modifier.width(128.dp)) {
                SeriesCard(s, false, showRating = false) { onOpen(s) }
                val top = i < 3
                Text("#${i + 1}", color = if (top) OnAccent else Color.White, fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.TopStart).padding(5.dp)
                        .background(if (top) Accent else Color(0x99000000), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp))
            }
        }
    }
}

// ------------------------------------------------------------------ EXPLORE (jelajah + satu tombol filter)
private suspend fun explore(p: Int, g: String?, sort: String, type: String?, status: String?): List<Series> =
    Net.browse(p, 30, g, sort, type, status)

private val sortOpts = listOf("latest" to "Terbaru", "popular" to "Sedang populer", "rating" to "Rating tertinggi", "az" to "A-Z")
private val typeOpts = listOf<Pair<String?, String>>(null to "Semua", "manga" to "Manga", "manhwa" to "Manhwa", "manhua" to "Manhua", "comic" to "Komik", "novel" to "Novel")
private val statusOpts = listOf<Pair<String?, String>>(null to "Semua", "ongoing" to "Berlanjut", "completed" to "Tamat", "hiatus" to "Hiatus")

private val typeNames = mapOf("manga" to "Manga", "manhwa" to "Manhwa", "manhua" to "Manhua", "comic" to "Komik", "novel" to "Novel")

@Composable
private fun FilterIcon(tint: Color) = Canvas(Modifier.size(22.dp)) {
    val w = size.width; val h = size.height
    val p = Path().apply {
        moveTo(w * 0.08f, h * 0.14f); lineTo(w * 0.92f, h * 0.14f); lineTo(w * 0.60f, h * 0.52f)
        lineTo(w * 0.60f, h * 0.88f); lineTo(w * 0.40f, h * 0.78f); lineTo(w * 0.40f, h * 0.52f); close()
    }
    drawPath(p, tint, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/**
 * SEMUA genre dari server (gabungan Shinigami + Lumos + Kiryuu): yang paling banyak seri dulu, sisanya urut abjad.
 * Genre aktif selalu ikut tampil walau tidak ada di daftar.
 */
private fun basicGenres(all: List<Genre>, active: String?): List<Genre> {
    val sorted = all.distinctBy { it.slug }.sortedWith(compareByDescending<Genre> { it.count }.thenBy { it.name.lowercase() })
    val extra = if (active != null && sorted.none { it.slug == active }) listOf(Genre(active, active.replace('-', ' ').replaceFirstChar { it.uppercase() })) else emptyList()
    return sorted + extra
}

/** Kartu lipat (accordion): judul + ringkasan pilihan saat tertutup, isi saat terbuka. */
@Composable
private fun FilterCard(title: String, summary: String, open: Boolean, onToggle: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(R6).background(CardBg).border(1.dp, if (open) Color(0xFF3A3A3C) else Color.Transparent, R6)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = TextMain, fontSize = 16.sp, modifier = Modifier.weight(1f))
            if (!open) Text(summary, color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 150.dp).padding(end = 8.dp))
            Icon(if (open) Ic.Up else Ic.Down, null, tint = Muted, modifier = Modifier.size(20.dp))
        }
        androidx.compose.animation.AnimatedVisibility(open) { Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) { content() } }
    }
}

/** Satu pilihan berkotak centang; dipilih = kotak putih berisi centang. */
@Composable
private fun CheckRow(label: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val box = RoundedCornerShape(5.dp)
    Row(modifier.height(46.dp).clip(R6).background(if (on) Color(0xFF2E2E2E) else Color.Transparent).border(1.dp, if (on) Color.White else Color.Transparent, R6)
        .clickable(onClick = onClick).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(20.dp).clip(box).then(if (on) Modifier.background(TextMain) else Modifier.border(1.5.dp, Color(0xFF5E5E5E), box)), Alignment.Center) {
            if (on) Icon(Ic.Check, null, tint = Color.Black, modifier = Modifier.size(14.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(label, color = TextMain, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Baris-baris dua kolom dari daftar pilihan (kolom kiri-kanan sama lebar). */
@Composable
private fun <T> TwoCol(items: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (v, t) -> CheckRow(t, selected == v, Modifier.weight(1f)) { onPick(v) } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterSheet(genres: List<Genre>, g: String?, sort: String, type: String?, status: String?, onDismiss: () -> Unit, onApply: (String?, String, String?, String?) -> Unit) {
    var dg by remember { mutableStateOf(g?.split(',')?.filter { it.isNotBlank() }.orEmpty()) }
    var ds by remember { mutableStateOf(sort) }
    var dt by remember { mutableStateOf(type) }
    var dst by remember { mutableStateOf(status) }
    var open by remember { mutableStateOf("genre") }
    var q by remember { mutableStateOf("") }
    val allGenres = remember(genres, g) { basicGenres(genres, g?.substringBefore(',')?.takeIf { it.isNotBlank() }) }
    val shown = remember(allGenres, q) {
        (if (q.isBlank()) listOf<Pair<String?, String>>(null to "Semua") else emptyList()) + allGenres.filter { q.isBlank() || it.name.contains(q.trim(), ignoreCase = true) }.map { it.slug to it.name }
    }
    // Daftar genre muncul bertahap (beberapa baris per frame) supaya panel terbuka mulus walau genre-nya ratusan.
    var limit by remember { mutableIntStateOf(14) }
    LaunchedEffect(shown.size) { while (limit < shown.size) { withFrameNanos { }; limit = minOf(limit + 12, shown.size) } }
    val count = dg.size + (if (ds != "latest") 1 else 0) + (if (dt != null) 1 else 0) + (if (dst != null) 1 else 0)
    fun toggle(k: String) { open = if (open == k) "" else k }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp), containerColor = Bg, contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.56f).navigationBarsPadding()) {
            // Tanpa tombol X: panel ditutup dengan geser ke bawah, ketuk latar, atau back. Reset hanya muncul bila ada yang bisa direset.
            Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Filter", color = TextMain, fontSize = 20.sp, modifier = Modifier.weight(1f))
                if (count > 0) TextButton({ dg = emptyList(); ds = "latest"; dt = null; dst = null; q = "" }) { Text("Reset", color = TextMain) }
            }
            HorizontalDivider(color = Line)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterCard("Urutkan", sortOpts.first { it.first == ds }.second, open == "sort", { toggle("sort") }) { TwoCol(sortOpts, ds) { ds = it } }
                FilterCard("Format", typeOpts.first { it.first == dt }.second, open == "format", { toggle("format") }) { TwoCol(typeOpts, dt) { dt = it } }
                FilterCard("Status", statusOpts.first { it.first == dst }.second, open == "status", { toggle("status") }) { TwoCol(statusOpts, dst) { dst = it } }
                FilterCard("Genre", when { dg.isEmpty() -> "Semua"; dg.size <= 2 -> dg.joinToString { sl -> allGenres.firstOrNull { it.slug == sl }?.name ?: sl }; else -> "${dg.size} genre" }, open == "genre", { toggle("genre") }) {
                    Row(Modifier.fillMaxWidth().height(44.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xFF2C2C2E)).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Ic.Search, null, tint = Muted, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Box(Modifier.weight(1f), Alignment.CenterStart) {
                            if (q.isEmpty()) Text("Cari genre", color = Muted, fontSize = 14.sp, maxLines = 1)
                            BasicTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true, textStyle = LocalTextStyle.current.copy(color = TextMain, fontSize = 14.sp), cursorBrush = SolidColor(Accent))
                        }
                        if (q.isNotEmpty()) Icon(Ic.Close, "Hapus", tint = Muted, modifier = Modifier.size(18.dp).clickable { q = "" })
                    }
                    Spacer(Modifier.height(10.dp))
                    if (shown.isEmpty()) Text("Genre tidak ditemukan", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        shown.take(limit).chunked(2).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { (slug, name) ->
                                    val on = if (slug == null) dg.isEmpty() else slug in dg
                                    CheckRow(name, on, Modifier.weight(1f)) { dg = if (slug == null) emptyList() else if (on) dg - slug else dg + slug }
                                }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = Line)
            Button({ onApply(dg.joinToString(",").ifEmpty { null }, ds, dt, dst) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).height(46.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent), shape = R6) {
                Text(if (count > 0) "Terapkan ($count)" else "Terapkan")
            }
        }
    }
}

/** Daftar lengkap "Rekomendasi" (tombol Semua di Beranda): grid berhalaman dari endpoint yang sama dengan rak di Beranda. */
@Composable
fun RecommendedScreen(onBack: () -> Unit, onOpen: (Series) -> Unit) {
    val taste = Taste.genres
    val key = "rec-all-${taste.joinToString("-")}"
    val vm = keyedVm(key) { PagedVm(key) { p -> if (taste.isEmpty()) Net.recommended(p, 30) else Taste.page(taste, p, 30) } }
    Column(Modifier.fillMaxSize()) {
        TopBar("Rekomendasi", onBack)
        PullRefresh(vm.refreshing, vm::refresh, Modifier.weight(1f).clipToBounds()) {
            SeriesGrid(vm, onOpen, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
fun ExploreScreen(onOpen: (Series) -> Unit, onSearch: () -> Unit) {
    val genres by produceState(Net.genresSnap().sortedByDescending { it.count }) {
        runCatching { Net.genres().sortedByDescending { it.count } }.onSuccess { value = it }
    }
    var g by rememberSaveable { mutableStateOf<String?>(null) }
    var sort by rememberSaveable { mutableStateOf("latest") }
    var type by rememberSaveable { mutableStateOf<String?>(null) }
    var status by rememberSaveable { mutableStateOf<String?>(null) }
    var sheet by rememberSaveable { mutableStateOf(false) }
    val req = ExploreRequest.genre
    LaunchedEffect(req) { if (req != null) { g = req; sort = "latest"; type = null; status = null; ExploreRequest.genre = null } }
    // Flag dibersihkan dulu, lalu panel dibuka setelah animasi pindah layar selesai (±230 ms) supaya tidak berebut frame dengan transisi + muat grid.
    LaunchedEffect(Unit) {
        snapshotFlow { ExploreRequest.openFilter }.collect { want ->
            if (want) { ExploreRequest.openFilter = false; delay(300); sheet = true }
        }
    }
    val gs = g; val ss = sort; val ts = type; val sts = status
    val sel = gs?.split(',')?.filter { it.isNotBlank() }.orEmpty()
    val vm = keyedVm("ex2-$gs-$ss-$ts-$sts") { PagedVm("ex2-$gs-$ss-$ts-$sts") { p -> explore(p, gs, ss, ts, sts) } }
    val active = buildList<Pair<String, () -> Unit>> {
        if (ss != "latest") add((sortOpts.firstOrNull { it.first == ss }?.second ?: ss) to { sort = "latest" })
        if (ts != null) add((typeNames[ts] ?: ts) to { type = null })
        if (sts != null) add((statusOpts.firstOrNull { it.first == sts }?.second ?: sts) to { status = null })
    }
    val gridState = rememberLazyGridState()
    // Header (cari + pil genre) mengikuti jari: tergulung saat daftar digulir ke dalam, menempel lagi saat digulir balik.
    var barH by remember { mutableIntStateOf(0) }
    var barY by remember { mutableFloatStateOf(0f) }
    val follow = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) barY = (barY + available.y).coerceIn(-barH.toFloat(), 0f)
                return Offset.Zero
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) barY = (barY + consumed.y).coerceIn(-barH.toFloat(), 0f)
                return Offset.Zero
            }
        }
    }
    // Berhenti di tengah jalan -> rapikan: tampil penuh atau sembunyi penuh.
    LaunchedEffect(gridState) {
        snapshotFlow { gridState.isScrollInProgress }.collectLatest { moving ->
            if (moving || barY == 0f || barY == -barH.toFloat()) return@collectLatest
            val pastHeader = gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > barH
            animate(barY, if (pastHeader && barY < -barH / 2f) -barH.toFloat() else 0f, animationSpec = tween(180)) { v, _ -> barY = v }
        }
    }
    LaunchedEffect(vm) { barY = 0f }
    val barSpace = with(LocalDensity.current) { if (barH > 0) barH.toDp() else 114.dp }
    // Pil genre di bawah kolom cari: 15 genre terbanyak; genre terpilih di luar daftar itu ditaruh paling depan.
    val pills = genres.take(15).let { top -> sel.filter { s -> top.none { it.slug == s } }.map { s -> genres.firstOrNull { it.slug == s } ?: Genre(s, s) } + top }
    val bar: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).height(46.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xFF2C2C2E)).clickable(onClick = onSearch).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Ic.Search, null, tint = Muted); Spacer(Modifier.width(8.dp)); Text("Cari komik / novel", color = Muted, fontSize = 14.sp)
            }
            val on = active.isNotEmpty() || sel.isNotEmpty()
            Box(Modifier.size(46.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable { sheet = true }, Alignment.Center) {
                FilterIcon(if (on) Accent else Muted)
                if (on) Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(7.dp).background(Accent))
            }
        }
        if (pills.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "_all") { GenrePill("Semua", sel.isEmpty()) { g = null } }
            items(pills, key = { it.slug }) { x ->
                val picked = x.slug in sel
                GenrePill(x.name, picked) { g = if (picked) sel.filter { it != x.slug }.joinToString(",").ifEmpty { null } else x.slug }
            }
            item(key = "_more") { GenrePill("Lainnya", false) { sheet = true } }
        }
        }
    }
    Column(Modifier.fillMaxSize()) {
        PullRefresh(vm.refreshing, vm::refresh, Modifier.weight(1f).clipToBounds()) {
        SeriesGrid(vm, onOpen, modifier = Modifier.fillMaxSize().nestedScroll(follow), warm = true, state = gridState) {
            full { Spacer(Modifier.height(barSpace - 7.dp)) }
            if (active.isNotEmpty()) full {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(top = 12.dp)) {
                    items(active, key = { it.first }) { (label, remove) -> Chip("$label  ✕", true, remove) }
                }
            }
            if (vm.items.isEmpty() && !vm.loading && vm.error == null) full {
                Text("Tidak ada komik yang cocok dengan filter ini.", color = Muted, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp))
            }
        }
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().onSizeChanged { barH = it.height }
            .offset { IntOffset(0, barY.roundToInt()) }.background(Bg).padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 10.dp)) { bar() }
        }
    }
    if (sheet) FilterSheet(genres, gs, ss, ts, sts, onDismiss = { sheet = false }) { ng, ns, nt, nst -> g = ng; sort = ns; type = nt; status = nst; sheet = false }
}

@Composable
private fun GenrePill(label: String, selected: Boolean, onClick: () -> Unit) =
    Box(
        Modifier.height(34.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (selected) Accent else Color(0xFF2C2C2E))
            .clickable(onClick = onClick).padding(horizontal = 16.dp),
        Alignment.Center
    ) { Text(label, color = if (selected) OnAccent else Color.White, fontSize = 13.sp, maxLines = 1) }

// ------------------------------------------------------------------ SEARCH
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(onBack: () -> Unit, onOpen: (Series) -> Unit) {
    var q by rememberSaveable { mutableStateOf("") }
    var sent by rememberSaveable { mutableStateOf("") }
    SearchHistory.init(androidx.compose.ui.platform.LocalContext.current)
    // Hasil muncul otomatis saat mengetik (jeda 250 ms setelah ketikan terakhir, minimal 2 huruf); Enter = langsung cari.
    LaunchedEffect(q) {
        val t = q.trim()
        if (t.length < 2) { sent = ""; return@LaunchedEffect }
        if (t != sent) kotlinx.coroutines.delay(250)
        sent = t
    }
    val kb = LocalSoftwareKeyboardController.current
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Ic.Left, "Kembali", tint = TextMain) }
            var focused by remember { mutableStateOf(false) }
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { if (sent.isBlank()) runCatching { focus.requestFocus() } }
            val submit = { sent = q.trim(); SearchHistory.add(sent); kb?.hide(); Unit }
            Row(Modifier.weight(1f).padding(end = 12.dp).height(46.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xFF2C2C2E))
                .padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Ic.Search, null, tint = if (focused) Color.White else Muted, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f), Alignment.CenterStart) {
                    if (q.isEmpty()) Text("Cari komik / novel", color = Muted, fontSize = 15.sp, maxLines = 1)
                    BasicTextField(q, { q = it }, Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { focused = it.isFocused },
                        singleLine = true, textStyle = LocalTextStyle.current.copy(color = TextMain, fontSize = 15.sp),
                        cursorBrush = SolidColor(Accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit() }))
                }
                if (q.isNotEmpty()) IconButton({ q = ""; sent = ""; runCatching { focus.requestFocus() } }, Modifier.size(38.dp)) {
                    Icon(Ic.Close, "Hapus", tint = Muted, modifier = Modifier.size(18.dp))
                }
            }
        }
        if (sent.isNotBlank()) {
            val vm = keyedVm("search-$sent") { PagedVm { p -> Net.search(sent, p) } }
            // Membuka hasil = pencarian itu berguna -> masuk riwayat (ketikan setengah jalan tidak ikut tersimpan).
            SeriesGrid(vm, { SearchHistory.add(sent); onOpen(it) }, modifier = Modifier.weight(1f)) {
                // Judul hasil: memberi jarak dari kotak cari; jumlah = komik yang sudah dimuat (langsung tampil, mulai dari 0).
                full {
                    val n = vm.items.size
                    Text("Hasil Pencarian ($n)", color = TextMain, fontSize = 20.sp,
                        modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 16.dp, bottom = 12.dp))
                }
            }
        } else {
            val typed = q.trim()
            val shown = if (typed.isEmpty()) SearchHistory.items.toList() else SearchHistory.items.filter { it.contains(typed, ignoreCase = true) }
            if (shown.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth().padding(32.dp), Alignment.Center) {
                Text("Ketik judul komik atau novel untuk mencari.", color = Muted, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            } else LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 16.dp)) {
                item(key = "head") {
                    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Pencarian terakhir", color = Muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        if (typed.isEmpty()) Text("Hapus semua", color = Color(0xFFE5E5EA), fontSize = 13.sp,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { SearchHistory.clear() }.padding(horizontal = 10.dp, vertical = 8.dp))
                    }
                }
                items(shown, key = { "h$it" }) { h ->
                    Row(Modifier.fillMaxWidth().clickable { q = h; sent = h; SearchHistory.add(h); kb?.hide() }.padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Ic.Clock, null, tint = Muted, modifier = Modifier.size(20.dp))
                        Text(h, color = TextMain, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 14.dp))
                        IconButton({ SearchHistory.remove(h) }, Modifier.size(40.dp)) { Icon(Ic.Close, "Hapus dari riwayat", tint = Muted, modifier = Modifier.size(18.dp)) }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ LIBRARY (bookmark + riwayat, lokal)
private fun ago(t: Long): String {
    val m = (System.currentTimeMillis() - t) / 60000
    return when { m < 1 -> "Baru saja"; m < 60 -> "$m mnt lalu"; m < 1440 -> "${m / 60} jam lalu"; else -> "${m / 1440} hari lalu" }
}

@Composable
private fun Empty(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector = Ic.Bookmark) = EmptyState(icon, text)

@Composable
private fun LibLabel(text: String) = Text(text, color = TextMain, fontSize = 16.sp, modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 4.dp))

/** Tab Pustaka: teks dengan garis aktif selebar teks, sama seperti tab di profil. */
@Composable
private fun LibTabs(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Box(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp)) {
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(1.dp).background(Line))
        Row(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, t ->
                val on = i == selected
                Box(Modifier.weight(1f).clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { onSelect(i) }, Alignment.Center) {
                    var w by remember { mutableIntStateOf(0) }
                    val width = with(androidx.compose.ui.platform.LocalDensity.current) { w.toDp() }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(t, color = if (on) Color.White else Muted, fontSize = 14.sp, maxLines = 1, softWrap = false,
                            onTextLayout = { w = it.size.width }, modifier = Modifier.padding(vertical = 10.dp))
                        Box(Modifier.width(width).height(3.dp).clip(RoundedCornerShape(2.dp)).background(if (on) Color.White else Color.Transparent))
                    }
                }
            }
        }
    }
}

object LibraryRequest { var tab by mutableStateOf<Int?>(null) }

@Composable
fun LibraryScreen(onOpen: (String) -> Unit, onContinue: (LibEntry) -> Unit, onSearch: () -> Unit, onRead: (seriesId: String, chapterId: String) -> Unit, onOpenComment: (CommentOrigin) -> Unit = {}) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val entries = Library.entries
    var folderSel by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(LibraryRequest.tab) { LibraryRequest.tab?.let { tab = it; folderSel = null; LibraryRequest.tab = null } }
    val loggedIn = !Auth.isGuest && Auth.user != null
    val folder = Library.folders.firstOrNull { loggedIn && tab == 0 && it.id == folderSel }
    androidx.activity.compose.BackHandler(enabled = folder != null) { folderSel = null }
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(8.dp))
        if (Auth.isGuest) GuestBar("Pustaka hanya tersimpan di perangkat ini", Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp))
        if (folder == null) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Pustaka", color = TextMain, fontSize = 24.sp)
                Text("${entries.values.count { it.bookmarked }} komik tersimpan", color = Muted, fontSize = 12.sp)
            }
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(50)).clickable(onClick = onSearch), Alignment.Center) {
                Icon(Ic.Search, "Cari komik", tint = TextMain, modifier = Modifier.size(24.dp))
            }
        }
        if (folder == null) LibTabs(listOf("Bookmark", "Riwayat", "Terunduh", "Komentar"), tab) { tab = it }
        else FolderHeader(folder, entries.values.count { it.bookmarked && it.folder == folder.id }, { folderSel = null }) { folderSel = null }
        var syncing by remember { mutableStateOf(false) }
        val sc = rememberCoroutineScope()
        val appCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
        LaunchedEffect(Unit) { Updates.checkIfStale(appCtx) }
        val sync: () -> Unit = { if (!syncing) { syncing = true; sc.launch { try { Library.syncNow(); Updates.check(appCtx, notify = false) } finally { syncing = false } } } }
        PullRefresh(syncing, sync, Modifier.weight(1f).fillMaxWidth()) {
        if (tab == 2) DownloadsContent(onRead, onOpen)
        else if (tab == 3) { if (Auth.isGuest || Auth.user == null) Box(Modifier.fillMaxSize().padding(16.dp), Alignment.Center) { GuestCard(Ic.Comment, "Komentarmu ada di sini", "Masuk untuk berkomentar dan melihat balasan.") } else CommentList(onOpenComment) }
        else if (tab == 0) {
            val folders = if (loggedIn) Library.folders else emptyList()
            val ids = folders.map { it.id }.toSet()
            val list = entries.values.filter { it.bookmarked && (if (folder != null) it.folder == folder.id else it.folder !in ids) }.sortedByDescending { it.readAt }
            val counts = entries.values.filter { it.bookmarked }.groupingBy { it.folder }.eachCount()
            val stagger = rememberStagger(tab, folderSel)
            if (list.isEmpty() && !loggedIn) Empty("Belum ada bookmark. Buka detail komik lalu tekan Tambah ke Koleksi.")
            else LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp, 4.dp, 12.dp, 12.dp + LocalNavSpace.current),
                verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (folder == null && loggedIn) full { FolderActions(syncing, sync) }
                if (folder == null && folders.isNotEmpty()) {
                    full { LibLabel("Folder") }
                    gridItemsIndexed(folders, key = { _, f -> "folder-${f.id}" }) { i, f -> Box(Modifier.staggerIn(stagger, "folder-${f.id}", i)) { FolderCard(f, counts[f.id] ?: 0) { folderSel = f.id } } }
                    if (list.isNotEmpty()) full { LibLabel("Komik") }
                }
                if (list.isEmpty()) full { Text(if (folder != null) "Folder ini masih kosong." else if (folders.isEmpty()) "Belum ada bookmark." else "Belum ada komik di luar folder.", color = Muted, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 56.dp)) }
                gridItemsIndexed(list, key = { _, e -> e.id }) { i, e -> Box(Modifier.staggerIn(stagger, e.id, i + folders.size)) { SeriesCard(e.toSeries(), false, sub = ReadPos.label(e.lastChapterId, e.lastChapterNumber), badge = Updates.fresh[e.id] ?: 0) { onOpen(e.id) } } }
            }
        } else {
            val list = remember(entries) { entries.values.filter { it.readAt > 0 }.sortedByDescending { it.readAt } }
            val stagger = rememberStagger(tab)
            if (list.isEmpty()) Empty("Belum ada riwayat baca.", Ic.Clock)
            else LazyColumn(contentPadding = PaddingValues(12.dp, 12.dp, 12.dp, 12.dp + LocalNavSpace.current), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(list, key = { _, e -> e.id }) { i, e ->
                    Row(Modifier.staggerIn(stagger, e.id, i).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardBg).clickable { onContinue(e) }.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Img(e.cover, e.provider, Modifier.width(76.dp).height(106.dp).clip(RoundedCornerShape(10.dp)), maxW = 240)
                        Column(Modifier.weight(1f).height(106.dp)) {
                            Row(verticalAlignment = Alignment.Top) {
                                Text(e.title, color = TextMain, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Box(Modifier.size(28.dp).clip(RoundedCornerShape(50)).clickable { Library.removeHistory(e.id) }, Alignment.Center) {
                                    Icon(Ic.Close, "Hapus dari riwayat", tint = Muted, modifier = Modifier.size(16.dp))
                                }
                            }
                            Text(ago(e.readAt), color = Muted, fontSize = 11.sp)
                            Spacer(Modifier.weight(1f))
                            Row(Modifier.clip(RoundedCornerShape(50)).background(Color.White).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Ic.Play, null, tint = Color.Black, modifier = Modifier.size(14.dp))
                                Text(ReadPos.label(e.lastChapterId, e.lastChapterNumber, "Chapter ").orEmpty().ifBlank { "Lanjutkan" }, color = Color.Black, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                    }
                }
            }
        }
        }
    }
}
