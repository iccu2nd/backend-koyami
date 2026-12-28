package id.koyami.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

// ===== Coin =====
val CoinGold = Color(0xFFFFB02E)
private val CoinEdge = Color(0xFF8F4A00)
private val CoinRim = Color(0xFFFFD23F)
private val CoinFace = Color(0xFFF7A200)
private val CoinShade = Color(0xFF7A3D00)

/** Koin tebal dengan logo Koyami putih. Semua ukuran dihitung dalam satuan 1/100 diameter. */
@Composable
fun CoinIcon(size: Dp = 18.dp, modifier: Modifier = Modifier) {
    val mark = painterResource(R.drawable.ic_launcher_mono)
    Canvas(modifier.size(size)) {
        val u = this.size.minDimension / 100f
        drawCircle(CoinEdge, 46f * u, Offset(50f * u, 54f * u))
        drawCircle(CoinRim, 46f * u, Offset(50f * u, 46f * u))
        drawCircle(CoinFace, 39f * u, Offset(50f * u, 46f * u))
        // logo hanya mengisi ~48% kanvas vektornya, jadi digambar lebih besar supaya lebarnya 62% koin
        val s = 129f * u
        fun logo(cy: Float, color: Color) = translate(50f * u - s / 2f, cy * u - s / 2f) {
            with(mark) { draw(Size(s, s), colorFilter = ColorFilter.tint(color)) }
        }
        logo(50f, CoinShade)
        logo(47f, Color.White)
    }
}

/**
 * Saldo Coins akun yang login, disimpan per akun di perangkat: angka terakhir langsung tampil (tanpa "…" / spinner) dan
 * disegarkan diam-diam dari server. Dipanggil dari mana pun saldo diketahui (Shop, giveaway, muat ulang berkala).
 */
object CoinStore {
    private var prefs: SharedPreferences? = null
    private var appCtx: Context? = null
    private var owner: Long? = null
    var balance by mutableStateOf<Long?>(null); private set

    fun init(ctx: Context) { appCtx = ctx.applicationContext; prefs = ctx.applicationContext.getSharedPreferences("coin_cache", Context.MODE_PRIVATE) }

    /** Ganti akun / logout: tampilkan saldo tersimpan akun itu (null bila belum pernah dimuat). */
    fun bind(uid: Long?) {
        if (owner == uid) return
        owner = uid
        balance = uid?.takeIf { it > 0 }?.let { id -> prefs?.takeIf { it.contains("c_$id") }?.getLong("c_$id", 0L) }
    }

    /** Logout: buang saldo tersimpan akun itu. */
    fun forget(uid: Long?) { if (uid != null) prefs?.edit()?.remove("c_$uid")?.apply() }

    fun set(v: Long) {
        val id = owner?.takeIf { it > 0 } ?: return
        if (v == balance) return
        balance = v
        prefs?.edit()?.putLong("c_$id", v)?.apply()
    }

    /** Coins baru dari aktivitas (buka app harian, baca pertama hari ini, bonus streak, chapter selesai dibaca): saldo langsung naik dan muncul toast Coins. */
    fun earned(gain: Long, newBalance: Long, note: String? = null) {
        set(if (newBalance > 0) newBalance else (balance ?: 0L) + gain)
        if (Toasts.attached) { Toasts.coin(gain, balance ?: 0L, note); return }
        val c = appCtx ?: return
        android.widget.Toast.makeText(c, "+${java.text.NumberFormat.getIntegerInstance(Lang.locale).format(gain)} Coins", android.widget.Toast.LENGTH_SHORT).show()
    }

    suspend fun refresh() {
        if (owner == null || Auth.isGuest) return
        try { set(Net.api.coinBalance().data.balance) } catch (e: CancellationException) { throw e } catch (_: Exception) {}
    }
}

// ===== CoinHistory =====
/** `GET v1/coins/history`: `delta` + masuk / - keluar, `balance` = saldo sesudahnya, `next` = kursor `before` halaman berikutnya (null = habis). */
@Serializable data class CoinTx(val id: Long = 0, val delta: Long = 0, val balance: Long = 0, val kind: String = "", val note: String = "", val at: Long = 0)
@Serializable data class CoinHistory(val items: List<CoinTx> = emptyList(), val next: Long? = null)

private fun kindLabel(t: CoinTx): String = when (t.kind) {
    "daily" -> "Bonus buka app harian"
    "readday" -> "Membaca hari ini"
    "chapter" -> "Membaca chapter"
    "streak" -> "Bonus streak membaca"
    "season" -> "Juara season"
    "purchase" -> "Pembelian di Shop"
    "refund" -> "Pengembalian Coins"
    "give" -> "Giveaway dikirim"
    "giveclaim" -> "Hadiah giveaway"
    "giverefund" -> "Sisa giveaway dikembalikan"
    "admin" -> "Penyesuaian admin"
    else -> t.note.ifBlank { "Coins" }
}

private class CoinHistoryVm : androidx.lifecycle.ViewModel() {
    var items by mutableStateOf<List<CoinTx>>(emptyList())
    var next by mutableStateOf<Long?>(null)
    var loading by mutableStateOf(true)
    var more by mutableStateOf(false)
    var error by mutableStateOf(false)

    init { load() }

    fun load() {
        loading = true; error = false
        viewModelScope.launch {
            try { Net.api.coinHistory().data.let { items = it.items; next = it.next } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (items.isEmpty()) error = true }
            finally { loading = false }
        }
    }

