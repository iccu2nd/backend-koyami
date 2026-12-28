package id.koyami.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/* ---------- 1. Efek tekan: mengecil sedikit lalu memantul kembali ---------- */

/**
 * Elemen mengecil sedikit saat jari menekan dan memantul kembali saat dilepas. Hanya mengamati sentuhan (tidak mengonsumsi),
 * jadi klik/gulir tetap bekerja; skala dibaca di fase layer sehingga tidak menyusun ulang komposisi.
 * Letakkan PALING AWAL di rantai modifier supaya seluruh elemen ikut mengecil.
 */
@Composable
fun Modifier.pressScale(to: Float = 0.96f): Modifier {
    val scale = remember { Animatable(1f) }
    return this
        .pointerInput(Unit) {
            coroutineScope {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    launch { scale.animateTo(to, spring(dampingRatio = 0.7f, stiffness = 900f)) }
                    waitForUpOrCancellation(PointerEventPass.Initial)
                    launch { scale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 500f)) }
                }
            }
        }
        .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}

/* ---------- 2. Kerangka loading berkilau ---------- */

/** Kilau lembut yang bergerak melintasi elemen placeholder (pasang SETELAH clip/background). */
@Composable
fun Modifier.shimmer(): Modifier {
    if (Perf.low) return this
    val t = rememberInfiniteTransition(label = "shimmer")
    // Tipe ditulis eksplisit: inferensi generik tween/infiniteRepeatable gagal di compiler ini.
    val x: State<Float> = t.animateFloat(0f, 1f, infiniteRepeatable<Float>(tween<Float>(1400, easing = LinearEasing), RepeatMode.Restart), label = "x")
    return this.drawWithContent {
        drawContent()
        val w: Float = size.width
        val start: Float = -w + (w * 2f) * x.value
        val end: Float = start + w
        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color(0x16FFFFFF), Color.Transparent), startX = start, endX = end))
    }
}

/* ---------- 3. Angka berjalan ---------- */

/** Angka yang naik/turun pelan menuju [target] (komposisi pertama langsung menampilkan nilai akhir, tanpa animasi dari 0). */
@Composable
fun rememberCountUp(target: Long, ms: Int = 650): Long {
    // Yang dianimasikan hanya porsi 0..1; angkanya dihitung pakai Long/Double. Animasi Float langsung ke nilainya
    // membulatkan saldo besar (mis. 9.495.974.949 tampil jadi 9.495.974.912).
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val t = remember { Animatable(1f) }
    fun current(): Long = if (t.value >= 1f) to else from + ((to - from).toDouble() * t.value).toLong()
    LaunchedEffect(target) {
        if (to == target && t.value >= 1f) return@LaunchedEffect
        from = current()
        t.snapTo(0f)
        to = target
        t.animateTo(1f, tween(ms, easing = FastOutSlowInEasing))
    }
    return current()
}

/* ---------- 4. Getaran halus ---------- */

/** Mengembalikan fungsi getar singkat (konfirmasi) yang aman dipanggil dari callback biasa. */
@Composable
fun rememberBuzz(): () -> Unit {
    val h = LocalHapticFeedback.current
    return remember(h) { { h.performHapticFeedback(HapticFeedbackType.LongPress) } }
}

/** Getar sangat halus (satu "tik") untuk ketukan biasa: pilihan, saklar, favorit, koleksi, pasang item. Untuk konfirmasi yang lebih tegas pakai [rememberBuzz]. */
@Composable
fun rememberTick(): () -> Unit {
    val h = LocalHapticFeedback.current
    return remember(h) { { h.performHapticFeedback(HapticFeedbackType.TextHandleMove) } }
}

/* ---------- Muncul bertahap ---------- */

/** Mengingat item mana yang sudah dianimasikan di layar ini, supaya menggulir balik tidak mengulang animasi. Buat dengan [rememberStagger]. */
class Stagger {
    internal val played = HashSet<Any>()
    private var start = 0L
    internal fun opening(): Boolean {
        val now = android.os.SystemClock.uptimeMillis()
        if (start == 0L) start = now
        return now - start < 150L
    }
}

/** Daftar baru dianimasikan lagi bila salah satu [keys] berubah (misalnya pindah tab). */
@Composable
fun rememberStagger(vararg keys: Any?): Stagger = remember(*keys) { Stagger() }

/**
 * Item masuk satu per satu (memudar + naik sedikit), jeda [stepMs] antar item. Hanya [maxAnimated] item pertama
 * dan hanya saat pertama kali tampil; data yang diperbarui atau item yang digulir kembali tidak memutar ulang animasi.
 */
@Composable
fun Modifier.staggerIn(stagger: Stagger, key: Any, index: Int, maxAnimated: Int = 8, stepMs: Int = 50): Modifier {
    val animate = remember { index < maxAnimated && stagger.opening() && stagger.played.add(key) }
    if (!animate) return this
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index * stepMs.toLong())
        a.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
    }
    return this.graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 24.dp.toPx() }
}

