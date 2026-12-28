package id.koyami.app

import kotlinx.coroutines.launch
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import kotlin.math.roundToInt
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*

private data class Tab(val route: String, val label: String, val icon: ImageVector, val on: ImageVector = icon)

/** Activity ini exported: id seri dari Intent luar hanya diterima bila berbentuk "<provider>:<id>" tanpa pemisah path. */
private val SERIES_ID = Regex("^[a-z0-9_-]{2,20}:[^\\s/\\\\?#]{1,300}$", RegexOption.IGNORE_CASE)
private fun safeSeriesId(s: String?): String? = s?.takeIf { SERIES_ID.matches(it) }

private fun linkSeriesId(intent: android.content.Intent?): String? =
    intent?.data?.takeIf {
        (it.scheme == "koyami" && it.host == "series") ||
            (it.scheme == "https" && it.host == "koyami.web.id" && it.pathSegments.size == 2 && it.pathSegments[0] == "s")
    }?.lastPathSegment?.let(::safeSeriesId)

private fun linkUserId(intent: android.content.Intent?): Long? =
    intent?.data?.takeIf { it.scheme == "https" && it.host == "koyami.web.id" && it.pathSegments.size == 2 && it.pathSegments[0] == "u" }
        ?.lastPathSegment?.toLongOrNull()?.takeIf { it > 0 }

private const val TEXT_SCALE = 0.96f

class MainActivity : ComponentActivity() {
    // Semua teks (sp) dikecilkan sedikit, termasuk di dialog & menu; tetap mengikuti ukuran font HP.
    override fun attachBaseContext(newBase: android.content.Context) {
        val cfg = android.content.res.Configuration(newBase.resources.configuration)
        cfg.fontScale *= TEXT_SCALE
        super.attachBaseContext(newBase.createConfigurationContext(cfg))
    }