    fun loadMore() {
        val cursor = next ?: return
        if (more || loading) return
        more = true
        viewModelScope.launch {
            try { Net.api.coinHistory(before = cursor).data.let { items = items + it.items; next = it.next } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) {}
            finally { more = false }
        }
    }
}

@Composable
fun CoinHistoryScreen(onBack: () -> Unit) {
    val vm: CoinHistoryVm = androidx.lifecycle.viewmodel.compose.viewModel()
    val state = rememberLazyListState()
    val nearEnd by remember { derivedStateOf { val l = state.layoutInfo; l.totalItemsCount > 0 && (l.visibleItemsInfo.lastOrNull()?.index ?: 0) >= l.totalItemsCount - 4 } }
    LaunchedEffect(nearEnd, vm.items.size) { if (nearEnd) vm.loadMore() }

    Column(Modifier.fillMaxSize().background(Bg)) {
        Row(Modifier.fillMaxWidth().height(54.dp).padding(start = 4.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Ic.Left, "Kembali", tint = TextMain) }
            Text("Riwayat Coins", color = TextMain, fontSize = 20.sp, modifier = Modifier.weight(1f))
            CoinStore.balance?.let {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CoinIcon(20.dp)
                    Text(java.text.NumberFormat.getIntegerInstance(Lang.locale).format(rememberCountUp(it)), color = TextMain, fontSize = 14.sp, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
        HorizontalDivider(color = Line)
        when {
            vm.items.isNotEmpty() -> LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = 24.dp)) {
                items(vm.items, key = { it.id }) { t -> TxRow(t); HorizontalDivider(color = Line, modifier = Modifier.padding(start = 16.dp)) }
                if (vm.more) item("more") { Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), Color.White, strokeWidth = 2.dp) } }
            }
            vm.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator(size = 120.dp) }
            vm.error -> Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Text("Gagal memuat riwayat.", color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
                TextButton(vm::load) { Text("Coba lagi", color = TextMain) }
            }
            else -> Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) { Text("Belum ada riwayat Coins.", color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center) }
        }
    }
}

@Composable
private fun TxRow(t: CoinTx) {
    val fmt = java.text.NumberFormat.getIntegerInstance(Lang.locale)
    val plus = t.delta >= 0
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(kindLabel(t), color = TextMain, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (t.at > 0) agoText(t.at) else "", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        }
        Column(horizontalAlignment = Alignment.End) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text((if (plus) "+" else "−") + fmt.format(kotlin.math.abs(t.delta)), color = if (plus) Color(0xFF58C98A) else Color(0xFFF0706A), fontSize = 15.sp)
                CoinIcon(16.dp, Modifier.padding(start = 4.dp))
            }
            Text(fmt.format(t.balance), color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

// ===== ReaderCoin =====
/**
 * Catatan lokal chapter yang Coins bacanya sudah diklaim (atau server menjawab tidak ada Coins lagi: sudah pernah / kuota harian habis).
 * Dipakai supaya lingkaran progres tidak muncul lagi di chapter yang sama. Server tetap penentu Coins; ini hanya soal tampilan.
 */
object CoinClaims {
    private var prefs: android.content.SharedPreferences? = null
    private val ids = LinkedHashSet<String>()
    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("reader_coin", Context.MODE_PRIVATE).also { prefs = it }
        ids.addAll(p.getString("ids", "").orEmpty().split(',').filter { it.isNotBlank() })
    }
    fun has(chapterId: String) = chapterId in ids
    fun add(chapterId: String) {
        ids.add(chapterId)
        while (ids.size > 400) ids.remove(ids.first()) // simpan 400 terakhir saja
        prefs?.edit()?.putString("ids", ids.joinToString(","))?.apply()
    }
}

/**
 * Lencana kecil di pojok layar baca (desain "cincin tipis"): cincin emas terisi pelan-pelan seiring chapter dibaca, koin kecil di tengah,
 * tanpa latar. Begitu penuh, Coins otomatis masuk (dilapor lewat ReadGuard + Xp) dan koin berganti centang. Tidak bisa diketuk
 * (sentuhan tembus ke halaman) dan hanya tampil bersama bilah navigasi reader.
 */
@Composable
fun CoinProgressBadge(progress: Float, done: Boolean, modifier: Modifier = Modifier) {
    val p by animateFloatAsState(progress.coerceIn(0f, 1f), tween(350), label = "coinRing")
    val pop = remember { Animatable(1f) }
    LaunchedEffect(done) { if (done) { pop.snapTo(0.85f); pop.animateTo(1.15f, spring(dampingRatio = 0.4f, stiffness = 400f)); pop.animateTo(1f, tween(150)) } }
    Box(modifier.size(46.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }, Alignment.Center) {
        Canvas(Modifier.size(46.dp)) {
            val w = 2.8.dp.toPx()
            val inset = w / 2f + 1.dp.toPx()
            val sz = Size(size.width - inset * 2, size.height - inset * 2)
            // lapisan gelap tipis di bawah cincin supaya tetap terbaca di halaman terang
            drawArc(Color(0x33000000), 0f, 360f, false, Offset(inset, inset), sz, style = Stroke(w + 1.5.dp.toPx()))
            drawArc(Color(0x80A0A0A0), 0f, 360f, false, Offset(inset, inset), sz, style = Stroke(w))
            if (p > 0f) drawArc(CoinGold, -90f, 360f * p, false, Offset(inset, inset), sz, style = Stroke(w, cap = StrokeCap.Round))
        }
        if (done) Icon(Ic.Check, null, tint = CoinGold, modifier = Modifier.size(26.dp))
        else CoinIcon(36.dp)
    }
}
