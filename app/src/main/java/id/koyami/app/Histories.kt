package id.koyami.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONArray

// ===== SearchHistory =====
/** Riwayat pencarian di perangkat (terbaru di atas, maks. [MAX]); tidak dikirim ke server. */
object SearchHistory {
    private const val MAX = 15
    private var prefs: SharedPreferences? = null
    val items = mutableStateListOf<String>()

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("search_history", Context.MODE_PRIVATE).also { prefs = it }
        runCatching {
            val a = JSONArray(p.getString("h", "[]"))
            for (i in 0 until a.length()) items.add(a.getString(i))
        }
    }

    fun add(q: String) {
        val t = q.trim()
        if (t.length < 2) return
        items.removeAll { it.equals(t, ignoreCase = true) }
        items.add(0, t)
        while (items.size > MAX) items.removeAt(items.lastIndex)
        save()
    }

    fun remove(q: String) { items.remove(q); save() }
    fun clear() { items.clear(); save() }

    private fun save() { prefs?.edit()?.putString("h", JSONArray(items.toList()).toString())?.apply() }
}

// ===== CommentHistory =====
/** Di mana komentar ditulis: seri (chapterId == null) atau chapter tertentu. */
@Serializable data class CommentOrigin(
    val seriesId: String, val title: String, val cover: String, val provider: String,
    val chapterId: String? = null, val chapterNumber: String? = null
)

/** Item riwayat dari server (`GET v1/comments/mine`); `target` = "s:<id seri>" atau "c:<id chapter>". */
@Serializable data class MyComment(
    val id: Long, val body: String = "", val createdAt: Long = 0, val parentId: Long? = null,
    val replyTo: String = "", val likes: Int = 0, val dislikes: Int = 0, val target: String = "", val sticker: String? = null,
    /** Diisi server (judul/cover seri + nomor chapter) -> baris langsung lengkap tanpa request tambahan. */
    val origin: CommentOrigin? = null
)
@Serializable data class MyCommentPage(val total: Int = 0, val items: List<MyComment> = emptyList(), val hasMore: Boolean = false)

/**
 * Server hanya menyimpan `target`; judul/cover seri dicari di sini: dari cache, atau diambil sekali dari API lalu disimpan
 * (di perangkat) supaya riwayat berikutnya tampil langsung. Cache ini tidak berisi data akun.
 */
object CommentHistory {
    private const val MAX = 400
    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var prefs: SharedPreferences
    private val origins = LinkedHashMap<String, CommentOrigin>()

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("comment_origins", Context.MODE_PRIVATE)
        runCatching { json.decodeFromString<Map<String, CommentOrigin>>(prefs.getString("v", "{}")!!) }.getOrNull()?.let { origins.putAll(it) }
    }

    fun originOf(target: String): CommentOrigin? = origins[target]

    /** Asal dari server dicatat sekaligus (satu kali tulis disk), bukan satu per baris. */
    fun rememberAll(found: Map<String, CommentOrigin>) {
        val add = found.filter { (t, o) -> origins[t] != o }
        if (add.isEmpty()) return
        for ((t, o) in add) { origins.remove(t); origins[t] = o; failedAt.remove(t) }
        while (origins.size > MAX) origins.remove(origins.keys.first())
        prefs.edit().putString("v", json.encodeToString(origins.toMap())).apply()
    }

    // Target yang gagal dicari (offline / seri dihapus) tidak dicoba lagi tiap baris muncul; coba ulang setelah RETRY_MS.
    private val failedAt = HashMap<String, Long>()
    private const val RETRY_MS = 5 * 60_000L
    private val gate = Semaphore(2) // paling banyak 2 pencarian berjalan; tidak membanjiri server saat daftar panjang dibuka
    fun failed(target: String): Boolean = failedAt[target]?.let { System.currentTimeMillis() - it < RETRY_MS } == true

    /** Dicatat saat komentar terkirim (asal sudah diketahui, tak perlu request lagi). */
    fun remember(target: String, o: CommentOrigin) {
        origins.remove(target); origins[target] = o
        while (origins.size > MAX) origins.remove(origins.keys.first())
        prefs.edit().putString("v", json.encodeToString(origins.toMap())).apply()
    }

    fun clear() { origins.clear(); failedAt.clear(); prefs.edit().clear().apply() }

    private suspend fun seriesOrigin(id: String, chapterId: String? = null, chapterNumber: String? = null): CommentOrigin? {
        val d = Net.detailCache[id] ?: Net.detail(id)
        return CommentOrigin(id, d.title, d.cover, d.provider, chapterId, chapterNumber)
    }

    /** Cari asal komentar dari `target`; null bila gagal (mis. offline atau seri sudah hilang). */
    suspend fun resolve(target: String): CommentOrigin? {
        origins[target]?.let { return it }
        if (failed(target)) return null
        return gate.withPermit {
            origins[target]?.let { return@withPermit it }
            val o = try {
                when {
                    target.startsWith("s:") -> seriesOrigin(target.drop(2))
                    target.startsWith("c:") -> {
                        val cid = target.drop(2)
                        val c = Net.cachedChapter(cid) ?: Net.chapter(cid)
                        c.seriesId?.let { seriesOrigin(it, cid, c.number) }
                    }
                    else -> null
                }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            if (o == null) { failedAt[target] = System.currentTimeMillis(); null } else { remember(target, o); o }
        }
    }
}

