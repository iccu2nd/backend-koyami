package id.koyami.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.delay

/**
 * Cover "melayang" dari kartu komik ke posisi cover di halaman detail.
 * Tanpa API eksperimental: kartu mencatat posisinya saat diketuk, halaman detail melaporkan posisi covernya,
 * lalu lapisan di atas NavHost ([CoverFlyLayer]) menganimasikan gambar yang sama dari satu posisi ke posisi lain.
 * Bila tujuan bukan halaman detail (mis. langsung ke reader), efek dibatalkan diam-diam setelah jeda singkat.
 */
object CoverFly {
    class Src(val id: String, val url: String, val provider: String, val maxW: Int, val rect: Rect)

    var src by mutableStateOf<Src?>(null)
    /** Posisi cover di halaman detail dengan id yang sama (null = belum ada). */
    var target by mutableStateOf<LayoutCoordinates?>(null)
    /** true = tidak ada penerbangan yang berlangsung; cover asli di detail terlihat. */
    var landed by mutableStateOf(true)

    fun start(s: Src) { target = null; landed = false; src = s }
    fun finish() { landed = true; src = null; target = null }
}

/** Pemegang posisi kartu (tidak memicu komposisi ulang saat digeser). */
class CoverBox { var coords: LayoutCoordinates? = null }

/** Dipasang di cover halaman detail: melaporkan posisinya dan menyembunyikannya selama cover terbang. */
fun Modifier.coverFlyTarget(id: String): Modifier = this
    .onGloballyPositioned { c -> if (CoverFly.src?.id == id && !CoverFly.landed && CoverFly.target !== c) CoverFly.target = c }
    .graphicsLayer { alpha = if (CoverFly.src?.id == id && !CoverFly.landed) 0f else 1f }

private fun landing(s: CoverFly.Src, t: LayoutCoordinates?): Rect = if (t != null && t.isAttached) t.boundsInRoot() else s.rect

/** Lapisan penerbangan; letakkan di Box layar penuh paling atas (asal koordinat = sudut kiri atas layar). */
@Composable
fun CoverFlyLayer() {
    val s = CoverFly.src ?: return
    val tgt = CoverFly.target
    val p = remember(s) { Animatable(0f) }
    LaunchedEffect(s, tgt != null) {
        if (tgt == null) {
            delay(800)
            if (CoverFly.src === s && CoverFly.target == null) CoverFly.finish()
        } else {
            p.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
            CoverFly.landed = true
            delay(80)
            if (CoverFly.src === s) CoverFly.finish()
        }
    }
    if (tgt == null) return
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .offset {
                    val t = landing(s, tgt); val e = p.value
                    IntOffset(lerp(s.rect.left, t.left, e).toInt(), lerp(s.rect.top, t.top, e).toInt())
                }
                .layout { m, _ ->
                    val t = landing(s, tgt); val e = p.value
                    val w = lerp(s.rect.width, t.width, e).toInt().coerceAtLeast(1)
                    val h = lerp(s.rect.height, t.height, e).toInt().coerceAtLeast(1)
                    val pl = m.measure(Constraints.fixed(w, h))
                    layout(w, h) { pl.place(0, 0) }
                }
                .clip(RoundedCornerShape(10.dp))
        ) { Img(s.url, s.provider, Modifier.fillMaxSize(), maxW = s.maxW) }
    }
}
