@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package id.koyami.app

import android.os.Handler
import android.os.Looper
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

enum class ToastKind { Info, Success, Error, Coin }

class ToastItem(val id: Long, val kind: ToastKind, val title: String, val message: String?, val durationMs: Long, val count: Int = 1, val rev: Int = 0) {
    /** Pesan yang sama muncul lagi saat masih tampil: angka "×N" naik dan waktu tampil dihitung ulang. */
    fun bumped() = ToastItem(id, kind, title, message, durationMs, count + 1, rev + 1)
}

/**
 * Toast di dalam aplikasi: kartu putih berisi ikon, judul, dan pesan yang turun dari atas layar. Hilang sendiri, bisa diketuk
 * atau digeser ke atas untuk menutup. Pesan yang sama beruntun tidak ditumpuk, tapi diberi penghitung "×N". Beberapa toast antre satu per satu.
 * Dipakai lewat [toast] (pesan biasa) dan [Toasts.coin] (Coins baru). [ToastHost] dipasang sekali di root aplikasi.
 */
object Toasts {
    private val main = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<ToastItem>()
    private var seq = 0L

    var current by mutableStateOf<ToastItem?>(null); private set
    /** Jumlah toast yang menunggu giliran (toast yang sedang tampil dipersingkat bila ada antrean). */
    var pending by mutableIntStateOf(0); private set
    /** Tambahan jarak dari atas, supaya toast tidak menutup bilah atas layar baca. Pakai [holdTop] / [releaseTop] (berpasangan). */
    var extraTop by mutableStateOf(0.dp); private set
    private var topHolds = 0
    fun holdTop(by: Dp = 62.dp) { topHolds++; extraTop = by }
    fun releaseTop() { topHolds = (topHolds - 1).coerceAtLeast(0); if (topHolds == 0) extraTop = 0.dp }
    /** True selama [ToastHost] terpasang; bila tidak, pemanggil jatuh ke Toast bawaan Android. */
    var attached = false; internal set

    fun show(title: String, message: String? = null, kind: ToastKind = ToastKind.Info, durationMs: Long = 1800L) {
        if (Looper.myLooper() != Looper.getMainLooper()) { main.post { show(title, message, kind, durationMs) }; return }
        val head = title.trim()
        if (head.isEmpty()) return
        val msg = message?.trim()?.takeIf { it.isNotEmpty() }
        val cur = current
        // pesan yang sama saat masih tampil: naikkan penghitung ×N (tidak menumpuk kartu baru)
        if (cur != null && cur.title == head && cur.message == msg) { current = cur.bumped(); return }
        if (queue.any { it.title == head && it.message == msg }) return
        val item = ToastItem(++seq, kind, head, msg, durationMs)
        if (cur == null) { current = item; return }
        if (queue.isNotEmpty()) queue.removeFirst() // hanya satu yang menunggu, supaya tidak beruntun
        queue.addLast(item)
        pending = queue.size
    }

    /** Coins baru: "+5 Coins" + keterangan (mis. "Chapter 12 selesai dibaca") dan saldo terbaru. */
    fun coin(gain: Long, balance: Long, note: String?) {
        val nf = java.text.NumberFormat.getIntegerInstance(Lang.locale)
        val sub = listOfNotNull(note?.takeIf { it.isNotBlank() }?.let { tr(it) }, balance.takeIf { it > 0 }?.let { "${tr("Saldo")} ${nf.format(it)}" }).joinToString(" · ")
        show("+${nf.format(gain)} Coins", sub.ifEmpty { null }, ToastKind.Coin, 2400L)
    }

    internal fun finish(id: Long) {
        if (current?.id != id) return
        current = queue.removeFirstOrNull()
        pending = queue.size
    }
}

/** Jenis toast dari isi pesan biasa (supaya ratusan pemanggil `toast(ctx, "...")` otomatis dapat ikon yang pas). */
fun toastKindOf(msg: String): ToastKind {
    val m = msg.trim().lowercase()
    return when {
        m.startsWith("gagal") || m.startsWith("tidak bisa") || m.startsWith("tidak dapat") || m.contains("gagal ") -> ToastKind.Error
        m.startsWith("terkirim") || m.startsWith("diperbarui") || m.startsWith("berhasil") || m.contains("terkirim") || m.endsWith("disalin") || m.contains("diaktifkan") -> ToastKind.Success
        else -> ToastKind.Info
    }
}

private val CardMaxWidth = 340.dp
private val CardRadius = 18.dp
private val ToastTitle = Color(0xFF1B1B1F)
private val ToastBodyText = Color(0xFF6A6A72)