fun agoText(ms: Long): String {
    val s = (System.currentTimeMillis() - ms) / 1000
    // Sudah diterjemahkan ke bahasa pilihan, supaya aman digabung dengan teks lain.
    return tr(when {
        s < 60 -> "baru saja"
        s < 3600 -> "${s / 60} mnt lalu"
        s < 86400 -> "${s / 3600} jam lalu"
        s < 86400L * 30 -> "${s / 86400} hari lalu"
        s < 86400L * 365 -> "${s / (86400L * 30)} bln lalu"
        else -> "${s / (86400L * 365)} thn lalu"
    })
}

@Composable
private fun EmptyNote(text: String) = EmptyState(Ic.Comment, text)

/** Satu baris komentar + tempatnya (seri/chapter); judul & cover dicari lewat `CommentHistory.resolve`. Dipakai riwayat sendiri dan profil orang lain. */
@Composable
fun HistoryCommentRow(m: MyComment, onOpen: (CommentOrigin) -> Unit) {
    val origin by produceState(m.origin ?: CommentHistory.originOf(m.target), m.target) {
        if (value == null) value = runCatching { CommentHistory.resolve(m.target) }.getOrNull()
    }
    val o = origin
    Row(Modifier.fillMaxWidth().clickable(enabled = o != null) { o?.let(onOpen) }.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (o != null) Img(o.cover, o.provider, Modifier.width(44.dp).height(60.dp).clip(R6), maxW = 200)
        else Box(Modifier.width(44.dp).height(60.dp).clip(R6).background(CardBg))
        Column(Modifier.weight(1f)) {
            Text(o?.title?.ifBlank { "Seri" } ?: if (CommentHistory.failed(m.target)) "Seri tidak tersedia" else "Memuat…", color = TextMain, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val where = tr(if (m.target.startsWith("c:")) o?.chapterNumber?.let { "Chapter $it" } ?: "Chapter" else "Halaman seri") + (if (m.parentId != null) " · " + tr("Balasan") else "")
            Text("$where · ${agoText(m.createdAt)}", color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
            if (m.body.isNotBlank()) Text(m.body, color = Color(0xFFE5E5EA), fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            m.sticker?.let { StickerImage(it, Modifier.padding(top = 6.dp).size(64.dp), px = 160) }
        }
    }
}

/** Riwayat komentar sendiri, disimpan di memori supaya membuka kembali tab tidak memuat ulang dari nol; server hanya ditanya diam-diam untuk yang baru. */
object MyComments {
    private const val FRESH_MS = 45_000L
    private var uid = 0L
    private var fetchedAt = 0L
    /** Posisi gulir dipertahankan saat pindah tab Pustaka (komposisi tab dibuang, objek ini tidak). */
    val listState = androidx.compose.foundation.lazy.LazyListState()
    var items by mutableStateOf<List<MyComment>>(emptyList()); private set
    var hasMore by mutableStateOf(false); private set
    var loaded by mutableStateOf(false); private set
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set

    private fun snapKey() = "my-comments-$uid"

    /** Dipanggil saat layar dibuka: isi instan dari disk (sekali per akun) bila memori masih kosong. */
    fun restore(userId: Long) {
        if (uid != userId) { clear(); uid = userId }
        if (loaded || items.isNotEmpty()) return
        Net.readSnap(snapKey(), MyCommentPage.serializer())?.takeIf { it.items.isNotEmpty() }?.let {
            items = it.items; hasMore = it.hasMore; loaded = true
            CommentHistory.rememberAll(it.items.mapNotNull { c -> c.origin?.let { o -> c.target to o } }.toMap())
        }
    }

    fun clear() {
        if (uid != 0L) Net.writeSnap(snapKey(), MyCommentPage.serializer(), MyCommentPage())
        items = emptyList(); hasMore = false; loaded = false; loading = false; error = null; fetchedAt = 0L
    }

    /** Halaman pertama. Data lama tetap tampil; daftar hanya berubah bila isinya memang berbeda. */
    suspend fun refresh(force: Boolean = false) {
        if (loading) return
        if (!force && loaded && System.currentTimeMillis() - fetchedAt < FRESH_MS) return // baru dimuat: pindah tab bolak-balik tidak minta ke server lagi
        val silent = loaded
        if (!silent) loading = true
        error = null
        try {
            val p = Net.api.myComments().data
            val merged = if (p.hasMore && p.items.isNotEmpty()) p.items + items.filter { it.id < p.items.last().id } else p.items
            if (merged != items) items = merged
            hasMore = p.hasMore
            loaded = true; fetchedAt = System.currentTimeMillis()
            CommentHistory.rememberAll(p.items.mapNotNull { c -> c.origin?.let { o -> c.target to o } }.toMap())
            if (uid != 0L) Net.writeSnap(snapKey(), MyCommentPage.serializer(), MyCommentPage(p.total, p.items, p.hasMore))
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { if (!silent) error = e.friendly() }
        finally { loading = false }
    }

    suspend fun loadMore() {
        if (loading || !hasMore) return
        val before = items.lastOrNull()?.id ?: return
        loading = true
        try {
            val p = Net.api.myComments(before = before).data
            items = (items + p.items).distinctBy { it.id }
            hasMore = p.hasMore && p.items.isNotEmpty()
            CommentHistory.rememberAll(p.items.mapNotNull { c -> c.origin?.let { o -> c.target to o } }.toMap())
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { hasMore = false }
        finally { loading = false }
    }
}

@Composable
fun CommentList(onOpen: (CommentOrigin) -> Unit) {
    var reload by remember { mutableIntStateOf(0) }
    val items = MyComments.items
    LaunchedEffect(reload) {
        Auth.user?.id?.let { MyComments.restore(it) }
        MyComments.refresh(force = reload > 0)
    }

    when {
        items.isEmpty() && !MyComments.loaded && MyComments.error == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(Modifier.size(26.dp), Color.White, strokeWidth = 2.dp) }
        items.isEmpty() && MyComments.error != null -> Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Text(MyComments.error!!, color = Muted, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            TextButton({ reload++ }) { Text("Coba lagi", color = TextMain) }
        }
        items.isEmpty() -> EmptyNote("Belum ada komentar.")
        else -> LazyColumn(Modifier.fillMaxSize(), state = MyComments.listState, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = LocalNavSpace.current)) {
            items(items, key = { it.id }) { m -> HistoryCommentRow(m, onOpen); HorizontalDivider(color = Line) }
            if (MyComments.hasMore) item("more") {
                LaunchedEffect(items.size) { MyComments.loadMore() }
                Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), Color.White, strokeWidth = 2.dp) }
            }
        }
    }
}

