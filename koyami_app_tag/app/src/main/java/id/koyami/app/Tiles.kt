package id.koyami.app

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import androidx.compose.animation.core.animateFloat
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.net.Uri
import android.os.Process
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.imageLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.roundToInt

private const val TILE_ROWS = 2048

private const val ST_IDLE = 0
private const val ST_LOADING = 1
private const val ST_DONE = 2
private const val ST_FALLBACK = 3
private const val ST_ERROR = 4

private class Tile(val top: Int, val bottom: Int, val bmp: ImageBitmap)

private class Unsupported(msg: String) : Exception(msg)

/**
 * Hasil dekode satu halaman. Hidup di [TileStore] (bukan di composable), jadi:
 *  - gulir balik ke halaman yang sudah lewat tidak mendekode ulang (tadinya selalu dekode dari nol -> patah-patah),
 *  - halaman berikutnya bisa didekode lebih dulu ([warmReaderImages]) sehingga sudah siap sebelum masuk layar.
 */
@Stable
private class Slot(val url: String) {
    var dims by mutableStateOf<IntSize?>(null)
    var tiles by mutableStateOf<List<Tile>>(emptyList()) // selalu diganti utuh (immutable) -> tidak ada balapan antar thread
    var state by mutableIntStateOf(ST_IDLE)
    @Volatile var gen = 0 // naik tiap dibuang/dimulai ulang; job lama yang telat tidak boleh menulis hasil lagi
    @Volatile var job: Job? = null
    @Volatile var bytes = 0L
    @Volatile var refs = 0
    @Volatile var evicted = false
}

private object TileStore {
    // Batas memori bitmap hasil dekode. Yang sedang tampil (refs > 0) tidak pernah dibuang.
    private val maxBytes = (Runtime.getRuntime().maxMemory() / 4).coerceIn(64L shl 20, 180L shl 20)
    private const val MAX_SLOTS = 160
    private val map = LinkedHashMap<String, Slot>(32, 0.75f, true)
    @Volatile private var total = 0L
    /** Ukuran (lebar<<32 | tinggi) halaman yang pernah diketahui: tinggi item benar sejak awal, tanpa lompatan layout. */
    private val known = ConcurrentHashMap<String, Long>()
    /** Rata-rata tinggi/lebar halaman yang pernah dibaca: dipakai sebagai tinggi sementara sebelum ukuran asli diketahui (tidak lompat). */
    @Volatile private var ratio = 1.45f
    fun guessRatio() = ratio