    private val notifPerm = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {}

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        safeSeriesId(intent.getStringExtra("series"))?.let { Updates.pendingOpen = it }
        linkSeriesId(intent)?.let { Updates.pendingOpen = it }
        linkUserId(intent)?.let { Updates.pendingUser = it }
        if (intent.getStringExtra("open") == "chat") Updates.pendingChat = true
        if (intent.getStringExtra("open") == "notif") Updates.pendingNotif = true
        if (intent.getStringExtra("open") == "friends") Updates.pendingFriends = true
        if (intent.getStringExtra("open") == "info") Updates.pendingInfo = true
        if (intent.getBooleanExtra("readInfo", false)) kotlinx.coroutines.MainScope().launch { NotifState.markRead("info") }
        if (intent.getStringExtra("open") == "dm") intent.getLongExtra("dmId", 0L).takeIf { it > 0 }?.let { Updates.pendingDm = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        safeSeriesId(intent?.getStringExtra("series"))?.let { Updates.pendingOpen = it }
        if (savedInstanceState == null) linkSeriesId(intent)?.let { Updates.pendingOpen = it }
        if (savedInstanceState == null) linkUserId(intent)?.let { Updates.pendingUser = it }
        if (savedInstanceState == null && intent?.getStringExtra("open") == "chat") Updates.pendingChat = true
        if (savedInstanceState == null && intent?.getStringExtra("open") == "notif") Updates.pendingNotif = true
        if (savedInstanceState == null && intent?.getStringExtra("open") == "friends") Updates.pendingFriends = true
        if (savedInstanceState == null && intent?.getStringExtra("open") == "info") Updates.pendingInfo = true
        if (savedInstanceState == null && intent?.getBooleanExtra("readInfo", false) == true) kotlinx.coroutines.MainScope().launch { NotifState.markRead("info") }
        if (savedInstanceState == null && intent?.getStringExtra("open") == "dm") intent?.getLongExtra("dmId", 0L)?.takeIf { it > 0 }?.let { Updates.pendingDm = it }
        Updates.askNotif = { if (android.os.Build.VERSION.SDK_INT >= 33) notifPerm.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
        // Aplikasi selalu gelap: ikon status/navigasi harus terang, apa pun mode sistem perangkat.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        requestHighRefreshRate()
        Lang.init(this)
        setContent {
            KoyamiTheme {
                // Selama aplikasi tampil, status akun (termasuk Premium) disamakan dengan server secara berkala.
                androidx.compose.runtime.LaunchedEffect(Auth.token) {
                    while (Auth.token != null) {
                        kotlinx.coroutines.delay(30_000)
                        if (Fg.on) Auth.refreshUser()
                    }
                }
                App()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        requestHighRefreshRate()
        kotlinx.coroutines.MainScope().launch { Auth.refreshUser() }
    }

    /** Minta mode layar dengan refresh rate tertinggi (90/120 Hz) pada resolusi yang sama; banyak HP memakai 60 Hz untuk aplikasi bila tidak diminta. */
    @Suppress("DEPRECATION")
    private fun requestHighRefreshRate() = runCatching {
        val d = windowManager.defaultDisplay
        val cur = d.mode
        val best = d.supportedModes.filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }.maxByOrNull { it.refreshRate } ?: return@runCatching
        window.attributes = window.attributes.also { it.preferredDisplayModeId = best.modeId; it.preferredRefreshRate = best.refreshRate }
    }
}

private val tabRoutes = setOf("home", "explore", "ranking", "library", "profile")
/** Layar tab: memberi tahu daftar di dalamnya berapa ruang bawah yang tertutup bilah mengambang. */
private fun NavGraphBuilder.tab(route: String, content: @Composable () -> Unit) =
    padded(route) { CompositionLocalProvider(LocalNavSpace provides NavSpace) { content() } }
/** Padding bilah sistem dari Scaffold. Diterapkan per layar (bukan di NavHost) supaya layar tertentu, mis. detail komik, bisa menggambar sampai ke tepi layar. */
private val LocalScreenPad = compositionLocalOf { androidx.compose.foundation.layout.PaddingValues() }
private fun NavGraphBuilder.padded(route: String, content: @Composable (NavBackStackEntry) -> Unit) =
    composable(route) { e ->
        val pad = LocalScreenPad.current
        Box(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad)) { content(e) }
    }
/**
 * Layar reader sengaja TANPA padding inset dari Scaffold. Reader menyembunyikan status & navigation bar; tiap kali bilah itu muncul sesaat
 * (mis. saat panel komentar dibuka/ditutup, jendela dialog mengambil fokus) padding Scaffold ikut berubah dan halaman komik tersentak
 * naik-turun. Overlay reader sudah memakai systemBarsIgnoringVisibility sendiri, jadi posisinya tetap stabil.
 */
private fun NavGraphBuilder.fullBleed(route: String, content: @Composable (NavBackStackEntry) -> Unit) =
    composable(route) { e -> Box(Modifier.fillMaxSize()) { content(e) } }
/** Urutan tab di bilah bawah; arah geser mengikuti urutan ini (tab lebih kanan = masuk dari kanan). */
private val tabOrder = listOf("home", "explore", "ranking", "library", "profile")
private fun tabDir(from: NavBackStackEntry, to: NavBackStackEntry) =
    if (tabOrder.indexOf(to.destination.route) >= tabOrder.indexOf(from.destination.route)) 1 else -1
// Geser pendek (1/4 lebar) + memudar, bukan geser selebar layar: dua layar selalu saling menimpa dengan transparansi, jadi tidak pernah ada
// celah hitam/layar bertumpuk walau animasi terpotong tab yang ditekan cepat-cepat.
private val tabEase = androidx.compose.animation.core.FastOutSlowInEasing
private fun tabIn(from: NavBackStackEntry, to: NavBackStackEntry) =
    slideInHorizontally(tween(240, easing = tabEase)) { it * tabDir(from, to) / 4 } + fadeIn(tween(200))
private fun tabOut(from: NavBackStackEntry, to: NavBackStackEntry) =
    slideOutHorizontally(tween(240, easing = tabEase)) { -it * tabDir(from, to) / 4 } + fadeOut(tween(120))
private fun NavBackStackEntry.isTab() = destination.route in tabRoutes
private fun NavBackStackEntry.isReader() = destination.route?.startsWith("reader") == true

/** Pindah tab: simpan & pulihkan state tiap tab (daftar, posisi scroll) alih-alih membangun ulang; tekan tab yang sama = diabaikan. */
private fun NavHostController.goTab(route: String) {
    if (currentDestination?.route == route) return
    // Ke Home (start destination): cukup pop sampai Home, tanpa navigate ulang ke start destination.
    if (route == "home" && popBackStack("home", inclusive = false, saveState = true)) return
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
/**
 * Genre di halaman detail ditekan -> buka Jelajah dengan genre itu. goTab() tidak cocok: dari detail yang dibuka lewat Jelajah ia memulihkan
 * state tab yang tersimpan (Jelajah + halaman detail itu) sehingga pengguna kembali ke detail dan genre terasa "tidak bisa ditekan".
 * Jadi: bila Jelajah ada di bawah detail, cukup tutup layar di atasnya; bila tidak, buka Jelajah baru tanpa memulihkan state lama.
 */
private fun NavHostController.openGenre(slug: String) {
    ExploreRequest.genre = slug
    openExplore()
}
private fun NavHostController.openGenreFilter() {
    ExploreRequest.openFilter = true
    openExplore()
}
private fun NavHostController.openExplore() {
    if (popBackStack("explore", inclusive = false)) return
    navigate("explore") {
        popUpTo(graph.findStartDestination().id)
        launchSingleTop = true
    }
}
private fun NavHostController.detail(id: String) = navigate("series/${Uri.encode(id)}")
private fun NavHostController.detail(s: Series) { Net.previews[s.id] = s; detail(s.id) }
private fun NavHostController.reader(sid: String, cid: String, replace: Boolean = false) =
    navigate("reader/${Uri.encode(sid)}/${Uri.encode(cid)}") { if (replace) popUpTo("reader/{sid}/{cid}") { inclusive = true } }

@Composable
private fun App() {
    // Belum login dan belum memilih "Lanjut tanpa masuk" = layar pembuka + login; setelah itu aplikasi masuk dengan zoom lembut.
    val loggedOut = Auth.token == null && !Auth.visitor
    // Belum login: intro menyatu dengan AuthScreen (logo naik lalu muncul tombol masuk). Sudah login/tamu: intro menumpuk di atas aplikasi sekali per peluncuran.
    var intro by remember { mutableStateOf((!IntroState.played && !loggedOut).also { if (it) IntroState.reveal = 0f }) }
    var mounted by remember { mutableStateOf(!intro) }
    Crossfade(loggedOut, animationSpec = tween(320), label = "root") { out ->
        if (out) AuthScreen()
        else if (mounted) Box(Modifier.fillMaxSize().graphicsLayer { val k = 0.94f + 0.06f * IntroState.reveal; scaleX = k; scaleY = k }) {
            if (Taste.pending) OnboardingScreen() else AppEntrance { AppContent() }
        }
    }
    if (intro && !loggedOut) KoyamiIntro(onReady = { mounted = true }) { IntroState.played = true; intro = false }
    // Di level root supaya pop up update juga muncul di layar login / tamu, bukan hanya setelah masuk.
    if (!intro) AppUpdateHost()
    // Popup berita/info dari Panel Admin; baru tampil setelah intro selesai dan pengguna masuk ke aplikasi.
    if (!loggedOut && !intro && !Taste.pending) AppPopupHost()
    // Paling akhir = paling atas: toast tampil di semua layar (login, intro, baca).
    if (!loggedOut && !intro) ChatBannerHost()
    ToastHost()
}

@Composable
private fun AppContent() {
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
        AppScaffold()
    }
}

// Kaca ala bilah X: lebih gelap & lebih transparan dari kaca reader (warna halaman buram tembus), garis tepi tipis berkilau di atas.
private val NavGlassTint = Brush.verticalGradient(listOf(Color(0xA6000000), Color(0xB8000000)))
private val NavGlassSheen = Brush.verticalGradient(0f to Color(0x12FFFFFF), 0.5f to Color.Transparent)
private val NavGlassLine = Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color(0x14FFFFFF)))
private const val NAV_EXTRA = 0f // semua tab sama lebar (tab terpilih tidak melebar karena tanpa teks)
private fun navWeight(p: Float, i: Int) = 1f + NAV_EXTRA * (1f - kotlin.math.abs(p - i)).coerceAtLeast(0f)