// ===== PurchaseHistory =====
/** `GET v1/shop/purchases`: riwayat pembelian akun (terbaru dulu). `at` = epoch ms. */
@Serializable data class Purchase(val id: Long = 0, val itemId: String = "", val name: String = "", val kind: String = "", val price: Long = 0, val at: Long = 0)

private fun purchaseKind(k: String) = when (k) { "premium" -> "Koyami Premium"; "frame" -> "Bingkai Avatar"; "theme" -> "Tema Profil"; "card" -> "Efek Kartu Profil"; else -> k }

private class PurchaseVm : androidx.lifecycle.ViewModel() {
    var items by mutableStateOf<List<Purchase>?>(null)
    var error by mutableStateOf(false)
    init { load() }
    fun load() {
        error = false
        viewModelScope.launch {
            try { items = Net.api.shopPurchases().data }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (items == null) error = true }
        }
    }
}

@Composable
fun PurchaseHistoryScreen(onBack: () -> Unit) {
    val vm: PurchaseVm = androidx.lifecycle.viewmodel.compose.viewModel()
    val fmt = java.text.NumberFormat.getIntegerInstance(Lang.locale)
    Column(Modifier.fillMaxSize().background(Bg)) {
        Row(Modifier.fillMaxWidth().height(54.dp).padding(start = 4.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Ic.Left, "Kembali", tint = TextMain) }
            Text("Riwayat Pembelian", color = TextMain, fontSize = 20.sp, modifier = Modifier.weight(1f))
        }
        HorizontalDivider(color = Line)
        val list = vm.items
        when {
            list == null && vm.error -> Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Text("Gagal memuat riwayat.", color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
                TextButton(vm::load) { Text("Coba lagi", color = TextMain) }
            }
            list == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator(size = 120.dp) }
            list.isEmpty() -> Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) { Text("Belum ada pembelian.", color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center) }
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(list, key = { it.id }) { p ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, color = TextMain, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(purchaseKind(p.kind) + if (p.at > 0) " · " + agoText(p.at) else "", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                        Text("−" + fmt.format(p.price), color = Color(0xFFF0706A), fontSize = 15.sp)
                        CoinIcon(16.dp, Modifier.padding(start = 4.dp))
                    }
                    HorizontalDivider(color = Line, modifier = Modifier.padding(start = 16.dp))
                }
            }
        }
    }
}
