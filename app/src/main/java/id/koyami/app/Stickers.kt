package id.koyami.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

// ---------------------------------------------------------------- model
/** Stiker komentar: server hanya menyimpan URL-nya (`GET v1/stickers`); gambar diambil langsung dari URL itu dan di-cache Coil. */
@Serializable data class Sticker(val id: Long, val url: String)
@Serializable data class StickerAddReq(val url: String)

/**
 * Katalog stiker di memori + snapshot kecil di disk (hanya teks URL): panel stiker langsung terisi saat dibuka,
 * data terbaru diambil diam-diam di belakang (maks. 1x per menit kecuali dipaksa).
 */
object StickerStore {
    var items by mutableStateOf<List<Sticker>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    private var fetchedAt = 0L
    private var diskRead = false
    var epoch by mutableIntStateOf(0); private set
    fun reload() { epoch++; refresh(force = true) }
    private val ser = ListSerializer(Sticker.serializer())

    fun refresh(force: Boolean = false) {
        if (loading) return
        if (!force && items.isNotEmpty() && System.currentTimeMillis() - fetchedAt < 60_000) return
        loading = true; error = null
        kotlinx.coroutines.MainScope().launch {
            try {
                if (items.isEmpty() && !diskRead) {
                    diskRead = true
                    Net.readSnap("stickers", ser)?.let { if (items.isEmpty()) items = it }
                }
                val fresh = (if (force) Net.api.stickersFresh() else Net.api.stickers()).data
                if (fresh != items) items = fresh
                fetchedAt = System.currentTimeMillis()
                Net.writeSnap("stickers", ser, fresh)
            } catch (e: CancellationException) { throw e } catch (e: Exception) { if (items.isEmpty()) error = e.friendly() }
            finally { loading = false }
        }
    }

    /** Dipakai panel admin setelah server menerima tambah/hapus, supaya daftar langsung benar tanpa menunggu refresh. */
    fun added(s: Sticker) { items = listOf(s) + items.filter { it.id != s.id }; fetchedAt = System.currentTimeMillis(); Net.writeSnap("stickers", ser, items) }
    fun removed(id: Long) { items = items.filter { it.id != id }; Net.writeSnap("stickers", ser, items) }
}

// ---------------------------------------------------------------- tampilan
/**
 * Gambar stiker dari URL. Didekode sebesar [px] (bukan ukuran asli) supaya hemat memori, latar transparan dipertahankan,
 * GIF/WebP animasi jalan lewat decoder Coil yang sudah terpasang. Gagal muat -> ikon kecil, ketuk untuk coba lagi.
 */
@Composable
fun StickerImage(url: String, modifier: Modifier = Modifier, px: Int = 256) {
    val ctx = LocalContext.current
    val epoch = StickerStore.epoch
    var attempt by remember(url, epoch) { mutableIntStateOf(0) }
    var proxied by remember(url, epoch) { mutableStateOf(false) }
    var failed by remember(url, epoch) { mutableStateOf(false) }
    val req = remember(url, px, attempt, proxied, epoch) {
        val src = if (proxied) "https://wsrv.nl/?url=${java.net.URLEncoder.encode(url, "UTF-8")}&w=$px&we=1&n=-1&output=webp" else url
        ImageRequest.Builder(ctx).data(src).addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126 Mobile Safari/537.36")
            .addHeader("Accept", "image/*,*/*;q=0.5").setParameter("retry", "$epoch-$attempt").size(px).crossfade(false).build()
    }
    Box(modifier, Alignment.Center) {
        if (failed) Box(Modifier.fillMaxSize().clip(R6).background(Color(0xFF2C2C2E)).clickable { failed = false; proxied = false; attempt++ }, Alignment.Center) {
            Icon(Ic.Sticker, "Stiker tidak dapat dimuat, ketuk untuk coba lagi", tint = Muted, modifier = Modifier.size(22.dp))
        } else AsyncImage(model = req, contentDescription = "Stiker", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(), onError = { if (proxied) failed = true else proxied = true })
    }
}

/** Panel pemilih stiker (kisi 5 kolom, tanpa kotak per stiker, dimuat malas: hanya sel yang terlihat yang mengunduh). [onPick] dipanggil saat stiker diketuk. */
@Composable
fun StickerPanel(selectedId: Long?, onPick: (Sticker) -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(Unit) { StickerStore.refresh() }
    val items = StickerStore.items
    Column(modifier.fillMaxWidth().height(250.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF2C2C2E))) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Stiker", color = TextMain, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Icon(Ic.Refresh, "Muat ulang stiker", tint = Muted, modifier = Modifier.size(18.dp).clickable { StickerStore.reload() })
        }
        when {
            items.isEmpty() && StickerStore.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), color = Muted, strokeWidth = 2.dp) }
            items.isEmpty() && StickerStore.error != null -> Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
                Text(StickerStore.error.orEmpty(), color = Muted, fontSize = 13.sp)
                Text("Coba lagi", color = TextMain, fontSize = 13.sp,
                    modifier = Modifier.padding(top = 8.dp).clip(R6).clickable { StickerStore.refresh(force = true) }.padding(horizontal = 14.dp, vertical = 8.dp))
            }
            items.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Belum ada stiker.", color = Muted, fontSize = 13.sp) }
            else -> LazyVerticalGrid(GridCells.Fixed(5), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(items, key = { it.id }, contentType = { "sticker" }) { s ->
                    Box(Modifier.aspectRatio(1f).clip(R6).clickable { onPick(s) }.padding(3.dp)) {
                        StickerImage(s.url, Modifier.fillMaxSize(), px = 160)
                    }
                }
            }
        }
    }
}