@Composable
fun ToastHost() {
    DisposableEffect(Unit) { Toasts.attached = true; onDispose { Toasts.attached = false } }
    val item = Toasts.current
    var shown by remember { mutableStateOf<ToastItem?>(null) }
    val enter = remember { Animatable(0f) } // kartu turun dari atas
    var dismissReq by remember { mutableStateOf(false) }
    var dragY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(item?.id) {
        val t = item
        if (t == null) { shown = null; return@LaunchedEffect }
        shown = t; dismissReq = false; dragY = 0f
        enter.snapTo(0f)
        enter.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 380f))
        // tampil sampai waktunya habis, diketuk/digeser, atau ada toast lain mengantre; pesan sama muncul lagi = hitung ulang
        var rev = t.rev
        val t0 = System.currentTimeMillis()
        while (true) {
            val r = withTimeoutOrNull(t.durationMs) {
                snapshotFlow { if (dismissReq || Toasts.pending > 0) -1 else (Toasts.current?.rev ?: rev) }.first { x -> x != rev }
            }
            if (r == null || r == -1) break
            rev = r
        }
        val seen = System.currentTimeMillis() - t0
        if (!dismissReq && seen < 900L) delay(900L - seen) // beri waktu baca minimal walau ada antrean
        enter.animateTo(0f, tween(220))
        Toasts.finish(t.id)
    }

    val base = shown ?: return
    val t = Toasts.current?.takeIf { it.id == base.id } ?: base
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.systemBarsIgnoringVisibility.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(start = 16.dp, end = 16.dp, top = 10.dp + Toasts.extraTop)
                .graphicsLayer {
                    val e = enter.value
                    // mulai sepenuhnya di atas layar (tinggi kartu + jarak bilah status), lalu turun ke tempatnya
                    translationY = (e - 1f) * (size.height + 100.dp.toPx()) + dragY
                    alpha = e.coerceIn(0f, 1f)
                }
                .pointerInput(Unit) { detectTapGestures { dismissReq = true } }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = { if (dragY < -28.dp.toPx()) dismissReq = true else dragY = 0f },
                        onDragCancel = { dragY = 0f }
                    ) { change, dy -> change.consume(); dragY = (dragY + dy).coerceAtMost(0f) }
                }
        ) { ToastCard(t) }
    }
}

@Composable
private fun ToastCard(t: ToastItem) {
    val shape = RoundedCornerShape(CardRadius)
    Box(Modifier.widthIn(max = CardMaxWidth).shadow(10.dp, shape).background(Color.White, shape)) { ToastBody(t) }
}

@Composable
private fun ToastBody(t: ToastItem) {
    Row(
        Modifier.padding(start = 16.dp, end = 20.dp, top = 15.dp, bottom = 15.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.padding(top = 1.dp)) { ToastIcon(t.kind) }
        Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(t.title, color = ToastTitle, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (t.count > 1) Text("×${t.count}", color = ToastBodyText, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp))
            }
            if (t.message != null) Text(
                t.message, color = ToastBodyText, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 4, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun toastAccent(kind: ToastKind) = when (kind) {
    ToastKind.Error -> Color(0xFFD33A3A)
    ToastKind.Success -> Color(0xFF1FA35A)
    ToastKind.Coin -> Color(0xFFE59A10)
    ToastKind.Info -> Color(0xFF3B3B42)
}

@Composable
private fun ToastIcon(kind: ToastKind) {
    if (kind == ToastKind.Coin) { CoinIcon(24.dp); return }
    val c = toastAccent(kind)
    Canvas(Modifier.size(22.dp)) {
        val w = size.width; val h = size.height; val sw = 2.dp.toPx()
        drawCircle(c, size.minDimension / 2f - sw / 2f, style = Stroke(sw))
        when (kind) {
            ToastKind.Error -> {
                drawLine(c, Offset(w * 0.34f, h * 0.34f), Offset(w * 0.66f, h * 0.66f), sw, StrokeCap.Round)
                drawLine(c, Offset(w * 0.66f, h * 0.34f), Offset(w * 0.34f, h * 0.66f), sw, StrokeCap.Round)
            }
            ToastKind.Success -> {
                drawLine(c, Offset(w * 0.30f, h * 0.52f), Offset(w * 0.45f, h * 0.67f), sw, StrokeCap.Round)
                drawLine(c, Offset(w * 0.45f, h * 0.67f), Offset(w * 0.71f, h * 0.35f), sw, StrokeCap.Round)
            }
            else -> {
                drawCircle(c, sw * 0.6f, Offset(w * 0.5f, h * 0.32f))
                drawLine(c, Offset(w * 0.5f, h * 0.48f), Offset(w * 0.5f, h * 0.72f), sw, StrokeCap.Round)
            }
        }
    }
}