/**
 * Bilah navigasi mengambang (kapsul gelap berbingkai tipis, jarak dari tepi layar). Tab terpilih = kapsul abu gelap berisi ikon putih saja (tanpa teks).
 * Ketuk = pil meluncur ke tab itu. Tahan/geser di bilah = pil mengikuti jari dan tab baru dibuka saat jari diangkat.
 * onScrub memberi tahu tab yang sedang disorot (null = selesai).
 */
@Composable
private fun PillNav(tabs: List<Tab>, route: String?, modifier: Modifier = Modifier, onScrub: (Int?) -> Unit, onSelect: (Tab) -> Unit) {
    val n = tabs.size
    val cur = tabs.indexOfFirst { it.route == route }.coerceAtLeast(0)
    var finger by remember { mutableStateOf<Float?>(null) } // posisi pil saat digeser, dalam satuan indeks tab
    val target = finger ?: cur.toFloat()
    // saat digeser pil mengikuti jari lebih sigap (kaku = ringan), saat berpindah karena ketukan tetap lembut
    val pos by animateFloatAsState(target, spring(dampingRatio = 0.85f, stiffness = if (finger != null) 1000f else 420f), label = "pillPos")
    val select by rememberUpdatedState(onSelect)
    val scrub by rememberUpdatedState(onScrub)
    val curNow by rememberUpdatedState(cur)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    DisposableEffect(Unit) { onDispose { scrub(null) } }
    val padDp = 4.dp
    val shape = RoundedCornerShape(50)

    Box(modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 10.dp)) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(60.dp)
                .shadow(16.dp, shape, clip = false, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(shape)
                .pointerInput(n, rtl) {
                    val pad = padDp.toPx()
                    fun unit() = (size.width - 2 * pad) / (n + NAV_EXTRA)
                    // Titik tengah pil untuk posisi p (lebar tab berubah mengikuti p, jadi tidak linear).
                    fun pillCenter(p: Float): Float {
                        val u = unit()
                        val a = p.toInt().coerceIn(0, n - 1); val f = (p - a).coerceIn(0f, 1f); val b = minOf(a + 1, n - 1)
                        fun c(i: Int): Float { var l = 0f; for (j in 0 until i) l += u * navWeight(p, j); return l + u * navWeight(p, i) / 2f }
                        return pad + c(a) + (c(b) - c(a)) * f
                    }
                    // Kebalikannya: posisi pil (indeks pecahan) yang titik tengahnya tepat di bawah jari.
                    fun at(x: Float): Float {
                        val lx = if (rtl) size.width - x else x
                        var lo = 0f; var hi = (n - 1).toFloat()
                        repeat(18) { val mid = (lo + hi) / 2f; if (pillCenter(mid) < lx) lo = mid else hi = mid }
                        return (lo + hi) / 2f
                    }
                    // Tab yang tertekan pada tata letak saat ini (untuk ketukan biasa).
                    fun hit(x: Float): Int {
                        val lx = if (rtl) size.width - x else x
                        val u = unit(); val p = curNow.toFloat()
                        var l = pad
                        for (i in 0 until n) { l += u * navWeight(p, i); if (lx < l) return i }
                        return n - 1
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        var x = down.position.x
                        var up = false
                        var cancelled = false
                        var dragged = false
                        // Tunggu: diangkat cepat = ketuk; bergeser atau ditahan = mode geser.
                        withTimeoutOrNull(150L) {
                            while (true) {
                                val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                                if (c == null || (c.isConsumed && c.pressed)) { cancelled = true; break }
                                x = c.position.x
                                if (!c.pressed) { up = true; c.consume(); break }
                                if (kotlin.math.abs(x - down.position.x) > viewConfiguration.touchSlop) break
                            }
                        }
                        if (cancelled) return@awaitEachGesture
                        if (!up) {
                            dragged = true
                            var last = -1
                            fun move(px: Float) {
                                val f = at(px)
                                finger = f
                                val i = f.roundToInt()
                                if (i != last) { last = i; scrub(i) }
                            }
                            try {
                                move(x)
                                while (true) {
                                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                                    x = c.position.x
                                    c.consume()
                                    if (!c.pressed) break
                                    move(x)
                                }
                            } finally {
                                finger = null
                                scrub(null)
                            }
                        }
                        val picked = (if (dragged) at(x).roundToInt() else hit(x)).coerceIn(0, n - 1)
                                        if (!dragged || picked != curNow) select(tabs[picked])
                    }
                }
        ) {
            FrostedBackdrop(Modifier.matchParentSize(), shape, 0, 32.dp, NavGlassTint, NavGlassSheen, NavGlassLine)
            val unitDp = (maxWidth - padDp * 2) / (n + NAV_EXTRA)
            fun leftOf(i: Int): Dp { var l = 0.dp; for (j in 0 until i) l += unitDp * navWeight(pos, j); return l }
            val i0 = pos.toInt().coerceIn(0, n - 1)
            val f = (pos - i0).coerceIn(0f, 1f)
            val i1 = minOf(i0 + 1, n - 1)
            val l0 = leftOf(i0); val l1 = leftOf(i1)
            val r0 = l0 + unitDp * navWeight(pos, i0); val r1 = l1 + unitDp * navWeight(pos, i1)
            val pillL = l0 + (l1 - l0) * f
            val pillR = r0 + (r1 - r0) * f
            // Kapsul abu gelap di balik tab terpilih; memanjang sedikit di tengah perjalanan saat berpindah tab.
            val fullW = pillR - pillL
            val stretch = (20f * kotlin.math.sin(Math.PI * f).toFloat()).dp
            val pillW = fullW + stretch
            Box(
                Modifier.align(Alignment.CenterStart).padding(start = padDp).offset(x = pillL - stretch / 2)
                    .size(pillW, 52.dp)
                    .shadow(10.dp, shape, clip = false, ambientColor = Color(0x40FFFFFF), spotColor = Color(0x33FFFFFF)) // cahaya tipis di sekeliling kapsul
                    .clip(shape).background(Brush.verticalGradient(listOf(Color(0x2EFFFFFF), Color(0x17FFFFFF))))
                    
            )
            Row(Modifier.align(Alignment.CenterStart).padding(horizontal = padDp).fillMaxHeight()) {
                tabs.forEachIndexed { i, t ->
                    val near = (1f - kotlin.math.abs(pos - i)).coerceIn(0f, 1f)
                    val tint = androidx.compose.ui.graphics.lerp(Color(0xFF9A9A9F), Color.White, near)
                    Box(
                        Modifier.width(unitDp * navWeight(pos, i)).fillMaxHeight().semantics(mergeDescendants = true) {
                            this.selected = i == cur
                            role = Role.Tab
                            onClick { select(t); true }
                        },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(Modifier.wrapContentWidth(unbounded = true), verticalAlignment = Alignment.CenterVertically) {
                            // Ikon memantul kecil begitu tabnya terpilih (bukan saat app baru dibuka).
                            val bounce = remember { Animatable(1f) }
                            var firstRun by remember { mutableStateOf(true) }
                            LaunchedEffect(cur == i) {
                                if (firstRun) { firstRun = false; return@LaunchedEffect }
                                if (cur == i) { bounce.snapTo(0.7f); bounce.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 420f)) }
                            }
                            Icon(if (near > 0.5f) t.on else t.icon, t.label, tint = tint, modifier = Modifier.size(28.dp).graphicsLayer { scaleX = bounce.value; scaleY = bounce.value })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppScaffold() {
    val nav = rememberNavController()
    LvClock.Run()
    // Home, Explore (kompas), Ranking (piala), Library (bookmark), Profil.
    val tabs = listOf(Tab("home", "Home", Ic.Home, Ic.HomeOn), Tab("explore", "Explore", Ic.Compass, Ic.CompassOn), Tab("ranking", "Ranking", Ic.Trophy, Ic.TrophyOn),
        Tab("library", "Library", Ic.Bookmark, Ic.BookmarkOn), Tab("profile", "Profile", Ic.Person, Ic.PersonOn))
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    // Pil merah notifikasi (lonceng di header): cek tiap menit selama login, dan setiap kali pindah layar (kecuali saat sedang membuka halaman Notifikasi).
    val uid = Auth.user?.id
    LaunchedEffect(uid) { Push.syncUser(uid) }
    LaunchedEffect(Auth.token) { DmSocket.run() }
    LaunchedEffect(uid) { if (uid != null) ShopCache.prefetch() }
    LaunchedEffect(uid) { CoinStore.bind(uid); if (uid != null && !Auth.isGuest) CoinStore.refresh() }
    LaunchedEffect(uid) { FriendStore.bind(uid); if (uid != null && !Auth.isGuest) FriendStore.refresh() }
    LaunchedEffect(uid) { if (uid == null) NotifState.clear() else while (true) { NotifState.refresh(); if (!Auth.isGuest) { FriendStore.refresh(); CoinStore.refresh() }; kotlinx.coroutines.delay(60_000) } }
    LaunchedEffect(route) { if (uid != null && route != "notifications") NotifState.refresh(); if (uid != null && !Auth.isGuest) FriendStore.refresh() }
    // Ikon akun di header membuka halaman profil.
    val appCtx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(uid) { FriendPrefs.init(appCtx, uid) }
    val bookmarkCount = Library.entries.values.count { it.bookmarked }
    LaunchedEffect(bookmarkCount > 0, Streak.current > 0) { if (bookmarkCount > 0 || Streak.current > 0) Updates.ensurePermission(appCtx) }
    LaunchedEffect(Updates.pendingChat) { if (Updates.pendingChat) { Updates.pendingChat = false; nav.navigate("chat") { launchSingleTop = true } } }
    LaunchedEffect(Updates.pendingOpen) { Updates.pendingOpen?.let { Updates.pendingOpen = null; nav.detail(it) } }
    LaunchedEffect(Updates.pendingUser) { Updates.pendingUser?.let { Updates.pendingUser = null; nav.navigate("user/$it") { launchSingleTop = true } } }
    LaunchedEffect(Auth.menuOpen) { if (Auth.menuOpen) { Auth.menuOpen = false; nav.goTab("profile") } }
    val openUser: (Long) -> Unit = { id -> nav.navigate("user/$id") { launchSingleTop = true } } // profil sendiri pun dibuka sebagai tampilan publik
    Auth.roleUnlocked?.let { r ->
        RoleUnlockDialog(r, { Auth.roleUnlocked = null }) { Auth.roleUnlocked = null; nav.navigate("profile/roles") { launchSingleTop = true } }
    }
    GuestGateHost()
    PopupHost()
    UserPreviewHost(openUser)
    val openNotif: () -> Unit = { if (Auth.isGuest) GuestGate.ask(GUEST_NOTIF) else nav.navigate("notifications") { launchSingleTop = true } }
    LaunchedEffect(Updates.pendingNotif) { if (Updates.pendingNotif) { Updates.pendingNotif = false; openNotif() } }
    val openChat: () -> Unit = { nav.navigate("chat") { launchSingleTop = true } }
    val openFriendReqs: () -> Unit = { nav.navigate("friends/requests") { launchSingleTop = true } }
    LaunchedEffect(Updates.pendingFriends) { if (Updates.pendingFriends) { Updates.pendingFriends = false; openFriendReqs(); NotifState.markRead("notif") } }
    LaunchedEffect(Updates.pendingInfo) { if (Updates.pendingInfo) { Updates.pendingInfo = false; Updates.notifTab = 1; openNotif() } }
    LaunchedEffect(Updates.pendingDm) { Updates.pendingDm?.let { Updates.pendingDm = null; nav.navigate("dm/$it") { popUpTo("dm/{id}") { inclusive = true }; launchSingleTop = true } } }
    CompositionLocalProvider(LocalOpenPlus provides { nav.navigate("plus") { launchSingleTop = true } }, LocalOpenUser provides openUser, LocalOpenNotif provides openNotif, LocalOpenChat provides openChat, LocalOpenFriendReqs provides openFriendReqs, LocalOpenDm provides { id: Long -> nav.navigate("dm/$id") { launchSingleTop = true } }, LocalOpenComic provides { id: String -> nav.detail(id) }) {
    Box(Modifier.fillMaxSize().background(if (route?.startsWith("profile") == true) ProfBg else Bg)) {
    // Cahaya abu-abu halus di Beranda: mulai dari tepi paling atas layar (di belakang status bar) lalu memudar, ikut tergulir bersama header profil,
    // jadi tidak ada garis batas antara status bar dan header.
    val glowA by androidx.compose.animation.core.animateFloatAsState(if (route == "home") 1f else 0f, androidx.compose.animation.core.tween(160), label = "glow")
    if (glowA > 0f) {
        val glowH = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 110.dp
        Box(Modifier.fillMaxWidth().height(glowH).graphicsLayer { translationY = -HomeGlow.offset; alpha = glowA }.background(HeaderGlow))
    }
    // Layar Public Chat: area di balik status bar diberi warna yang sama dengan bilah atasnya, jadi tidak ada garis batas.
    val barA by androidx.compose.animation.core.animateFloatAsState(if (route == "chat" || (route == "home" && HomeGlow.compact)) 1f else 0f, androidx.compose.animation.core.tween(160), label = "bar")
    if (barA > 0f) Box(Modifier.fillMaxWidth().height(WindowInsets.statusBars.asPaddingValues().calculateTopPadding()).graphicsLayer { alpha = barA }.background(if (route == "chat") ChatTop else CardBg))
    val navBd = remember { Backdrop() }
    Scaffold(Modifier.recordBackdrop(navBd), containerColor = Color.Transparent) { pad ->
        // Transisi singkat (<250 ms) dan ringan: pindah tab = geser horizontal searah urutan tab; buka layar = fade + geser tipis; kembali = layar atas menyingkir.
        CompositionLocalProvider(LocalScreenPad provides pad) {
        NavHost(nav, "home", Modifier,
            // Maju: layar baru geser masuk dari kanan, layar lama sedikit bergeser ke kiri. Mundur (tombol/gestur back): kebalikannya.
            // Dengan predictive back aktif (manifest), animasi pop ini mengikuti jari saat gestur back ditarik.
            enterTransition = { if (initialState.isReader() && targetState.isReader()) EnterTransition.None else if (initialState.isTab() && targetState.isTab()) tabIn(initialState, targetState) else fadeIn(tween(170)) + slideInHorizontally(tween(230, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { it / 10 } },
            exitTransition = { if (initialState.isReader() && targetState.isReader()) ExitTransition.None else if (initialState.isTab() && targetState.isTab()) tabOut(initialState, targetState) else fadeOut(tween(140)) },
            popEnterTransition = { if (initialState.isTab() && targetState.isTab()) tabIn(initialState, targetState) else fadeIn(tween(170)) },
            popExitTransition = { if (initialState.isTab() && targetState.isTab()) tabOut(initialState, targetState) else fadeOut(tween(140)) + slideOutHorizontally(tween(230, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { it / 10 } }) {
            tab("home") {
                HomeScreen({ nav.detail(it) }, { nav.navigate("search") }, {
                    nav.goTab("explore")
                }, openChat, { e -> e.lastChapterId?.let { nav.reader(e.id, it) } ?: nav.detail(e.id) }, { slug -> nav.openGenre(slug) }, { nav.openGenreFilter() }, { nav.navigate("shop") { launchSingleTop = true } },
                    onEvents = { nav.navigate("events") { launchSingleTop = true } }, onRanking = { nav.goTab("ranking") }, onFriends = { nav.navigate("friends") { launchSingleTop = true } },
                    onAllContinue = { LibraryRequest.tab = 1; nav.goTab("library") }, onAllRec = { nav.navigate("recommended") { launchSingleTop = true } },
                    onMissions = { nav.navigate("missions") { launchSingleTop = true } })
            }
            padded("recommended") { RecommendedScreen(nav::popBackStack) { nav.detail(it) } }
            padded("events") { EventScreen(nav::popBackStack) }
            padded("friends") {
                Column(Modifier.fillMaxSize()) { TopBar("Teman", nav::popBackStack); FriendsPane(Modifier.weight(1f).fillMaxWidth()) }
            }
            tab("explore") { ExploreScreen({ nav.detail(it) }, { nav.navigate("search") }) }
            tab("library") {
                LibraryScreen({ nav.detail(it) }, { e -> e.lastChapterId?.let { nav.reader(e.id, it) } ?: nav.detail(e.id) }, { nav.navigate("search") }, { sid, cid -> nav.reader(sid, cid) },
                    { o -> if (o.chapterId != null) nav.reader(o.seriesId, o.chapterId) else nav.detail(o.seriesId) })
            }
            padded("chat") { ChatScreen(nav::popBackStack) }
            padded("shop") { ShopScreen(nav::popBackStack, { nav.navigate("coinhistory") { launchSingleTop = true } }, { nav.navigate("shophistory") { launchSingleTop = true } }) }
            padded("shophistory") { PurchaseHistoryScreen(nav::popBackStack) }
            padded("coinhistory") { CoinHistoryScreen(nav::popBackStack) }
            tab("ranking") { LeaderboardScreen { nav.navigate("search") } }
            padded("notifications") {
                NotificationsScreen(nav::popBackStack) { o -> if (o.chapterId != null) nav.reader(o.seriesId, o.chapterId) else nav.detail(o.seriesId) }
            }
            padded("search") { SearchScreen(nav::popBackStack) { nav.detail(it) } }
            tab("profile") { ProfileScreen(nav::popBackStack, { nav.navigate("profile/edit") }, { nav.navigate("profile/account") }, { nav.navigate("profile/roles") }, { nav.navigate("admin") }, { nav.navigate("profile/privacy") }, { nav.navigate("profile/style") { launchSingleTop = true } }, { nav.navigate("profile/stats") { launchSingleTop = true } }, onAbout = { nav.navigate("profile/about") }, onView = { nav.navigate("profile/preview") { launchSingleTop = true } }, onSettings = { nav.navigate("profile/settings") { launchSingleTop = true } }, onChat = { nav.navigate("profile/chat") { launchSingleTop = true } }) }
            padded("friends/requests") { FriendRequestsScreen(nav::popBackStack) }
            padded("dm/{id}") { e -> DirectChatScreen(e.arguments?.getString("id")?.toLongOrNull() ?: 0L, nav::popBackStack) }
            padded("missions") { MissionsScreen(nav::popBackStack) }
            padded("profile/stats") { ReadingStatsScreen(nav::popBackStack) { nav.detail(it) } }
            padded("plus") { PlusScreen(nav::popBackStack) }
            padded("profile/style") { PremiumStyleScreen(nav::popBackStack) }
            padded("profile/privacy") { PrivacyScreen(nav::popBackStack) }
            padded("profile/about") { AboutScreen(nav::popBackStack) }
            padded("profile/chat") { ChatSettingsScreen(nav::popBackStack) }
            padded("profile/settings") { SettingsScreen(nav::popBackStack) { nav.navigate("profile/about") { launchSingleTop = true } } }
            padded("admin") { AdminScreen(nav::popBackStack) }
            padded("admin/series/{id}") { e -> AdminSeriesEditScreen(e.arguments?.getString("id")?.toLongOrNull() ?: 0L, nav::popBackStack) }
            padded("profile/roles") { RolesScreen(nav::popBackStack) }
            padded("profile/edit") { ProfileEditScreen(nav::popBackStack) { nav.navigate("profile/style") { launchSingleTop = true } } }
            padded("profile/account") { AccountSettingsScreen(nav::popBackStack) }
            padded("profile/preview") {
                val me = Auth.user?.id
                if (me != null) UserProfileScreen(me, nav::popBackStack, onMenu = { nav.navigate("profile/edit") { launchSingleTop = true } }, preview = true) { r -> nav.detail(r.seriesId) }
            }
            padded("user/{id}") { e ->
                UserProfileScreen(e.arguments?.getString("id")?.toLongOrNull() ?: 0L, nav::popBackStack, onMenu = { nav.navigate("profile/edit") { launchSingleTop = true } }) { r ->
                    nav.detail(r.seriesId)
                }
            }
            composable("series/{id}") { e ->
                DetailScreen(e.arguments?.getString("id").orEmpty(), nav::popBackStack,
                    { slug -> nav.openGenre(slug) }) { sid, cid -> nav.reader(sid, cid) }
            }
            fullBleed("reader/{sid}/{cid}") { e ->
                val sid = e.arguments?.getString("sid").orEmpty()
                // Tanpa cahaya/efek overscroll di tepi layar baca.
                @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
                CompositionLocalProvider(androidx.compose.foundation.LocalOverscrollConfiguration provides null) {
                ReaderScreen(sid, e.arguments?.getString("cid").orEmpty(), nav::popBackStack,
                    onSeries = { if (nav.previousBackStackEntry?.destination?.route == "series/{id}") nav.popBackStack() else { nav.popBackStack(); nav.detail(sid) } }) {
                    nav.reader(sid, it, replace = true)
                }
                }
            }
        }
        } // LocalScreenPad
    }
    CoverFlyLayer() // cover melayang dari kartu ke halaman detail (di atas Scaffold, di bawah bilah tab)
    // Bilah mengambang menumpuk di atas konten (agak transparan); disembunyikan saat keyboard terbuka supaya kolom tulis Global Chat tepat di atas keyboard.
    val imeOpen = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
    if (tabs.any { it.route == route } && !imeOpen) {
        Box(Modifier.align(Alignment.BottomCenter)) {
            CompositionLocalProvider(LocalBackdrop provides navBd) { PillNav(tabs, route, Modifier, { }) { t -> if (t.route == route) NavRefresh.tick++ else nav.goTab(t.route) } }
        }
    }
    } // Box
    } // CompositionLocalProvider
}