    // Dekode berat dijalankan di 4 thread (prioritas sedikit di bawah UI), bukan Dispatchers.IO yang tak terbatas.
    private val pool = Executors.newFixedThreadPool(4) { r ->
        Thread({ runCatching { Process.setThreadPriority(6) }; r.run() }, "tile-decode")
    }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + pool)
    private val visGate = Semaphore(2)  // halaman yang sedang/akan tampil
    private val warmGate = Semaphore(2) // dekode lebih awal (2 sekaligus): halaman yang tampil tetap punya jalur sendiri (visGate) dan thread cadangan

    @Synchronized fun slotFor(url: String): Slot = map.getOrPut(url) { Slot(url) }

    fun dimsOf(url: String): IntSize? = known[url]?.let { IntSize((it shr 32).toInt(), (it and 0xFFFFFFFFL).toInt()) }
    private fun noteDims(url: String, w: Int, h: Int) {
        if (known.size > 3000) known.clear()
        known[url] = (w.toLong() shl 32) or (h.toLong() and 0xFFFFFFFFL)
        if (w > 0 && h > 0) ratio = (ratio * 0.7f + (h.toFloat() / w).coerceIn(0.6f, 3f) * 0.3f)
    }

    @Synchronized private fun account(s: Slot, delta: Long) {
        if (s.evicted) return
        s.bytes += delta; total += delta
        trim()
    }

    @Synchronized private fun release(s: Slot) {
        if (!s.evicted) total -= s.bytes
        s.bytes = 0
    }

    @Synchronized private fun trim() {
        if (total <= maxBytes && map.size <= MAX_SLOTS) return
        val it = map.entries.iterator()
        while ((total > maxBytes || map.size > MAX_SLOTS) && it.hasNext()) {
            val s = it.next().value
            if (s.refs > 0) continue
            it.remove()
            drop(s)
        }
    }

    private fun drop(s: Slot) {
        s.evicted = true
        total -= s.bytes; s.bytes = 0
        s.gen++
        s.job?.cancel(); s.job = null
        s.state = ST_IDLE
        s.tiles = emptyList()
    }

    /** Dipanggil saat memori sistem menipis: buang semua hasil dekode yang tidak sedang tampil. */
    @Synchronized fun trimAll() {
        val it = map.entries.iterator()
        while (it.hasNext()) { val s = it.next().value; if (s.refs > 0) continue; it.remove(); drop(s) }
    }

    fun attach(s: Slot) {
        synchronized(this) {
            s.refs++
            if (s.evicted && map[s.url] == null) { map[s.url] = s; s.evicted = false }
        }
        // Tekstur GPU disiapkan di RenderThread sebelum digambar pertama kali -> tidak ada "hitch" saat halaman masuk layar.
        s.tiles.forEach { runCatching { it.bmp.asAndroidBitmap().prepareToDraw() } }
    }

    fun detach(s: Slot) { synchronized(this) { if (s.refs > 0) s.refs-- } }

    fun ensure(ctx: Context, s: Slot, headers: Map<String, String>, screenW: Int, visible: Boolean) {
        synchronized(s) {
            if (s.job?.isActive == true) return
            if (s.state == ST_DONE || s.state == ST_FALLBACK) return
            if (s.state == ST_ERROR && !visible) return
            if (!visible && total > maxBytes * 3 / 4) return
            s.state = ST_LOADING
            val g = ++s.gen
            val app = ctx.applicationContext
            s.job = scope.launch { decodeInto(app, s, headers, screenW, g) }
        }
    }

    /** Halaman yang sedang tampil selalu didahulukan: jika di tengah antre dia berubah jadi tampil, dia pindah ke jalur cepat. */
    private suspend fun <T> gated(s: Slot, block: suspend () -> T): T {
        while (true) {
            if (s.refs > 0) return visGate.withPermit { block() }
            if (warmGate.tryAcquire()) {
                try { return block() } finally { warmGate.release() }
            }
            delay(50)
        }
    }

    private suspend fun decodeInto(ctx: Context, s: Slot, headers: Map<String, String>, screenW: Int, gen: Int) {
        var attempt = 0
        while (true) {
            if (s.gen != gen) return
            synchronized(s) { if (s.gen == gen) { s.tiles = emptyList(); s.dims = null } }
            release(s)
            try {
                // Unduhan dulu (tanpa memegang izin dekode), lalu ukuran dibaca dari header (cepat) supaya tinggi item sudah benar
                // selama menunggu giliran dekode, baru dekode dibatasi.
                withFile(ctx, s.url, headers) { f ->
                    readBounds(f)?.let { (w, h) -> if (s.gen == gen) { s.dims = IntSize(w, h); noteDims(s.url, w, h) } }
                    gated(s) {
                        val acc = ArrayList<Tile>()
                        decodeTiles(f, screenW, { w, h -> if (s.gen == gen) { s.dims = IntSize(w, h); noteDims(s.url, w, h) } }) { t ->
                            val ab = t.bmp.asAndroidBitmap()
                            acc.add(t)
                            synchronized(s) {
                                if (s.gen != gen) throw CancellationException("superseded")
                                s.tiles = acc.toList()
                            }
                            account(s, ab.allocationByteCount.toLong())
                            if (s.refs > 0) runCatching { ab.prepareToDraw() }
                        }
                    }
                }
                synchronized(s) { if (s.gen == gen) s.state = ST_DONE }
                return
            } catch (e: CancellationException) { throw e }
            catch (e: Unsupported) { if (s.gen == gen) s.state = ST_FALLBACK; return }
            catch (e: Throwable) {
                if (e is OutOfMemoryError) trimAll()
                if (attempt < 4) { delay(1200L * (attempt + 1)); attempt++ } else { if (s.gen == gen) s.state = ST_ERROR; return }
            }
        }
    }
}

private fun readBounds(f: File): Pair<Int, Int>? {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    runCatching { BitmapFactory.decodeFile(f.path, o) }
    return if (o.outWidth > 0 && o.outHeight > 0) o.outWidth to o.outHeight else null
}

/** Dekode halaman-halaman berikutnya lebih awal (di belakang layar) supaya sudah siap saat di-scroll. */
fun warmReaderImages(ctx: Context, urls: List<String>, headers: Map<String, String>) {
    val w = ctx.resources.displayMetrics.widthPixels
    urls.forEach { u -> TileStore.ensure(ctx, TileStore.slotFor(u), headers, w, false) }
}

fun trimReaderTiles() = TileStore.trimAll()

private suspend fun <T> withFile(ctx: Context, url: String, headers: Map<String, String>, block: suspend (File) -> T): T {
    if (url.startsWith("file:")) {
        val f = File(Uri.parse(url).path.orEmpty()).canonicalFile
        if (!f.path.startsWith(File(ctx.filesDir, "downloads").canonicalPath + File.separator)) throw IOException("Berkas di luar folder unduhan")
        return block(f)
    }
    val key = url.trim()
    Net.ensureImage(key, headers)
    val snap = ctx.imageLoader.diskCache?.openSnapshot(key) ?: throw IOException("Gambar tidak tersimpan")
    return snap.use { block(it.data.toFile()) }
}

// Dipanggil di thread pool dekode (blocking); ensureActive() menjaga pembatalan tetap cepat.
private suspend fun decodeTiles(file: File, screenW: Int, onSize: (Int, Int) -> Unit, onTile: (Tile) -> Unit) {
    val bounds = readBounds(file) ?: throw Unsupported("bounds")
    val w = bounds.first; val h = bounds.second
    var sample = 1
    while (w / (sample * 2) >= screenW) sample *= 2
    val cfg = if (h / sample > 8000) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
    onSize(w, h)
    fun fit(raw: Bitmap): Bitmap {
        if (raw.width <= screenW * 1.25f) return raw
        val nh = (raw.height * screenW.toFloat() / raw.width).roundToInt().coerceAtLeast(1)
        val sc = Bitmap.createScaledBitmap(raw, screenW, nh, true)
        if (sc !== raw) raw.recycle()
        return sc
    }
    // Halaman pendek (hampir semua halaman manga): satu kali dekode biasa, jauh lebih cepat daripada BitmapRegionDecoder.
    if (h / sample <= TILE_ROWS) {
        kotlin.coroutines.coroutineContext.ensureActive()
        val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = cfg }
        val raw = BitmapFactory.decodeFile(file.path, opts) ?: throw Unsupported("decode")
        onTile(Tile(0, h, fit(raw).asImageBitmap()))
        return
    }
    // Strip panjang (webtoon): dipotong per 2048 baris supaya tiap potongan muat di tekstur GPU dan bisa tampil bertahap dari atas.
    @Suppress("DEPRECATION")
    val made = runCatching { BitmapRegionDecoder.newInstance(file.path, false) }
    val d = made.getOrNull() ?: throw Unsupported(made.exceptionOrNull()?.message.orEmpty())
    try {
        val rows = TILE_ROWS * sample
        val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = cfg }
        var y = 0
        while (y < h) {
            kotlin.coroutines.coroutineContext.ensureActive()
            val end = minOf(h, y + rows)
            val raw = d.decodeRegion(Rect(0, y, w, end), opts) ?: throw Unsupported("region")
            kotlin.coroutines.coroutineContext.ensureActive()
            onTile(Tile(y, end, fit(raw).asImageBitmap()))
            y = end
        }
    } finally { d.recycle() }
}

@Composable
fun ReaderImage(url: String, headers: Map<String, String>, fit: Boolean = false, onFail: () -> Unit) {
    val ctx = LocalContext.current
    val screenW = ctx.resources.displayMetrics.widthPixels
    val slot = remember(url) { TileStore.slotFor(url) }
    val hdr by rememberUpdatedState(headers)
    val fail by rememberUpdatedState(onFail)
    DisposableEffect(slot) {
        TileStore.attach(slot)
        TileStore.ensure(ctx, slot, hdr, screenW, true)
        onDispose { TileStore.detach(slot) }
    }
    val st = slot.state
    LaunchedEffect(st) {
        // Hasil dekode terbuang (memori menipis) saat halaman masih tampil -> muat lagi, jangan biarkan kotak kosong.
        if (st == ST_IDLE) TileStore.ensure(ctx, slot, hdr, screenW, true)
        if (st == ST_ERROR) fail()
    }
    // Tinggi diambil dari ukuran yang sudah pernah diketahui -> item tidak melompat dari 240dp ke tinggi asli saat di-scroll.
    val d = slot.dims ?: TileStore.dimsOf(url)
    when {
        // fit = mode baca horizontal: gambar (termasuk strip webtoon panjang) dimuat utuh di dalam layar, tidak terpotong.
        st == ST_FALLBACK -> if (fit) Img(url, "", Modifier.fillMaxSize(), ContentScale.Fit, headers, onFail = onFail, maxH = 4096)
            else Img(url, "", Modifier.fillMaxWidth().heightIn(min = 240.dp), ContentScale.FillWidth, headers, onFail = onFail, maxH = 4096)
        d != null && d.width > 0 && d.height.toFloat() / d.width * screenW > 150_000f ->
            Img(url, "", Modifier.fillMaxWidth().heightIn(min = 240.dp), ContentScale.FillWidth, headers, onFail = onFail, maxH = 4096)
        d == null || d.width <= 0 || d.height <= 0 -> Box((if (fit) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(1f / TileStore.guessRatio())).background(CardBg), if (fit) Alignment.Center else Alignment.TopCenter) {
            if (st != ST_ERROR) PageLoading(url, if (fit) Modifier else Modifier.padding(top = 24.dp))
        }
        else -> Box(contentAlignment = Alignment.TopCenter) { Canvas((if (fit) Modifier else Modifier.fillMaxWidth()).aspectRatio(d.width.toFloat() / d.height).background(CardBg)) {
            val s = size.width / d.width
            val w = size.width.roundToInt()
            slot.tiles.forEach { t ->
                val top = (t.top * s).roundToInt()
                drawImage(t.bmp, dstOffset = IntOffset(0, top), dstSize = IntSize(w, (t.bottom * s).roundToInt() - top), filterQuality = FilterQuality.Low)
            }
        }
            if (slot.tiles.isEmpty() && st != ST_ERROR) PageLoading(url, Modifier.padding(top = 24.dp))
        }
    }
}

/** Loading halaman komik: cincin kemajuan dengan persen di tengah. */
@Composable
private fun PageLoading(url: String, modifier: Modifier = Modifier) {
    ComicLoader((Net.imageProgress[url.trim()] ?: 0f).coerceIn(0f, 1f), modifier)
}

/** [progress] 0 = belum diketahui (busur berputar); > 0 = cincin terisi sesuai unduhan. */
@Composable
fun ComicLoader(progress: Float, modifier: Modifier = Modifier, label: String? = null) {
    val spin = androidx.compose.animation.core.rememberInfiniteTransition(label = "comicLoader")
    val angle: androidx.compose.runtime.State<Float> = spin.animateFloat(0f, 360f, androidx.compose.animation.core.infiniteRepeatable<Float>(
        androidx.compose.animation.core.tween<Float>(900, easing = androidx.compose.animation.core.LinearEasing)), label = "angle")
    val shown by androidx.compose.animation.core.animateFloatAsState(progress, androidx.compose.animation.core.tween(250), label = "progress")
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp), Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 4.dp.toPx()
                val stroke = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                val at = androidx.compose.ui.geometry.Offset(w / 2, w / 2)
                val box = androidx.compose.ui.geometry.Size(size.width - w, size.height - w)
                drawArc(Color(0x26FFFFFF), 0f, 360f, false, at, box, style = stroke)
                if (progress > 0f) drawArc(Color.White, -90f, 360f * shown, false, at, box, style = stroke)
                else drawArc(Color.White, angle.value, 90f, false, at, box, style = stroke)
            }
            if (progress > 0f) Text("${(shown * 100).toInt()}%", color = Color.White, fontSize = 13.sp)
        }
        if (label != null) Text(label, color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp))
    }
}
