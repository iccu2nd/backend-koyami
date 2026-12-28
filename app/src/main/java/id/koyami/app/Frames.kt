package id.koyami.app

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

// ===== ProfileFrames =====
// ============================================================================================
// Profile Frame (bingkai avatar) bergambar + animasi. DIHASILKAN dari gen/spec.mjs — jangan edit tangan.
//
// Cara kerja (ringan):
//  - Seluruh frame digambar vektor di satu Canvas (path SVG di-parse sekali lalu di-cache).
//  - Satu InfiniteTransition (0..1 per 8 detik) menggerakkan semua efek; nilainya hanya dibaca di fase
//    draw, jadi TIDAK memicu recomposition. Semua efek berputar bulat (loop mulus tanpa lompatan).
//  - Avatar kecil (≤ 36.dp, mis. daftar chat/komentar) otomatis statis (animate = false) supaya daftar chat/komentar tetap enteng.
//
// Pemakaian:   ProfileFrame(frame, ukuranAvatar) { Avatar(id, name, v, ukuranAvatar) }
// Ornamen keluar dari area avatar (tidak mengubah tata letak): diameter avatar tetap = avatarSize.
// ============================================================================================


/** Id frame bergambar (sama dengan payload.id di Shop / users.frame). */
val ArtFrameIds: Set<String> = setOf("sakura", "momiji", "kitsune", "angel", "coral") + ImageFrames.keys

fun isArtFrame(id: String?): Boolean = id != null && id in ArtFrameIds

/** Frame bitmap besar (Kitsune, Sakura, Momiji): lubang cincin ~0,62 sehingga gambar lebih besar dari frame vektor. */
fun isBigArt(id: String?): Boolean = id == "kitsune" || id == "sakura" || id == "momiji" || id == "angel" || id == "coral"

fun artAvatarRatio(id: String?): Float = when {
    isImageFrame(id) -> ImageFrames.getValue(id.orEmpty()).avatarRatio
    id == "angel" -> ANGEL_AVATAR_RATIO
    id == "coral" -> CORAL_AVATAR_RATIO
    isBigArt(id) -> KITSUNE_AVATAR_RATIO
    else -> FRAME_AVATAR_RATIO
}

/** Rasio diameter avatar terhadap seluruh gambar frame. */
const val FRAME_AVATAR_RATIO = 0.70f

private const val FR_TAU = 6.2831855f
private const val FR_STILL = 0.12f

/**
 * Menggambar [content] (avatar) bulat berdiameter [avatarSize] lalu bingkai bergambar [frame] di atasnya.
 * Bila [frame] bukan frame bergambar, hanya [content] yang digambar.
 */
@Composable
fun ProfileFrame(
    frame: String?,
    avatarSize: Dp,
    modifier: Modifier = Modifier,
    animate: Boolean = avatarSize > 36.dp,
    content: @Composable () -> Unit
) {
    Box(modifier.size(avatarSize), Alignment.Center) {
        Box(Modifier.size(avatarSize).clip(CircleShape)) { content() }
        if (isArtFrame(frame)) FrameArt(frame.orEmpty(), avatarSize / artAvatarRatio(frame), animate)
    }
}

@Composable
private fun FrameArt(id: String, art: Dp, animate: Boolean) {
    ImageFrames[id]?.let { ImageFrameArt(it, art, animate); return }
    // Kitsune = ilustrasi bitmap + VFX (KitsuneFrame.kt); sisanya vektor dari spec.
    if (id == "kitsune") { KitsuneFrameArt(art, animate); return }
    if (id == "sakura") { SakuraFrameArt(art, animate); return }
    if (id == "momiji") { MomijiFrameArt(art, animate); return }
    if (id == "angel") { WingsFrameArt(art, animate); return }
    if (id == "coral") { CoralFrameArt(art, animate); return }
    val spec = specOf(id) ?: return
    val fx = remember { FrFx() }
    if (animate) {
        val phase = rememberFramePhase(spec.period, "frame")
        Canvas(Modifier.requiredSize(art)) { drawFrameArt(spec, phase.value, fx); drawArtSheen(id, phase.value) }
    } else {
        Canvas(Modifier.requiredSize(art)) { drawFrameArt(spec, FR_STILL, fx); drawArtSheen(id, FR_STILL) }
    }
}

// ---------------------------------------------------------------------------------- model
private class FrAn(val k: Int, val a: Float, val b: Float, val cyc: Float, val ph: Float)

private class FrFx {
    var tx = 0f; var ty = 0f; var rot = 0f; var sx = 1f; var sy = 1f; var al = 1f
    fun reset() { tx = 0f; ty = 0f; rot = 0f; sx = 1f; sy = 1f; al = 1f }
}

private class FrFill(val c1: Color, val c2: Color? = null, x1: Float = 0f, y1: Float = 0f, x2: Float = 0f, y2: Float = 0f) {
    val brush: Brush? = if (c2 == null) null else Brush.linearGradient(listOf(c1, c2), Offset(x1, y1), Offset(x2, y2))
}

/** kind: 0 path, 1 ring (n = r, w), 2 arc sapuan cahaya (n = r, w, panjang°), 3 glow (n = cx, cy, r), 4 titik (n = cx, cy, r). */
private class FrLy(
    val kind: Int, d: String, val fill: FrFill?, val sc: Color?, sw: Float, val alpha: Float,
    val pvx: Float, val pvy: Float, val an: Array<FrAn>, val n: FloatArray
) {
    val pivot = Offset(pvx, pvy)
    val path: Path? = if (d.isEmpty()) null else PathParser().parsePathString(d).toPath()
    val stroke: Stroke? = when {
        kind == 0 && sc != null -> Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        kind == 1 || kind == 2 -> Stroke(n[1])
        else -> null
    }
    val glow: Brush? = if (kind == 3 && fill != null) Brush.radialGradient(listOf(fill.c1, fill.c1.copy(alpha = 0f)), Offset(n[0], n[1]), n[2]) else null
}

private class FrSpec(val period: Int, val layers: Array<FrLy>)

// ---------------------------------------------------------------------------------- animasi
private fun applyAn(a: FrAn, p: Float, e: FrFx) {
    val q = a.cyc * p + a.ph
    val s = sin(FR_TAU * q)
    val fr = q - floor(q)
    when (a.k) {
        0 -> e.rot += a.a * s                                           // goyang (derajat)
        1 -> { e.tx += a.a * s; e.ty += a.b * s }                       // melayang
        2 -> { val k = 1f + a.a * s; e.sx *= k; e.sy *= k }             // denyut skala
        3 -> { val v = 0.5f + 0.5f * s; e.al *= v * v * v; val k = 0.6f + 0.4f * v; e.sx *= k; e.sy *= k } // kilau
        4 -> e.rot += 360f * q                                          // mengorbit / berputar
        5 -> { e.tx += a.a * fr; e.ty += a.b * fr; e.al *= sin(FR_TAU / 2f * fr) } // jatuh + fade
        6 -> { val s2 = sin(FR_TAU * (2f * q + 0.3f)); e.sy *= 1f + a.a * (0.6f * s + 0.4f * s2); e.sx *= 1f - a.a * 0.3f * s } // api berkobar
        7 -> e.al *= (1f - a.a) + a.a * (0.5f + 0.5f * s)               // napas cahaya
    }
}

// ---------------------------------------------------------------------------------- gambar
private fun DrawScope.drawFrameArt(spec: FrSpec, p: Float, e: FrFx) {
    withTransform({ scale(size.width / 100f, size.height / 100f, Offset.Zero) }) {
        for (l in spec.layers) drawLy(l, p, e)
    }
}

private val FrCenter = Offset(50f, 50f)

private fun DrawScope.drawLy(l: FrLy, p: Float, e: FrFx) {
    e.reset()
    for (a in l.an) applyAn(a, p, e)
    val al = (l.alpha * e.al).coerceIn(0f, 1f)
    if (al < 0.01f) return
    withTransform({
        translate(e.tx, e.ty)
        rotate(e.rot, l.pivot)
        scale(e.sx, e.sy, l.pivot)
    }) {
        when (l.kind) {
            0 -> {
                val path = l.path ?: return@withTransform
                val f = l.fill
                if (f != null) {
                    val b = f.brush
                    if (b != null) drawPath(path, b, alpha = al) else drawPath(path, f.c1, alpha = al)
                }
                val sc = l.sc
                val st = l.stroke
                if (sc != null && st != null) drawPath(path, sc, alpha = al, style = st)
            }
            1 -> {
                val f = l.fill ?: return@withTransform
                val st = l.stroke ?: return@withTransform
                val b = f.brush
                if (b != null) drawCircle(b, l.n[0], FrCenter, alpha = al, style = st) else drawCircle(f.c1, l.n[0], FrCenter, alpha = al, style = st)
            }
            2 -> {
                val f = l.fill ?: return@withTransform
                val st = l.stroke ?: return@withTransform
                val r = l.n[0]; val len = l.n[2]; val steps = 28; val seg = len / steps
                for (i in 0 until steps) {
                    drawArc(
                        color = f.c1, startAngle = -len + i * seg, sweepAngle = seg + 0.5f, useCenter = false,
                        topLeft = Offset(50f - r, 50f - r), size = Size(2f * r, 2f * r), alpha = al * (i + 1) / steps, style = st
                    )
                }
            }
            3 -> {
                val g = l.glow ?: return@withTransform
                drawCircle(g, l.n[2], Offset(l.n[0], l.n[1]), alpha = al)
            }
            else -> {
                val f = l.fill ?: return@withTransform
                drawCircle(f.c1, l.n[2], Offset(l.n[0], l.n[1]), alpha = al)
            }
        }
    }
}

// ---------------------------------------------------------------------------------- registri
private val specCache = HashMap<String, FrSpec>()

private fun specOf(id: String): FrSpec? {
    specCache[id]?.let { return it }
    val s = when (id) {
        "sakura" -> frame_sakura()
        "momiji" -> frame_momiji()
        "kitsune" -> frame_kitsune()
        else -> null
    } ?: return null
    specCache[id] = s
    return s
}

// ---------------------------------------------------------------------------------- data frame
private fun frame_sakura() = FrSpec(8000, arrayOf(
        FrLy(1, "", FrFill(Color(0xFFFFC4D6), Color(0xFFE9688D), 14f, 14f, 86f, 86f), null, 0f, 1f, 50f, 50f, arrayOf(), floatArrayOf(38f, 4.4f)),
        FrLy(0, "M12.4,39.9 C12.5,39.1 12.7,36.5 13.2,34.9 C13.6,33.3 14.3,31.7 15.1,30.2 C15.9,28.7 16.9,27.3 18,26 C19,24.7 20.2,23.5 21.4,22.3 C22.7,21.2 24,20.1 25.3,19.1 C26.7,18.1 28.1,17.2 29.5,16.3 C30.9,15.4 32.3,14.6 33.8,13.8 C35.3,13.1 36.8,12.3 38.4,11.6 C40,11 41.6,10.4 43.3,9.9 C44.9,9.4 46.6,9 48.4,8.7 C50.1,8.5 51.9,8.4 53.6,8.4 C55.4,8.5 57.2,8.7 58.9,9.1 C60.6,9.5 62.3,10 63.9,10.7 C65.5,11.4 67.1,12.3 68.6,13.3 C70,14.3 71.4,15.4 72.7,16.5 C74,17.7 75.1,18.9 76.3,20.2 C77.4,21.4 78.4,22.7 79.4,24.1 C80.4,25.4 81.4,26.8 82.3,28.2 C83.2,29.6 84,31 84.8,32.4 C85.5,33.9 86.3,35.4 86.9,36.9 C87.5,38.5 88,40 88.3,41.7 C88.7,43.3 88.8,45.8 88.8,46.6 C88.8,47.4 88.9,47.4 88.6,46.6 C88.3,45.9 87.4,43.5 86.7,42 C86.1,40.5 85.3,39.1 84.5,37.8 C83.7,36.4 82.8,35.1 81.9,33.9 C81,32.6 80,31.5 79.1,30.3 C78.1,29.2 77.2,28.1 76.2,27 C75.2,25.9 74.2,24.8 73.1,23.8 C72,22.7 70.9,21.7 69.8,20.8 C68.6,19.8 67.4,18.9 66.1,18.1 C64.8,17.4 63.5,16.6 62.1,16.1 C60.6,15.5 59.2,15 57.7,14.7 C56.2,14.4 54.6,14.2 53.1,14.2 C51.6,14.2 50.1,14.3 48.6,14.5 C47.1,14.7 45.6,15.1 44.2,15.4 C42.8,15.8 41.4,16.3 40,16.9 C38.6,17.4 37.3,17.9 35.9,18.5 C34.6,19.1 33.3,19.8 32,20.4 C30.7,21.1 29.3,21.8 28,22.5 C26.7,23.3 25.4,24.1 24.2,25 C22.9,25.9 21.7,26.9 20.5,27.9 C19.4,29 18.3,30.2 17.3,31.5 C16.3,32.7 15.5,34.1 14.7,35.5 C13.9,36.9 13,39.2 12.6,40 C12.2,40.7 12.3,40.8 12.4,39.9Z", FrFill(Color(0xFFDD4F7B)), null, 0f, 0.5f, 50f, 50f, arrayOf(), floatArrayOf()),
        FrLy(0, "M88.8,55.5 C88.7,56.3 88.5,59 88.1,60.7 C87.6,62.4 86.9,64.1 86.2,65.7 C85.5,67.3 84.6,68.9 83.6,70.4 C82.7,71.9 81.7,73.3 80.6,74.7 C79.5,76.1 78.3,77.4 77.1,78.7 C75.9,80 74.6,81.2 73.2,82.4 C71.9,83.6 70.4,84.7 68.9,85.7 C67.4,86.8 65.8,87.8 64.2,88.6 C62.5,89.4 60.8,90.1 59,90.6 C57.2,91.2 55.3,91.5 53.5,91.7 C51.6,91.9 49.7,91.9 47.8,91.8 C45.9,91.6 44.1,91.2 42.3,90.7 C40.5,90.3 38.7,89.6 37,88.8 C35.4,88.1 33.7,87.2 32.2,86.2 C30.6,85.3 29.2,84.2 27.7,83.1 C26.3,82 25,80.8 23.7,79.6 C22.4,78.4 21.1,77.2 19.9,75.8 C18.7,74.5 17.6,73.1 16.6,71.6 C15.5,70.2 14.6,68.6 13.7,67 C12.9,65.4 12.2,63.8 11.7,62 C11.2,60.3 10.8,58.5 10.6,56.8 C10.5,55 10.7,52.3 10.8,51.4 C10.9,50.5 10.8,50.5 11,51.4 C11.2,52.2 11.6,54.8 12.1,56.5 C12.6,58.2 13.2,59.8 13.9,61.3 C14.7,62.9 15.5,64.4 16.5,65.8 C17.4,67.2 18.5,68.5 19.6,69.7 C20.6,70.9 21.8,72.1 23,73.2 C24.2,74.3 25.4,75.3 26.6,76.3 C27.9,77.3 29.1,78.2 30.4,79.1 C31.7,80 33.1,80.9 34.4,81.7 C35.8,82.4 37.2,83.2 38.7,83.8 C40.2,84.5 41.7,85.1 43.3,85.5 C44.8,85.9 46.5,86.2 48.1,86.4 C49.7,86.5 51.4,86.5 53,86.4 C54.6,86.2 56.3,85.9 57.8,85.5 C59.4,85.1 61,84.5 62.4,83.8 C63.9,83.1 65.3,82.3 66.7,81.5 C68,80.7 69.3,79.7 70.6,78.8 C71.9,77.8 73.1,76.8 74.3,75.7 C75.5,74.7 76.6,73.6 77.8,72.4 C78.9,71.3 80,70.1 81.1,68.8 C82.1,67.5 83.1,66.2 84.1,64.8 C85,63.4 85.8,61.9 86.6,60.3 C87.4,58.7 88.3,56.2 88.6,55.4 C89,54.6 88.9,54.6 88.8,55.5Z", FrFill(Color(0xFFFFDCE6), Color(0xFFF7A2BF), 20f, 10f, 80f, 90f), null, 0f, 1f, 50f, 50f, arrayOf(), floatArrayOf()),
        FrLy(0, "M35.9,11.3 C36.7,11 39,10.2 40.6,9.9 C42.2,9.5 43.8,9.4 45.4,9.2 C47.1,9 48.7,8.9 50.3,8.9 C52,8.8 53.6,8.8 55.2,8.9 C56.9,8.9 58.6,9.1 60.2,9.3 C61.9,9.5 63.6,9.8 65.2,10.2 C66.8,10.6 68.5,11.1 70.1,11.8 C71.6,12.5 73.2,13.3 74.7,14.2 C76.1,15.1 77.5,16.2 78.7,17.4 C80,18.5 81.2,19.8 82.2,21.2 C83.3,22.5 84.2,24 85,25.5 C85.8,27 86.5,28.5 87.2,30.1 C87.8,31.6 88.3,33.2 88.8,34.8 C89.3,36.4 89.7,38 90.1,39.6 C90.5,41.2 90.8,42.8 91.1,44.4 C91.3,46.1 91.5,47.7 91.6,49.3 C91.7,51 91.8,52.7 91.7,54.3 C91.6,56 91.5,57.7 91.1,59.3 C90.8,60.9 90.4,62.6 89.8,64.1 C89.1,65.7 88.4,67.2 87.5,68.6 C86.7,70 85.6,71.4 84.5,72.6 C83.4,73.8 81.5,75.3 80.8,75.9 C80.2,76.4 80.2,76.4 80.7,75.7 C81.1,75.1 82.6,73.2 83.5,71.9 C84.4,70.6 85.2,69.2 85.9,67.8 C86.5,66.3 87.1,64.8 87.5,63.3 C87.9,61.8 88.2,60.2 88.4,58.7 C88.6,57.1 88.6,55.5 88.6,54 C88.5,52.4 88.4,50.9 88.2,49.4 C87.9,47.9 87.7,46.4 87.3,44.9 C87,43.5 86.7,42 86.3,40.6 C85.9,39.1 85.5,37.7 85,36.3 C84.6,34.9 84.1,33.5 83.5,32.1 C82.9,30.7 82.3,29.3 81.6,27.9 C80.8,26.6 80,25.2 79.1,24 C78.2,22.7 77.2,21.5 76,20.4 C74.9,19.3 73.7,18.3 72.4,17.4 C71.1,16.6 69.7,15.8 68.3,15.1 C66.9,14.5 65.4,13.9 64,13.5 C62.5,13 61,12.7 59.4,12.4 C57.9,12.1 56.4,11.8 54.9,11.6 C53.4,11.5 51.8,11.3 50.3,11.2 C48.8,11.1 47.2,11 45.7,11 C44.1,11 42.5,11 40.9,11.1 C39.3,11.2 36.8,11.4 36,11.4 C35.1,11.5 35.1,11.5 35.9,11.3Z", FrFill(Color(0xFFF68FAF)), null, 0f, 1f, 50f, 50f, arrayOf(), floatArrayOf()),
        FrLy(0, "M77.3,72.9 C77.1,73.4 76.3,74.8 75.6,75.6 C75,76.5 74.3,77.3 73.6,78.1 C72.8,78.8 72,79.5 71.1,80.2 C70.3,80.8 69.4,81.4 68.5,82 C67.5,82.5 66.6,83 65.6,83.4 C64.6,83.8 63.6,84.2 62.6,84.5 C61.5,84.9 60.5,85.1 59.5,85.4 C58.4,85.6 57.4,85.9 56.4,86.1 C55.3,86.3 54.3,86.4 53.2,86.6 C52.1,86.7 51.1,86.8 50,86.9 C48.9,86.9 47.8,87 46.8,87 C45.7,86.9 44.6,86.9 43.5,86.7 C42.4,86.6 41.4,86.4 40.3,86.1 C39.3,85.9 38.2,85.5 37.2,85.2 C36.2,84.8 35.2,84.3 34.3,83.8 C33.3,83.2 32.4,82.6 31.5,82 C30.6,81.4 29.8,80.7 29,80 C28.2,79.3 27.4,78.6 26.7,77.8 C25.9,77.1 25.2,76.3 24.5,75.5 C23.8,74.7 23.1,73.9 22.5,73.1 C21.8,72.3 21.2,71.4 20.6,70.6 C20.1,69.7 19.3,68.3 19.1,67.9 C18.9,67.4 18.9,67.4 19.3,67.7 C19.6,68.1 20.7,69.3 21.4,70 C22.1,70.8 22.8,71.5 23.5,72.2 C24.2,72.9 25,73.6 25.7,74.3 C26.5,75 27.2,75.6 28,76.3 C28.7,76.9 29.5,77.5 30.3,78.1 C31.1,78.7 31.9,79.3 32.8,79.8 C33.6,80.4 34.5,80.9 35.4,81.3 C36.3,81.8 37.2,82.2 38.2,82.5 C39.1,82.8 40.1,83.1 41.1,83.3 C42,83.5 43,83.7 44,83.8 C45,83.9 46,84 47,84 C48,84 49,83.9 50,83.9 C51,83.8 52,83.7 52.9,83.6 C53.9,83.5 54.9,83.4 55.9,83.3 C56.8,83.1 57.8,83 58.8,82.8 C59.8,82.6 60.7,82.4 61.7,82.2 C62.7,81.9 63.7,81.7 64.6,81.3 C65.6,81 66.5,80.6 67.4,80.2 C68.4,79.8 69.3,79.3 70.2,78.8 C71,78.3 71.9,77.7 72.7,77 C73.5,76.4 74.3,75.7 75,75 C75.8,74.3 76.8,73.2 77.2,72.8 C77.6,72.5 77.6,72.5 77.3,72.9Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.85f, 50f, 50f, arrayOf(), floatArrayOf()),
        FrLy(0, "M59.3,15.3 C59.8,15.4 61.2,15.6 62.1,15.8 C63.1,16 64,16.3 64.9,16.7 C65.8,17 66.7,17.4 67.6,17.8 C68.5,18.2 69.3,18.6 70.2,19.1 C71,19.6 71.9,20.2 72.6,20.7 C73.4,21.3 74.2,21.9 75,22.5 C75.7,23.2 76.5,23.8 77.1,24.5 C77.8,25.2 78.5,26 79.1,26.7 C79.8,27.5 80.4,28.3 80.9,29.1 C81.5,29.9 82,30.7 82.5,31.6 C83,32.4 83.5,33.3 83.9,34.2 C84.3,35.1 84.7,36 85,36.9 C85.4,37.9 85.7,38.8 85.9,39.8 C86.2,40.7 86.4,41.7 86.6,42.6 C86.7,43.6 86.9,44.6 87,45.6 C87.1,46.6 87.1,47.5 87.1,48.5 C87.1,49.5 87.1,50.5 87,51.5 C86.9,52.4 86.8,53.4 86.6,54.4 C86.4,55.3 86.2,56.3 86,57.2 C85.7,58.2 85.5,59.1 85.1,60 C84.8,60.9 84.4,61.8 84,62.7 C83.6,63.5 82.8,64.8 82.5,65.2 C82.3,65.6 82.3,65.6 82.4,65.1 C82.4,64.6 82.9,63.3 83.1,62.3 C83.3,61.4 83.6,60.5 83.7,59.6 C83.9,58.7 84.1,57.8 84.2,56.9 C84.3,56 84.4,55 84.5,54.1 C84.5,53.2 84.6,52.3 84.6,51.4 C84.6,50.5 84.5,49.5 84.4,48.6 C84.4,47.7 84.3,46.8 84.1,45.9 C84,45 83.8,44.1 83.6,43.2 C83.4,42.4 83.2,41.5 82.9,40.6 C82.7,39.7 82.4,38.9 82.1,38 C81.7,37.2 81.4,36.4 81,35.5 C80.6,34.7 80.2,33.9 79.8,33.1 C79.3,32.3 78.9,31.6 78.4,30.8 C77.9,30 77.3,29.3 76.8,28.6 C76.2,27.9 75.7,27.2 75.1,26.5 C74.5,25.8 73.8,25.1 73.2,24.5 C72.5,23.9 71.9,23.2 71.2,22.6 C70.5,22.1 69.7,21.5 69,20.9 C68.3,20.4 67.5,19.9 66.7,19.4 C65.9,18.9 65.1,18.4 64.3,18 C63.5,17.5 62.7,17.1 61.8,16.7 C61,16.3 59.7,15.7 59.2,15.5 C58.8,15.3 58.8,15.3 59.3,15.3Z", FrFill(Color(0xFFFFF1F6)), null, 0f, 0.75f, 50f, 50f, arrayOf(), floatArrayOf()),
        FrLy(0, "M19.2,28.4 C19.3,28.1 19.7,27.3 20,26.8 C20.3,26.3 20.7,25.8 21,25.3 C21.4,24.8 21.7,24.3 22.1,23.8 C22.5,23.4 22.9,22.9 23.3,22.4 C23.7,22 24.1,21.5 24.6,21.1 C25,20.7 25.4,20.3 25.9,19.9 C26.4,19.5 26.8,19.1 27.3,18.7 C27.8,18.3 28.3,17.9 28.8,17.6 C29.3,17.2 29.8,16.9 30.4,16.6 C30.9,16.3 31.4,16 32,15.7 C32.5,15.4 33,15.1 33.6,14.8 C34.2,14.6 34.7,14.3 35.3,14.1 C35.9,13.9 36.4,13.7 37,13.5 C37.6,13.3 38.2,13.1 38.8,12.9 C39.4,12.8 40,12.6 40.6,12.5 C41.2,12.4 41.8,12.3 42.4,12.2 C43,12.1 43.6,12 44.2,11.9 C44.8,11.9 45.4,11.8 46,11.8 C46.7,11.8 47.3,11.8 47.9,11.8 C48.5,11.8 49.1,11.9 49.7,11.9 C50.3,12 50.9,12 51.5,12.1 C52.1,12.2 53,12.4 53.3,12.5 C53.6,12.6 53.6,12.7 53.3,12.7 C53,12.8 52.1,12.9 51.5,12.9 C50.9,13 50.3,13 49.7,13.1 C49.1,13.2 48.5,13.2 48,13.3 C47.4,13.4 46.8,13.5 46.2,13.6 C45.7,13.7 45.1,13.8 44.5,13.9 C44,14 43.4,14.2 42.8,14.3 C42.3,14.4 41.7,14.6 41.2,14.8 C40.6,14.9 40,15.1 39.5,15.3 C39,15.5 38.4,15.7 37.9,15.9 C37.3,16.1 36.8,16.3 36.3,16.5 C35.7,16.7 35.2,16.9 34.7,17.2 C34.2,17.4 33.7,17.7 33.2,17.9 C32.6,18.2 32.1,18.5 31.6,18.8 C31.1,19 30.6,19.3 30.1,19.6 C29.7,19.9 29.2,20.2 28.7,20.6 C28.2,20.9 27.7,21.2 27.3,21.6 C26.8,21.9 26.3,22.2 25.9,22.6 C25.4,23 25,23.3 24.5,23.7 C24.1,24.1 23.6,24.5 23.2,24.9 C22.8,25.2 22.3,25.6 21.9,26.1 C21.5,26.5 21.1,26.9 20.7,27.3 C20.2,27.7 19.6,28.4 19.4,28.5 C19.1,28.7 19.1,28.7 19.2,28.4Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.5f, 50f, 50f, arrayOf(), floatArrayOf()),
        FrLy(0, "M56.6,12.5 C56.9,12.6 57.6,12.7 58.2,12.8 C58.7,12.9 59.2,13 59.7,13.1 C60.2,13.2 60.7,13.3 61.2,13.5 C61.7,13.6 62.2,13.7 62.7,13.9 C63.2,14 63.7,14.2 64.2,14.4 C64.7,14.5 65.2,14.7 65.7,14.9 C66.2,15.1 66.7,15.3 67.2,15.5 C67.6,15.7 68.1,16 68.6,16.2 C69.1,16.4 69.5,16.7 70,16.9 C70.5,17.2 70.9,17.4 71.4,17.7 C71.8,18 72.3,18.3 72.7,18.6 C73.2,18.9 73.6,19.2 74.1,19.5 C74.5,19.8 74.9,20.1 75.3,20.4 C75.8,20.7 76.2,21.1 76.6,21.4 C77,21.8 77.4,22.1 77.8,22.5 C78.2,22.9 78.6,23.2 79,23.6 C79.3,24 79.7,24.4 80.1,24.8 C80.4,25.2 80.8,25.6 81.2,26 C81.5,26.4 81.8,26.8 82.2,27.2 C82.5,27.6 82.8,28.1 83.1,28.5 C83.5,29 83.8,29.4 84.1,29.9 C84.4,30.3 84.7,30.8 84.9,31.2 C85.2,31.7 85.5,32.2 85.8,32.7 C86,33.1 86.3,33.6 86.5,34.1 C86.8,34.6 87,35.1 87.2,35.6 C87.4,36.1 87.6,36.6 87.8,37.1 C88,37.6 88.2,38.1 88.4,38.6 C88.6,39.2 88.8,39.7 88.9,40.2 C89.1,40.7 89.2,41.3 89.4,41.8 C89.5,42.3 89.7,42.9 89.8,43.4 C89.9,43.9 90,44.5 90.1,45 C90.1,45.6 90.2,46.1 90.1,46.7 C90.1,47.3 90.1,47.8 89.8,48.4 C89.5,48.9 88.4,49.7 88.1,50 C87.7,50.3 88.3,50.2 87.9,50 C87.6,49.8 86.5,49 86.1,48.5 C85.7,48 85.7,47.6 85.6,47.1 C85.5,46.6 85.4,46.1 85.3,45.6 C85.3,45.1 85.3,44.7 85.2,44.2 C85.1,43.7 85.1,43.2 85,42.7 C84.9,42.2 84.9,41.7 84.8,41.3 C84.7,40.8 84.6,40.3 84.5,39.8 C84.3,39.3 84.2,38.9 84.1,38.4 C84,37.9 83.8,37.4 83.7,37 C83.5,36.5 83.3,36 83.2,35.6 C83,35.1 82.8,34.6 82.6,34.2 C82.4,33.7 82.2,33.3 82,32.8 C81.8,32.4 81.6,31.9 81.4,31.5 C81.1,31 80.9,30.6 80.6,30.2 C80.4,29.7 80.1,29.3 79.9,28.9 C79.6,28.4 79.3,28 79,27.6 C78.7,27.2 78.4,26.8 78.1,26.4 C77.8,26 77.5,25.6 77.2,25.2 C76.9,24.8 76.6,24.4 76.2,24 C75.9,23.7 75.5,23.3 75.2,22.9 C74.8,22.6 74.5,22.2 74.1,21.9 C73.7,21.5 73.4,21.2 73,20.8 C72.6,20.5 72.2,20.2 71.8,19.9 C71.4,19.5 71,19.2 70.6,18.9 C70.2,18.6 69.8,18.3 69.3,18 C68.9,17.8 68.5,17.5 68,17.2 C67.6,16.9 67.2,16.7 66.7,16.4 C66.3,16.2 65.8,15.9 65.3,15.7 C64.9,15.5 64.4,15.3 64,15 C63.5,14.8 63,14.6 62.5,14.4 C62.1,14.2 61.6,14.1 61.1,13.9 C60.6,13.7 60.1,13.6 59.6,13.4 C59.1,13.3 58.6,13.1 58.1,13 C57.6,12.9 56.8,12.7 56.6,12.6 C56.3,12.6 56.3,12.5 56.6,12.5Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.5f, 50f, 50f, arrayOf(FrAn(4, 0f, 0f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M15.4,70 C11.4,69.1 9.4,65.2 10.1,61 C14.2,62.4 16.6,66.1 15.4,70Z", FrFill(Color(0xFFF7A1BE)), null, 0f, 1f, 15.36f, 70f, arrayOf(FrAn(0, 6f, 0f, 1f, 0f)), floatArrayOf()),
        FrLy(0, "M10.2,53.5 C7.2,51.2 7.1,47.2 9.3,44 C12.1,46.8 12.7,50.8 10.2,53.5Z", FrFill(Color(0xFFF9B3C8)), null, 0f, 1f, 10.15f, 53.49f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.17f)), floatArrayOf()),
        FrLy(0, "M15.2,28.3 C14.2,24.7 16.6,21.4 20.3,20.2 C20.8,24.1 18.9,27.6 15.2,28.3Z", FrFill(Color(0xFFF7A1BE)), null, 0f, 1f, 15.23f, 28.27f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.33f)), floatArrayOf()),
        FrLy(0, "M85.1,29.7 C88.7,30.5 90.5,34.1 89.8,38 C86.2,36.6 83.9,33.3 85.1,29.7Z", FrFill(Color(0xFFF9B3C8)), null, 0f, 1f, 85.07f, 29.75f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.5f)), floatArrayOf()),
        FrLy(0, "M87.6,63.7 C89.1,66.6 87.7,69.9 84.7,71.7 C83.5,68.4 84.5,64.9 87.6,63.7Z", FrFill(Color(0xFFF7A1BE)), null, 0f, 1f, 87.59f, 63.68f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.67f)), floatArrayOf()),
        FrLy(0, "M37.3,89 C34.4,90.7 31.1,89.3 29.2,86.4 C32.5,85 36,85.9 37.3,89Z", FrFill(Color(0xFFF9B3C8)), null, 0f, 1f, 37.33f, 88.99f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.83f)), floatArrayOf()),
        FrLy(0, "M33,17 C28,9 22,6 12,3 C17,9 17,15 24,21Z", FrFill(Color(0xFFFFF2F6), Color(0xFFF69BB8), 12f, 3f, 34f, 20f), null, 0f, 1f, 30f, 18f, arrayOf(FrAn(0, 3f, 0f, 1f, 0.1f)), floatArrayOf()),
        FrLy(0, "M30,16 C26,11 22,8 15,5", null, Color(0xFFFFFFFF), 0.5f, 0.7f, 30f, 18f, arrayOf(FrAn(0, 3f, 0f, 1f, 0.1f)), floatArrayOf()),
        FrLy(0, "M5.3,66 L20.8,66 C26.2,66 26.2,72.5 20.8,72.5 L5.3,72.5 C-0.2,72.5 -0.2,66 5.3,66Z", FrFill(Color(0xFFF8A9C1)), null, 0f, 1f, 50f, 50f, arrayOf(FrAn(1, 2f, 0f, 1f, 0f)), floatArrayOf()),
        FrLy(0, "M10.5,75 L19.5,75 C23.7,75 23.7,80 19.5,80 L10.5,80 C6.3,80 6.3,75 10.5,75Z", FrFill(Color(0xFFFBC0D2)), null, 0f, 1f, 50f, 50f, arrayOf(FrAn(1, -2f, 0f, 1f, 0.3f)), floatArrayOf()),
        FrLy(0, "M86.8,61 L94.3,61 C98.8,61 98.8,66.5 94.3,66.5 L86.8,66.5 C82.2,66.5 82.2,61 86.8,61Z", FrFill(Color(0xFFF8A9C1)), null, 0f, 1f, 50f, 50f, arrayOf(FrAn(1, -1.5f, 0f, 1f, 0.5f)), floatArrayOf()),
        FrLy(0, "M23,22 C18.1,18.9 17.9,13 22.2,12.2 L24.1,14 L26.4,12.8 C30.4,14.8 28.6,20.4 23,22Z", FrFill(Color(0xFFF2799F), Color(0xFFFFC0D3), 23f, 22f, 24.34f, 12.49f), Color(0xFFF2799F), 0.3f, 1f, 23f, 22f, arrayOf(FrAn(0, 5f, 0f, 1f, 0f), FrAn(1, 0f, 0.8f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M23,22 C24.4,16.4 29.9,14.3 32.1,18.3 L30.9,20.6 L32.8,22.4 C32.1,26.8 26.3,26.8 23,22Z", FrFill(Color(0xFFF2799F), Color(0xFFFFC0D3), 23f, 22f, 32.45f, 20.33f), Color(0xFFF2799F), 0.3f, 1f, 23f, 22f, arrayOf(FrAn(0, 5f, 0f, 1f, 0f), FrAn(1, 0f, 0.8f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M23,22 C28.8,21.6 32.4,26.2 29.4,29.5 L26.8,29.1 L25.6,31.5 C21.2,32.2 19.5,26.6 23,22Z", FrFill(Color(0xFFF2799F), Color(0xFFFFC0D3), 23f, 22f, 27.51f, 30.48f), Color(0xFFF2799F), 0.3f, 1f, 23f, 22f, arrayOf(FrAn(0, 5f, 0f, 1f, 0f), FrAn(1, 0f, 0.8f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M23,22 C25.1,27.4 21.9,32.3 17.9,30.4 L17.4,27.8 L14.8,27.4 C12.8,23.5 17.5,20.1 23,22Z", FrFill(Color(0xFFF2799F), Color(0xFFFFC0D3), 23f, 22f, 16.33f, 28.91f), Color(0xFFF2799F), 0.3f, 1f, 23f, 22f, arrayOf(FrAn(0, 5f, 0f, 1f, 0f), FrAn(1, 0f, 0.8f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M23,22 C18.5,25.7 12.9,24.1 13.4,19.7 L15.8,18.5 L15.3,15.9 C18.4,12.7 23.2,16.2 23,22Z", FrFill(Color(0xFFF2799F), Color(0xFFFFC0D3), 23f, 22f, 14.37f, 17.79f), Color(0xFFF2799F), 0.3f, 1f, 23f, 22f, arrayOf(FrAn(0, 5f, 0f, 1f, 0f), FrAn(1, 0f, 0.8f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M23.2,20.9 C22.9,18.6 23.3,16.7 23.9,15.3 C24.2,16.8 24,18.8 23.2,20.9Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 23f, 22f, arrayOf(FrAn(0, 5f, 0f, 1f, 0f), FrAn(1, 0f, 0.8f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M24.1,21.8 C26.2,20.8 28.1,20.6 29.6,20.8 C28.3,21.6 26.4,22 24.1,21.8Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 23f, 22f, arrayOf(FrAn(0, 5f, 0f, 1f, 0f), FrAn(1, 0f, 0.8f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M23.5,23 C25.1,24.7 25.9,26.4 26.2,27.9 C25.1,26.9 24.1,25.2 23.5,23Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 23f, 22f, arrayOf(FrAn(0, 5f, 0f, 1f, 0f), FrAn(1, 0f, 0.8f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M22.2,22.8 C21.1,24.8 19.7,26.1 18.3,26.8 C19,25.5 20.3,24 22.2,22.8Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 23f, 22f, arrayOf(FrAn(0, 5f, 0f, 1f, 0f), FrAn(1, 0f, 0.8f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M22,21.5 C19.7,21 18,20.1 17,19.1 C18.5,19.3 20.2,20 22,21.5Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 23f, 22f, arrayOf(FrAn(0, 5f, 0f, 1f, 0f), FrAn(1, 0f, 0.8f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M23,22 L25.8,19.1 M23,22 L26.6,23.8 M23,22 L22.4,26 M23,22 L19,22.7 M23,22 L21.1,18.4", null, Color(0xFFF2799F), 0.35f, 0.9f, 23f, 22f, arrayOf(FrAn(0, 5f, 0f, 1f, 0f), FrAn(1, 0f, 0.8f, 2f, 0f)), floatArrayOf()),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 23f, 22f, arrayOf(FrAn(0, 5f, 0f, 1f, 0f), FrAn(1, 0f, 0.8f, 2f, 0f)), floatArrayOf(25.8f, 19.1f, 0.72f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 23f, 22f, arrayOf(FrAn(0, 5f, 0f, 1f, 0f), FrAn(1, 0f, 0.8f, 2f, 0f)), floatArrayOf(26.62f, 23.77f, 0.72f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 23f, 22f, arrayOf(FrAn(0, 5f, 0f, 1f, 0f), FrAn(1, 0f, 0.8f, 2f, 0f)), floatArrayOf(22.44f, 25.99f, 0.72f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 23f, 22f, arrayOf(FrAn(0, 5f, 0f, 1f, 0f), FrAn(1, 0f, 0.8f, 2f, 0f)), floatArrayOf(19.03f, 22.7f, 0.72f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 23f, 22f, arrayOf(FrAn(0, 5f, 0f, 1f, 0f), FrAn(1, 0f, 0.8f, 2f, 0f)), floatArrayOf(21.11f, 18.44f, 0.72f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 23f, 22f, arrayOf(FrAn(0, 5f, 0f, 1f, 0f), FrAn(1, 0f, 0.8f, 2f, 0f)), floatArrayOf(23f, 22f, 1.63f)),
        FrLy(0, "M23,19.5 C23.2,21.2 23.8,21.8 25.5,22 C23.8,22.2 23.2,22.8 23,24.5 C22.8,22.8 22.2,22.2 20.5,22 C22.2,21.8 22.8,21.2 23,19.5Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.85f, 23f, 22f, arrayOf(FrAn(0, 5f, 0f, 1f, 0f), FrAn(1, 0f, 0.8f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M10,38 C7.6,34.9 8.8,31.2 11.8,31.7 L12.5,33.3 L14.2,33 C16.3,35.2 13.9,38.2 10,38Z", FrFill(Color(0xFFF2799F), Color(0xFFFFC0D3), 10f, 38f, 13f, 32.35f), Color(0xFFF2799F), 0.3f, 1f, 10f, 38f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.4f)), floatArrayOf()),
        FrLy(0, "M10,38 C12.2,34.8 16.1,34.8 16.5,37.7 L15.3,38.9 L16.1,40.5 C14.6,43.1 11,41.7 10,38Z", FrFill(Color(0xFFF2799F), Color(0xFFFFC0D3), 10f, 38f, 16.3f, 39.11f), Color(0xFFF2799F), 0.3f, 1f, 10f, 38f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.4f)), floatArrayOf()),
        FrLy(0, "M10,38 C13.7,39.1 14.9,42.8 12.3,44.1 L10.7,43.3 L9.5,44.5 C6.6,44 6.7,40.1 10,38Z", FrFill(Color(0xFFF2799F), Color(0xFFFFC0D3), 10f, 38f, 10.89f, 44.34f), Color(0xFFF2799F), 0.3f, 1f, 10f, 38f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.4f)), floatArrayOf()),
        FrLy(0, "M10,38 C10.1,41.9 7,44.2 4.9,42.1 L5.2,40.4 L3.6,39.5 C3.3,36.6 7,35.5 10,38Z", FrFill(Color(0xFFF2799F), Color(0xFFFFC0D3), 10f, 38f, 4.25f, 40.81f), Color(0xFFF2799F), 0.3f, 1f, 10f, 38f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.4f)), floatArrayOf()),
        FrLy(0, "M10,38 C6.4,39.3 3.2,37 4.5,34.4 L6.3,34.1 L6.6,32.4 C9.3,31.2 11.4,34.4 10,38Z", FrFill(Color(0xFFF2799F), Color(0xFFFFC0D3), 10f, 38f, 5.55f, 33.4f), Color(0xFFF2799F), 0.3f, 1f, 10f, 38f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.4f)), floatArrayOf()),
        FrLy(0, "M10.4,37.3 C10.7,35.8 11.4,34.7 12.1,34 C11.9,35 11.4,36.2 10.4,37.3Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 10f, 38f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.4f)), floatArrayOf()),
        FrLy(0, "M10.8,38.1 C12.3,38 13.5,38.3 14.4,38.8 C13.4,38.9 12.1,38.8 10.8,38.1Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 10f, 38f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.4f)), floatArrayOf()),
        FrLy(0, "M10.1,38.8 C10.7,40.2 10.8,41.4 10.6,42.4 C10.2,41.5 9.9,40.3 10.1,38.8Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 10f, 38f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.4f)), floatArrayOf()),
        FrLy(0, "M9.3,38.3 C8.2,39.3 7,39.8 6,40 C6.7,39.3 7.8,38.6 9.3,38.3Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 10f, 38f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.4f)), floatArrayOf()),
        FrLy(0, "M9.5,37.4 C8.2,36.7 7.3,35.7 6.9,34.8 C7.8,35.2 8.7,36.1 9.5,37.4Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 10f, 38f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.4f)), floatArrayOf()),
        FrLy(0, "M10,38 L12.4,36.8 M10,38 L11.9,39.9 M10,38 L8.7,40.4 M10,38 L7.4,37.5 M10,38 L9.6,35.3", null, Color(0xFFF2799F), 0.35f, 0.9f, 10f, 38f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.4f)), floatArrayOf()),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 10f, 38f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.4f)), floatArrayOf(12.42f, 36.82f, 0.48f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 10f, 38f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.4f)), floatArrayOf(11.87f, 39.93f, 0.48f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 10f, 38f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.4f)), floatArrayOf(8.74f, 40.37f, 0.48f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 10f, 38f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.4f)), floatArrayOf(7.35f, 37.53f, 0.48f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 10f, 38f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.4f)), floatArrayOf(9.63f, 35.34f, 0.48f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 10f, 38f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.4f)), floatArrayOf(10f, 38f, 1.09f)),
        FrLy(0, "M10,36.3 C10.2,37.5 10.5,37.8 11.7,38 C10.5,38.2 10.2,38.5 10,39.7 C9.8,38.5 9.5,38.2 8.3,38 C9.5,37.8 9.8,37.5 10,36.3Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.85f, 10f, 38f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.4f)), floatArrayOf()),
        FrLy(0, "M82,80 C76.4,77.5 75.3,71.3 79.8,69.8 L82,71.4 L84.2,69.8 C88.7,71.3 87.6,77.5 82,80Z", FrFill(Color(0xFFEE6D95), Color(0xFFFFB8CE), 82f, 80f, 82f, 69.8f), Color(0xFFEE6D95), 0.3f, 1f, 82f, 80f, arrayOf(FrAn(0, 4f, 0f, 1f, 0.2f), FrAn(1, 0f, 0.8f, 2f, 0.3f)), floatArrayOf()),
        FrLy(0, "M82,80 C82.7,73.9 88.2,70.9 91,74.7 L90.1,77.4 L92.4,79 C92.3,83.7 86.2,84.5 82,80Z", FrFill(Color(0xFFEE6D95), Color(0xFFFFB8CE), 82f, 80f, 91.7f, 76.85f), Color(0xFFEE6D95), 0.3f, 1f, 82f, 80f, arrayOf(FrAn(0, 4f, 0f, 1f, 0.2f), FrAn(1, 0f, 0.8f, 2f, 0.3f)), floatArrayOf()),
        FrLy(0, "M82,80 C88,78.8 92.5,83.1 89.8,86.9 L87,86.9 L86.2,89.6 C81.6,91 79,85.4 82,80Z", FrFill(Color(0xFFEE6D95), Color(0xFFFFB8CE), 82f, 80f, 88f, 88.25f), Color(0xFFEE6D95), 0.3f, 1f, 82f, 80f, arrayOf(FrAn(0, 4f, 0f, 1f, 0.2f), FrAn(1, 0f, 0.8f, 2f, 0.3f)), floatArrayOf()),
        FrLy(0, "M82,80 C85,85.4 82.4,91 77.8,89.6 L77,86.9 L74.2,86.9 C71.5,83.1 76,78.8 82,80Z", FrFill(Color(0xFFEE6D95), Color(0xFFFFB8CE), 82f, 80f, 76f, 88.25f), Color(0xFFEE6D95), 0.3f, 1f, 82f, 80f, arrayOf(FrAn(0, 4f, 0f, 1f, 0.2f), FrAn(1, 0f, 0.8f, 2f, 0.3f)), floatArrayOf()),
        FrLy(0, "M82,80 C77.8,84.5 71.7,83.7 71.6,79 L73.9,77.4 L73,74.7 C75.8,70.9 81.3,73.9 82,80Z", FrFill(Color(0xFFEE6D95), Color(0xFFFFB8CE), 82f, 80f, 72.3f, 76.85f), Color(0xFFEE6D95), 0.3f, 1f, 82f, 80f, arrayOf(FrAn(0, 4f, 0f, 1f, 0.2f), FrAn(1, 0f, 0.8f, 2f, 0.3f)), floatArrayOf()),
        FrLy(0, "M82,78.8 C81.4,76.4 81.5,74.4 82,72.9 C82.5,74.4 82.6,76.4 82,78.8Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 82f, 80f, arrayOf(FrAn(0, 4f, 0f, 1f, 0.2f), FrAn(1, 0f, 0.8f, 2f, 0.3f)), floatArrayOf()),
        FrLy(0, "M83.2,79.6 C85.2,78.3 87.2,77.8 88.8,77.8 C87.5,78.8 85.6,79.5 83.2,79.6Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 82f, 80f, arrayOf(FrAn(0, 4f, 0f, 1f, 0.2f), FrAn(1, 0f, 0.8f, 2f, 0.3f)), floatArrayOf()),
        FrLy(0, "M82.7,81 C84.6,82.5 85.7,84.2 86.2,85.8 C84.9,84.8 83.6,83.2 82.7,81Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 82f, 80f, arrayOf(FrAn(0, 4f, 0f, 1f, 0.2f), FrAn(1, 0f, 0.8f, 2f, 0.3f)), floatArrayOf()),
        FrLy(0, "M81.3,81 C80.4,83.2 79.1,84.8 77.8,85.8 C78.3,84.2 79.4,82.5 81.3,81Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 82f, 80f, arrayOf(FrAn(0, 4f, 0f, 1f, 0.2f), FrAn(1, 0f, 0.8f, 2f, 0.3f)), floatArrayOf()),
        FrLy(0, "M80.8,79.6 C78.4,79.5 76.5,78.8 75.2,77.8 C76.8,77.8 78.8,78.3 80.8,79.6Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 82f, 80f, arrayOf(FrAn(0, 4f, 0f, 1f, 0.2f), FrAn(1, 0f, 0.8f, 2f, 0.3f)), floatArrayOf()),
        FrLy(0, "M82,80 L84.5,76.5 M82,80 L86.1,81.3 M82,80 L82,84.3 M82,80 L77.9,81.3 M82,80 L79.5,76.5", null, Color(0xFFEE6D95), 0.35f, 0.9f, 82f, 80f, arrayOf(FrAn(0, 4f, 0f, 1f, 0.2f), FrAn(1, 0f, 0.8f, 2f, 0.3f)), floatArrayOf()),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 82f, 80f, arrayOf(FrAn(0, 4f, 0f, 1f, 0.2f), FrAn(1, 0f, 0.8f, 2f, 0.3f)), floatArrayOf(84.52f, 76.53f, 0.76f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 82f, 80f, arrayOf(FrAn(0, 4f, 0f, 1f, 0.2f), FrAn(1, 0f, 0.8f, 2f, 0.3f)), floatArrayOf(86.07f, 81.32f, 0.76f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 82f, 80f, arrayOf(FrAn(0, 4f, 0f, 1f, 0.2f), FrAn(1, 0f, 0.8f, 2f, 0.3f)), floatArrayOf(82f, 84.28f, 0.76f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 82f, 80f, arrayOf(FrAn(0, 4f, 0f, 1f, 0.2f), FrAn(1, 0f, 0.8f, 2f, 0.3f)), floatArrayOf(77.93f, 81.32f, 0.76f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 82f, 80f, arrayOf(FrAn(0, 4f, 0f, 1f, 0.2f), FrAn(1, 0f, 0.8f, 2f, 0.3f)), floatArrayOf(79.48f, 76.53f, 0.76f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 82f, 80f, arrayOf(FrAn(0, 4f, 0f, 1f, 0.2f), FrAn(1, 0f, 0.8f, 2f, 0.3f)), floatArrayOf(82f, 80f, 1.73f)),
        FrLy(0, "M82,77.3 C82.3,79.2 82.8,79.7 84.7,80 C82.8,80.3 82.3,80.8 82,82.7 C81.7,80.8 81.2,80.3 79.3,80 C81.2,79.7 81.7,79.2 82,77.3Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.85f, 82f, 80f, arrayOf(FrAn(0, 4f, 0f, 1f, 0.2f), FrAn(1, 0f, 0.8f, 2f, 0.3f)), floatArrayOf()),
        FrLy(0, "M67,91 C64.4,88.2 65.2,84.5 68.1,84.6 L69,86.1 L70.6,85.7 C72.9,87.6 70.8,90.8 67,91Z", FrFill(Color(0xFFF2799F), Color(0xFFFFC0D3), 67f, 91f, 69.36f, 85.16f), Color(0xFFF2799F), 0.3f, 1f, 67f, 91f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.7f)), floatArrayOf()),
        FrLy(0, "M67,91 C68.8,87.7 72.6,87.2 73.4,90.1 L72.3,91.4 L73.2,92.8 C72.1,95.5 68.3,94.6 67,91Z", FrFill(Color(0xFFF2799F), Color(0xFFFFC0D3), 67f, 91f, 73.28f, 91.44f), Color(0xFFF2799F), 0.3f, 1f, 67f, 91f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.7f)), floatArrayOf()),
        FrLy(0, "M67,91 C70.7,91.7 72.3,95.2 69.9,96.8 L68.3,96.1 L67.2,97.4 C64.3,97.2 64,93.4 67,91Z", FrFill(Color(0xFFF2799F), Color(0xFFFFC0D3), 67f, 91f, 68.52f, 97.11f), Color(0xFFF2799F), 0.3f, 1f, 67f, 91f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.7f)), floatArrayOf()),
        FrLy(0, "M67,91 C67.5,94.8 64.7,97.4 62.4,95.5 L62.5,93.8 L60.9,93.2 C60.3,90.3 63.8,88.9 67,91Z", FrFill(Color(0xFFF2799F), Color(0xFFFFC0D3), 67f, 91f, 61.66f, 94.34f), Color(0xFFF2799F), 0.3f, 1f, 67f, 91f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.7f)), floatArrayOf()),
        FrLy(0, "M67,91 C63.6,92.6 60.2,90.7 61.3,88 L62.9,87.6 L63.1,85.9 C65.6,84.4 68,87.3 67,91Z", FrFill(Color(0xFFF2799F), Color(0xFFFFC0D3), 67f, 91f, 62.17f, 86.95f), Color(0xFFF2799F), 0.3f, 1f, 67f, 91f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.7f)), floatArrayOf()),
        FrLy(0, "M67.3,90.3 C67.5,88.8 68,87.7 68.7,86.9 C68.6,87.9 68.2,89.1 67.3,90.3Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 67f, 91f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.7f)), floatArrayOf()),
        FrLy(0, "M67.8,91.1 C69.2,90.8 70.5,90.9 71.4,91.3 C70.4,91.6 69.2,91.5 67.8,91.1Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 67f, 91f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.7f)), floatArrayOf()),
        FrLy(0, "M67.2,91.7 C67.9,93 68.1,94.3 68.1,95.3 C67.5,94.4 67.2,93.2 67.2,91.7Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 67f, 91f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.7f)), floatArrayOf()),
        FrLy(0, "M66.4,91.4 C65.3,92.5 64.2,93.1 63.3,93.3 C63.9,92.6 64.9,91.8 66.4,91.4Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 67f, 91f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.7f)), floatArrayOf()),
        FrLy(0, "M66.4,90.5 C65.1,89.9 64.1,89 63.6,88.2 C64.5,88.5 65.6,89.3 66.4,90.5Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 67f, 91f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.7f)), floatArrayOf()),
        FrLy(0, "M67,91 L69.2,89.6 M67,91 L69,92.7 M67,91 L66,93.5 M67,91 L64.4,90.8 M67,91 L66.4,88.4", null, Color(0xFFF2799F), 0.35f, 0.9f, 67f, 91f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.7f)), floatArrayOf()),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 67f, 91f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.7f)), floatArrayOf(69.24f, 89.6f, 0.47f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 67f, 91f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.7f)), floatArrayOf(69.03f, 92.7f, 0.47f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 67f, 91f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.7f)), floatArrayOf(66.01f, 93.45f, 0.47f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 67f, 91f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.7f)), floatArrayOf(64.36f, 90.82f, 0.47f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 67f, 91f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.7f)), floatArrayOf(66.36f, 88.43f, 0.47f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 67f, 91f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.7f)), floatArrayOf(67f, 91f, 1.07f)),
        FrLy(0, "M67,89.4 C67.2,90.5 67.5,90.8 68.6,91 C67.5,91.2 67.2,91.5 67,92.6 C66.8,91.5 66.5,91.2 65.4,91 C66.5,90.8 66.8,90.5 67,89.4Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.85f, 67f, 91f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.7f)), floatArrayOf()),
        FrLy(0, "M93,71 C90.8,69.5 90.8,66.8 92.8,66.5 L93.6,67.4 L94.7,66.8 C96.5,67.8 95.6,70.3 93,71Z", FrFill(Color(0xFFF2799F), Color(0xFFFFC0D3), 93f, 71f, 93.76f, 66.67f), Color(0xFFF2799F), 0.3f, 1f, 93f, 71f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.9f)), floatArrayOf()),
        FrLy(0, "M93,71 C93.8,68.5 96.3,67.6 97.2,69.4 L96.7,70.5 L97.5,71.3 C97.1,73.4 94.4,73.2 93,71Z", FrFill(Color(0xFFF2799F), Color(0xFFFFC0D3), 93f, 71f, 97.36f, 70.39f), Color(0xFFF2799F), 0.3f, 1f, 93f, 71f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.9f)), floatArrayOf()),
        FrLy(0, "M93,71 C95.7,70.9 97.2,73.1 95.8,74.5 L94.6,74.3 L94.1,75.4 C92,75.6 91.3,73 93,71Z", FrFill(Color(0xFFF2799F), Color(0xFFFFC0D3), 93f, 71f, 94.93f, 74.95f), Color(0xFFF2799F), 0.3f, 1f, 93f, 71f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.9f)), floatArrayOf()),
        FrLy(0, "M93,71 C93.9,73.5 92.3,75.7 90.5,74.8 L90.3,73.6 L89.2,73.4 C88.3,71.5 90.5,70 93,71Z", FrFill(Color(0xFFF2799F), Color(0xFFFFC0D3), 93f, 71f, 89.83f, 74.06f), Color(0xFFF2799F), 0.3f, 1f, 93f, 71f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.9f)), floatArrayOf()),
        FrLy(0, "M93,71 C90.9,72.6 88.3,71.8 88.7,69.8 L89.7,69.3 L89.6,68.1 C91.1,66.7 93.2,68.3 93,71Z", FrFill(Color(0xFFF2799F), Color(0xFFFFC0D3), 93f, 71f, 89.12f, 68.93f), Color(0xFFF2799F), 0.3f, 1f, 93f, 71f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.9f)), floatArrayOf()),
        FrLy(0, "M93.1,70.5 C93,69.4 93.2,68.6 93.5,68 C93.6,68.7 93.5,69.5 93.1,70.5Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 93f, 71f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.9f)), floatArrayOf()),
        FrLy(0, "M93.5,70.9 C94.5,70.5 95.4,70.4 96.1,70.6 C95.4,70.9 94.6,71 93.5,70.9Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 93f, 71f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.9f)), floatArrayOf()),
        FrLy(0, "M93.2,71.5 C93.9,72.3 94.3,73.1 94.4,73.8 C93.9,73.3 93.4,72.5 93.2,71.5Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 93f, 71f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.9f)), floatArrayOf()),
        FrLy(0, "M92.6,71.4 C92.1,72.3 91.4,72.8 90.8,73.1 C91.1,72.5 91.7,71.9 92.6,71.4Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 93f, 71f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.9f)), floatArrayOf()),
        FrLy(0, "M92.5,70.8 C91.5,70.5 90.8,70.1 90.3,69.6 C91,69.7 91.8,70 92.5,70.8Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 93f, 71f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.9f)), floatArrayOf()),
        FrLy(0, "M93,71 L94.3,69.7 M93,71 L94.6,71.9 M93,71 L92.7,72.8 M93,71 L91.2,71.3 M93,71 L92.2,69.3", null, Color(0xFFF2799F), 0.35f, 0.9f, 93f, 71f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.9f)), floatArrayOf()),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 93f, 71f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.9f)), floatArrayOf(94.33f, 69.72f, 0.33f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 93f, 71f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.9f)), floatArrayOf(94.63f, 71.87f, 0.33f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 93f, 71f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.9f)), floatArrayOf(92.68f, 72.82f, 0.33f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 93f, 71f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.9f)), floatArrayOf(91.17f, 71.26f, 0.33f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 93f, 71f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.9f)), floatArrayOf(92.19f, 69.34f, 0.33f)),
        FrLy(4, "", FrFill(Color(0xFFFFD86B)), null, 0f, 1f, 93f, 71f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.9f)), floatArrayOf(93f, 71f, 0.75f)),
        FrLy(0, "M93,69.9 C93.1,70.6 93.4,70.9 94.1,71 C93.4,71.1 93.1,71.4 93,72.1 C92.9,71.4 92.6,71.1 91.9,71 C92.6,70.9 92.9,70.6 93,69.9Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.85f, 93f, 71f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.9f)), floatArrayOf()),
        FrLy(0, "M74,86 C69.8,87.4 66.9,84.9 66.8,81.2 C71.3,81.3 73.6,82.9 74,86Z", FrFill(Color(0xFFF7A1BE)), null, 0f, 1f, 74f, 86f, arrayOf(FrAn(0, 5f, 0f, 1f, 0.5f)), floatArrayOf()),
        FrLy(0, "M43,3.8 C43.4,6.7 44.3,7.6 47.2,8 C44.3,8.4 43.4,9.3 43,12.2 C42.6,9.3 41.7,8.4 38.8,8 C41.7,7.6 42.6,6.7 43,3.8Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 1f, 43f, 8f, arrayOf(FrAn(3, 0f, 0f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M12,55.4 C12.3,57.2 12.8,57.7 14.6,58 C12.8,58.3 12.3,58.8 12,60.6 C11.7,58.8 11.2,58.3 9.4,58 C11.2,57.7 11.7,57.2 12,55.4Z", FrFill(Color(0xFFFFE9F0)), null, 0f, 1f, 12f, 58f, arrayOf(FrAn(3, 0f, 0f, 2f, 0.35f)), floatArrayOf()),
        FrLy(0, "M92,37 C92.3,39 93,39.7 95,40 C93,40.3 92.3,41 92,43 C91.7,41 91,40.3 89,40 C91,39.7 91.7,39 92,37Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 1f, 92f, 40f, arrayOf(FrAn(3, 0f, 0f, 2f, 0.7f)), floatArrayOf()),
        FrLy(0, "M30,89.6 C30.2,91.2 30.8,91.8 32.4,92 C30.8,92.2 30.2,92.8 30,94.4 C29.8,92.8 29.2,92.2 27.6,92 C29.2,91.8 29.8,91.2 30,89.6Z", FrFill(Color(0xFFFFE9F0)), null, 0f, 1f, 30f, 92f, arrayOf(FrAn(3, 0f, 0f, 2f, 0.15f)), floatArrayOf()),
        FrLy(0, "M70,8 C68.6,7.4 68.3,5.8 69.4,5.4 L70,5.8 L70.6,5.4 C71.7,5.8 71.4,7.4 70,8Z", FrFill(Color(0xFFFFC2D4)), null, 0f, 1f, 70f, 8f, arrayOf(FrAn(5, -12f, 34f, 1f, 0f), FrAn(0, 40f, 0f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M88,28 C87.3,26.6 88.1,25.2 89.2,25.6 L89.4,26.3 L90.1,26.4 C90.7,27.4 89.5,28.4 88,28Z", FrFill(Color(0xFFFFC2D4)), null, 0f, 1f, 88f, 28f, arrayOf(FrAn(5, -12f, 34f, 1f, 0.17f), FrAn(0, 40f, 0f, 2f, 0.17f)), floatArrayOf()),
        FrLy(0, "M58,14 C58.4,12.5 59.9,11.9 60.5,13 L60.2,13.6 L60.7,14.1 C60.5,15.3 58.9,15.3 58,14Z", FrFill(Color(0xFFFFC2D4)), null, 0f, 1f, 58f, 14f, arrayOf(FrAn(5, -12f, 34f, 1f, 0.34f), FrAn(0, 40f, 0f, 2f, 0.34f)), floatArrayOf()),
        FrLy(0, "M96,50 C97.3,49.1 98.8,49.6 98.5,50.8 L97.9,51.1 L98,51.8 C97.1,52.6 95.8,51.6 96,50Z", FrFill(Color(0xFFFFC2D4)), null, 0f, 1f, 96f, 50f, arrayOf(FrAn(5, -12f, 34f, 1f, 0.5f), FrAn(0, 40f, 0f, 2f, 0.5f)), floatArrayOf()),
        FrLy(0, "M40,4 C41.6,4.1 42.4,5.5 41.4,6.2 L40.7,6.1 L40.4,6.6 C39.1,6.7 38.9,5.1 40,4Z", FrFill(Color(0xFFFFC2D4)), null, 0f, 1f, 40f, 4f, arrayOf(FrAn(5, -12f, 34f, 1f, 0.67f), FrAn(0, 40f, 0f, 2f, 0.67f)), floatArrayOf()),
        FrLy(0, "M78,40 C79.1,41.1 78.9,42.7 77.6,42.6 L77.3,42.1 L76.6,42.2 C75.6,41.5 76.4,40.1 78,40Z", FrFill(Color(0xFFFFC2D4)), null, 0f, 1f, 78f, 40f, arrayOf(FrAn(5, -12f, 34f, 1f, 0.84f), FrAn(0, 40f, 0f, 2f, 0.84f)), floatArrayOf())
    ))

private fun frame_momiji() = FrSpec(8000, arrayOf(
        FrLy(3, "", FrFill(Color(0xFFFF7043)), null, 0f, 0.16f, 50f, 50f, arrayOf(FrAn(7, 0.5f, 0f, 1f, 0f)), floatArrayOf(50f, 50f, 52f)),
        FrLy(1, "", FrFill(Color(0xFFFFF6EA), Color(0xFFE9D2BC), 14f, 14f, 86f, 86f), null, 0f, 1f, 50f, 50f, arrayOf(), floatArrayOf(38f, 5.6f)),
        FrLy(0, "M43.2,88.5 C42.2,88.4 39,88.3 36.9,87.8 C34.9,87.3 32.8,86.5 31,85.6 C29.1,84.6 27.2,83.4 25.6,82.1 C23.9,80.8 22.3,79.3 20.9,77.7 C19.5,76.2 18.2,74.4 17,72.7 C15.9,70.9 14.8,69.1 13.9,67.2 C13,65.3 12.1,63.3 11.4,61.3 C10.7,59.3 10.1,57.2 9.7,55.1 C9.3,53 9,50.9 8.8,48.7 C8.7,46.5 8.7,44.3 9,42.1 C9.3,39.9 9.7,37.7 10.4,35.6 C11.1,33.5 12,31.4 13.1,29.4 C14.1,27.5 15.5,25.7 16.9,24 C18.4,22.3 20.1,20.8 21.8,19.5 C23.5,18.1 25.4,16.9 27.3,15.9 C29.2,14.9 31.3,14.1 33.3,13.4 C35.3,12.7 37.4,12.1 39.4,11.7 C41.5,11.3 43.5,11 45.6,10.8 C47.7,10.6 49.8,10.6 51.9,10.7 C53.9,10.8 56,11 58.1,11.4 C60.1,11.8 62.2,12.3 64.1,13.1 C66,13.9 68.6,15.6 69.5,16.2 C70.4,16.7 70.4,16.6 69.4,16.3 C68.4,16.1 65.4,15.2 63.4,14.8 C61.5,14.4 59.5,14.2 57.5,14.1 C55.6,14 53.6,14.1 51.7,14.2 C49.8,14.4 47.9,14.6 46.1,15 C44.3,15.4 42.5,15.8 40.7,16.3 C38.9,16.9 37.2,17.5 35.5,18.2 C33.8,18.9 32.1,19.7 30.5,20.7 C28.9,21.6 27.3,22.7 25.9,23.9 C24.4,25.1 23,26.4 21.8,27.8 C20.6,29.3 19.5,30.9 18.6,32.5 C17.7,34.2 17,36 16.4,37.8 C15.8,39.6 15.5,41.4 15.2,43.3 C15,45.2 15,47 15.1,48.9 C15.1,50.7 15.4,52.6 15.7,54.4 C16,56.2 16.4,58 16.9,59.7 C17.4,61.5 18,63.2 18.7,64.9 C19.4,66.6 20.1,68.3 21,70 C21.9,71.6 22.9,73.3 24,74.8 C25.1,76.4 26.3,77.9 27.7,79.3 C29.1,80.7 30.6,82 32.3,83.1 C33.9,84.3 35.7,85.2 37.5,86.1 C39.3,87 42.3,87.9 43.3,88.3 C44.2,88.7 44.3,88.5 43.2,88.5Z", FrFill(Color(0xFFD93A3A), Color(0xFF8E1B1B), 10f, 90f, 60f, 10f), null, 0f, 1f, 50f, 50f, arrayOf(), floatArrayOf()),
        FrLy(0, "M83.5,30.6 C84,31.2 85.3,33 86,34.3 C86.6,35.5 87.1,36.9 87.6,38.3 C88,39.7 88.3,41.1 88.6,42.6 C88.9,44 89.1,45.4 89.3,46.9 C89.5,48.3 89.6,49.8 89.6,51.3 C89.7,52.7 89.7,54.2 89.6,55.7 C89.6,57.2 89.5,58.7 89.3,60.2 C89.1,61.7 88.8,63.2 88.4,64.7 C88,66.1 87.5,67.6 86.9,69 C86.3,70.4 85.6,71.8 84.8,73.1 C84,74.4 83,75.7 82,76.8 C80.9,78 79.8,79 78.6,80 C77.4,81 76.1,81.8 74.8,82.6 C73.5,83.4 72.2,84.1 70.8,84.8 C69.5,85.4 68.1,86 66.7,86.5 C65.3,87 63.9,87.5 62.4,87.9 C61,88.3 59.6,88.7 58.2,89 C56.7,89.3 55.3,89.5 53.8,89.7 C52.3,89.8 50.8,89.9 49.4,89.9 C47.9,89.9 46.4,89.8 45,89.5 C43.5,89.3 42,89 40.7,88.4 C39.3,87.9 37.4,86.8 36.8,86.4 C36.1,86 36.1,86.2 36.8,86.2 C37.5,86.3 39.7,86.6 41.1,86.8 C42.5,86.9 43.9,86.9 45.3,86.9 C46.7,86.8 48.1,86.7 49.4,86.5 C50.8,86.3 52.1,85.9 53.4,85.6 C54.7,85.2 56,84.8 57.2,84.4 C58.4,84 59.6,83.5 60.8,83 C62,82.5 63.2,82 64.4,81.5 C65.5,80.9 66.7,80.4 67.8,79.8 C69,79.2 70.1,78.5 71.2,77.8 C72.3,77.1 73.4,76.4 74.4,75.5 C75.4,74.7 76.3,73.8 77.2,72.8 C78.1,71.9 78.9,70.8 79.7,69.7 C80.4,68.6 81,67.5 81.6,66.3 C82.1,65.1 82.6,63.8 83,62.6 C83.4,61.3 83.7,60.1 83.9,58.8 C84.2,57.5 84.4,56.2 84.6,55 C84.7,53.7 84.9,52.4 85,51.1 C85.1,49.8 85.2,48.5 85.2,47.2 C85.2,45.9 85.3,44.6 85.3,43.2 C85.2,41.9 85.2,40.5 85,39.1 C84.9,37.7 84.6,36.4 84.4,35 C84.1,33.6 83.5,31.5 83.4,30.7 C83.2,30 83.1,30 83.5,30.6Z", FrFill(Color(0xFFCC2D2D)), null, 0f, 1f, 50f, 50f, arrayOf(), floatArrayOf()),
        FrLy(0, "M14.2,70.7 C13.9,70.3 12.8,69.3 12.2,68.5 C11.6,67.8 11.1,67 10.6,66.1 C10.1,65.3 9.7,64.4 9.3,63.5 C9,62.6 8.6,61.7 8.4,60.8 C8.1,59.9 8,58.9 7.8,58 C7.7,57 7.6,56 7.5,55.1 C7.4,54.1 7.4,53.2 7.4,52.2 C7.3,51.2 7.3,50.3 7.3,49.3 C7.3,48.4 7.3,47.4 7.4,46.4 C7.4,45.5 7.4,44.5 7.5,43.5 C7.5,42.6 7.6,41.6 7.7,40.6 C7.8,39.7 8,38.7 8.2,37.7 C8.4,36.8 8.7,35.8 9,34.9 C9.3,34 9.7,33.1 10.1,32.2 C10.6,31.3 11.1,30.4 11.6,29.6 C12.2,28.8 12.8,28 13.4,27.3 C14,26.5 14.7,25.8 15.4,25.1 C16,24.4 16.7,23.8 17.4,23.1 C18.1,22.5 18.9,21.8 19.6,21.2 C20.3,20.6 21,20 21.7,19.4 C22.5,18.8 23.2,18.2 23.9,17.7 C24.7,17.1 25.9,16.4 26.3,16.2 C26.7,15.9 26.7,15.9 26.4,16.3 C26.2,16.7 25.3,17.9 24.7,18.6 C24.1,19.3 23.5,20 23,20.7 C22.4,21.5 21.9,22.1 21.3,22.8 C20.7,23.5 20.2,24.2 19.6,24.9 C19,25.6 18.5,26.3 17.9,27 C17.4,27.7 16.9,28.4 16.4,29.1 C15.9,29.9 15.4,30.6 14.9,31.4 C14.5,32.2 14.1,33 13.7,33.8 C13.4,34.6 13.1,35.5 12.8,36.3 C12.6,37.2 12.4,38 12.2,38.9 C12,39.8 11.9,40.7 11.8,41.5 C11.7,42.4 11.7,43.3 11.6,44.2 C11.5,45 11.5,45.9 11.4,46.8 C11.4,47.6 11.3,48.5 11.3,49.4 C11.2,50.3 11.2,51.1 11.1,52 C11.1,52.9 11,53.8 11,54.7 C10.9,55.6 10.9,56.5 10.9,57.4 C11,58.3 11,59.2 11.1,60.1 C11.2,61 11.4,61.9 11.6,62.8 C11.8,63.7 12,64.6 12.3,65.4 C12.6,66.3 13,67.1 13.3,68 C13.7,68.9 14.3,70.1 14.4,70.6 C14.6,71 14.6,71 14.2,70.7Z", FrFill(Color(0xFFE65454)), null, 0f, 1f, 50f, 50f, arrayOf(), floatArrayOf()),
        FrLy(0, "M83.4,62.1 C83.3,62.5 83.2,63.5 83,64.1 C82.8,64.8 82.6,65.4 82.4,66 C82.1,66.7 81.9,67.3 81.6,67.9 C81.3,68.5 81,69.1 80.7,69.7 C80.4,70.3 80,70.9 79.7,71.5 C79.3,72 78.9,72.6 78.5,73.2 C78.1,73.7 77.7,74.3 77.3,74.8 C76.8,75.3 76.4,75.8 75.9,76.3 C75.4,76.8 74.9,77.3 74.4,77.7 C73.9,78.2 73.4,78.6 72.9,79.1 C72.3,79.5 71.8,79.9 71.2,80.3 C70.7,80.7 70.1,81.1 69.5,81.4 C68.9,81.8 68.3,82.1 67.7,82.4 C67.1,82.8 66.5,83 65.9,83.3 C65.2,83.6 64.6,83.8 64,84.1 C63.3,84.3 62.7,84.5 62,84.7 C61.4,84.9 60.7,85.1 60,85.2 C59.4,85.4 58.7,85.5 58,85.6 C57.4,85.7 56.7,85.8 56,85.8 C55.3,85.9 54.7,85.9 54,85.9 C53.3,85.9 52.7,85.9 52,85.8 C51.3,85.8 50.3,85.6 50,85.5 C49.7,85.4 49.7,85.4 50,85.3 C50.3,85.2 51.3,85 51.9,84.9 C52.6,84.7 53.2,84.6 53.8,84.5 C54.5,84.3 55.1,84.2 55.7,84 C56.3,83.8 57,83.7 57.6,83.5 C58.2,83.3 58.8,83.1 59.4,82.9 C60,82.7 60.6,82.4 61.1,82.2 C61.7,82 62.3,81.7 62.9,81.4 C63.4,81.2 64,80.9 64.6,80.6 C65.1,80.3 65.7,80 66.2,79.7 C66.8,79.4 67.3,79.1 67.8,78.7 C68.4,78.4 68.9,78 69.4,77.7 C69.9,77.3 70.4,77 70.9,76.6 C71.4,76.2 71.9,75.8 72.4,75.4 C72.8,75 73.3,74.6 73.8,74.2 C74.2,73.7 74.7,73.3 75.1,72.9 C75.6,72.4 76,71.9 76.4,71.5 C76.9,71 77.3,70.5 77.7,70 C78.1,69.6 78.5,69.1 78.9,68.6 C79.3,68.1 79.6,67.5 80,67 C80.4,66.5 80.7,65.9 81.1,65.4 C81.4,64.9 81.7,64.3 82.1,63.7 C82.4,63.2 83,62.3 83.2,62.1 C83.4,61.8 83.4,61.8 83.4,62.1Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.8f, 50f, 50f, arrayOf(), floatArrayOf()),
        FrLy(0, "M16.5,37.8 C16.5,37.4 16.8,36.3 17,35.5 C17.2,34.8 17.5,34.1 17.8,33.4 C18,32.7 18.4,32 18.7,31.3 C19.1,30.6 19.4,29.9 19.8,29.2 C20.2,28.6 20.7,27.9 21.1,27.3 C21.6,26.7 22,26 22.5,25.4 C23,24.8 23.5,24.2 24.1,23.7 C24.6,23.1 25.2,22.6 25.8,22 C26.3,21.5 26.9,21 27.6,20.5 C28.2,20 28.8,19.6 29.5,19.1 C30.1,18.7 30.8,18.3 31.4,17.9 C32.1,17.5 32.8,17.1 33.5,16.8 C34.2,16.4 35,16.1 35.7,15.8 C36.4,15.5 37.1,15.3 37.9,15 C38.6,14.8 39.4,14.6 40.2,14.4 C40.9,14.2 41.7,14.1 42.5,13.9 C43.2,13.8 44,13.7 44.8,13.6 C45.5,13.6 46.3,13.5 47.1,13.5 C47.9,13.5 48.7,13.5 49.4,13.5 C50.2,13.6 51,13.7 51.7,13.8 C52.5,13.9 53.3,14 54,14.2 C54.7,14.3 55.8,14.7 56.2,14.8 C56.6,15 56.5,15 56.2,15 C55.8,15.1 54.6,15.1 53.9,15.1 C53.1,15.1 52.4,15.1 51.7,15.1 C50.9,15.1 50.2,15.2 49.4,15.3 C48.7,15.3 48,15.4 47.3,15.5 C46.5,15.6 45.8,15.7 45.1,15.9 C44.4,16 43.7,16.2 43,16.4 C42.3,16.6 41.6,16.8 40.9,17 C40.2,17.2 39.5,17.4 38.8,17.7 C38.1,17.9 37.5,18.2 36.8,18.5 C36.1,18.8 35.5,19.1 34.9,19.4 C34.2,19.8 33.6,20.1 32.9,20.5 C32.3,20.8 31.7,21.2 31.1,21.6 C30.5,22 29.9,22.4 29.3,22.8 C28.7,23.3 28.2,23.7 27.6,24.2 C27.1,24.6 26.5,25.1 26,25.6 C25.4,26.1 24.9,26.6 24.4,27.1 C23.9,27.6 23.4,28.2 22.9,28.7 C22.4,29.2 22,29.8 21.5,30.4 C21.1,31 20.6,31.6 20.2,32.2 C19.8,32.8 19.4,33.4 19,34 C18.6,34.6 18.2,35.3 17.8,35.9 C17.4,36.6 16.9,37.5 16.6,37.9 C16.4,38.2 16.4,38.2 16.5,37.8Z", FrFill(Color(0xFFF6B1A0)), null, 0f, 0.7f, 50f, 50f, arrayOf(), floatArrayOf()),
        FrLy(0, "M86,46.9 C86.1,47.2 86.3,48.3 86.4,49 C86.5,49.7 86.6,50.4 86.6,51.2 C86.7,51.9 86.7,52.6 86.6,53.4 C86.6,54.1 86.6,54.8 86.5,55.5 C86.5,56.3 86.4,57 86.3,57.7 C86.1,58.5 86,59.2 85.8,59.9 C85.7,60.6 85.5,61.3 85.3,62 C85,62.8 84.8,63.5 84.5,64.1 C84.3,64.8 84,65.5 83.7,66.2 C83.4,66.9 83,67.5 82.7,68.2 C82.3,68.8 81.9,69.5 81.5,70.1 C81.1,70.7 80.7,71.3 80.3,71.9 C79.8,72.5 79.4,73.1 78.9,73.7 C78.4,74.2 77.9,74.8 77.4,75.3 C76.9,75.9 76.4,76.4 75.8,76.9 C75.3,77.4 74.7,77.8 74.1,78.3 C73.5,78.7 72.9,79.2 72.3,79.6 C71.7,80 71.1,80.4 70.5,80.8 C69.8,81.1 69.2,81.5 68.5,81.8 C67.9,82.1 67.2,82.4 66.5,82.7 C65.9,83 65.2,83.2 64.5,83.4 C63.8,83.6 62.7,83.9 62.3,83.9 C62,84 62,83.9 62.3,83.7 C62.6,83.5 63.5,83 64.1,82.6 C64.7,82.3 65.4,81.9 66,81.6 C66.6,81.2 67.1,80.8 67.7,80.4 C68.3,80 68.9,79.6 69.4,79.2 C70,78.8 70.5,78.3 71,77.9 C71.6,77.4 72.1,77 72.6,76.5 C73.1,76 73.6,75.5 74.1,75.1 C74.6,74.6 75,74.1 75.5,73.5 C75.9,73 76.4,72.5 76.8,71.9 C77.2,71.4 77.6,70.9 78,70.3 C78.4,69.7 78.8,69.2 79.2,68.6 C79.5,68 79.9,67.4 80.2,66.8 C80.6,66.2 80.9,65.6 81.2,65 C81.5,64.4 81.8,63.8 82.1,63.1 C82.4,62.5 82.6,61.9 82.9,61.2 C83.1,60.6 83.4,59.9 83.6,59.3 C83.8,58.6 84,58 84.2,57.3 C84.3,56.6 84.5,55.9 84.7,55.3 C84.8,54.6 84.9,53.9 85.1,53.2 C85.2,52.5 85.3,51.8 85.3,51.1 C85.4,50.4 85.5,49.7 85.6,49 C85.6,48.3 85.7,47.2 85.8,46.9 C85.8,46.5 85.9,46.5 86,46.9Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.6f, 50f, 50f, arrayOf(), floatArrayOf()),
        FrLy(0, "M56.6,12.5 C56.9,12.6 57.6,12.7 58.2,12.8 C58.7,12.9 59.2,13 59.7,13.1 C60.2,13.2 60.7,13.3 61.2,13.4 C61.7,13.6 62.2,13.7 62.7,13.9 C63.2,14 63.7,14.2 64.2,14.4 C64.7,14.5 65.2,14.7 65.7,14.9 C66.2,15.1 66.7,15.3 67.2,15.5 C67.7,15.7 68.1,15.9 68.6,16.2 C69.1,16.4 69.6,16.7 70,16.9 C70.5,17.2 70.9,17.4 71.4,17.7 C71.9,18 72.3,18.2 72.8,18.5 C73.2,18.8 73.6,19.1 74.1,19.4 C74.5,19.7 74.9,20.1 75.4,20.4 C75.8,20.7 76.2,21.1 76.6,21.4 C77,21.7 77.4,22.1 77.8,22.5 C78.2,22.8 78.6,23.2 79,23.6 C79.4,24 79.7,24.3 80.1,24.7 C80.5,25.1 80.8,25.5 81.2,25.9 C81.5,26.4 81.9,26.8 82.2,27.2 C82.6,27.6 82.9,28.1 83.2,28.5 C83.5,28.9 83.8,29.4 84.1,29.8 C84.4,30.3 84.7,30.7 85,31.2 C85.3,31.7 85.6,32.1 85.8,32.6 C86.1,33.1 86.3,33.6 86.6,34.1 C86.8,34.6 87.1,35.1 87.3,35.6 C87.5,36.1 87.7,36.6 87.9,37.1 C88.1,37.6 88.3,38.1 88.5,38.6 C88.7,39.1 88.9,39.7 89,40.2 C89.2,40.7 89.3,41.2 89.5,41.8 C89.6,42.3 89.7,42.9 89.9,43.4 C90,43.9 90.1,44.5 90.2,45 C90.2,45.6 90.3,46.1 90.2,46.7 C90.2,47.2 90.2,47.8 89.9,48.4 C89.5,48.9 88.4,49.7 88.1,50 C87.7,50.3 88.3,50.2 87.9,50 C87.6,49.8 86.5,49 86.1,48.5 C85.7,48 85.7,47.6 85.5,47.1 C85.4,46.6 85.3,46.1 85.3,45.6 C85.2,45.2 85.2,44.7 85.1,44.2 C85.1,43.7 85,43.2 84.9,42.7 C84.9,42.2 84.8,41.8 84.7,41.3 C84.6,40.8 84.5,40.3 84.4,39.8 C84.3,39.4 84.1,38.9 84,38.4 C83.9,37.9 83.7,37.5 83.6,37 C83.4,36.5 83.3,36 83.1,35.6 C82.9,35.1 82.8,34.7 82.6,34.2 C82.4,33.7 82.2,33.3 82,32.8 C81.8,32.4 81.5,31.9 81.3,31.5 C81.1,31.1 80.8,30.6 80.6,30.2 C80.3,29.7 80.1,29.3 79.8,28.9 C79.5,28.5 79.3,28.1 79,27.6 C78.7,27.2 78.4,26.8 78.1,26.4 C77.8,26 77.5,25.6 77.2,25.2 C76.9,24.8 76.5,24.5 76.2,24.1 C75.9,23.7 75.5,23.3 75.2,23 C74.8,22.6 74.4,22.2 74.1,21.9 C73.7,21.5 73.3,21.2 73,20.9 C72.6,20.5 72.2,20.2 71.8,19.9 C71.4,19.6 71,19.3 70.6,19 C70.2,18.6 69.7,18.4 69.3,18.1 C68.9,17.8 68.5,17.5 68,17.2 C67.6,17 67.2,16.7 66.7,16.5 C66.3,16.2 65.8,16 65.3,15.7 C64.9,15.5 64.4,15.3 64,15.1 C63.5,14.8 63,14.6 62.5,14.4 C62,14.3 61.6,14.1 61.1,13.9 C60.6,13.7 60.1,13.6 59.6,13.4 C59.1,13.3 58.6,13.1 58.1,13 C57.6,12.9 56.8,12.7 56.6,12.6 C56.3,12.6 56.3,12.5 56.6,12.5Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.55f, 50f, 50f, arrayOf(FrAn(4, 0f, 0f, -2f, 0.2f)), floatArrayOf()),
        FrLy(0, "M13.3,27.1 L17.3,27.1 L16.9,28.6 L12.9,28.6Z M26.8,27.1 L30.7,27.1 L31.1,28.6 L27.1,28.6Z", FrFill(Color(0xFF3A2E40)), null, 0f, 1f, 22f, 26f, arrayOf(FrAn(0, 1.5f, 0f, 1f, 0f), FrAn(7, 0.25f, 0f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M13.5,15.4 L15.7,15.4 L15.2,27.5 L12.9,27.5Z M28.3,15.4 L30.6,15.4 L31.1,27.5 L28.8,27.5Z", FrFill(Color(0xFFE53935), Color(0xFFB71C1C), 12.5f, 18f, 31.5f, 18f), null, 0f, 1f, 22f, 26f, arrayOf(FrAn(0, 1.5f, 0f, 1f, 0f), FrAn(7, 0.25f, 0f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M14,16.1 L14.6,16.1 L14.2,26.6 L13.6,26.6Z M29.4,16.1 L30,16.1 L30.4,26.6 L29.8,26.6Z", FrFill(Color(0xFFFF8A80)), null, 0f, 0.6f, 22f, 26f, arrayOf(FrAn(0, 1.5f, 0f, 1f, 0f), FrAn(7, 0.25f, 0f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M12.1,19.5 L31.9,19.5 L31.9,21.4 L12.1,21.4Z", FrFill(Color(0xFFE53935), Color(0xFFB71C1C), 0f, 18f, 0f, 23f), null, 0f, 1f, 22f, 26f, arrayOf(FrAn(0, 1.5f, 0f, 1f, 0f), FrAn(7, 0.25f, 0f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M20.7,15.2 L23.3,15.2 L23.3,19.3 L20.7,19.3Z", FrFill(Color(0xFF7A1414)), Color(0xFFFFD27A), 0.3f, 1f, 22f, 26f, arrayOf(FrAn(0, 1.5f, 0f, 1f, 0f), FrAn(7, 0.25f, 0f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M10.4,13.3 L33.6,13.3 L33.2,15.3 L10.8,15.3Z", FrFill(Color(0xFFEF5350), Color(0xFFB71C1C), 0f, 13f, 0f, 18f), null, 0f, 1f, 22f, 26f, arrayOf(FrAn(0, 1.5f, 0f, 1f, 0f), FrAn(7, 0.25f, 0f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M5.1,8.7 C8.7,12.1 14.4,11.2 22,11 C29.6,11.2 35.3,12.1 38.9,8.7 C38.2,11.7 36.3,13.1 34.4,13.3 L9.7,13.3 C7.8,13.1 5.9,11.7 5.1,8.7Z", FrFill(Color(0xFF5A4B66), Color(0xFF1F1826), 12.5f, 8.5f, 31.5f, 18f), Color(0xFF150F1B), 0.3f, 1f, 22f, 26f, arrayOf(FrAn(0, 1.5f, 0f, 1f, 0f), FrAn(7, 0.25f, 0f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M5.9,9.1 C9.2,11.5 14.4,10.8 22,10.6 C29.6,10.8 34.8,11.5 38.2,9.1", null, Color(0xFF9C8CAA), 0.45f, 0.85f, 22f, 26f, arrayOf(FrAn(0, 1.5f, 0f, 1f, 0f), FrAn(7, 0.25f, 0f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M65,17.5 C61.2,17.5 60.8,12 65,11.6 C64.2,7.2 70,6.2 71.6,9.8 C73.6,5 80.2,6.8 79.2,11.8 C84.8,12 84.6,17.5 80,17.5Z", FrFill(Color(0xFFFFF8EC), Color(0xFFF0DCC4), 63f, 3f, 83f, 23f), Color(0xFFE6CDB2), 0.4f, 1f, 73f, 13f, arrayOf(FrAn(1, 3f, 0f, 1f, 0f)), floatArrayOf()),
        FrLy(0, "M70.4,13.6 C70.8,10.2 75.3,10.3 74.7,13.2 C74.2,15.2 71.7,14.7 72.2,12.9", null, Color(0xFFD9B896), 0.8f, 1f, 73f, 13f, arrayOf(FrAn(1, 3f, 0f, 1f, 0f)), floatArrayOf()),
        FrLy(0, "M20,64.5 C23.8,64.5 24.2,59 20,58.6 C20.8,54.2 15,53.2 13.4,56.8 C11.4,52 4.8,53.8 5.8,58.8 C0.2,59 0.4,64.5 5,64.5Z", FrFill(Color(0xFFFFF8EC), Color(0xFFF0DCC4), 2f, 50f, 22f, 70f), Color(0xFFE6CDB2), 0.4f, 1f, 12f, 60f, arrayOf(FrAn(1, -3f, 0f, 1f, 0.5f)), floatArrayOf()),
        FrLy(0, "M14.6,60.6 C14.2,57.2 9.7,57.3 10.3,60.2 C10.8,62.2 13.3,61.7 12.8,59.9", null, Color(0xFFD9B896), 0.8f, 1f, 12f, 60f, arrayOf(FrAn(1, -3f, 0f, 1f, 0.5f)), floatArrayOf()),
        FrLy(0, "M61.6,93.7 C57.6,93.7 57.2,88 61.6,87.5 C60.8,82.9 66.9,81.9 68.5,85.6 C70.6,80.6 77.6,82.5 76.5,87.7 C82.4,88 82.2,93.7 77.4,93.7Z", FrFill(Color(0xFFFFF8EC), Color(0xFFF0DCC4), 59.5f, 78.5f, 80.5f, 99.5f), Color(0xFFE6CDB2), 0.4f, 1f, 70f, 89f, arrayOf(FrAn(1, 3f, 0f, 1f, 0.25f)), floatArrayOf()),
        FrLy(0, "M67.3,89.6 C67.6,86 72.4,86.2 71.8,89.2 C71.2,91.3 68.6,90.7 69.2,88.9", null, Color(0xFFD9B896), 0.8f, 1f, 70f, 89f, arrayOf(FrAn(1, 3f, 0f, 1f, 0.25f)), floatArrayOf()),
        FrLy(0, "M94.6,35.9 C94.6,35.9 94.6,35.9 95.5,36.2 C95.5,36.2 95.5,36.2 95.3,37.1 C95.3,37.1 96.2,37.4 95.9,38.3 C95.9,38.3 95.9,38.3 95.6,39.2 C95.6,39.2 95.6,39.2 95.6,39.2 C96.5,39.5 96.5,39.5 96.5,39.5 C96.2,40.4 96.2,40.4 96.2,40.4 C96.2,40.4 95.9,41.3 95.9,41.3 C95.9,41.3 95.9,41.3 95.9,41.3 C96.8,41.6 96.8,41.6 96.8,41.6 C96.8,41.6 97.7,41.9 97.7,41.9 C97.7,41.9 97.7,41.9 97.7,41.9 C97.7,41.9 98.6,42.1 98.6,42.1 C98.6,42.1 99.5,42.4 99.5,42.4 C99.5,42.4 100.4,42.7 100.4,42.7 C100.4,42.7 100.4,42.7 100.1,43.6 C100.1,43.6 99.2,43.3 99.2,43.3 C98.9,44.2 98.9,44.2 98.9,44.2 C98.9,44.2 98.9,44.2 98.6,45.2 C98.6,45.2 98.6,45.2 97.7,44.9 C97.4,45.8 97.4,45.8 97.4,45.8 C96.5,45.5 96.5,45.5 96.5,45.5 C96.5,45.5 96.2,46.4 96.2,46.4 C96.2,46.4 96.2,46.4 96.2,46.4 C96.2,46.4 96.2,46.4 96.2,46.4 C96.2,46.4 95.3,46.1 95,47 C95,47 95,47 95.9,47.3 C95.9,47.3 95.9,47.3 95.9,47.3 C95.9,47.3 95.6,48.2 95.6,48.2 C95.6,48.2 95.6,48.2 95.6,48.2 C95.6,48.2 95.6,48.2 95.3,49.1 C96.2,49.4 96.2,49.4 96.2,49.4 C96,50.3 96,50.3 96,50.3 C96,50.3 96,50.3 95,50 C95,50 95,50 95,50 C94.1,49.7 94.1,49.7 94.1,49.7 C94.1,49.7 94.1,49.7 94.1,49.7 C93.2,49.4 93.2,49.4 93.2,49.4 C93.2,49.4 93.2,49.4 93.2,49.4 C92.3,49.1 92.3,49.1 92.3,49.1 C92.3,49.1 92.3,49.1 92.3,49.1 C92.3,49.1 92.3,49.1 92.3,49.1 C92.3,49.1 91.4,48.8 91.4,48.8 C91.4,48.8 91.4,48.8 91.4,48.8 C91.4,48.8 91.4,48.8 91.4,48.8 C91.4,48.8 91.4,48.8 91.4,48.8 C90.5,48.5 90.5,48.5 90.5,48.5 C90.5,48.5 90.5,48.5 90.5,48.5 C90.5,48.5 90.5,48.5 90.5,48.5 C90.5,48.5 90.5,48.5 89.6,48.2 C89.6,48.2 89.6,48.2 89.6,48.2 C89.6,48.2 89.6,48.2 89.6,48.2 C89.6,48.2 89.6,48.2 89.6,48.2 C89.6,48.2 89.6,48.2 88.7,47.9 C88.7,47.9 88.7,47.9 88.7,47.9 C88.7,47.9 88.7,47.9 88.7,47.9 C88.7,47.9 88.7,47.9 87.8,47.6 C87.8,47.6 87.8,47.6 87.8,47.6 C87.8,47.6 87.8,47.6 87.8,47.6 C86.9,47.3 86.9,47.3 86.9,47.3 C86,47 86,47 86,47 C86,47 86,47 86,47 C86,47 85.1,46.8 85.1,46.8 C85.1,46.8 85.1,46.8 85.4,45.9 C85.4,45.9 85.4,45.9 85.4,45.9 C85.4,45.9 85.7,44.9 86.6,45.2 C86.6,45.2 86.6,45.2 86.6,45.2 C86.6,45.2 86.9,44.3 86.9,44.3 C86.9,44.3 86.9,44.3 86.9,44.3 C86.9,44.3 86.9,44.3 86.9,44.3 C86.9,44.3 87.2,43.4 87.2,43.4 C87.2,43.4 88.1,43.7 87.2,43.4 C87.2,43.4 87.2,43.4 87.2,43.4 C87.2,43.4 87.5,42.5 87.5,42.5 C86.6,42.2 86.6,42.2 86.6,42.2 C86.6,42.2 86.6,42.2 86.9,41.3 C86.9,41.3 86.9,41.3 86.9,41.3 C86,41 86.3,40.1 86.3,40.1 C85.4,39.8 85.7,38.9 85.7,38.9 C85.7,38.9 85.7,38.9 85.7,38.9 C85.9,38 86.8,38.3 86.8,38.3 C86.8,38.3 86.8,38.3 86.8,38.3 C86.8,38.3 87.8,38.6 87.8,38.6 C88,37.7 87.8,38.6 88.7,38.9 C88.7,38.9 88.7,38.9 89.6,39.2 C89.6,39.2 89.6,39.2 89.6,39.2 C89.6,39.2 89.6,39.2 89.6,39.2 C90.5,39.5 90.8,38.6 90.8,38.6 C90.8,38.6 90.8,38.6 90.8,38.6 C90.8,38.6 90.8,38.6 90.8,38.6 C91.7,38.9 92,38 92,38 C92,38 92.2,37.1 92.2,37.1 C92.2,37.1 92.5,36.2 92.5,36.2 C92.5,36.2 93.4,36.5 93.4,36.5 C93.4,36.5 93.4,36.5 93.4,36.5 C94.6,35.9 94.6,35.9 94.6,35.9Z", FrFill(Color(0xFFEF4A4A), Color(0xFFB71C1C), 82.5f, 34.5f, 101.5f, 53.5f), null, 0f, 1f, 92f, 44f, arrayOf(FrAn(0, 7f, 0f, 1f, 0f), FrAn(1, 0f, 1f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M91.1,46.7 L94.4,36.6 M91.5,45.6 L99.1,41.3 M91.5,45.6 L87.9,37.7 M91.2,46.5 L94.8,48.3 M91.2,46.5 L87.2,45.8 M91.1,46.7 L89,54.2", null, Color(0xFFFFB3A8), 0.3f, 0.75f, 92f, 44f, arrayOf(FrAn(0, 7f, 0f, 1f, 0f), FrAn(1, 0f, 1f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M16.9,62.6 C16.9,62.6 16.9,62.6 18,62.2 C18,62.2 18,62.2 18.3,63.3 C18.3,63.3 19.4,63 19.7,64 C19.7,64 19.7,64 20.1,65 C20.1,65 20.1,65 20.1,65 C21.1,64.7 21.1,64.7 21.1,64.7 C21.4,65.7 21.4,65.7 21.4,65.7 C21.4,65.7 21.8,66.8 21.8,66.8 C21.8,66.8 21.8,66.8 21.8,66.8 C22.8,66.5 22.8,66.5 22.8,66.5 C22.8,66.5 23.9,66.1 23.9,66.1 C23.9,66.1 23.9,66.1 23.9,66.1 C23.9,66.1 24.9,65.8 24.9,65.8 C24.9,65.8 26,65.4 26,65.4 C26,65.4 27,65.1 27,65.1 C27,65.1 27,65.1 27.3,66.1 C27.3,66.1 26.3,66.5 26.3,66.5 C26.6,67.5 26.6,67.5 26.6,67.5 C26.6,67.5 26.6,67.5 27,68.6 C27,68.6 27,68.6 25.9,68.9 C26.3,70 26.3,70 26.3,70 C25.2,70.3 25.2,70.3 25.2,70.3 C25.2,70.3 25.6,71.3 25.6,71.3 C25.6,71.3 25.6,71.3 25.6,71.3 C25.6,71.3 25.6,71.3 25.6,71.3 C25.6,71.3 24.5,71.7 24.9,72.7 C24.9,72.7 24.9,72.7 25.9,72.4 C25.9,72.4 25.9,72.4 25.9,72.4 C25.9,72.4 26.3,73.4 26.3,73.4 C26.3,73.4 26.3,73.4 26.3,73.4 C26.3,73.4 26.3,73.4 26.6,74.5 C27.6,74.1 27.6,74.1 27.6,74.1 C28,75.2 28,75.2 28,75.2 C28,75.2 28,75.2 26.9,75.5 C26.9,75.5 26.9,75.5 26.9,75.5 C25.9,75.9 25.9,75.9 25.9,75.9 C25.9,75.9 25.9,75.9 25.9,75.9 C24.8,76.2 24.8,76.2 24.8,76.2 C24.8,76.2 24.8,76.2 24.8,76.2 C23.8,76.6 23.8,76.6 23.8,76.6 C23.8,76.6 23.8,76.6 23.8,76.6 C23.8,76.6 23.8,76.6 23.8,76.6 C23.8,76.6 22.7,76.9 22.7,76.9 C22.7,76.9 22.7,76.9 22.7,76.9 C22.7,76.9 22.7,76.9 22.7,76.9 C22.7,76.9 22.7,76.9 22.7,76.9 C21.7,77.2 21.7,77.2 21.7,77.2 C21.7,77.2 21.7,77.2 21.7,77.2 C21.7,77.2 21.7,77.2 21.7,77.2 C21.7,77.2 21.7,77.2 20.7,77.6 C20.7,77.6 20.7,77.6 20.7,77.6 C20.7,77.6 20.7,77.6 20.7,77.6 C20.7,77.6 20.7,77.6 20.7,77.6 C20.7,77.6 20.7,77.6 19.6,77.9 C19.6,77.9 19.6,77.9 19.6,77.9 C19.6,77.9 19.6,77.9 19.6,77.9 C19.6,77.9 19.6,77.9 18.6,78.3 C18.6,78.3 18.6,78.3 18.6,78.3 C18.6,78.3 18.6,78.3 18.6,78.3 C17.5,78.6 17.5,78.6 17.5,78.6 C16.5,78.9 16.5,78.9 16.5,78.9 C16.5,78.9 16.5,78.9 16.5,78.9 C16.5,78.9 15.4,79.3 15.4,79.3 C15.4,79.3 15.4,79.3 15.1,78.2 C15.1,78.2 15.1,78.2 15.1,78.2 C15.1,78.2 14.7,77.2 15.8,76.8 C15.8,76.8 15.8,76.8 15.8,76.8 C15.8,76.8 15.4,75.8 15.4,75.8 C15.4,75.8 15.4,75.8 15.4,75.8 C15.4,75.8 15.4,75.8 15.4,75.8 C15.4,75.8 15.1,74.7 15.1,74.7 C15.1,74.7 16.2,74.4 15.1,74.7 C15.1,74.7 15.1,74.7 15.1,74.7 C15.1,74.7 14.8,73.7 14.8,73.7 C13.7,74 13.7,74 13.7,74 C13.7,74 13.7,74 13.4,73 C13.4,73 13.4,73 13.4,73 C12.3,73.3 12,72.3 12,72.3 C11,72.6 10.6,71.6 10.6,71.6 C10.6,71.6 10.6,71.6 10.6,71.6 C10.3,70.5 11.3,70.2 11.3,70.2 C11.3,70.2 11.3,70.2 11.3,70.2 C11.3,70.2 12.4,69.9 12.4,69.9 C12,68.8 12.4,69.9 13.4,69.5 C13.4,69.5 13.4,69.5 14.5,69.2 C14.5,69.2 14.5,69.2 14.5,69.2 C14.5,69.2 14.5,69.2 14.5,69.2 C15.5,68.8 15.2,67.8 15.2,67.8 C15.2,67.8 15.2,67.8 15.2,67.8 C15.2,67.8 15.2,67.8 15.2,67.8 C16.2,67.4 15.9,66.4 15.9,66.4 C15.9,66.4 15.5,65.4 15.5,65.4 C15.5,65.4 15.2,64.3 15.2,64.3 C15.2,64.3 16.2,64 16.2,64 C16.2,64 16.2,64 16.2,64 C16.9,62.6 16.9,62.6 16.9,62.6Z", FrFill(Color(0xFFEF4A4A), Color(0xFFB71C1C), 9f, 61f, 31f, 83f), null, 0f, 1f, 20f, 72f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.5f), FrAn(1, 0f, 1f, 2f, 0.3f)), floatArrayOf()),
        FrLy(0, "M21,75.1 L17.2,63.4 M20.6,73.9 L24.8,64.7 M20.6,73.9 L11.8,68.9 M21,74.9 L25.5,74.1 M21,74.9 L16.8,77 M21,75.1 L24.1,83.6", null, Color(0xFFFFB3A8), 0.3f, 0.75f, 20f, 72f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.5f), FrAn(1, 0f, 1f, 2f, 0.3f)), floatArrayOf()),
        FrLy(0, "M3.7,22.9 C3.7,22.9 3.7,22.9 4.1,22.7 C4.1,22.7 4.1,22.7 4.4,23.1 C4.4,23.1 4.8,22.9 5.1,23.3 C5.1,23.3 5.1,23.3 5.3,23.8 C5.3,23.8 5.3,23.8 5.3,23.8 C5.8,23.5 5.8,23.5 5.8,23.5 C6.1,24 6.1,24 6.1,24 C6.1,24 6.3,24.4 6.3,24.4 C6.3,24.4 6.3,24.4 6.3,24.4 C6.8,24.2 6.8,24.2 6.8,24.2 C6.8,24.2 7.2,23.9 7.2,23.9 C7.2,23.9 7.2,23.9 7.2,23.9 C7.2,23.9 7.7,23.6 7.7,23.6 C7.7,23.6 8.1,23.4 8.1,23.4 C8.1,23.4 8.6,23.1 8.6,23.1 C8.6,23.1 8.6,23.1 8.8,23.6 C8.8,23.6 8.4,23.8 8.4,23.8 C8.6,24.3 8.6,24.3 8.6,24.3 C8.6,24.3 8.6,24.3 8.9,24.7 C8.9,24.7 8.9,24.7 8.4,25 C8.7,25.4 8.7,25.4 8.7,25.4 C8.3,25.7 8.3,25.7 8.3,25.7 C8.3,25.7 8.5,26.2 8.5,26.2 C8.5,26.2 8.5,26.2 8.5,26.2 C8.5,26.2 8.5,26.2 8.5,26.2 C8.5,26.2 8.1,26.4 8.3,26.9 C8.3,26.9 8.3,26.9 8.8,26.6 C8.8,26.6 8.8,26.6 8.8,26.6 C8.8,26.6 9,27.1 9,27.1 C9,27.1 9,27.1 9,27.1 C9,27.1 9,27.1 9.3,27.5 C9.7,27.2 9.7,27.2 9.7,27.2 C10,27.7 10,27.7 10,27.7 C10,27.7 10,27.7 9.6,28 C9.6,28 9.6,28 9.6,28 C9.1,28.2 9.1,28.2 9.1,28.2 C9.1,28.2 9.1,28.2 9.1,28.2 C8.7,28.5 8.7,28.5 8.7,28.5 C8.7,28.5 8.7,28.5 8.7,28.5 C8.2,28.7 8.2,28.7 8.2,28.7 C8.2,28.7 8.2,28.7 8.2,28.7 C8.2,28.7 8.2,28.7 8.2,28.7 C8.2,28.7 7.8,29 7.8,29 C7.8,29 7.8,29 7.8,29 C7.8,29 7.8,29 7.8,29 C7.8,29 7.8,29 7.8,29 C7.3,29.3 7.3,29.3 7.3,29.3 C7.3,29.3 7.3,29.3 7.3,29.3 C7.3,29.3 7.3,29.3 7.3,29.3 C7.3,29.3 7.3,29.3 6.8,29.5 C6.8,29.5 6.8,29.5 6.8,29.5 C6.8,29.5 6.8,29.5 6.8,29.5 C6.8,29.5 6.8,29.5 6.8,29.5 C6.8,29.5 6.8,29.5 6.4,29.8 C6.4,29.8 6.4,29.8 6.4,29.8 C6.4,29.8 6.4,29.8 6.4,29.8 C6.4,29.8 6.4,29.8 5.9,30 C5.9,30 5.9,30 5.9,30 C5.9,30 5.9,30 5.9,30 C5.5,30.3 5.5,30.3 5.5,30.3 C5,30.6 5,30.6 5,30.6 C5,30.6 5,30.6 5,30.6 C5,30.6 4.6,30.8 4.6,30.8 C4.6,30.8 4.6,30.8 4.3,30.4 C4.3,30.4 4.3,30.4 4.3,30.4 C4.3,30.4 4.1,29.9 4.5,29.7 C4.5,29.7 4.5,29.7 4.5,29.7 C4.5,29.7 4.3,29.2 4.3,29.2 C4.3,29.2 4.3,29.2 4.3,29.2 C4.3,29.2 4.3,29.2 4.3,29.2 C4.3,29.2 4,28.8 4,28.8 C4,28.8 4.5,28.5 4,28.8 C4,28.8 4,28.8 4,28.8 C4,28.8 3.7,28.3 3.7,28.3 C3.3,28.6 3.3,28.6 3.3,28.6 C3.3,28.6 3.3,28.6 3,28.1 C3,28.1 3,28.1 3,28.1 C2.6,28.4 2.3,27.9 2.3,27.9 C1.9,28.2 1.6,27.7 1.6,27.7 C1.6,27.7 1.6,27.7 1.6,27.7 C1.4,27.3 1.8,27 1.8,27 C1.8,27 1.8,27 1.8,27 C1.8,27 2.3,26.8 2.3,26.8 C2,26.3 2.3,26.8 2.7,26.5 C2.7,26.5 2.7,26.5 3.2,26.2 C3.2,26.2 3.2,26.2 3.2,26.2 C3.2,26.2 3.2,26.2 3.2,26.2 C3.6,26 3.3,25.5 3.3,25.5 C3.3,25.5 3.3,25.5 3.3,25.5 C3.3,25.5 3.3,25.5 3.3,25.5 C3.8,25.3 3.5,24.8 3.5,24.8 C3.5,24.8 3.3,24.4 3.3,24.4 C3.3,24.4 3,23.9 3,23.9 C3,23.9 3.5,23.7 3.5,23.7 C3.5,23.7 3.5,23.7 3.5,23.7 C3.7,22.9 3.7,22.9 3.7,22.9Z", FrFill(Color(0xFFEF4A4A), Color(0xFFB71C1C), 0.8f, 21.8f, 11.2f, 32.2f), null, 0f, 1f, 6f, 27f, arrayOf(FrAn(0, 10f, 0f, 1f, 0.3f)), floatArrayOf()),
        FrLy(0, "M6.8,28.4 L3.9,23.3 M6.5,27.8 L7.5,23.1 M6.5,27.8 L1.9,26.4 M6.7,28.3 L8.8,27.4 M6.7,28.3 L5,29.6 M6.8,28.4 L9,32", null, Color(0xFFFFB3A8), 0.3f, 0.75f, 6f, 27f, arrayOf(FrAn(0, 10f, 0f, 1f, 0.3f)), floatArrayOf()),
        FrLy(0, "M56.5,91.9 C56.5,91.9 56.5,91.9 56.9,92.1 C56.9,92.1 56.9,92.1 56.8,92.6 C56.8,92.6 57.2,92.7 57.1,93.2 C57.1,93.2 57.1,93.2 56.9,93.6 C56.9,93.6 56.9,93.6 56.9,93.6 C57.3,93.8 57.3,93.8 57.3,93.8 C57.2,94.2 57.2,94.2 57.2,94.2 C57.2,94.2 57,94.7 57,94.7 C57,94.7 57,94.7 57,94.7 C57.5,94.9 57.5,94.9 57.5,94.9 C57.5,94.9 57.9,95 57.9,95 C57.9,95 57.9,95 57.9,95 C57.9,95 58.4,95.2 58.4,95.2 C58.4,95.2 58.8,95.3 58.8,95.3 C58.8,95.3 59.3,95.5 59.3,95.5 C59.3,95.5 59.3,95.5 59.1,96 C59.1,96 58.6,95.8 58.6,95.8 C58.5,96.2 58.5,96.2 58.5,96.2 C58.5,96.2 58.5,96.2 58.3,96.7 C58.3,96.7 58.3,96.7 57.9,96.5 C57.7,97 57.7,97 57.7,97 C57.3,96.8 57.3,96.8 57.3,96.8 C57.3,96.8 57.1,97.3 57.1,97.3 C57.1,97.3 57.1,97.3 57.1,97.3 C57.1,97.3 57.1,97.3 57.1,97.3 C57.1,97.3 56.6,97.1 56.5,97.6 C56.5,97.6 56.5,97.6 56.9,97.7 C56.9,97.7 56.9,97.7 56.9,97.7 C56.9,97.7 56.8,98.2 56.8,98.2 C56.8,98.2 56.8,98.2 56.8,98.2 C56.8,98.2 56.8,98.2 56.6,98.6 C57,98.8 57,98.8 57,98.8 C56.9,99.2 56.9,99.2 56.9,99.2 C56.9,99.2 56.9,99.2 56.4,99.1 C56.4,99.1 56.4,99.1 56.4,99.1 C56,98.9 56,98.9 56,98.9 C56,98.9 56,98.9 56,98.9 C55.5,98.7 55.5,98.7 55.5,98.7 C55.5,98.7 55.5,98.7 55.5,98.7 C55.1,98.6 55.1,98.6 55.1,98.6 C55.1,98.6 55.1,98.6 55.1,98.6 C55.1,98.6 55.1,98.6 55.1,98.6 C55.1,98.6 54.6,98.4 54.6,98.4 C54.6,98.4 54.6,98.4 54.6,98.4 C54.6,98.4 54.6,98.4 54.6,98.4 C54.6,98.4 54.6,98.4 54.6,98.4 C54.2,98.3 54.2,98.3 54.2,98.3 C54.2,98.3 54.2,98.3 54.2,98.3 C54.2,98.3 54.2,98.3 54.2,98.3 C54.2,98.3 54.2,98.3 53.7,98.1 C53.7,98.1 53.7,98.1 53.7,98.1 C53.7,98.1 53.7,98.1 53.7,98.1 C53.7,98.1 53.7,98.1 53.7,98.1 C53.7,98.1 53.7,98.1 53.3,97.9 C53.3,97.9 53.3,97.9 53.3,97.9 C53.3,97.9 53.3,97.9 53.3,97.9 C53.3,97.9 53.3,97.9 52.8,97.8 C52.8,97.8 52.8,97.8 52.8,97.8 C52.8,97.8 52.8,97.8 52.8,97.8 C52.4,97.6 52.4,97.6 52.4,97.6 C51.9,97.4 51.9,97.4 51.9,97.4 C51.9,97.4 51.9,97.4 51.9,97.4 C51.9,97.4 51.5,97.3 51.5,97.3 C51.5,97.3 51.5,97.3 51.6,96.8 C51.6,96.8 51.6,96.8 51.6,96.8 C51.6,96.8 51.8,96.4 52.3,96.5 C52.3,96.5 52.3,96.5 52.3,96.5 C52.3,96.5 52.4,96.1 52.4,96.1 C52.4,96.1 52.4,96.1 52.4,96.1 C52.4,96.1 52.4,96.1 52.4,96.1 C52.4,96.1 52.6,95.6 52.6,95.6 C52.6,95.6 53,95.8 52.6,95.6 C52.6,95.6 52.6,95.6 52.6,95.6 C52.6,95.6 52.7,95.2 52.7,95.2 C52.3,95 52.3,95 52.3,95 C52.3,95 52.3,95 52.5,94.6 C52.5,94.6 52.5,94.6 52.5,94.6 C52,94.4 52.2,93.9 52.2,93.9 C51.7,93.8 51.9,93.3 51.9,93.3 C51.9,93.3 51.9,93.3 51.9,93.3 C52,92.9 52.5,93 52.5,93 C52.5,93 52.5,93 52.5,93 C52.5,93 53,93.2 53,93.2 C53.1,92.8 53,93.2 53.4,93.4 C53.4,93.4 53.4,93.4 53.9,93.5 C53.9,93.5 53.9,93.5 53.9,93.5 C53.9,93.5 53.9,93.5 53.9,93.5 C54.3,93.7 54.5,93.3 54.5,93.3 C54.5,93.3 54.5,93.3 54.5,93.3 C54.5,93.3 54.5,93.3 54.5,93.3 C54.9,93.4 55.1,93 55.1,93 C55.1,93 55.2,92.5 55.2,92.5 C55.2,92.5 55.4,92.1 55.4,92.1 C55.4,92.1 55.9,92.2 55.9,92.2 C55.9,92.2 55.9,92.2 55.9,92.2 C56.5,91.9 56.5,91.9 56.5,91.9Z", FrFill(Color(0xFFEF4A4A), Color(0xFFB71C1C), 50.2f, 91.2f, 59.8f, 100.8f), null, 0f, 1f, 55f, 96f, arrayOf(FrAn(0, 10f, 0f, 1f, 0.8f)), floatArrayOf()),
        FrLy(0, "M54.5,97.4 L56.3,92.3 M54.7,96.8 L58.6,94.8 M54.7,96.8 L53,92.7 M54.5,97.3 L56.3,98.2 M54.5,97.3 L52.5,96.8 M54.5,97.4 L53.3,101.1", null, Color(0xFFFFB3A8), 0.3f, 0.75f, 55f, 96f, arrayOf(FrAn(0, 10f, 0f, 1f, 0.8f)), floatArrayOf()),
        FrLy(0, "M83.7,4.1 C83.7,4.1 83.7,4.1 84.1,4.2 C84.1,4.2 84.1,4.2 84,4.6 C84,4.6 84.5,4.7 84.4,5.1 C84.4,5.1 84.4,5.1 84.3,5.6 C84.3,5.6 84.3,5.6 84.3,5.6 C84.8,5.6 84.8,5.6 84.8,5.6 C84.7,6.1 84.7,6.1 84.7,6.1 C84.7,6.1 84.6,6.5 84.6,6.5 C84.6,6.5 84.6,6.5 84.6,6.5 C85,6.6 85,6.6 85,6.6 C85,6.6 85.5,6.6 85.5,6.6 C85.5,6.6 85.5,6.6 85.5,6.6 C85.5,6.6 85.9,6.7 85.9,6.7 C85.9,6.7 86.3,6.8 86.3,6.8 C86.3,6.8 86.8,6.9 86.8,6.9 C86.8,6.9 86.8,6.9 86.7,7.3 C86.7,7.3 86.3,7.2 86.3,7.2 C86.2,7.7 86.2,7.7 86.2,7.7 C86.2,7.7 86.2,7.7 86.1,8.1 C86.1,8.1 86.1,8.1 85.7,8 C85.6,8.5 85.6,8.5 85.6,8.5 C85.2,8.4 85.2,8.4 85.2,8.4 C85.2,8.4 85.1,8.8 85.1,8.8 C85.1,8.8 85.1,8.8 85.1,8.8 C85.1,8.8 85.1,8.8 85.1,8.8 C85.1,8.8 84.7,8.7 84.6,9.2 C84.6,9.2 84.6,9.2 85,9.2 C85,9.2 85,9.2 85,9.2 C85,9.2 84.9,9.7 84.9,9.7 C84.9,9.7 84.9,9.7 84.9,9.7 C84.9,9.7 84.9,9.7 84.9,10.1 C85.3,10.2 85.3,10.2 85.3,10.2 C85.2,10.6 85.2,10.6 85.2,10.6 C85.2,10.6 85.2,10.6 84.8,10.5 C84.8,10.5 84.8,10.5 84.8,10.5 C84.4,10.5 84.4,10.5 84.4,10.5 C84.4,10.5 84.4,10.5 84.4,10.5 C83.9,10.4 83.9,10.4 83.9,10.4 C83.9,10.4 83.9,10.4 83.9,10.4 C83.5,10.3 83.5,10.3 83.5,10.3 C83.5,10.3 83.5,10.3 83.5,10.3 C83.5,10.3 83.5,10.3 83.5,10.3 C83.5,10.3 83.1,10.2 83.1,10.2 C83.1,10.2 83.1,10.2 83.1,10.2 C83.1,10.2 83.1,10.2 83.1,10.2 C83.1,10.2 83.1,10.2 83.1,10.2 C82.6,10.2 82.6,10.2 82.6,10.2 C82.6,10.2 82.6,10.2 82.6,10.2 C82.6,10.2 82.6,10.2 82.6,10.2 C82.6,10.2 82.6,10.2 82.2,10.1 C82.2,10.1 82.2,10.1 82.2,10.1 C82.2,10.1 82.2,10.1 82.2,10.1 C82.2,10.1 82.2,10.1 82.2,10.1 C82.2,10.1 82.2,10.1 81.8,10 C81.8,10 81.8,10 81.8,10 C81.8,10 81.8,10 81.8,10 C81.8,10 81.8,10 81.3,9.9 C81.3,9.9 81.3,9.9 81.3,9.9 C81.3,9.9 81.3,9.9 81.3,9.9 C80.9,9.9 80.9,9.9 80.9,9.9 C80.5,9.8 80.5,9.8 80.5,9.8 C80.5,9.8 80.5,9.8 80.5,9.8 C80.5,9.8 80,9.7 80,9.7 C80,9.7 80,9.7 80.1,9.3 C80.1,9.3 80.1,9.3 80.1,9.3 C80.1,9.3 80.2,8.8 80.6,8.9 C80.6,8.9 80.6,8.9 80.6,8.9 C80.6,8.9 80.7,8.5 80.7,8.5 C80.7,8.5 80.7,8.5 80.7,8.5 C80.7,8.5 80.7,8.5 80.7,8.5 C80.7,8.5 80.8,8.1 80.8,8.1 C80.8,8.1 81.2,8.1 80.8,8.1 C80.8,8.1 80.8,8.1 80.8,8.1 C80.8,8.1 80.8,7.6 80.8,7.6 C80.4,7.5 80.4,7.5 80.4,7.5 C80.4,7.5 80.4,7.5 80.5,7.1 C80.5,7.1 80.5,7.1 80.5,7.1 C80,7 80.1,6.6 80.1,6.6 C79.7,6.5 79.8,6.1 79.8,6.1 C79.8,6.1 79.8,6.1 79.8,6.1 C79.8,5.7 80.3,5.7 80.3,5.7 C80.3,5.7 80.3,5.7 80.3,5.7 C80.3,5.7 80.7,5.8 80.7,5.8 C80.8,5.4 80.7,5.8 81.1,5.9 C81.1,5.9 81.1,5.9 81.6,6 C81.6,6 81.6,6 81.6,6 C81.6,6 81.6,6 81.6,6 C82,6 82.1,5.6 82.1,5.6 C82.1,5.6 82.1,5.6 82.1,5.6 C82.1,5.6 82.1,5.6 82.1,5.6 C82.5,5.7 82.6,5.2 82.6,5.2 C82.6,5.2 82.7,4.8 82.7,4.8 C82.7,4.8 82.7,4.4 82.7,4.4 C82.7,4.4 83.2,4.5 83.2,4.5 C83.2,4.5 83.2,4.5 83.2,4.5 C83.7,4.1 83.7,4.1 83.7,4.1Z", FrFill(Color(0xFFEF4A4A), Color(0xFFB71C1C), 78.6f, 3.6f, 87.4f, 12.4f), null, 0f, 1f, 83f, 8f, arrayOf(FrAn(0, 10f, 0f, 1f, 0.1f)), floatArrayOf()),
        FrLy(0, "M82.8,9.3 L83.6,4.4 M82.9,8.8 L86.1,6.3 M82.9,8.8 L80.7,5.4 M82.8,9.2 L84.6,9.8 M82.8,9.2 L80.9,9.2 M82.8,9.3 L82.3,12.9", null, Color(0xFFFFB3A8), 0.3f, 0.75f, 83f, 8f, arrayOf(FrAn(0, 10f, 0f, 1f, 0.1f)), floatArrayOf()),
        FrLy(0, "M60,-0.5 C60,-0.5 60,-0.5 60.3,-0.5 C60.3,-0.5 60.3,-0.5 60.3,-0.2 C60.3,-0.2 60.6,-0.2 60.6,0 C60.6,0 60.6,0 60.6,0.3 C60.6,0.3 60.6,0.3 60.6,0.3 C60.8,0.3 60.8,0.3 60.8,0.3 C60.8,0.6 60.8,0.6 60.8,0.6 C60.8,0.6 60.8,0.9 60.8,0.9 C60.8,0.9 60.8,0.9 60.8,0.9 C61.1,0.9 61.1,0.9 61.1,0.9 C61.1,0.9 61.4,0.9 61.4,0.9 C61.4,0.9 61.4,0.9 61.4,0.9 C61.4,0.9 61.7,0.9 61.7,0.9 C61.7,0.9 62,0.9 62,0.9 C62,0.9 62.2,0.9 62.2,0.9 C62.2,0.9 62.2,0.9 62.2,1.2 C62.2,1.2 62,1.2 62,1.2 C62,1.4 62,1.4 62,1.4 C62,1.4 62,1.4 62,1.7 C62,1.7 62,1.7 61.7,1.7 C61.7,2 61.7,2 61.7,2 C61.4,2 61.4,2 61.4,2 C61.4,2 61.4,2.3 61.4,2.3 C61.4,2.3 61.4,2.3 61.4,2.3 C61.4,2.3 61.4,2.3 61.4,2.3 C61.4,2.3 61.1,2.3 61.1,2.6 C61.1,2.6 61.1,2.6 61.4,2.6 C61.4,2.6 61.4,2.6 61.4,2.6 C61.4,2.6 61.4,2.8 61.4,2.8 C61.4,2.8 61.4,2.8 61.4,2.8 C61.4,2.8 61.4,2.8 61.4,3.1 C61.7,3.1 61.7,3.1 61.7,3.1 C61.7,3.4 61.7,3.4 61.7,3.4 C61.7,3.4 61.7,3.4 61.4,3.4 C61.4,3.4 61.4,3.4 61.4,3.4 C61.1,3.4 61.1,3.4 61.1,3.4 C61.1,3.4 61.1,3.4 61.1,3.4 C60.8,3.4 60.8,3.4 60.8,3.4 C60.8,3.4 60.8,3.4 60.8,3.4 C60.6,3.4 60.6,3.4 60.6,3.4 C60.6,3.4 60.6,3.4 60.6,3.4 C60.6,3.4 60.6,3.4 60.6,3.4 C60.6,3.4 60.3,3.4 60.3,3.4 C60.3,3.4 60.3,3.4 60.3,3.4 C60.3,3.4 60.3,3.4 60.3,3.4 C60.3,3.4 60.3,3.4 60.3,3.4 C60,3.4 60,3.4 60,3.4 C60,3.4 60,3.4 60,3.4 C60,3.4 60,3.4 60,3.4 C60,3.4 60,3.4 59.7,3.4 C59.7,3.4 59.7,3.4 59.7,3.4 C59.7,3.4 59.7,3.4 59.7,3.4 C59.7,3.4 59.7,3.4 59.7,3.4 C59.7,3.4 59.7,3.4 59.4,3.4 C59.4,3.4 59.4,3.4 59.4,3.4 C59.4,3.4 59.4,3.4 59.4,3.4 C59.4,3.4 59.4,3.4 59.2,3.4 C59.2,3.4 59.2,3.4 59.2,3.4 C59.2,3.4 59.2,3.4 59.2,3.4 C58.9,3.4 58.9,3.4 58.9,3.4 C58.6,3.4 58.6,3.4 58.6,3.4 C58.6,3.4 58.6,3.4 58.6,3.4 C58.6,3.4 58.3,3.4 58.3,3.4 C58.3,3.4 58.3,3.4 58.3,3.1 C58.3,3.1 58.3,3.1 58.3,3.1 C58.3,3.1 58.3,2.8 58.6,2.8 C58.6,2.8 58.6,2.8 58.6,2.8 C58.6,2.8 58.6,2.6 58.6,2.6 C58.6,2.6 58.6,2.6 58.6,2.6 C58.6,2.6 58.6,2.6 58.6,2.6 C58.6,2.6 58.6,2.3 58.6,2.3 C58.6,2.3 58.9,2.3 58.6,2.3 C58.6,2.3 58.6,2.3 58.6,2.3 C58.6,2.3 58.6,2 58.6,2 C58.3,2 58.3,2 58.3,2 C58.3,2 58.3,2 58.3,1.7 C58.3,1.7 58.3,1.7 58.3,1.7 C58,1.7 58,1.4 58,1.4 C57.8,1.4 57.8,1.2 57.8,1.2 C57.8,1.2 57.8,1.2 57.8,1.2 C57.8,0.9 58,0.9 58,0.9 C58,0.9 58,0.9 58,0.9 C58,0.9 58.3,0.9 58.3,0.9 C58.3,0.6 58.3,0.9 58.6,0.9 C58.6,0.9 58.6,0.9 58.9,0.9 C58.9,0.9 58.9,0.9 58.9,0.9 C58.9,0.9 58.9,0.9 58.9,0.9 C59.2,0.9 59.2,0.6 59.2,0.6 C59.2,0.6 59.2,0.6 59.2,0.6 C59.2,0.6 59.2,0.6 59.2,0.6 C59.4,0.6 59.4,0.3 59.4,0.3 C59.4,0.3 59.4,0 59.4,0 C59.4,0 59.4,-0.2 59.4,-0.2 C59.4,-0.2 59.7,-0.2 59.7,-0.2 C59.7,-0.2 59.7,-0.2 59.7,-0.2 C60,-0.5 60,-0.5 60,-0.5Z", FrFill(Color(0xFFEF4A4A), Color(0xFFB71C1C), 57.2f, -0.8f, 62.8f, 4.8f), null, 0f, 1f, 60f, 2f, arrayOf(FrAn(5, -14f, 38f, 1f, 0f), FrAn(0, 50f, 0f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M60,2.8 L60,-0.3 M60,2.5 L61.7,0.6 M60,2.5 L58.3,0.6 M60,2.8 L61.2,3 M60,2.8 L58.8,3 M60,2.8 L60.1,5.1", null, Color(0xFFFFB3A8), 0.3f, 0.75f, 60f, 2f, arrayOf(FrAn(5, -14f, 38f, 1f, 0f), FrAn(0, 50f, 0f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M93.3,19.8 C93.3,19.8 93.3,19.8 93.5,20 C93.5,20 93.5,20 93.4,20.2 C93.4,20.2 93.6,20.3 93.5,20.6 C93.5,20.6 93.5,20.6 93.3,20.8 C93.3,20.8 93.3,20.8 93.3,20.8 C93.6,21 93.6,21 93.6,21 C93.4,21.2 93.4,21.2 93.4,21.2 C93.4,21.2 93.3,21.5 93.3,21.5 C93.3,21.5 93.3,21.5 93.3,21.5 C93.5,21.6 93.5,21.6 93.5,21.6 C93.5,21.6 93.8,21.7 93.8,21.7 C93.8,21.7 93.8,21.7 93.8,21.7 C93.8,21.7 94,21.9 94,21.9 C94,21.9 94.3,22 94.3,22 C94.3,22 94.5,22.2 94.5,22.2 C94.5,22.2 94.5,22.2 94.4,22.4 C94.4,22.4 94.1,22.3 94.1,22.3 C94,22.5 94,22.5 94,22.5 C94,22.5 94,22.5 93.8,22.7 C93.8,22.7 93.8,22.7 93.6,22.6 C93.5,22.8 93.5,22.8 93.5,22.8 C93.2,22.7 93.2,22.7 93.2,22.7 C93.2,22.7 93.1,22.9 93.1,22.9 C93.1,22.9 93.1,22.9 93.1,22.9 C93.1,22.9 93.1,22.9 93.1,22.9 C93.1,22.9 92.8,22.8 92.7,23 C92.7,23 92.7,23 92.9,23.2 C92.9,23.2 92.9,23.2 92.9,23.2 C92.9,23.2 92.8,23.4 92.8,23.4 C92.8,23.4 92.8,23.4 92.8,23.4 C92.8,23.4 92.8,23.4 92.7,23.7 C92.9,23.8 92.9,23.8 92.9,23.8 C92.8,24.1 92.8,24.1 92.8,24.1 C92.8,24.1 92.8,24.1 92.5,23.9 C92.5,23.9 92.5,23.9 92.5,23.9 C92.3,23.8 92.3,23.8 92.3,23.8 C92.3,23.8 92.3,23.8 92.3,23.8 C92,23.6 92,23.6 92,23.6 C92,23.6 92,23.6 92,23.6 C91.8,23.5 91.8,23.5 91.8,23.5 C91.8,23.5 91.8,23.5 91.8,23.5 C91.8,23.5 91.8,23.5 91.8,23.5 C91.8,23.5 91.5,23.4 91.5,23.4 C91.5,23.4 91.5,23.4 91.5,23.4 C91.5,23.4 91.5,23.4 91.5,23.4 C91.5,23.4 91.5,23.4 91.5,23.4 C91.3,23.2 91.3,23.2 91.3,23.2 C91.3,23.2 91.3,23.2 91.3,23.2 C91.3,23.2 91.3,23.2 91.3,23.2 C91.3,23.2 91.3,23.2 91.1,23.1 C91.1,23.1 91.1,23.1 91.1,23.1 C91.1,23.1 91.1,23.1 91.1,23.1 C91.1,23.1 91.1,23.1 91.1,23.1 C91.1,23.1 91.1,23.1 90.8,22.9 C90.8,22.9 90.8,22.9 90.8,22.9 C90.8,22.9 90.8,22.9 90.8,22.9 C90.8,22.9 90.8,22.9 90.6,22.8 C90.6,22.8 90.6,22.8 90.6,22.8 C90.6,22.8 90.6,22.8 90.6,22.8 C90.3,22.7 90.3,22.7 90.3,22.7 C90.1,22.5 90.1,22.5 90.1,22.5 C90.1,22.5 90.1,22.5 90.1,22.5 C90.1,22.5 89.8,22.4 89.8,22.4 C89.8,22.4 89.8,22.4 90,22.1 C90,22.1 90,22.1 90,22.1 C90,22.1 90.1,21.9 90.4,22 C90.4,22 90.4,22 90.4,22 C90.4,22 90.5,21.8 90.5,21.8 C90.5,21.8 90.5,21.8 90.5,21.8 C90.5,21.8 90.5,21.8 90.5,21.8 C90.5,21.8 90.6,21.5 90.6,21.5 C90.6,21.5 90.9,21.7 90.6,21.5 C90.6,21.5 90.6,21.5 90.6,21.5 C90.6,21.5 90.8,21.3 90.8,21.3 C90.5,21.2 90.5,21.2 90.5,21.2 C90.5,21.2 90.5,21.2 90.7,20.9 C90.7,20.9 90.7,20.9 90.7,20.9 C90.4,20.8 90.6,20.5 90.6,20.5 C90.3,20.4 90.5,20.2 90.5,20.2 C90.5,20.2 90.5,20.2 90.5,20.2 C90.6,19.9 90.9,20.1 90.9,20.1 C90.9,20.1 90.9,20.1 90.9,20.1 C90.9,20.1 91.1,20.2 91.1,20.2 C91.2,19.9 91.1,20.2 91.3,20.3 C91.3,20.3 91.3,20.3 91.6,20.5 C91.6,20.5 91.6,20.5 91.6,20.5 C91.6,20.5 91.6,20.5 91.6,20.5 C91.8,20.6 92,20.4 92,20.4 C92,20.4 92,20.4 92,20.4 C92,20.4 92,20.4 92,20.4 C92.2,20.5 92.4,20.3 92.4,20.3 C92.4,20.3 92.5,20 92.5,20 C92.5,20 92.6,19.8 92.6,19.8 C92.6,19.8 92.9,19.9 92.9,19.9 C92.9,19.9 92.9,19.9 92.9,19.9 C93.3,19.8 93.3,19.8 93.3,19.8Z", FrFill(Color(0xFFEF4A4A), Color(0xFFB71C1C), 89.2f, 19.2f, 94.8f, 24.8f), null, 0f, 1f, 92f, 22f, arrayOf(FrAn(5, -14f, 38f, 1f, 0.2f), FrAn(0, 50f, 0f, 2f, 0.2f)), floatArrayOf()),
        FrLy(0, "M91.6,22.7 L93.1,20 M91.7,22.4 L94.2,21.7 M91.7,22.4 L91.2,19.9 M91.6,22.7 L92.5,23.4 M91.6,22.7 L90.5,22.2 M91.6,22.7 L90.5,24.8", null, Color(0xFFFFB3A8), 0.3f, 0.75f, 92f, 22f, arrayOf(FrAn(5, -14f, 38f, 1f, 0.2f), FrAn(0, 50f, 0f, 2f, 0.2f)), floatArrayOf()),
        FrLy(0, "M36.2,2.7 C36.2,2.7 36.2,2.7 36.3,3 C36.3,3 36.3,3 36.1,3.1 C36.1,3.1 36.2,3.4 36,3.5 C36,3.5 36,3.5 35.7,3.6 C35.7,3.6 35.7,3.6 35.7,3.6 C35.9,3.9 35.9,3.9 35.9,3.9 C35.6,4 35.6,4 35.6,4 C35.6,4 35.4,4.2 35.4,4.2 C35.4,4.2 35.4,4.2 35.4,4.2 C35.5,4.4 35.5,4.4 35.5,4.4 C35.5,4.4 35.7,4.7 35.7,4.7 C35.7,4.7 35.7,4.7 35.7,4.7 C35.7,4.7 35.8,4.9 35.8,4.9 C35.8,4.9 35.9,5.1 35.9,5.1 C35.9,5.1 36.1,5.4 36.1,5.4 C36.1,5.4 36.1,5.4 35.8,5.5 C35.8,5.5 35.7,5.3 35.7,5.3 C35.5,5.4 35.5,5.4 35.5,5.4 C35.5,5.4 35.5,5.4 35.2,5.6 C35.2,5.6 35.2,5.6 35.1,5.3 C34.8,5.5 34.8,5.5 34.8,5.5 C34.7,5.2 34.7,5.2 34.7,5.2 C34.7,5.2 34.5,5.4 34.5,5.4 C34.5,5.4 34.5,5.4 34.5,5.4 C34.5,5.4 34.5,5.4 34.5,5.4 C34.5,5.4 34.3,5.1 34.1,5.2 C34.1,5.2 34.1,5.2 34.2,5.5 C34.2,5.5 34.2,5.5 34.2,5.5 C34.2,5.5 34,5.6 34,5.6 C34,5.6 34,5.6 34,5.6 C34,5.6 34,5.6 33.7,5.8 C33.9,6 33.9,6 33.9,6 C33.6,6.2 33.6,6.2 33.6,6.2 C33.6,6.2 33.6,6.2 33.5,5.9 C33.5,5.9 33.5,5.9 33.5,5.9 C33.3,5.7 33.3,5.7 33.3,5.7 C33.3,5.7 33.3,5.7 33.3,5.7 C33.2,5.4 33.2,5.4 33.2,5.4 C33.2,5.4 33.2,5.4 33.2,5.4 C33.1,5.2 33.1,5.2 33.1,5.2 C33.1,5.2 33.1,5.2 33.1,5.2 C33.1,5.2 33.1,5.2 33.1,5.2 C33.1,5.2 32.9,4.9 32.9,4.9 C32.9,4.9 32.9,4.9 32.9,4.9 C32.9,4.9 32.9,4.9 32.9,4.9 C32.9,4.9 32.9,4.9 32.9,4.9 C32.8,4.7 32.8,4.7 32.8,4.7 C32.8,4.7 32.8,4.7 32.8,4.7 C32.8,4.7 32.8,4.7 32.8,4.7 C32.8,4.7 32.8,4.7 32.6,4.5 C32.6,4.5 32.6,4.5 32.6,4.5 C32.6,4.5 32.6,4.5 32.6,4.5 C32.6,4.5 32.6,4.5 32.6,4.5 C32.6,4.5 32.6,4.5 32.5,4.2 C32.5,4.2 32.5,4.2 32.5,4.2 C32.5,4.2 32.5,4.2 32.5,4.2 C32.5,4.2 32.5,4.2 32.4,4 C32.4,4 32.4,4 32.4,4 C32.4,4 32.4,4 32.4,4 C32.2,3.7 32.2,3.7 32.2,3.7 C32.1,3.5 32.1,3.5 32.1,3.5 C32.1,3.5 32.1,3.5 32.1,3.5 C32.1,3.5 31.9,3.2 31.9,3.2 C31.9,3.2 31.9,3.2 32.2,3.1 C32.2,3.1 32.2,3.1 32.2,3.1 C32.2,3.1 32.4,3 32.6,3.2 C32.6,3.2 32.6,3.2 32.6,3.2 C32.6,3.2 32.8,3.1 32.8,3.1 C32.8,3.1 32.8,3.1 32.8,3.1 C32.8,3.1 32.8,3.1 32.8,3.1 C32.8,3.1 33.1,2.9 33.1,2.9 C33.1,2.9 33.2,3.2 33.1,2.9 C33.1,2.9 33.1,2.9 33.1,2.9 C33.1,2.9 33.3,2.8 33.3,2.8 C33.2,2.5 33.2,2.5 33.2,2.5 C33.2,2.5 33.2,2.5 33.4,2.4 C33.4,2.4 33.4,2.4 33.4,2.4 C33.3,2.2 33.5,2 33.5,2 C33.4,1.8 33.6,1.6 33.6,1.6 C33.6,1.6 33.6,1.6 33.6,1.6 C33.8,1.5 34,1.7 34,1.7 C34,1.7 34,1.7 34,1.7 C34,1.7 34.1,2 34.1,2 C34.4,1.8 34.1,2 34.3,2.2 C34.3,2.2 34.3,2.2 34.4,2.5 C34.4,2.5 34.4,2.5 34.4,2.5 C34.4,2.5 34.4,2.5 34.4,2.5 C34.5,2.7 34.8,2.6 34.8,2.6 C34.8,2.6 34.8,2.6 34.8,2.6 C34.8,2.6 34.8,2.6 34.8,2.6 C34.9,2.8 35.2,2.7 35.2,2.7 C35.2,2.7 35.4,2.5 35.4,2.5 C35.4,2.5 35.7,2.4 35.7,2.4 C35.7,2.4 35.8,2.6 35.8,2.6 C35.8,2.6 35.8,2.6 35.8,2.6 C36.2,2.7 36.2,2.7 36.2,2.7Z", FrFill(Color(0xFFEF4A4A), Color(0xFFB71C1C), 31.2f, 1.2f, 36.8f, 6.8f), null, 0f, 1f, 34f, 4f, arrayOf(FrAn(5, -14f, 38f, 1f, 0.4f), FrAn(0, 50f, 0f, 2f, 0.4f)), floatArrayOf()),
        FrLy(0, "M33.3,4.4 L36,2.9 M33.6,4.3 L36.1,4.8 M33.6,4.3 L34.3,1.8 M33.3,4.4 L33.8,5.5 M33.3,4.4 L32.6,3.5 M33.3,4.4 L31.3,5.6", null, Color(0xFFFFB3A8), 0.3f, 0.75f, 34f, 4f, arrayOf(FrAn(5, -14f, 38f, 1f, 0.4f), FrAn(0, 50f, 0f, 2f, 0.4f)), floatArrayOf()),
        FrLy(0, "M100.5,62 C100.5,62 100.5,62 100.5,62.3 C100.5,62.3 100.5,62.3 100.2,62.3 C100.2,62.3 100.2,62.6 100,62.6 C100,62.6 100,62.6 99.7,62.6 C99.7,62.6 99.7,62.6 99.7,62.6 C99.7,62.8 99.7,62.8 99.7,62.8 C99.4,62.8 99.4,62.8 99.4,62.8 C99.4,62.8 99.1,62.8 99.1,62.8 C99.1,62.8 99.1,62.8 99.1,62.8 C99.1,63.1 99.1,63.1 99.1,63.1 C99.1,63.1 99.1,63.4 99.1,63.4 C99.1,63.4 99.1,63.4 99.1,63.4 C99.1,63.4 99.1,63.7 99.1,63.7 C99.1,63.7 99.1,64 99.1,64 C99.1,64 99.1,64.2 99.1,64.2 C99.1,64.2 99.1,64.2 98.8,64.2 C98.8,64.2 98.8,64 98.8,64 C98.6,64 98.6,64 98.6,64 C98.6,64 98.6,64 98.3,64 C98.3,64 98.3,64 98.3,63.7 C98,63.7 98,63.7 98,63.7 C98,63.4 98,63.4 98,63.4 C98,63.4 97.7,63.4 97.7,63.4 C97.7,63.4 97.7,63.4 97.7,63.4 C97.7,63.4 97.7,63.4 97.7,63.4 C97.7,63.4 97.7,63.1 97.4,63.1 C97.4,63.1 97.4,63.1 97.4,63.4 C97.4,63.4 97.4,63.4 97.4,63.4 C97.4,63.4 97.2,63.4 97.2,63.4 C97.2,63.4 97.2,63.4 97.2,63.4 C97.2,63.4 97.2,63.4 96.9,63.4 C96.9,63.7 96.9,63.7 96.9,63.7 C96.6,63.7 96.6,63.7 96.6,63.7 C96.6,63.7 96.6,63.7 96.6,63.4 C96.6,63.4 96.6,63.4 96.6,63.4 C96.6,63.1 96.6,63.1 96.6,63.1 C96.6,63.1 96.6,63.1 96.6,63.1 C96.6,62.8 96.6,62.8 96.6,62.8 C96.6,62.8 96.6,62.8 96.6,62.8 C96.6,62.6 96.6,62.6 96.6,62.6 C96.6,62.6 96.6,62.6 96.6,62.6 C96.6,62.6 96.6,62.6 96.6,62.6 C96.6,62.6 96.6,62.3 96.6,62.3 C96.6,62.3 96.6,62.3 96.6,62.3 C96.6,62.3 96.6,62.3 96.6,62.3 C96.6,62.3 96.6,62.3 96.6,62.3 C96.6,62 96.6,62 96.6,62 C96.6,62 96.6,62 96.6,62 C96.6,62 96.6,62 96.6,62 C96.6,62 96.6,62 96.6,61.7 C96.6,61.7 96.6,61.7 96.6,61.7 C96.6,61.7 96.6,61.7 96.6,61.7 C96.6,61.7 96.6,61.7 96.6,61.7 C96.6,61.7 96.6,61.7 96.6,61.4 C96.6,61.4 96.6,61.4 96.6,61.4 C96.6,61.4 96.6,61.4 96.6,61.4 C96.6,61.4 96.6,61.4 96.6,61.2 C96.6,61.2 96.6,61.2 96.6,61.2 C96.6,61.2 96.6,61.2 96.6,61.2 C96.6,60.9 96.6,60.9 96.6,60.9 C96.6,60.6 96.6,60.6 96.6,60.6 C96.6,60.6 96.6,60.6 96.6,60.6 C96.6,60.6 96.6,60.3 96.6,60.3 C96.6,60.3 96.6,60.3 96.9,60.3 C96.9,60.3 96.9,60.3 96.9,60.3 C96.9,60.3 97.2,60.3 97.2,60.6 C97.2,60.6 97.2,60.6 97.2,60.6 C97.2,60.6 97.4,60.6 97.4,60.6 C97.4,60.6 97.4,60.6 97.4,60.6 C97.4,60.6 97.4,60.6 97.4,60.6 C97.4,60.6 97.7,60.6 97.7,60.6 C97.7,60.6 97.7,60.9 97.7,60.6 C97.7,60.6 97.7,60.6 97.7,60.6 C97.7,60.6 98,60.6 98,60.6 C98,60.3 98,60.3 98,60.3 C98,60.3 98,60.3 98.3,60.3 C98.3,60.3 98.3,60.3 98.3,60.3 C98.3,60 98.6,60 98.6,60 C98.6,59.8 98.8,59.8 98.8,59.8 C98.8,59.8 98.8,59.8 98.8,59.8 C99.1,59.8 99.1,60 99.1,60 C99.1,60 99.1,60 99.1,60 C99.1,60 99.1,60.3 99.1,60.3 C99.4,60.3 99.1,60.3 99.1,60.6 C99.1,60.6 99.1,60.6 99.1,60.9 C99.1,60.9 99.1,60.9 99.1,60.9 C99.1,60.9 99.1,60.9 99.1,60.9 C99.1,61.2 99.4,61.2 99.4,61.2 C99.4,61.2 99.4,61.2 99.4,61.2 C99.4,61.2 99.4,61.2 99.4,61.2 C99.4,61.4 99.7,61.4 99.7,61.4 C99.7,61.4 100,61.4 100,61.4 C100,61.4 100.2,61.4 100.2,61.4 C100.2,61.4 100.2,61.7 100.2,61.7 C100.2,61.7 100.2,61.7 100.2,61.7 C100.5,62 100.5,62 100.5,62Z", FrFill(Color(0xFFEF4A4A), Color(0xFFB71C1C), 95.2f, 59.2f, 100.8f, 64.8f), null, 0f, 1f, 98f, 62f, arrayOf(FrAn(5, -14f, 38f, 1f, 0.6f), FrAn(0, 50f, 0f, 2f, 0.6f)), floatArrayOf()),
        FrLy(0, "M97.2,62 L100.3,62 M97.5,62 L99.4,63.7 M97.5,62 L99.4,60.3 M97.2,62 L97,63.2 M97.2,62 L97,60.8 M97.2,62 L94.9,62.1", null, Color(0xFFFFB3A8), 0.3f, 0.75f, 98f, 62f, arrayOf(FrAn(5, -14f, 38f, 1f, 0.6f), FrAn(0, 50f, 0f, 2f, 0.6f)), floatArrayOf()),
        FrLy(0, "M6.2,47.3 C6.2,47.3 6.2,47.3 6,47.5 C6,47.5 6,47.5 5.8,47.4 C5.8,47.4 5.7,47.6 5.4,47.5 C5.4,47.5 5.4,47.5 5.2,47.3 C5.2,47.3 5.2,47.3 5.2,47.3 C5,47.6 5,47.6 5,47.6 C4.8,47.4 4.8,47.4 4.8,47.4 C4.8,47.4 4.5,47.3 4.5,47.3 C4.5,47.3 4.5,47.3 4.5,47.3 C4.4,47.5 4.4,47.5 4.4,47.5 C4.4,47.5 4.3,47.8 4.3,47.8 C4.3,47.8 4.3,47.8 4.3,47.8 C4.3,47.8 4.1,48 4.1,48 C4.1,48 4,48.3 4,48.3 C4,48.3 3.8,48.5 3.8,48.5 C3.8,48.5 3.8,48.5 3.6,48.4 C3.6,48.4 3.7,48.1 3.7,48.1 C3.5,48 3.5,48 3.5,48 C3.5,48 3.5,48 3.3,47.8 C3.3,47.8 3.3,47.8 3.4,47.6 C3.2,47.5 3.2,47.5 3.2,47.5 C3.3,47.2 3.3,47.2 3.3,47.2 C3.3,47.2 3.1,47.1 3.1,47.1 C3.1,47.1 3.1,47.1 3.1,47.1 C3.1,47.1 3.1,47.1 3.1,47.1 C3.1,47.1 3.2,46.8 3,46.7 C3,46.7 3,46.7 2.8,46.9 C2.8,46.9 2.8,46.9 2.8,46.9 C2.8,46.9 2.6,46.8 2.6,46.8 C2.6,46.8 2.6,46.8 2.6,46.8 C2.6,46.8 2.6,46.8 2.3,46.7 C2.2,46.9 2.2,46.9 2.2,46.9 C1.9,46.8 1.9,46.8 1.9,46.8 C1.9,46.8 1.9,46.8 2.1,46.5 C2.1,46.5 2.1,46.5 2.1,46.5 C2.2,46.3 2.2,46.3 2.2,46.3 C2.2,46.3 2.2,46.3 2.2,46.3 C2.4,46 2.4,46 2.4,46 C2.4,46 2.4,46 2.4,46 C2.5,45.8 2.5,45.8 2.5,45.8 C2.5,45.8 2.5,45.8 2.5,45.8 C2.5,45.8 2.5,45.8 2.5,45.8 C2.5,45.8 2.6,45.5 2.6,45.5 C2.6,45.5 2.6,45.5 2.6,45.5 C2.6,45.5 2.6,45.5 2.6,45.5 C2.6,45.5 2.6,45.5 2.6,45.5 C2.8,45.3 2.8,45.3 2.8,45.3 C2.8,45.3 2.8,45.3 2.8,45.3 C2.8,45.3 2.8,45.3 2.8,45.3 C2.8,45.3 2.8,45.3 2.9,45.1 C2.9,45.1 2.9,45.1 2.9,45.1 C2.9,45.1 2.9,45.1 2.9,45.1 C2.9,45.1 2.9,45.1 2.9,45.1 C2.9,45.1 2.9,45.1 3.1,44.8 C3.1,44.8 3.1,44.8 3.1,44.8 C3.1,44.8 3.1,44.8 3.1,44.8 C3.1,44.8 3.1,44.8 3.2,44.6 C3.2,44.6 3.2,44.6 3.2,44.6 C3.2,44.6 3.2,44.6 3.2,44.6 C3.3,44.3 3.3,44.3 3.3,44.3 C3.5,44.1 3.5,44.1 3.5,44.1 C3.5,44.1 3.5,44.1 3.5,44.1 C3.5,44.1 3.6,43.8 3.6,43.8 C3.6,43.8 3.6,43.8 3.9,44 C3.9,44 3.9,44 3.9,44 C3.9,44 4.1,44.1 4,44.4 C4,44.4 4,44.4 4,44.4 C4,44.4 4.2,44.5 4.2,44.5 C4.2,44.5 4.2,44.5 4.2,44.5 C4.2,44.5 4.2,44.5 4.2,44.5 C4.2,44.5 4.5,44.6 4.5,44.6 C4.5,44.6 4.3,44.9 4.5,44.6 C4.5,44.6 4.5,44.6 4.5,44.6 C4.5,44.6 4.7,44.8 4.7,44.8 C4.8,44.5 4.8,44.5 4.8,44.5 C4.8,44.5 4.8,44.5 5.1,44.7 C5.1,44.7 5.1,44.7 5.1,44.7 C5.2,44.4 5.5,44.6 5.5,44.6 C5.6,44.3 5.8,44.5 5.8,44.5 C5.8,44.5 5.8,44.5 5.8,44.5 C6.1,44.6 5.9,44.9 5.9,44.9 C5.9,44.9 5.9,44.9 5.9,44.9 C5.9,44.9 5.8,45.1 5.8,45.1 C6.1,45.2 5.8,45.1 5.7,45.3 C5.7,45.3 5.7,45.3 5.5,45.6 C5.5,45.6 5.5,45.6 5.5,45.6 C5.5,45.6 5.5,45.6 5.5,45.6 C5.4,45.8 5.6,46 5.6,46 C5.6,46 5.6,46 5.6,46 C5.6,46 5.6,46 5.6,46 C5.5,46.2 5.7,46.4 5.7,46.4 C5.7,46.4 6,46.5 6,46.5 C6,46.5 6.2,46.6 6.2,46.6 C6.2,46.6 6.1,46.9 6.1,46.9 C6.1,46.9 6.1,46.9 6.1,46.9 C6.2,47.3 6.2,47.3 6.2,47.3Z", FrFill(Color(0xFFEF4A4A), Color(0xFFB71C1C), 1.2f, 43.2f, 6.8f, 48.8f), null, 0f, 1f, 4f, 46f, arrayOf(FrAn(5, -14f, 38f, 1f, 0.8f), FrAn(0, 50f, 0f, 2f, 0.8f)), floatArrayOf()),
        FrLy(0, "M3.3,45.6 L6,47.1 M3.6,45.7 L4.3,48.2 M3.6,45.7 L6.1,45.2 M3.3,45.6 L2.6,46.5 M3.3,45.6 L3.8,44.5 M3.3,45.6 L1.2,44.5", null, Color(0xFFFFB3A8), 0.3f, 0.75f, 4f, 46f, arrayOf(FrAn(5, -14f, 38f, 1f, 0.8f), FrAn(0, 50f, 0f, 2f, 0.8f)), floatArrayOf()),
        FrLy(0, "M44,3 C44.3,5 45,5.7 47,6 C45,6.3 44.3,7 44,9 C43.7,7 43,6.3 41,6 C43,5.7 43.7,5 44,3Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 1f, 44f, 6f, arrayOf(FrAn(3, 0f, 0f, 2f, 0.1f)), floatArrayOf()),
        FrLy(0, "M94,77.6 C94.2,79.2 94.8,79.8 96.4,80 C94.8,80.2 94.2,80.8 94,82.4 C93.8,80.8 93.2,80.2 91.6,80 C93.2,79.8 93.8,79.2 94,77.6Z", FrFill(Color(0xFFFFE9D6)), null, 0f, 1f, 94f, 80f, arrayOf(FrAn(3, 0f, 0f, 2f, 0.6f)), floatArrayOf())
    ))

private fun frame_kitsune() = FrSpec(8000, arrayOf(
        FrLy(3, "", FrFill(Color(0xFF6EA8FF)), null, 0f, 0.15f, 50f, 50f, arrayOf(FrAn(7, 0.5f, 0f, 1f, 0.25f)), floatArrayOf(50f, 50f, 50f)),
        FrLy(1, "", FrFill(Color(0xFFB7D3FB), Color(0xFF4A78D8), 14f, 14f, 86f, 86f), null, 0f, 1f, 50f, 50f, arrayOf(), floatArrayOf(38f, 5.2f)),
        FrLy(0, "M10.9,50 C10.7,49 10.2,46.2 10.2,44.3 C10.3,42.4 10.6,40.4 11.1,38.6 C11.6,36.7 12.3,34.9 13.1,33.2 C13.9,31.4 15,29.8 16,28.2 C17.1,26.6 18.4,25.1 19.6,23.7 C20.9,22.3 22.3,20.9 23.7,19.7 C25.1,18.4 26.6,17.2 28.2,16.1 C29.7,14.9 31.4,13.8 33,12.9 C34.7,11.9 36.5,11 38.3,10.2 C40.1,9.5 42.1,8.8 44,8.3 C46,7.9 48,7.6 50,7.5 C52,7.4 54.1,7.5 56.1,7.8 C58.1,8.1 60.1,8.6 62,9.3 C63.8,10 65.7,10.9 67.4,11.9 C69.1,12.9 70.7,14.1 72.3,15.4 C73.8,16.6 75.2,18 76.5,19.4 C77.8,20.9 79,22.4 80.1,23.9 C81.3,25.4 82.3,27 83.3,28.6 C84.2,30.2 85.1,31.9 85.9,33.6 C86.7,35.3 87.4,37.1 88,38.9 C88.5,40.6 89,42.5 89.2,44.4 C89.4,46.2 89.2,49.1 89.1,50 C89.1,50.9 89.3,50.9 88.9,50 C88.6,49.1 87.9,46.4 87.3,44.6 C86.6,42.9 85.9,41.3 85.1,39.7 C84.3,38.1 83.3,36.6 82.4,35.2 C81.4,33.8 80.4,32.4 79.4,31.1 C78.3,29.8 77.3,28.6 76.2,27.3 C75,26.1 73.9,24.9 72.7,23.8 C71.5,22.7 70.2,21.6 68.9,20.6 C67.6,19.6 66.2,18.7 64.7,17.9 C63.2,17.1 61.6,16.3 60,15.8 C58.4,15.3 56.8,14.9 55.1,14.6 C53.4,14.4 51.7,14.4 50,14.5 C48.3,14.6 46.6,14.8 45,15.2 C43.4,15.6 41.8,16.1 40.2,16.7 C38.7,17.4 37.2,18.1 35.8,18.8 C34.3,19.6 32.9,20.4 31.5,21.3 C30.2,22.2 28.8,23.1 27.5,24 C26.2,25 24.9,26 23.6,27.1 C22.3,28.2 21.1,29.4 19.9,30.7 C18.8,31.9 17.6,33.3 16.6,34.8 C15.6,36.2 14.7,37.8 14,39.4 C13.2,41.1 12.6,42.8 12.2,44.6 C11.7,46.3 11.3,49.1 11.1,50 C10.8,50.9 11,51 10.9,50Z", FrFill(Color(0xFF2B55B8)), null, 0f, 0.5f, 50f, 50f, arrayOf(), floatArrayOf()),
        FrLy(0, "M88.6,56.8 C88.5,57.8 88.2,60.8 87.7,62.7 C87.1,64.6 86.3,66.5 85.4,68.2 C84.5,70 83.4,71.7 82.2,73.3 C81.1,75 79.8,76.5 78.4,78 C77,79.4 75.6,80.8 74,82.1 C72.5,83.4 70.9,84.6 69.1,85.7 C67.4,86.8 65.6,87.9 63.8,88.7 C61.9,89.6 59.9,90.4 57.9,91 C55.9,91.5 53.8,92 51.7,92.2 C49.6,92.4 47.4,92.4 45.3,92.2 C43.2,92 41,91.6 39,91 C37,90.4 35,89.5 33.1,88.6 C31.2,87.6 29.5,86.4 27.8,85.2 C26.1,83.9 24.6,82.5 23.1,81 C21.7,79.6 20.3,78 19.1,76.3 C17.9,74.7 16.7,73 15.7,71.3 C14.7,69.5 13.8,67.7 13,65.9 C12.2,64 11.5,62.1 10.9,60.1 C10.4,58.2 10,56.2 9.8,54.2 C9.5,52.2 9.5,50.1 9.6,48.1 C9.8,46.1 10.1,44 10.7,42.1 C11.3,40.2 12.7,37.5 13.1,36.6 C13.6,35.7 13.4,35.7 13.3,36.7 C13.2,37.6 12.6,40.5 12.5,42.5 C12.3,44.4 12.3,46.3 12.5,48.2 C12.6,50.1 12.9,52 13.4,53.8 C13.9,55.6 14.5,57.4 15.2,59 C15.8,60.7 16.7,62.3 17.5,63.9 C18.4,65.5 19.4,66.9 20.4,68.4 C21.4,69.8 22.4,71.2 23.6,72.5 C24.7,73.9 25.9,75.2 27.2,76.4 C28.4,77.6 29.8,78.7 31.2,79.8 C32.6,80.8 34.2,81.8 35.7,82.6 C37.3,83.4 39,84.1 40.7,84.6 C42.4,85.1 44.2,85.5 46,85.7 C47.8,85.9 49.6,85.9 51.4,85.8 C53.2,85.6 55,85.3 56.7,84.9 C58.5,84.5 60.2,83.9 61.8,83.2 C63.4,82.5 65,81.8 66.6,80.9 C68.1,80.1 69.6,79.1 71.1,78.1 C72.5,77.1 73.9,76.1 75.3,74.9 C76.7,73.7 78,72.5 79.3,71.2 C80.5,69.9 81.8,68.5 82.9,66.9 C84,65.4 85,63.8 85.9,62.1 C86.9,60.4 88,57.7 88.4,56.8 C88.9,55.9 88.8,55.8 88.6,56.8Z", FrFill(Color(0xFFDDEBFF), Color(0xFF6E9BEA), 10f, 10f, 90f, 90f), null, 0f, 1f, 50f, 50f, arrayOf(), floatArrayOf()),
        FrLy(0, "M12.3,32.4 C12.6,31.7 13.7,29.5 14.5,28.2 C15.3,26.8 16.3,25.5 17.3,24.3 C18.3,23 19.3,21.8 20.4,20.6 C21.5,19.4 22.6,18.3 23.8,17.2 C24.9,16 26.1,14.9 27.4,13.9 C28.7,12.9 30,11.9 31.4,11 C32.8,10.1 34.3,9.3 35.9,8.6 C37.4,7.9 39,7.4 40.6,6.9 C42.3,6.5 44,6.3 45.6,6.1 C47.3,6 49,6.1 50.7,6.2 C52.4,6.4 54,6.7 55.6,7.1 C57.3,7.5 58.9,8 60.4,8.6 C61.9,9.2 63.4,9.8 64.9,10.5 C66.4,11.2 67.8,12 69.2,12.8 C70.6,13.6 72,14.4 73.3,15.3 C74.7,16.1 76,17 77.3,18 C78.5,19 79.8,20.1 80.9,21.2 C82.1,22.3 83.2,23.6 84.2,24.8 C85.1,26.1 86,27.5 86.8,29 C87.5,30.4 88.1,31.9 88.6,33.5 C89.1,35 89.4,36.6 89.6,38.2 C89.7,39.8 89.6,42.2 89.5,43 C89.5,43.8 89.5,43.8 89.3,43.1 C89.1,42.3 88.6,40.1 88.2,38.6 C87.7,37.2 87.2,35.7 86.6,34.3 C86,32.9 85.2,31.6 84.3,30.4 C83.5,29.1 82.5,27.9 81.5,26.8 C80.5,25.7 79.3,24.7 78.2,23.8 C77,22.8 75.8,22 74.6,21.2 C73.3,20.4 72.1,19.7 70.8,18.9 C69.6,18.2 68.3,17.6 67,16.9 C65.8,16.3 64.5,15.7 63.2,15.1 C61.9,14.5 60.5,13.9 59.2,13.4 C57.8,12.9 56.4,12.4 55,12.1 C53.6,11.7 52.1,11.4 50.6,11.2 C49.1,11 47.6,10.9 46.1,11 C44.6,11 43.1,11.2 41.6,11.5 C40.2,11.8 38.7,12.3 37.3,12.8 C35.9,13.4 34.5,14 33.2,14.7 C31.9,15.5 30.6,16.3 29.4,17.1 C28.2,17.9 27,18.8 25.8,19.8 C24.7,20.7 23.5,21.6 22.4,22.6 C21.3,23.6 20.1,24.6 19,25.6 C17.9,26.7 16.8,27.8 15.7,28.9 C14.6,30.1 13,31.9 12.5,32.5 C11.9,33.1 11.9,33.1 12.3,32.4Z", FrFill(Color(0xFF7FA8F0)), null, 0f, 1f, 50f, 50f, arrayOf(), floatArrayOf()),
        FrLy(0, "M37.5,15.6 C37.8,15.4 38.8,14.6 39.5,14.3 C40.2,13.9 41,13.7 41.8,13.5 C42.5,13.3 43.3,13.1 44.1,13 C44.9,12.9 45.7,12.9 46.5,12.9 C47.2,12.8 48,12.8 48.8,12.8 C49.6,12.8 50.4,12.8 51.2,12.9 C52,12.9 52.8,12.9 53.5,12.9 C54.3,12.9 55.1,12.9 55.9,12.9 C56.7,12.9 57.6,12.9 58.4,13 C59.2,13 60,13.1 60.8,13.2 C61.6,13.3 62.4,13.5 63.2,13.7 C64,13.9 64.8,14.2 65.5,14.6 C66.3,14.9 67,15.3 67.7,15.7 C68.4,16.2 69,16.7 69.6,17.2 C70.3,17.7 70.9,18.3 71.4,18.9 C72,19.4 72.5,20.1 73.1,20.6 C73.6,21.2 74.2,21.8 74.7,22.4 C75.2,23 75.7,23.6 76.2,24.2 C76.8,24.8 77.3,25.3 77.8,25.9 C78.3,26.5 78.8,27.1 79.3,27.7 C79.8,28.3 80.3,28.9 80.7,29.6 C81.1,30.3 81.6,31.3 81.7,31.7 C81.8,32.1 81.9,32 81.5,31.8 C81.2,31.6 80.3,30.8 79.7,30.3 C79.1,29.8 78.5,29.3 77.8,28.8 C77.2,28.3 76.6,27.9 76,27.5 C75.4,27 74.8,26.6 74.2,26.1 C73.7,25.7 73.1,25.2 72.6,24.8 C72,24.3 71.5,23.9 70.9,23.4 C70.4,22.9 69.9,22.4 69.3,22 C68.7,21.5 68.2,21 67.6,20.6 C67,20.2 66.4,19.7 65.8,19.4 C65.2,19 64.5,18.7 63.8,18.4 C63.2,18.1 62.5,17.9 61.8,17.7 C61.1,17.5 60.3,17.3 59.6,17.2 C58.9,17.1 58.2,17 57.5,17 C56.7,16.9 56,16.8 55.3,16.8 C54.6,16.7 53.9,16.7 53.2,16.6 C52.5,16.5 51.8,16.4 51.1,16.3 C50.4,16.2 49.6,16.1 48.9,16 C48.2,15.9 47.5,15.7 46.7,15.6 C46,15.5 45.2,15.4 44.5,15.4 C43.7,15.3 42.9,15.3 42.2,15.3 C41.4,15.3 40.6,15.4 39.9,15.5 C39.1,15.6 37.9,15.8 37.5,15.8 C37.2,15.8 37.2,15.9 37.5,15.6Z", FrFill(Color(0xFF3F6ED0)), null, 0f, 0.8f, 50f, 50f, arrayOf(), floatArrayOf()),
        FrLy(0, "M83.4,62.1 C83.2,62.7 82.7,64.5 82.3,65.7 C81.8,66.8 81.3,67.9 80.7,69 C80.1,70.1 79.4,71.2 78.7,72.2 C78,73.2 77.2,74.2 76.4,75.1 C75.5,76.1 74.6,77 73.7,77.8 C72.8,78.6 71.8,79.4 70.8,80.2 C69.8,80.9 68.7,81.6 67.6,82.2 C66.5,82.9 65.4,83.4 64.2,84 C63.1,84.5 61.9,84.9 60.7,85.3 C59.5,85.7 58.2,86 57,86.2 C55.7,86.5 54.5,86.6 53.2,86.8 C52,86.9 50.7,86.9 49.4,86.9 C48.1,86.9 46.9,86.8 45.6,86.6 C44.4,86.4 43.1,86.2 41.9,85.9 C40.7,85.6 39.4,85.2 38.3,84.8 C37.1,84.4 35.9,83.9 34.8,83.3 C33.6,82.8 32.5,82.2 31.5,81.5 C30.4,80.8 29.4,80.1 28.4,79.3 C27.4,78.5 26.5,77.7 25.6,76.8 C24.7,76 23.9,75 23.1,74.1 C22.3,73.1 21.6,72.1 21,71 C20.3,70 19.5,68.3 19.3,67.8 C19,67.2 19,67.2 19.4,67.6 C19.8,68.1 20.9,69.6 21.7,70.5 C22.5,71.4 23.3,72.3 24.1,73.2 C25,74 25.8,74.8 26.8,75.6 C27.7,76.3 28.6,77 29.6,77.7 C30.6,78.4 31.6,79 32.6,79.5 C33.7,80.1 34.7,80.6 35.8,81.1 C36.9,81.5 38,81.9 39.1,82.3 C40.2,82.6 41.4,82.9 42.5,83.2 C43.7,83.4 44.8,83.6 46,83.7 C47.1,83.8 48.3,83.9 49.5,83.9 C50.6,83.9 51.8,83.9 53,83.8 C54.1,83.7 55.3,83.5 56.4,83.3 C57.6,83.1 58.7,82.8 59.8,82.5 C60.9,82.2 62,81.8 63.1,81.4 C64.2,80.9 65.3,80.4 66.3,79.9 C67.4,79.4 68.4,78.8 69.4,78.1 C70.3,77.5 71.3,76.8 72.2,76.1 C73.1,75.3 74,74.6 74.9,73.7 C75.7,72.9 76.6,72 77.3,71.1 C78.1,70.2 78.8,69.3 79.5,68.3 C80.2,67.3 80.8,66.3 81.4,65.3 C82,64.2 82.8,62.6 83.2,62.1 C83.5,61.6 83.5,61.5 83.4,62.1Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.9f, 50f, 50f, arrayOf(), floatArrayOf()),
        FrLy(0, "M45,14.5 C45.4,14.4 46.7,14.1 47.5,13.9 C48.4,13.8 49.3,13.7 50.1,13.6 C51,13.6 51.9,13.5 52.7,13.5 C53.6,13.6 54.5,13.6 55.3,13.7 C56.2,13.8 57.1,13.9 57.9,14 C58.8,14.2 59.7,14.4 60.5,14.6 C61.4,14.8 62.2,15.1 63.1,15.3 C63.9,15.6 64.7,15.9 65.5,16.3 C66.3,16.6 67.1,17 67.9,17.4 C68.7,17.9 69.5,18.3 70.2,18.8 C71,19.3 71.7,19.8 72.4,20.3 C73.1,20.8 73.8,21.4 74.4,22 C75.1,22.6 75.7,23.2 76.4,23.8 C77,24.4 77.6,25.1 78.1,25.8 C78.7,26.5 79.2,27.2 79.7,27.9 C80.2,28.6 80.7,29.4 81.1,30.1 C81.6,30.9 82,31.7 82.4,32.4 C82.8,33.2 83.1,34 83.4,34.9 C83.8,35.7 84,36.5 84.3,37.3 C84.5,38.2 84.8,39 84.9,39.9 C85.1,40.7 85.3,41.6 85.4,42.4 C85.4,43.3 85.5,44.6 85.5,45 C85.4,45.5 85.4,45.4 85.3,45 C85.1,44.6 84.7,43.4 84.5,42.6 C84.2,41.8 83.9,41 83.6,40.2 C83.3,39.5 83,38.7 82.7,37.9 C82.3,37.2 82,36.4 81.6,35.7 C81.2,35 80.8,34.2 80.4,33.5 C80,32.8 79.5,32.1 79,31.5 C78.6,30.8 78.1,30.1 77.6,29.5 C77.1,28.9 76.5,28.2 76,27.6 C75.4,27 74.9,26.4 74.3,25.9 C73.7,25.3 73.1,24.7 72.5,24.2 C71.9,23.7 71.2,23.2 70.6,22.7 C69.9,22.2 69.3,21.7 68.6,21.3 C67.9,20.8 67.2,20.4 66.5,20 C65.8,19.6 65.1,19.2 64.3,18.9 C63.6,18.5 62.9,18.2 62.1,17.8 C61.4,17.5 60.6,17.2 59.8,17 C59,16.7 58.2,16.5 57.5,16.3 C56.7,16 55.9,15.8 55,15.7 C54.2,15.5 53.4,15.4 52.6,15.3 C51.8,15.1 50.9,15 50.1,15 C49.3,14.9 48.4,14.9 47.6,14.8 C46.8,14.8 45.5,14.8 45,14.7 C44.6,14.7 44.6,14.7 45,14.5Z", FrFill(Color(0xFFF2F7FF)), null, 0f, 0.85f, 50f, 50f, arrayOf(), floatArrayOf()),
        FrLy(0, "M86.7,71.2 C86.5,71.6 85.9,72.8 85.4,73.5 C84.9,74.3 84.3,75 83.8,75.7 C83.2,76.4 82.6,77.1 82,77.7 C81.4,78.4 80.8,79 80.1,79.7 C79.5,80.3 78.9,80.9 78.3,81.6 C77.6,82.2 77,82.9 76.3,83.5 C75.7,84.1 75,84.7 74.3,85.3 C73.6,86 73,86.6 72.2,87.1 C71.5,87.7 70.7,88.2 70,88.7 C69.2,89.2 68.4,89.6 67.5,90 C66.7,90.4 65.8,90.7 64.9,91 C64.1,91.3 63.1,91.5 62.2,91.7 C61.3,91.9 60.4,92 59.5,92.1 C58.6,92.2 57.7,92.3 56.8,92.3 C55.9,92.4 55,92.4 54,92.4 C53.1,92.4 52.2,92.4 51.3,92.5 C50.4,92.5 49.6,92.5 48.7,92.5 C47.8,92.5 46.9,92.5 46,92.4 C45,92.4 44.1,92.3 43.2,92.2 C42.3,92.1 41.4,92 40.6,91.8 C39.7,91.6 38.8,91.3 38,91 C37.1,90.7 35.9,90 35.5,89.8 C35.1,89.6 35.1,89.6 35.6,89.6 C36,89.7 37.3,90 38.2,90.2 C39.1,90.3 40,90.4 40.8,90.5 C41.7,90.6 42.6,90.6 43.5,90.6 C44.4,90.6 45.3,90.6 46.1,90.5 C47,90.5 47.9,90.4 48.7,90.3 C49.6,90.3 50.4,90.2 51.3,90.1 C52.1,90 53,90 53.8,89.9 C54.7,89.8 55.5,89.8 56.4,89.7 C57.2,89.6 58.1,89.6 58.9,89.4 C59.8,89.3 60.6,89.2 61.5,89 C62.3,88.9 63.1,88.7 64,88.4 C64.8,88.1 65.6,87.8 66.4,87.5 C67.2,87.1 68,86.7 68.7,86.3 C69.4,85.8 70.2,85.4 70.9,84.9 C71.6,84.4 72.2,83.8 72.9,83.3 C73.6,82.7 74.2,82.2 74.9,81.6 C75.5,81.1 76.2,80.5 76.8,80 C77.5,79.4 78.1,78.9 78.8,78.3 C79.5,77.8 80.1,77.2 80.8,76.7 C81.4,76.1 82.1,75.5 82.8,74.9 C83.4,74.3 84,73.7 84.7,73.1 C85.3,72.4 86.2,71.4 86.5,71.1 C86.8,70.8 86.9,70.8 86.7,71.2Z", FrFill(Color(0xFF9CC0F7)), null, 0f, 0.9f, 50f, 50f, arrayOf(), floatArrayOf()),
        FrLy(0, "M56.6,12.5 C56.9,12.6 57.6,12.7 58.2,12.8 C58.7,12.9 59.2,13 59.7,13.1 C60.2,13.2 60.7,13.3 61.2,13.5 C61.7,13.6 62.2,13.7 62.7,13.9 C63.2,14 63.7,14.2 64.2,14.4 C64.7,14.6 65.2,14.7 65.7,14.9 C66.2,15.1 66.7,15.3 67.2,15.5 C67.6,15.8 68.1,16 68.6,16.2 C69.1,16.5 69.5,16.7 70,16.9 C70.5,17.2 70.9,17.5 71.4,17.7 C71.8,18 72.3,18.3 72.7,18.6 C73.2,18.9 73.6,19.2 74,19.5 C74.5,19.8 74.9,20.1 75.3,20.4 C75.7,20.8 76.2,21.1 76.6,21.5 C77,21.8 77.4,22.2 77.8,22.5 C78.2,22.9 78.5,23.3 78.9,23.6 C79.3,24 79.7,24.4 80,24.8 C80.4,25.2 80.8,25.6 81.1,26 C81.5,26.4 81.8,26.8 82.1,27.3 C82.5,27.7 82.8,28.1 83.1,28.6 C83.4,29 83.7,29.4 84,29.9 C84.3,30.3 84.6,30.8 84.9,31.3 C85.2,31.7 85.4,32.2 85.7,32.7 C86,33.2 86.2,33.6 86.4,34.1 C86.7,34.6 86.9,35.1 87.1,35.6 C87.4,36.1 87.6,36.6 87.8,37.1 C88,37.6 88.2,38.1 88.3,38.7 C88.5,39.2 88.7,39.7 88.9,40.2 C89,40.8 89.2,41.3 89.3,41.8 C89.4,42.3 89.6,42.9 89.7,43.4 C89.8,44 89.9,44.5 90,45 C90,45.6 90.1,46.2 90,46.7 C90,47.3 90.1,47.8 89.7,48.4 C89.4,48.9 88.3,49.7 88.1,50 C87.8,50.3 88.3,50.2 87.9,50 C87.6,49.8 86.6,49 86.2,48.5 C85.8,48 85.8,47.5 85.7,47.1 C85.6,46.6 85.5,46.1 85.4,45.6 C85.4,45.1 85.3,44.6 85.3,44.2 C85.2,43.7 85.2,43.2 85.1,42.7 C85,42.2 84.9,41.7 84.8,41.2 C84.8,40.8 84.6,40.3 84.5,39.8 C84.4,39.3 84.3,38.8 84.2,38.4 C84,37.9 83.9,37.4 83.7,36.9 C83.6,36.5 83.4,36 83.2,35.5 C83.1,35.1 82.9,34.6 82.7,34.1 C82.5,33.7 82.3,33.2 82.1,32.8 C81.9,32.3 81.6,31.9 81.4,31.4 C81.2,31 80.9,30.6 80.7,30.1 C80.4,29.7 80.2,29.3 79.9,28.8 C79.6,28.4 79.4,28 79.1,27.6 C78.8,27.2 78.5,26.8 78.2,26.4 C77.9,26 77.6,25.6 77.2,25.2 C76.9,24.8 76.6,24.4 76.2,24 C75.9,23.6 75.6,23.3 75.2,22.9 C74.9,22.5 74.5,22.2 74.1,21.8 C73.8,21.5 73.4,21.1 73,20.8 C72.6,20.5 72.2,20.2 71.8,19.8 C71.4,19.5 71,19.2 70.6,18.9 C70.2,18.6 69.8,18.3 69.3,18 C68.9,17.7 68.5,17.5 68.1,17.2 C67.6,16.9 67.2,16.7 66.7,16.4 C66.3,16.2 65.8,15.9 65.4,15.7 C64.9,15.5 64.4,15.2 64,15 C63.5,14.8 63,14.6 62.5,14.4 C62.1,14.2 61.6,14.1 61.1,13.9 C60.6,13.7 60.1,13.6 59.6,13.4 C59.1,13.2 58.6,13.1 58.1,13 C57.6,12.9 56.8,12.7 56.6,12.6 C56.3,12.6 56.3,12.5 56.6,12.5Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.5f, 50f, 50f, arrayOf(FrAn(4, 0f, 0f, 2f, 0.5f)), floatArrayOf()),
        FrLy(0, "M17.3,29.5 C17.2,29.1 17.2,28 17.2,27.2 C17.2,26.5 17.3,25.7 17.4,25 C17.5,24.3 17.7,23.6 17.9,22.9 C18.1,22.2 18.4,21.5 18.7,20.9 C19,20.2 19.3,19.6 19.7,19 C20,18.4 20.4,17.8 20.9,17.2 C21.3,16.6 21.7,16.1 22.2,15.5 C22.6,14.9 23.1,14.4 23.5,13.8 C24,13.2 24.4,12.6 24.9,12 C25.4,11.5 25.9,10.9 26.4,10.3 C26.9,9.7 27.4,9.1 28,8.6 C28.5,8 29.1,7.5 29.7,7 C30.3,6.5 30.9,6 31.6,5.6 C32.2,5.2 32.9,4.9 33.6,4.5 C34.3,4.2 35.1,4 35.8,3.8 C36.5,3.6 37.3,3.4 38,3.3 C38.8,3.1 39.6,3.1 40.3,3 C41.1,2.9 41.8,2.9 42.6,2.8 C43.4,2.8 44.1,2.7 44.9,2.7 C45.6,2.6 46.4,2.6 47.1,2.5 C47.9,2.5 48.6,2.4 49.4,2.4 C50.2,2.4 51.3,2.4 51.7,2.4 C52,2.5 52,2.4 51.7,2.6 C51.3,2.9 50.1,3.5 49.4,3.9 C48.7,4.4 48,4.8 47.3,5.2 C46.6,5.6 45.9,5.9 45.3,6.3 C44.6,6.7 44,7 43.3,7.3 C42.7,7.6 42,7.9 41.4,8.3 C40.8,8.6 40.2,8.9 39.5,9.2 C38.9,9.5 38.3,9.8 37.8,10.2 C37.2,10.5 36.6,10.9 36.1,11.3 C35.5,11.7 35,12.1 34.5,12.6 C34,13 33.5,13.5 33,14 C32.5,14.5 32.1,15 31.6,15.5 C31.2,16 30.8,16.5 30.4,16.9 C29.9,17.4 29.5,17.9 29.1,18.3 C28.6,18.8 28.2,19.2 27.8,19.6 C27.3,20 26.8,20.3 26.4,20.7 C25.9,21.1 25.4,21.4 24.9,21.8 C24.4,22.1 23.9,22.5 23.4,22.8 C23,23.2 22.5,23.6 22,24 C21.5,24.4 21.1,24.8 20.7,25.2 C20.2,25.7 19.8,26.1 19.5,26.6 C19.1,27.1 18.8,27.6 18.4,28.1 C18.1,28.6 17.6,29.4 17.4,29.7 C17.2,29.9 17.3,29.9 17.3,29.5Z", FrFill(Color(0xFFDCEAFF), Color(0xFF6E9BEA), 10f, 10f, 60f, 40f), null, 0f, 1f, 17.77f, 29.86f, arrayOf(FrAn(0, 2.5f, 0f, 1f, 0f)), floatArrayOf()),
        FrLy(0, "M22.2,23.2 C22.2,22.9 22.1,22 22.1,21.4 C22.1,20.8 22.2,20.3 22.2,19.7 C22.3,19.2 22.4,18.7 22.5,18.2 C22.6,17.7 22.8,17.2 23,16.8 C23.2,16.3 23.4,15.9 23.6,15.4 C23.8,15 24.1,14.6 24.3,14.2 C24.6,13.8 24.9,13.4 25.1,13 C25.4,12.6 25.7,12.2 25.9,11.7 C26.2,11.3 26.4,10.8 26.7,10.4 C27,9.9 27.2,9.4 27.5,8.9 C27.8,8.5 28,8 28.3,7.5 C28.6,7 28.9,6.5 29.3,6.1 C29.6,5.7 30,5.2 30.3,4.9 C30.7,4.5 31.1,4.1 31.5,3.8 C31.9,3.5 32.4,3.2 32.8,3 C33.2,2.7 33.7,2.5 34.2,2.3 C34.6,2.1 35.1,2 35.6,1.8 C36.1,1.7 36.6,1.5 37,1.3 C37.5,1.2 38,1 38.5,0.8 C39,0.6 39.4,0.4 39.9,0.2 C40.4,0 40.9,-0.2 41.4,-0.5 C41.8,-0.7 42.6,-1 42.8,-1.1 C43.1,-1.2 43.1,-1.2 42.8,-0.9 C42.6,-0.6 42,0.1 41.5,0.6 C41.1,1.1 40.7,1.6 40.3,2 C39.9,2.5 39.5,2.9 39.1,3.3 C38.7,3.7 38.3,4.1 37.9,4.4 C37.5,4.8 37.1,5.1 36.7,5.4 C36.3,5.7 35.9,6 35.5,6.4 C35.1,6.7 34.8,7 34.4,7.3 C34,7.7 33.7,8 33.4,8.4 C33,8.8 32.7,9.2 32.4,9.6 C32.1,10.1 31.8,10.5 31.6,10.9 C31.3,11.4 31,11.9 30.8,12.3 C30.5,12.8 30.3,13.2 30.1,13.6 C29.8,14.1 29.6,14.5 29.3,14.9 C29.1,15.2 28.8,15.6 28.6,15.9 C28.3,16.3 28,16.6 27.7,16.9 C27.4,17.1 27.1,17.4 26.8,17.7 C26.5,17.9 26.2,18.2 25.9,18.4 C25.6,18.7 25.3,18.9 25,19.2 C24.7,19.5 24.4,19.8 24.2,20.1 C23.9,20.4 23.7,20.8 23.5,21.1 C23.3,21.5 23.1,21.8 22.9,22.2 C22.7,22.6 22.5,23.2 22.4,23.3 C22.3,23.5 22.3,23.5 22.2,23.2Z", FrFill(Color(0xFFB7D1FA), Color(0xFF4F7FE0), 10f, 10f, 60f, 40f), null, 0f, 1f, 22.67f, 23.6f, arrayOf(FrAn(0, 2.5f, 0f, 1f, 0.3f)), floatArrayOf()),
        FrLy(0, "M13.7,36.8 C13.6,36.5 13.4,35.7 13.3,35.2 C13.2,34.6 13.2,34.1 13.1,33.5 C13.1,33 13.1,32.5 13.2,31.9 C13.2,31.4 13.3,30.9 13.5,30.4 C13.6,29.9 13.8,29.5 13.9,29 C14.1,28.5 14.3,28.1 14.5,27.6 C14.7,27.1 14.9,26.7 15.2,26.2 C15.4,25.8 15.6,25.3 15.8,24.8 C16,24.3 16.2,23.8 16.4,23.3 C16.6,22.8 16.8,22.3 16.9,21.8 C17.1,21.3 17.3,20.8 17.6,20.3 C17.8,19.8 18,19.3 18.3,18.8 C18.5,18.3 18.8,17.8 19.1,17.4 C19.5,16.9 19.8,16.5 20.2,16.1 C20.6,15.8 21,15.4 21.4,15.1 C21.8,14.8 22.3,14.5 22.8,14.2 C23.2,13.9 23.7,13.7 24.2,13.5 C24.7,13.2 25.2,13 25.6,12.7 C26.1,12.5 26.6,12.3 27.1,12 C27.5,11.8 28,11.5 28.4,11.2 C28.9,11 29.3,10.7 29.8,10.4 C30.2,10.1 30.9,9.7 31.2,9.6 C31.4,9.5 31.4,9.5 31.2,9.8 C31.1,10 30.6,10.8 30.2,11.3 C29.9,11.8 29.6,12.3 29.3,12.7 C28.9,13.2 28.6,13.6 28.3,14.1 C27.9,14.5 27.6,14.8 27.3,15.2 C26.9,15.6 26.6,15.9 26.2,16.3 C25.9,16.7 25.5,17 25.1,17.3 C24.8,17.7 24.5,18 24.1,18.4 C23.8,18.8 23.5,19.2 23.2,19.6 C22.9,20 22.7,20.4 22.5,20.9 C22.2,21.3 22,21.8 21.8,22.2 C21.6,22.7 21.4,23.2 21.2,23.7 C21.1,24.1 20.9,24.6 20.7,25 C20.5,25.5 20.4,25.9 20.2,26.3 C20,26.8 19.7,27.2 19.5,27.5 C19.3,27.9 19,28.3 18.7,28.6 C18.4,29 18.1,29.3 17.8,29.7 C17.5,30 17.2,30.4 16.9,30.7 C16.6,31.1 16.3,31.4 16.1,31.8 C15.8,32.2 15.5,32.6 15.3,33 C15.1,33.4 14.9,33.8 14.7,34.2 C14.6,34.7 14.4,35.1 14.3,35.5 C14.2,36 14,36.7 13.9,36.9 C13.8,37.1 13.8,37.1 13.7,36.8Z", FrFill(Color(0xFF8FB5F2), Color(0xFF3F6ED0), 10f, 10f, 60f, 40f), null, 0f, 1f, 14.29f, 37f, arrayOf(FrAn(0, 2.5f, 0f, 1f, 0.6f)), floatArrayOf()),
        FrLy(0, "M33.7,85.4 C32.9,82.7 32.1,84.7 31.4,84.5 C30.7,84.2 30.2,84.1 29.6,84 C29,84 28.5,84.1 28,84.2 C27.5,84.2 27,84.4 26.5,84.4 C26.1,84.3 25.6,84.1 25.3,83.8 C24.9,83.4 24.7,82.8 24.5,82.4 C24.2,81.9 24.2,81.4 24,81 C23.8,80.7 23.6,80.5 23.3,80.5 C23,80.4 22.6,80.6 22.3,80.6 C21.9,80.6 21.4,80.7 21.1,80.6 C20.8,80.6 20.6,80.3 20.5,80 C20.4,79.7 20.6,79.2 20.6,78.9 C20.7,78.5 20.9,78.1 20.8,77.8 C20.8,77.6 20.6,77.4 20.3,77.3 C20,77.1 19.5,77.1 19.1,76.9 C18.6,76.8 18.1,76.6 17.8,76.4 C17.5,76.1 17.3,75.8 17.3,75.5 C17.2,75.1 17.5,74.7 17.5,74.4 C17.6,74 17.8,73.7 17.8,73.4 C17.8,73 17.6,72.7 17.3,72.3 C17.1,71.8 16.6,71.4 16.3,70.9 C16,70.4 15.7,69.8 15.5,69.3 C15.4,68.8 15.4,68.2 15.5,67.7 C15.5,67.2 15.8,66.7 15.9,66.2 C16.1,65.7 16.3,65.2 16.5,64.6 C16.6,64 16.6,63.3 16.7,62.6 C16.8,61.9 16.9,61.1 17,60.3 C17.2,59.5 17.4,58.7 17.7,58 C18,57.2 18.4,56.5 18.8,55.7 C19.2,54.9 19.9,53.5 20,53.1 C20.2,52.6 20.5,52.9 20,52.9 C19.4,53 17.9,53.2 17,53.4 C16.1,53.7 15.2,54.1 14.3,54.4 C13.4,54.7 12.5,55.1 11.7,55.5 C10.8,55.9 9.8,56.3 9,56.7 C8.2,57.2 7.4,57.8 6.7,58.5 C6.1,59.1 5.6,59.9 5.1,60.6 C4.6,61.4 4.3,62.2 3.8,62.9 C3.4,63.7 2.9,64.5 2.4,65.2 C1.8,66 1.1,66.7 0.5,67.5 C0,68.3 -0.7,69.2 -1.1,70 C-1.5,70.9 -1.8,71.9 -1.9,72.8 C-1.9,73.7 -1.7,74.7 -1.5,75.6 C-1.4,76.5 -1,77.4 -0.9,78.3 C-0.7,79.2 -0.6,80.1 -0.6,81.1 C-0.6,82 -0.8,83 -0.8,84.1 C-0.8,85.1 -0.9,86.2 -0.7,87.1 C-0.4,88.1 0,89.1 0.6,89.9 C1.1,90.7 2,91.3 2.8,91.9 C3.6,92.6 4.5,93 5.3,93.7 C6,94.3 6.7,95 7.3,95.7 C8,96.5 8.5,97.4 9.1,98.2 C9.8,99 10.5,99.9 11.3,100.5 C12.1,101.1 13.1,101.6 14.2,101.8 C15.2,102.1 16.4,102 17.5,102 C18.5,102 19.7,101.8 20.7,101.9 C21.8,101.9 22.7,102 23.8,102.1 C24.8,102.3 25.8,102.7 26.8,102.8 C27.9,103 29,103.2 30,103.1 C31.1,103 32.3,102.7 33.3,102.3 C34.3,101.9 36.3,103.5 36.3,100.6 C36.4,97.8 34.5,88.1 33.7,85.4Z", FrFill(Color(0xFFFFFFFF), Color(0xFF98B6EE), 2f, 50f, 38f, 98f), Color(0xFFA9C2F2), 0.5f, 1f, 35f, 93f, arrayOf(FrAn(0, 3.5f, 0f, 1f, 0f), FrAn(1, 0f, 0.5f, 2f, 0.2f)), floatArrayOf()),
        FrLy(0, "M33.4,85.3 C32.9,83.6 32.1,84.7 31.6,84.5 C31,84.3 30.6,84.3 30.1,84.4 C29.6,84.4 29.1,84.7 28.7,84.7 C28.2,84.8 27.8,84.8 27.4,84.5 C27,84.3 26.7,83.7 26.5,83.3 C26.2,82.9 26.1,82.3 25.8,82.1 C25.5,81.8 25.2,81.8 24.9,81.7 C24.5,81.7 24,82 23.6,82 C23.3,81.9 22.9,81.8 22.7,81.6 C22.5,81.3 22.5,80.7 22.5,80.3 C22.5,79.9 22.6,79.4 22.5,79.1 C22.3,78.8 22,78.8 21.7,78.6 C21.3,78.5 20.7,78.6 20.3,78.5 C19.9,78.3 19.6,78.1 19.4,77.8 C19.3,77.5 19.5,77 19.6,76.6 C19.6,76.2 19.9,75.8 19.8,75.5 C19.7,75.2 19.4,75 19,74.7 C18.7,74.4 18,74.2 17.7,73.9 C17.4,73.6 17.1,73.2 17.1,72.8 C17,72.4 17.3,72 17.3,71.7 C17.4,71.3 17.6,70.9 17.6,70.6 C17.6,70.2 17.3,69.8 17.1,69.3 C16.9,68.9 16.5,68.4 16.4,67.9 C16.2,67.4 16.2,66.9 16.2,66.4 C16.2,66 16.5,65.6 16.6,65.1 C16.8,64.7 17,64.3 17.1,63.8 C17.2,63.3 17.2,62.7 17.2,62.2 C17.3,61.6 17.4,61 17.5,60.4 C17.7,59.8 17.9,59.3 18.2,58.8 C18.4,58.2 18.9,57.4 19.1,57.1 C19.2,56.8 19.3,56.8 18.9,56.9 C18.6,57.1 17.7,57.4 17.2,57.7 C16.6,58 16,58.4 15.5,58.7 C14.9,59 14.2,59.3 13.7,59.7 C13.1,60.1 12.5,60.4 12,60.9 C11.6,61.4 11.3,62 11,62.5 C10.6,63.1 10.5,63.7 10.1,64.2 C9.8,64.8 9.4,65.3 9,65.9 C8.6,66.4 7.9,66.9 7.5,67.5 C7.1,68.1 6.7,68.8 6.6,69.4 C6.5,70.1 6.6,70.8 6.7,71.4 C6.7,72.1 7,72.8 7,73.4 C7,74.1 6.8,74.7 6.7,75.4 C6.5,76.1 6,76.9 5.9,77.7 C5.8,78.4 5.7,79.2 5.9,79.8 C6.1,80.5 6.7,81.1 7.2,81.6 C7.6,82.2 8.2,82.7 8.6,83.3 C8.9,83.9 9.1,84.5 9.2,85.3 C9.4,86 9.3,86.9 9.6,87.6 C9.8,88.3 10.2,89.1 10.7,89.6 C11.2,90.1 12.1,90.3 12.8,90.6 C13.5,90.9 14.4,91 15,91.4 C15.7,91.7 16.1,92.3 16.7,92.8 C17.2,93.3 17.6,94.1 18.2,94.6 C18.8,95.1 19.5,95.5 20.3,95.7 C21,95.8 22,95.6 22.8,95.6 C23.6,95.5 24.5,95.2 25.2,95.2 C26,95.2 26.7,95.4 27.5,95.5 C28.3,95.7 29,96.1 29.8,96.1 C30.6,96.2 31.5,96.2 32.3,95.9 C33.1,95.7 34.4,96.5 34.6,94.7 C34.8,92.9 33.9,87 33.4,85.3Z", FrFill(Color(0xFFFFFFFF), Color(0xFFCFDEFB), 2f, 54f, 36f, 92f), null, 0f, 0.95f, 35f, 93f, arrayOf(FrAn(0, 3.5f, 0f, 1f, 0f), FrAn(1, 0f, 0.5f, 2f, 0.2f)), floatArrayOf()),
        FrLy(0, "M30.8,89.7 L27.7,89.1 L25,88.3 L22.7,87.2 L20.8,86 L19.2,84.7 L17.8,83.3 L16.6,81.9 L15.5,80.3 L14.6,78.6 L13.8,76.7 L13.1,74.7 L12.7,72.5 L12.5,70.1 L12.7,67.5 L13.1,64.8 L14.1,61.9 L15.5,58.9 L17.4,55.9 M31.3,97.5 L27.1,98 L23,98 L19.1,97.4 L15.4,96.1 L12.1,94.2 L9.2,91.9 L6.7,89.1 L4.8,85.9 L3.5,82.5 L2.8,78.9 L2.7,75.3 L3.2,71.8 L4.2,68.3 L5.8,65 L7.8,62 L10.3,59.3 L13.2,56.8 L16.4,54.8", null, Color(0xFF86A9EA), 0.45f, 0.85f, 35f, 93f, arrayOf(FrAn(0, 3.5f, 0f, 1f, 0f), FrAn(1, 0f, 0.5f, 2f, 0.2f)), floatArrayOf()),
        FrLy(0, "M20.1,91.1 L18.1,90.1 L16.4,88.9 L14.8,87.6 L13.3,86.1 L12.1,84.5 L11,82.8 L10.2,81 L9.5,79.1 L9,77.1 L8.7,75.1 L8.6,73 L8.8,70.8 L9.1,68.7 L9.7,66.5 L10.5,64.3 L11.6,62.2 L12.9,60.1 L14.5,58", null, Color(0xFFFFFFFF), 0.9f, 0.9f, 35f, 93f, arrayOf(FrAn(0, 3.5f, 0f, 1f, 0f), FrAn(1, 0f, 0.5f, 2f, 0.2f)), floatArrayOf()),
        FrLy(0, "M17.2,87.4 L16.2,86.5 L15.2,85.5 L14.3,84.5 L13.5,83.4 L12.8,82.3 L12.1,81.1 L11.6,79.9 L11.1,78.6 L10.7,77.3 L10.4,76 L10.2,74.6 L10.1,73.1 L10.1,71.7 L10.1,70.2 L10.3,68.7 L10.7,67.1 L11.1,65.6 L11.7,64 M14.1,91.6 L12.6,90.5 L11.3,89.2 L10.1,87.9 L9.1,86.5 L8.1,85 L7.3,83.4 L6.7,81.7 L6.2,80 L5.9,78.3 L5.7,76.6 L5.6,74.8 L5.7,73 L5.9,71.2 L6.3,69.5 L6.9,67.8 L7.5,66.1 L8.3,64.4 L9.3,62.8", null, Color(0xFFB7CDF6), 0.4f, 0.9f, 35f, 93f, arrayOf(FrAn(0, 3.5f, 0f, 1f, 0f), FrAn(1, 0f, 0.5f, 2f, 0.2f)), floatArrayOf()),
        FrLy(0, "M14.4,58 L14.7,57.7 L14.9,57.4 L15.2,57.1 L15.5,56.8 L15.8,56.5 L16.1,56.2 L16.4,55.9 L16.7,55.7 L17,55.4 L17.3,55.1 L17.6,54.8 L17.9,54.6 L18.3,54.3 L18.6,54 L18.9,53.8 L19.3,53.5 L19.6,53.3 L20,53", null, Color(0xFF3F6ED0), 1.1f, 0.9f, 35f, 93f, arrayOf(FrAn(0, 3.5f, 0f, 1f, 0f), FrAn(1, 0f, 0.5f, 2f, 0.2f)), floatArrayOf()),
        FrLy(3, "", FrFill(Color(0xFF9CC3FF)), null, 0f, 0.22f, 50f, 50f, arrayOf(FrAn(7, 0.8f, 0f, 2f, 0.4f)), floatArrayOf(78f, 25f, 19f)),
        FrLy(0, "M81.17,43.89 C81.81,46.74 81.97,50.54 81.25,54.84 L82.56,54.09 C82.95,50.61 83.06,46.97 82.59,43.71Z", FrFill(Color(0xFF6A94E8)), null, 0f, 1f, 87.1f, 39.7f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.55f), FrAn(1, 0.3f, 0f, 2f, 0.1f)), floatArrayOf()),
        FrLy(0, "M84.11,40.02 C84.22,44.38 84.39,50.01 84.3,57.3 C85.18,56.8 86.27,57.3 87.2,58.06 C87.35,51.9 87.37,45.58 86.61,40.34Z", FrFill(Color(0xFFA6C4F8), Color(0xFF3A66CC), 62.6f, 9.6f, 93.4f, 40.4f), Color(0xFF14204F), 0.5f, 1f, 87.1f, 39.7f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.55f), FrAn(1, 0.3f, 0f, 2f, 0.1f)), floatArrayOf()),
        FrLy(0, "M85.12,41.64 C85.19,46.55 85.32,50.77 85.56,55.42", null, Color(0xFFD6E5FC), 0.7f, 0.8f, 87.1f, 39.7f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.55f), FrAn(1, 0.3f, 0f, 2f, 0.1f)), floatArrayOf()),
        FrLy(0, "M86.3,40.74 C87.39,43.2 88.66,45.11 88.99,46.4", null, Color(0xFF3A66CC), 1f, 1f, 87.1f, 39.7f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.55f), FrAn(1, 0.3f, 0f, 2f, 0.1f)), floatArrayOf()),
        FrLy(0, "M88.02,48.3 C90.26,50.42 93.49,54.29 94.58,58.86 C91.85,57.69 89.81,56.84 87.86,54.6 C87.03,52.44 87.32,50.21 88.02,48.3Z", FrFill(Color(0xFFB5CEF8), Color(0xFF3459C0), 62.6f, 9.6f, 93.4f, 40.4f), Color(0xFF14204F), 0.4f, 1f, 87.1f, 39.7f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.55f), FrAn(1, 0.3f, 0f, 2f, 0.1f)), floatArrayOf()),
        FrLy(0, "M88.49,49.59 C90.14,52.09 92.04,55.03 92.86,57.34 M89.07,49.35 C90.61,51.42 92.39,54.07 93.45,56.96", null, Color(0xFFE1ECFD), 0.45f, 0.8f, 87.1f, 39.7f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.55f), FrAn(1, 0.3f, 0f, 2f, 0.1f)), floatArrayOf()),
        FrLy(0, "M87.73,46.45 C88.75,45.82 89.97,46.47 89.89,47.58 C89.68,48.69 88.39,49.02 87.74,48.28 C87.22,47.68 87.28,46.84 87.73,46.45Z", FrFill(Color(0xFFE4EEFD), Color(0xFF7FA3EC), 62.6f, 9.6f, 93.4f, 40.4f), Color(0xFF14204F), 0.4f, 1f, 87.1f, 39.7f, arrayOf(FrAn(0, 7f, 0f, 1f, 0.55f), FrAn(1, 0.3f, 0f, 2f, 0.1f)), floatArrayOf()),
        FrLy(0, "M83.82,38.04 C81.83,36.49 77.91,36.36 76.47,38.79 C77.69,41.54 81.08,43.18 84.08,40.44Z", FrFill(Color(0xFFA9C6F9), Color(0xFF3F6FD0), 62.6f, 9.6f, 93.4f, 40.4f), Color(0xFF14204F), 0.55f, 1f, 86.05f, 38.86f, arrayOf(FrAn(0, 2.5f, 0f, 1f, 0.3f)), floatArrayOf()),
        FrLy(0, "M82.79,38.81 C80.73,38.1 78.61,38.38 77.84,39.3 C79.02,40.51 81.22,41.22 83.26,40.1Z", FrFill(Color(0xFF4F7BDC)), null, 0f, 0.9f, 86.05f, 38.86f, arrayOf(FrAn(0, 2.5f, 0f, 1f, 0.3f)), floatArrayOf()),
        FrLy(0, "M86.49,38.08 C89.02,36.02 93.25,35.75 94.5,37.94 C93.47,40.54 90.71,41.89 86.44,40.75Z", FrFill(Color(0xFFA9C6F9), Color(0xFF3F6FD0), 62.6f, 9.6f, 93.4f, 40.4f), Color(0xFF14204F), 0.55f, 1f, 86.05f, 38.86f, arrayOf(FrAn(0, 2.5f, 0f, 1f, 0.3f)), floatArrayOf()),
        FrLy(0, "M87.87,38.32 C89.76,37.47 92.13,37.64 92.93,38.25 C91.72,39.57 89.71,40.13 87.49,39.84Z", FrFill(Color(0xFF4F7BDC)), null, 0f, 0.9f, 86.05f, 38.86f, arrayOf(FrAn(0, 2.5f, 0f, 1f, 0.3f)), floatArrayOf()),
        FrLy(0, "M84.12,37.78 C85.15,37.15 86.4,37.38 86.75,38.38 C86.94,39.66 86.01,40.86 85.03,40.93 C83.93,40.57 83.47,39.14 84.12,37.78Z", FrFill(Color(0xFFCFE0FC), Color(0xFF6F98EC), 62.6f, 9.6f, 93.4f, 40.4f), Color(0xFF14204F), 0.5f, 1f, 86.05f, 38.86f, arrayOf(FrAn(0, 2.5f, 0f, 1f, 0.3f)), floatArrayOf()),
        FrLy(0, "M67.05,5.99 C66.32,9.45 65.46,13.6 65.59,17.82 C65.56,20.27 65.71,22.18 66.15,23.82 L64.73,24.07 C66.07,25.01 67.24,26.35 68.14,27.54 C69.22,30.14 71.8,33.34 75.52,35.35 C78.58,36.83 82.05,37.35 84.77,36.56 C85.78,36.21 86.56,35.07 87.32,34.21 L86.81,33.48 C86.36,31.9 86.23,29.79 86.37,27.69 C86.71,24.91 86.39,21.38 84.89,18.82 C84.83,15.65 84.19,11.75 82.35,9.02 C81.1,10.83 79.53,13.18 78.67,15.36 C76.93,15.24 74.79,15.65 73.34,16.39 C71.8,13.34 68.6,8.91 67.05,5.99Z", FrFill(Color(0xFFFFFFFF), Color(0xFFD3E1F8), 62.6f, 9.6f, 93.4f, 40.4f), Color(0xFF14204F), 0.75f, 1f, 78f, 32.7f, arrayOf(FrAn(0, 2.2f, 0f, 1f, 0.1f), FrAn(1, 0f, 0.7f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M86.32,28.39 C86.13,31.18 86.57,32.97 87.32,34.21 C85.78,36.21 81.36,37.16 75.87,35.38 C71.79,33.55 69.22,30.14 68.14,27.54 C71.22,31.68 76.67,34.03 81.6,33.67 C84.58,33.32 85.84,31.3 86.32,28.39Z", FrFill(Color(0xFFB9CEF2)), null, 0f, 0.75f, 78f, 32.7f, arrayOf(FrAn(0, 2.2f, 0f, 1f, 0.1f), FrAn(1, 0f, 0.7f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M65.59,17.82 C65.67,20.63 66.23,22.77 67.36,24.68 C66.06,23.18 65.67,20.63 66.15,17.86Z", FrFill(Color(0xFFC3D5F4)), null, 0f, 0.9f, 78f, 32.7f, arrayOf(FrAn(0, 2.2f, 0f, 1f, 0.1f), FrAn(1, 0f, 0.7f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M68.67,9.96 C70.45,12.54 72.7,15.51 73.21,17.23 C70.75,18.32 68.54,19.85 67.42,21.73 C67.27,17.93 67.7,13.75 68.67,9.96Z", FrFill(Color(0xFF6F9BEF), Color(0xFF2F55C4), 62.6f, 9.6f, 93.4f, 40.4f), null, 0f, 1f, 78f, 32.7f, arrayOf(FrAn(0, 2.2f, 0f, 1f, 0.1f), FrAn(1, 0f, 0.7f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M68.91,12.44 C70.3,14.64 71.99,16.58 72.62,17.61 C70.73,18.6 68.96,19.88 68.02,21.21 C67.97,17.98 68.3,15.2 68.91,12.44Z", FrFill(Color(0xFF2C4FBA)), null, 0f, 0.55f, 78f, 32.7f, arrayOf(FrAn(0, 2.2f, 0f, 1f, 0.1f), FrAn(1, 0f, 0.7f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M81.72,11.93 C83,13.77 83.94,16.29 84.22,18.28 C82.78,16.91 81.13,15.39 79.99,14.61 C80.62,13.61 81.17,12.73 81.72,11.93Z", FrFill(Color(0xFF6F9BEF), Color(0xFF2F55C4), 62.6f, 9.6f, 93.4f, 40.4f), null, 0f, 1f, 78f, 32.7f, arrayOf(FrAn(0, 2.2f, 0f, 1f, 0.1f), FrAn(1, 0f, 0.7f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M78.67,17.47 C80.21,19.54 81.78,23.16 82.27,26.14 C80.71,24.35 78.98,21 78.67,17.47Z", FrFill(Color(0xFF6F9BEF), Color(0xFF2F55C4), 62.6f, 9.6f, 93.4f, 40.4f), null, 0f, 1f, 78f, 32.7f, arrayOf(FrAn(0, 2.2f, 0f, 1f, 0.1f), FrAn(1, 0f, 0.7f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M74.9,21.13 C76.93,22.26 79.12,24.03 80.17,26.13 C77.84,25.27 75.98,23.74 74.9,21.13Z", FrFill(Color(0xFF4F7FE0)), null, 0f, 1f, 78f, 32.7f, arrayOf(FrAn(0, 2.2f, 0f, 1f, 0.1f), FrAn(1, 0f, 0.7f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M84.27,21.65 C84.94,23.03 84.99,24.44 84.48,25.66 C83.78,24.56 83.69,22.94 84.27,21.65Z", FrFill(Color(0xFF4F7FE0)), null, 0f, 1f, 78f, 32.7f, arrayOf(FrAn(0, 2.2f, 0f, 1f, 0.1f), FrAn(1, 0f, 0.7f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M71.88,24.22 C74.66,24.63 78.18,26.42 80.92,29.41 C78.67,29.4 75.38,28.33 73.41,26.36 C72.62,25.61 72.11,25.01 71.88,24.22Z", FrFill(Color(0xFF4F7FE0), Color(0xFF1F3E9F), 62.6f, 9.6f, 93.4f, 40.4f), null, 0f, 1f, 78f, 32.7f, arrayOf(FrAn(0, 2.2f, 0f, 1f, 0.1f), FrAn(1, 0f, 0.7f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M72.8,25.06 C75.43,25.66 78.26,27.26 80.11,28.94 C77.78,28.21 75.19,27.05 72.8,25.06Z", FrFill(Color(0xFF17307F)), null, 0f, 0.6f, 78f, 32.7f, arrayOf(FrAn(0, 2.2f, 0f, 1f, 0.1f), FrAn(1, 0f, 0.7f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M71.88,24.22 C74.66,24.63 78.18,26.42 80.92,29.41", null, Color(0xFF14204F), 0.6f, 0.9f, 78f, 32.7f, arrayOf(FrAn(0, 2.2f, 0f, 1f, 0.1f), FrAn(1, 0f, 0.7f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M85.49,26.23 C86.27,27.12 86.3,28.67 85.38,29.87 C85.18,28.73 85.14,27.32 85.49,26.23Z", FrFill(Color(0xFF2F55C4)), null, 0f, 1f, 78f, 32.7f, arrayOf(FrAn(0, 2.2f, 0f, 1f, 0.1f), FrAn(1, 0f, 0.7f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M71.46,28.19 C73.84,29.34 76.2,30.63 78.05,32.3 C75.56,31.85 73.12,30.55 71.46,28.19Z", FrFill(Color(0xFF5F8BE8)), null, 0f, 1f, 78f, 32.7f, arrayOf(FrAn(0, 2.2f, 0f, 1f, 0.1f), FrAn(1, 0f, 0.7f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M84.53,34.02 C85.68,33.54 86.81,33.48 87.48,33.94 C87.01,34.61 85.98,35.38 85.26,35.61 C84.88,35.02 84.64,34.45 84.53,34.02Z", FrFill(Color(0xFF1B3590)), null, 0f, 1f, 78f, 32.7f, arrayOf(FrAn(0, 2.2f, 0f, 1f, 0.1f), FrAn(1, 0f, 0.7f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M74.5,18.86 C76.63,18.45 79.99,18.68 83.2,20.87", null, Color(0xFFFFFFFF), 0.8f, 0.7f, 78f, 32.7f, arrayOf(FrAn(0, 2.2f, 0f, 1f, 0.1f), FrAn(1, 0f, 0.7f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M34,90 C30.5,88.4 29.8,84.6 32.6,83.6 L34,84.6 L35.4,83.6 C38.2,84.6 37.5,88.4 34,90Z", FrFill(Color(0xFF8FB1F0), Color(0xFFFFFFFF), 34f, 90f, 34f, 83.6f), Color(0xFF8FB1F0), 0.3f, 1f, 34f, 90f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.1f)), floatArrayOf()),
        FrLy(0, "M34,90 C34.4,86.2 37.9,84.3 39.7,86.7 L39.1,88.3 L40.5,89.4 C40.5,92.3 36.6,92.9 34,90Z", FrFill(Color(0xFF8FB1F0), Color(0xFFFFFFFF), 34f, 90f, 40.09f, 88.02f), Color(0xFF8FB1F0), 0.3f, 1f, 34f, 90f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.1f)), floatArrayOf()),
        FrLy(0, "M34,90 C37.8,89.2 40.6,91.9 38.9,94.4 L37.2,94.3 L36.6,96 C33.8,96.9 32.1,93.4 34,90Z", FrFill(Color(0xFF8FB1F0), Color(0xFFFFFFFF), 34f, 90f, 37.76f, 95.18f), Color(0xFF8FB1F0), 0.3f, 1f, 34f, 90f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.1f)), floatArrayOf()),
        FrLy(0, "M34,90 C35.9,93.4 34.2,96.9 31.4,96 L30.8,94.3 L29.1,94.4 C27.4,91.9 30.2,89.2 34,90Z", FrFill(Color(0xFF8FB1F0), Color(0xFFFFFFFF), 34f, 90f, 30.24f, 95.18f), Color(0xFF8FB1F0), 0.3f, 1f, 34f, 90f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.1f)), floatArrayOf()),
        FrLy(0, "M34,90 C31.4,92.9 27.5,92.3 27.5,89.4 L28.9,88.3 L28.3,86.7 C30.1,84.3 33.6,86.2 34,90Z", FrFill(Color(0xFF8FB1F0), Color(0xFFFFFFFF), 34f, 90f, 27.91f, 88.02f), Color(0xFF8FB1F0), 0.3f, 1f, 34f, 90f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.1f)), floatArrayOf()),
        FrLy(0, "M34,89.2 C33.6,87.8 33.7,86.5 34,85.5 C34.3,86.5 34.4,87.8 34,89.2Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 34f, 90f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.1f)), floatArrayOf()),
        FrLy(0, "M34.7,89.8 C36,88.9 37.2,88.6 38.3,88.6 C37.4,89.2 36.2,89.7 34.7,89.8Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 34f, 90f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.1f)), floatArrayOf()),
        FrLy(0, "M34.5,90.6 C35.6,91.6 36.3,92.7 36.6,93.6 C35.8,93 35,92 34.5,90.6Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 34f, 90f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.1f)), floatArrayOf()),
        FrLy(0, "M33.5,90.6 C33,92 32.2,93 31.4,93.6 C31.7,92.7 32.4,91.6 33.5,90.6Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 34f, 90f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.1f)), floatArrayOf()),
        FrLy(0, "M33.3,89.8 C31.8,89.7 30.6,89.2 29.7,88.6 C30.8,88.6 32,88.9 33.3,89.8Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 34f, 90f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.1f)), floatArrayOf()),
        FrLy(0, "M34,90 L35.6,87.8 M34,90 L36.6,90.8 M34,90 L34,92.7 M34,90 L31.4,90.8 M34,90 L32.4,87.8", null, Color(0xFF8FB1F0), 0.35f, 0.9f, 34f, 90f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.1f)), floatArrayOf()),
        FrLy(4, "", FrFill(Color(0xFF6C8FE0)), null, 0f, 1f, 34f, 90f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.1f)), floatArrayOf(35.58f, 87.83f, 0.48f)),
        FrLy(4, "", FrFill(Color(0xFF6C8FE0)), null, 0f, 1f, 34f, 90f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.1f)), floatArrayOf(36.56f, 90.83f, 0.48f)),
        FrLy(4, "", FrFill(Color(0xFF6C8FE0)), null, 0f, 1f, 34f, 90f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.1f)), floatArrayOf(34f, 92.69f, 0.48f)),
        FrLy(4, "", FrFill(Color(0xFF6C8FE0)), null, 0f, 1f, 34f, 90f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.1f)), floatArrayOf(31.44f, 90.83f, 0.48f)),
        FrLy(4, "", FrFill(Color(0xFF6C8FE0)), null, 0f, 1f, 34f, 90f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.1f)), floatArrayOf(32.42f, 87.83f, 0.48f)),
        FrLy(4, "", FrFill(Color(0xFF6C8FE0)), null, 0f, 1f, 34f, 90f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.1f)), floatArrayOf(34f, 90f, 1.09f)),
        FrLy(0, "M34,88.3 C34.2,89.5 34.5,89.8 35.7,90 C34.5,90.2 34.2,90.5 34,91.7 C33.8,90.5 33.5,90.2 32.3,90 C33.5,89.8 33.8,89.5 34,88.3Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.85f, 34f, 90f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.1f)), floatArrayOf()),
        FrLy(0, "M45,94 C43,91.7 43.8,88.8 46.1,89 L46.8,90.2 L48.1,89.9 C49.8,91.5 48,94 45,94Z", FrFill(Color(0xFF8FB1F0), Color(0xFFFFFFFF), 45f, 94f, 47.11f, 89.47f), Color(0xFF8FB1F0), 0.3f, 1f, 45f, 94f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.6f)), floatArrayOf()),
        FrLy(0, "M45,94 C46.6,91.4 49.6,91.2 50.1,93.5 L49.2,94.5 L49.8,95.7 C48.8,97.8 45.9,96.9 45,94Z", FrFill(Color(0xFF8FB1F0), Color(0xFFFFFFFF), 45f, 94f, 49.96f, 94.61f), Color(0xFF8FB1F0), 0.3f, 1f, 45f, 94f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.6f)), floatArrayOf()),
        FrLy(0, "M45,94 C47.9,94.7 49.1,97.5 47,98.7 L45.8,98.1 L44.9,99.1 C42.6,98.8 42.5,95.8 45,94Z", FrFill(Color(0xFF8FB1F0), Color(0xFFFFFFFF), 45f, 94f, 45.95f, 98.91f), Color(0xFF8FB1F0), 0.3f, 1f, 45f, 94f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.6f)), floatArrayOf()),
        FrLy(0, "M45,94 C45.2,97 42.9,98.9 41.2,97.4 L41.3,96 L40.1,95.5 C39.7,93.2 42.6,92.2 45,94Z", FrFill(Color(0xFF8FB1F0), Color(0xFFFFFFFF), 45f, 94f, 40.63f, 96.42f), Color(0xFF8FB1F0), 0.3f, 1f, 45f, 94f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.6f)), floatArrayOf()),
        FrLy(0, "M45,94 C42.2,95.2 39.6,93.5 40.6,91.4 L41.9,91.1 L42.1,89.8 C44.1,88.7 46,91.1 45,94Z", FrFill(Color(0xFF8FB1F0), Color(0xFFFFFFFF), 45f, 94f, 41.34f, 90.59f), Color(0xFF8FB1F0), 0.3f, 1f, 45f, 94f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.6f)), floatArrayOf()),
        FrLy(0, "M45.3,93.5 C45.5,92.3 45.9,91.4 46.5,90.8 C46.4,91.6 46,92.5 45.3,93.5Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 45f, 94f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.6f)), floatArrayOf()),
        FrLy(0, "M45.6,94.1 C46.8,93.9 47.8,94.1 48.5,94.4 C47.7,94.6 46.7,94.5 45.6,94.1Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 45f, 94f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.6f)), floatArrayOf()),
        FrLy(0, "M45.1,94.6 C45.6,95.7 45.8,96.7 45.7,97.4 C45.3,96.7 45,95.8 45.1,94.6Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 45f, 94f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.6f)), floatArrayOf()),
        FrLy(0, "M44.5,94.3 C43.6,95.1 42.7,95.6 41.9,95.7 C42.5,95.1 43.3,94.6 44.5,94.3Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 45f, 94f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.6f)), floatArrayOf()),
        FrLy(0, "M44.6,93.6 C43.5,93 42.8,92.3 42.4,91.6 C43.2,91.9 43.9,92.6 44.6,93.6Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.38f, 45f, 94f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.6f)), floatArrayOf()),
        FrLy(0, "M45,94 L46.8,93 M45,94 L46.5,95.4 M45,94 L44.1,95.9 M45,94 L42.9,93.7 M45,94 L44.6,91.9", null, Color(0xFF8FB1F0), 0.35f, 0.9f, 45f, 94f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.6f)), floatArrayOf()),
        FrLy(4, "", FrFill(Color(0xFF6C8FE0)), null, 0f, 1f, 45f, 94f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.6f)), floatArrayOf(46.84f, 92.98f, 0.38f)),
        FrLy(4, "", FrFill(Color(0xFF6C8FE0)), null, 0f, 1f, 45f, 94f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.6f)), floatArrayOf(46.54f, 95.43f, 0.38f)),
        FrLy(4, "", FrFill(Color(0xFF6C8FE0)), null, 0f, 1f, 45f, 94f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.6f)), floatArrayOf(44.11f, 95.9f, 0.38f)),
        FrLy(4, "", FrFill(Color(0xFF6C8FE0)), null, 0f, 1f, 45f, 94f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.6f)), floatArrayOf(42.92f, 93.74f, 0.38f)),
        FrLy(4, "", FrFill(Color(0xFF6C8FE0)), null, 0f, 1f, 45f, 94f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.6f)), floatArrayOf(44.6f, 91.94f, 0.38f)),
        FrLy(4, "", FrFill(Color(0xFF6C8FE0)), null, 0f, 1f, 45f, 94f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.6f)), floatArrayOf(45f, 94f, 0.85f)),
        FrLy(0, "M45,92.7 C45.1,93.6 45.4,93.9 46.3,94 C45.4,94.1 45.1,94.4 45,95.3 C44.9,94.4 44.6,94.1 43.7,94 C44.6,93.9 44.9,93.6 45,92.7Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 0.85f, 45f, 94f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.6f)), floatArrayOf()),
        FrLy(0, "M39,92 C36.7,95.8 32.9,95.7 30.4,92.9 C33.9,90.1 36.7,89.8 39,92Z", FrFill(Color(0xFF4F7FE0)), null, 0f, 1f, 39f, 92f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.3f)), floatArrayOf()),
        FrLy(0, "M27,93 C30.8,92.4 32.8,95 32.3,98.2 C28.6,97.4 26.8,95.7 27,93Z", FrFill(Color(0xFF6C96E8)), null, 0f, 1f, 27f, 93f, arrayOf(FrAn(0, 6f, 0f, 1f, 0.8f)), floatArrayOf()),
        FrLy(0, "M76,73.5 C75.1,70.6 78.9,69.8 82.4,70 C83.7,66.3 90.1,65.6 91.8,69.3 C94.7,68 98.7,70.2 97.6,73.3 C93.6,74.8 80.4,74.8 76,73.5Z", FrFill(Color(0xFFC4DAFA), Color(0xFF8FB5F2), 76f, 59f, 98f, 81f), null, 0f, 1f, 87f, 70f, arrayOf(FrAn(1, 3f, 0f, 1f, 0f)), floatArrayOf()),
        FrLy(0, "M87,68.7 C88.3,67.1 90.7,67.8 90.3,69.8 C89.9,71.1 88.1,70.9 88.3,69.8", null, Color(0xFFFFFFFF), 0.5f, 0.8f, 87f, 70f, arrayOf(FrAn(1, 3f, 0f, 1f, 0f)), floatArrayOf()),
        FrLy(0, "M98,82.6 C98.6,80.4 95.9,79.8 93.4,80 C92.4,77.3 87.8,76.8 86.5,79.5 C84.4,78.6 81.5,80.2 82.3,82.4 C85.2,83.5 94.8,83.5 98,82.6Z", FrFill(Color(0xFFD3E4FB), Color(0xFFA3C3F6), 82f, 72f, 98f, 88f), null, 0f, 1f, 90f, 80f, arrayOf(FrAn(1, -3f, 0f, 1f, 0.35f)), floatArrayOf()),
        FrLy(0, "M90,79 C89,77.9 87.3,78.4 87.6,79.8 C87.9,80.8 89.2,80.6 89,79.8", null, Color(0xFFFFFFFF), 0.5f, 0.8f, 90f, 80f, arrayOf(FrAn(1, -3f, 0f, 1f, 0.35f)), floatArrayOf()),
        FrLy(0, "M69,90.9 C68.3,88.5 71.3,87.8 74.2,88 C75.3,84.9 80.5,84.4 82,87.5 C84.3,86.4 87.5,88.2 86.6,90.7 C83.4,92 72.6,92 69,90.9Z", FrFill(Color(0xFFB3CFF8), Color(0xFF7FA8F0), 69f, 79f, 87f, 97f), null, 0f, 1f, 78f, 88f, arrayOf(FrAn(1, 3f, 0f, 1f, 0.65f)), floatArrayOf()),
        FrLy(0, "M78,86.9 C79.1,85.7 81.1,86.2 80.7,87.8 C80.3,88.9 78.9,88.7 79.1,87.8", null, Color(0xFFFFFFFF), 0.5f, 0.8f, 78f, 88f, arrayOf(FrAn(1, 3f, 0f, 1f, 0.65f)), floatArrayOf()),
        FrLy(0, "M44,2.8 C44.3,5 45,5.7 47.2,6 C45,6.3 44.3,7 44,9.2 C43.7,7 43,6.3 40.8,6 C43,5.7 43.7,5 44,2.8Z", FrFill(Color(0xFFFFFFFF)), null, 0f, 1f, 44f, 6f, arrayOf(FrAn(3, 0f, 0f, 2f, 0f)), floatArrayOf()),
        FrLy(0, "M94,57.6 C94.2,59.2 94.8,59.8 96.4,60 C94.8,60.2 94.2,60.8 94,62.4 C93.8,60.8 93.2,60.2 91.6,60 C93.2,59.8 93.8,59.2 94,57.6Z", FrFill(Color(0xFFDDEBFF)), null, 0f, 1f, 94f, 60f, arrayOf(FrAn(3, 0f, 0f, 2f, 0.5f)), floatArrayOf()),
        FrLy(0, "M10,53.4 C10.3,55.2 10.8,55.7 12.6,56 C10.8,56.3 10.3,56.8 10,58.6 C9.7,56.8 9.2,56.3 7.4,56 C9.2,55.7 9.7,55.2 10,53.4Z", FrFill(Color(0xFFDDEBFF)), null, 0f, 1f, 10f, 56f, arrayOf(FrAn(3, 0f, 0f, 2f, 0.25f)), floatArrayOf()),
        FrLy(4, "", FrFill(Color(0xFFE8F1FF)), null, 0f, 0.9f, 60f, 4f, arrayOf(FrAn(5, -6f, 30f, 1f, 0f)), floatArrayOf(60f, 4f, 0.9f)),
        FrLy(4, "", FrFill(Color(0xFFE8F1FF)), null, 0f, 0.9f, 30f, 2f, arrayOf(FrAn(5, -6f, 30f, 1f, 0.25f)), floatArrayOf(30f, 2f, 0.9f)),
        FrLy(4, "", FrFill(Color(0xFFE8F1FF)), null, 0f, 0.9f, 96f, 30f, arrayOf(FrAn(5, -6f, 30f, 1f, 0.5f)), floatArrayOf(96f, 30f, 0.9f)),
        FrLy(4, "", FrFill(Color(0xFFE8F1FF)), null, 0f, 0.9f, 4f, 30f, arrayOf(FrAn(5, -6f, 30f, 1f, 0.75f)), floatArrayOf(4f, 30f, 0.9f))
    ))

// ===== ArtSheen =====
// ============================================================================================
// Lapisan kilau untuk bingkai bergambar (Sakura, Momiji, Kitsune), digambar DI ATAS frame
// dari ProfileFrames.kt. File terpisah supaya aman bila ProfileFrames.kt dibuat ulang dari gen/spec.mjs.
//
// Menambah gerak yang bukan sekadar bergeser: cahaya komet yang melintas di cincin, denyut cahaya di
// tepi cincin, dan bintang kilau yang berkedip mengelilingi frame. Semua berulang bulat per siklus (loop mulus).
// ============================================================================================


private const val AS_TAU = 6.2831855f

private class ArtSheen(val tint: Color, val tint2: Color, val comets: Int, val sparks: Int)

private fun sheenOf(id: String): ArtSheen = when (id) {
    "sakura" -> ArtSheen(Color(0xFFFFE3EC), Color(0xFFFFB3CC), 1, 4)
    "momiji" -> ArtSheen(Color(0xFFFFE6B8), Color(0xFFFFB066), 1, 3)
    "kitsune" -> ArtSheen(Color(0xFFD6E8FF), Color(0xFF9CC4FF), 2, 4)
    else -> ArtSheen(Color.White, Color.White, 1, 3)
}

private val sheenCache = HashMap<String, ArtSheen>()

/** Gambar kilau di atas frame bergambar [id]; [p] = fase 0..1 (sama dengan fase frame). Koordinat 0..100 seperti frame. */
internal fun DrawScope.drawArtSheen(id: String, p: Float) {
    val sh = sheenCache.getOrPut(id) { sheenOf(id) }
    withTransform({ scale(size.width / 100f, size.height / 100f, Offset.Zero) }) {
        val pulse = 0.5f + 0.5f * sin(AS_TAU * 2f * p)
        // denyut cahaya tipis di tepi luar cincin
        drawCircle(sh.tint, 40.5f, Offset(50f, 50f), alpha = 0.10f + 0.14f * pulse, style = Stroke(1.6f))
        // komet cahaya melintasi cincin (r = 38)
        for (k in 0 until sh.comets) {
            rgComet(50f, 50f, 38f, 5f, 360f * (2f * p + k.toFloat() / sh.comets) - 60f, if (k % 2 == 0) sh.tint else sh.tint2, 80f)
        }
        // bintang kilau berkedip, mengitari frame berlawanan arah komet
        for (k in 0 until sh.sparks) {
            val tw = max(0f, sin(AS_TAU * (2f * p + k * 0.41f)))
            val tw3 = tw * tw * tw
            if (tw3 < 0.03f) continue
            val a = (360f * k / sh.sparks - 360f * p + 25f) * (AS_TAU / 360f)
            rgStar(50f + 44f * cos(a), 50f + 44f * sin(a), 4.6f * (0.35f + 0.65f * tw3), sh.tint, tw3, 45f * tw)
        }
    }
}

// ===== CardFx =====
class CardStyle(val bg: Color, val edge: Color, val button: Color, val onButton: Color)

fun cardStyle(id: String?): CardStyle? = when (id) {
    "awan" -> CardStyle(Color(0xFF0F0F0F), Color(0xFF7FA8F0), Color(0xFFD5DEF7), Color(0xFF151515))
    "sakura" -> CardStyle(Color(0xFF120B0F), Color(0xFFF58CAB), Color(0xFFF7AFC2), Color(0xFF1C0E13))
    "kitsune" -> CardStyle(Color(0xFF0F0A0B), Color(0xFFE23A45), Color(0xFFB8232E), Color.White)
    "surga" -> CardStyle(Color(0xFF14110C), Color(0xFFD9BC7A), Color(0xFFE4C77C), Color(0xFF1C1608))
    "laut" -> CardStyle(Color(0xFF121212), Color(0xFF4FA9B8), Color(0xFF6CC3C9), Color(0xFF121212))
    else -> null
}

private const val TAU = (2 * PI).toFloat()
private fun svg(d: String): Path = PathParser().parsePathString(d).toPath()
private fun frac(v: Float) = v - floor(v)
private fun wave(v: Float) = sin(TAU * v)
private fun window(p: Float, start: Float, len: Float): Float = frac(p - start).let { if (it < len) it / len else -1f }

private val CloudPath = svg("M0 0 C14 -16 34 -20 50 -10 C56 -24 82 -24 86 -8 C100 -14 116 -6 108 4 C102 10 92 6 94 0 C80 4 76 14 60 10 C52 20 30 18 26 8 C16 14 4 10 0 0Z")
private val PetalPath = svg("M0 -6 C5 -7 8 -1 5 3 C3 6 1 6 0 4 C-1 6 -3 6 -5 3 C-8 -1 -5 -7 0 -6Z")
private val BlossomPetal = svg("M0 0 C-7 -3 -9 -12 -3 -14 L0 -11 L3 -14 C9 -12 7 -3 0 0Z")
private val BranchPath = svg("M-8 62 C14 52 22 30 44 24 C62 19 74 30 98 22 M22 38 C20 56 28 66 24 84 M48 23 C56 10 66 8 76 -2")
private val MaskPath = svg("M-24 -34 L-10 -14 C-4 -17 4 -17 10 -14 L24 -34 C29 -18 27 -8 24 -2 C26 14 12 28 0 34 C-12 28 -26 14 -24 -2 C-27 -8 -29 -18 -24 -34Z")
private val MaskMarks = svg("M-21 -28 L-13 -15 L-20 -9Z M21 -28 L13 -15 L20 -9Z M0 -14 L4 -4 L0 6 L-4 -4Z M-23 6 L-11 11 L-21 12Z M23 6 L11 11 L21 12Z")
private val FeatherPath = svg("M0 -9 C4 -8 5 -1 0 9 C-5 -1 -4 -8 0 -9Z")
private val FishPath = svg("M-8 0 C-4 -5 4 -5 8 0 C4 5 -4 5 -8 0Z M-8 0 L-14 -4 L-12 0 L-14 4Z")
private val MaskEyes = svg("M-18 -2 C-13 -1 -8 2 -5 8 C-11 8 -16 5 -18 -2Z M18 -2 C13 -1 8 2 5 8 C11 8 16 5 18 -2Z")

@Composable
fun CardFx(id: String, modifier: Modifier = Modifier) {
    val phase = rememberFramePhase(12000, "card")
    Canvas(modifier) {
        val k = size.width / 340f
        val h = size.height / k
        val p = phase.value
        withTransform({ scale(k, k, Offset.Zero) }) {
            when (id) {
                "awan" -> drawAwan(p, 340f, h)
                "sakura" -> drawSakura(p, 340f, h)
                "kitsune" -> drawKitsune(p, 340f, h)
                "surga" -> drawSurga(p, 340f, h)
                "laut" -> drawLaut(p, 340f, h)
            }
            cardStyle(id)?.let { cardFinish(p, 340f, h, it.edge) }
        }
    }
}

private fun DrawScope.glow(x: Float, y: Float, r: Float, c: Color, a: Float) =
    drawCircle(Brush.radialGradient(listOf(c.copy(alpha = a.coerceIn(0f, 1f)), c.copy(alpha = 0f)), Offset(x, y), r), r, Offset(x, y))

/**
 * Finishing kartu: garis tepi setipis rambut + garis dalam kedua (seperti cetakan emboss), diam.
 * Sekali per putaran, satu berkas cahaya miring lewat pelan dari kiri ke kanan: menyapu permukaan sangat tipis
 * dan menyalakan garis tepi sesaat (seperti foil tertimpa cahaya), lalu hilang. Tidak ada glow yang berputar.
 */
private fun DrawScope.cardFinish(p: Float, w: Float, h: Float, c: Color) {
    drawRoundRect(c.copy(alpha = 0.40f), Offset(0.5f, 0.5f), Size(w - 1f, h - 1f), CornerRadius(27.5f), style = Stroke(1f))
    drawRoundRect(c.copy(alpha = 0.13f), Offset(5f, 5f), Size(w - 10f, h - 10f), CornerRadius(22.5f), style = Stroke(0.8f))
    val t = window(p, 0.62f, 0.16f)
    if (t < 0f) return
    val e = t * t * (3f - 2f * t)
    val cx = -90f + (w + 180f) * e
    val soft = Color(0xFFFFFFFF)
    fun band(peak: Float) = Brush.linearGradient(
        listOf(Color.Transparent, soft.copy(alpha = peak), Color.Transparent),
        Offset(cx - 38f, -h * 0.12f), Offset(cx + 38f, h * 0.12f)
    )
    drawRoundRect(band(0.055f), Offset.Zero, Size(w, h), CornerRadius(28f))
    drawRoundRect(band(0.85f), Offset(0.5f, 0.5f), Size(w - 1f, h - 1f), CornerRadius(27.5f), style = Stroke(1.4f))
}

private fun DrawScope.cloud(x: Float, y: Float, s: Float, flip: Float, fill: Color, line: Color) =
    withTransform({ translate(x, y); scale(s * flip, s, Offset.Zero) }) {
        drawPath(CloudPath, fill)
        drawPath(CloudPath, line, style = Stroke(0.9f))
    }

private fun DrawScope.drawAwan(p: Float, w: Float, h: Float) {
    val fill = Color(0xB31C2A4D)
    val line = Color(0x807FA8F0)
    glow(0f, h, 150f, Color(0xFF3E6FD0), 0.30f + 0.08f * wave(2f * p))
    glow(0f, 0f, 120f, Color(0xFF3E6FD0), 0.22f)
    cloud(-24f + 9f * wave(p), 28f, 1.15f, 1f, fill, line)
    cloud(-40f + 7f * wave(p + 0.4f), 62f, 0.75f, 1f, fill, line)
    cloud(w + 30f + 8f * wave(p + 0.2f), h * 0.32f, 0.85f, -1f, fill.copy(alpha = 0.4f), line.copy(alpha = 0.25f))
    cloud(-30f + 10f * wave(p + 0.6f), h * 0.60f, 0.9f, 1f, fill.copy(alpha = 0.55f), line.copy(alpha = 0.35f))
    cloud(-18f + 8f * wave(p + 0.8f), h - 8f, 1.2f, 1f, fill, line)
    cloud(w + 22f + 9f * wave(p + 0.5f), h - 20f, 1.1f, -1f, fill, line)
    for (i in 0 until 16) {
        val x = frac(i * 0.618f + 0.07f) * w
        val y = frac(i * 0.377f + 0.03f) * h
        val t = (0.5f + 0.5f * wave(3f * p + i * 0.29f)).let { it * it }
        rgStar(x, y, if (i % 5 == 0) 5f + 3f * t else 1.5f + 1.5f * t, Color(0xFF9CC0FF), 0.15f + 0.75f * t, 0f)
    }
    for (start in floatArrayOf(0.12f, 0.62f)) {
        val f = window(p, start, 0.13f)
        if (f < 0f) continue
        val e = f * f * (3f - 2f * f)
        val head = Offset(w + 20f - (w + 60f) * e, 20f + h * 0.30f * e + if (start > 0.5f) h * 0.28f else 0f)
        val tail = Offset(head.x + 70f, head.y - 70f * h * 0.30f / (w + 60f))
        val a = wave(f / 2f)
        drawLine(Brush.linearGradient(listOf(Color.White.copy(alpha = a), Color(0x007FA8F0)), head, tail), head, tail, 2.2f, StrokeCap.Round)
        glow(head.x, head.y, 14f, Color(0xFFBBD2FF), 0.8f * a)
        rgStar(head.x, head.y, 5f, Color(0xFFD6E4FF), a, 360f * f)
    }
}

private fun DrawScope.blossom(x: Float, y: Float, r: Float, rot: Float) =
    withTransform({ translate(x, y); rotate(rot, Offset.Zero); scale(r / 14f, r / 14f, Offset.Zero) }) {
        for (i in 0 until 5) withTransform({ rotate(72f * i, Offset.Zero) }) {
            drawPath(BlossomPetal, Brush.radialGradient(listOf(Color(0xFFFFE3EA), Color(0xFFF2799C)), Offset.Zero, 15f))
        }
        drawCircle(Color(0xFFD94873), 2.6f, Offset.Zero)
        for (i in 0 until 5) drawCircle(Color(0xFFFFE9A8), 0.9f, Offset(4.5f * cos(TAU * i / 5f), 4.5f * sin(TAU * i / 5f)))
    }

private fun DrawScope.petal(x: Float, y: Float, s: Float, rot: Float, flip: Float, c: Color, a: Float) =
    withTransform({ translate(x, y); rotate(rot, Offset.Zero); scale(s * flip, s, Offset.Zero) }) { drawPath(PetalPath, c, alpha = a.coerceIn(0f, 1f)) }

private fun DrawScope.branch(p: Float) {
    withTransform({ rotate(1.6f * wave(2f * p), Offset.Zero) }) {
        drawPath(BranchPath, Color(0xFF6B3441), style = Stroke(2.8f, cap = StrokeCap.Round))
        blossom(46f, 24f, 17f, 6f * wave(2f * p))
        blossom(9f, 58f, 13f, 30f - 6f * wave(2f * p + 0.3f))
        blossom(96f, 22f, 8f, 12f + 8f * wave(3f * p))
        blossom(24f, 85f, 7f, 50f + 8f * wave(3f * p + 0.5f))
        blossom(76f, 0f, 10f, 20f - 7f * wave(2f * p + 0.6f))
    }
}

private fun DrawScope.drawSakura(p: Float, w: Float, h: Float) {
    glow(0f, 0f, 130f, Color(0xFFE8608A), 0.30f + 0.08f * wave(2f * p))
    glow(w, h, 150f, Color(0xFFE8608A), 0.34f + 0.08f * wave(2f * p + 0.5f))
    branch(p)
    withTransform({ translate(w, h); rotate(180f, Offset.Zero) }) { branch(p + 0.35f) }
    for (i in 0 until 8) {
        val fr = frac((1 + i % 2) * p + i * 0.173f)
        val edge = if (i % 2 == 0) 8f + (i % 5) * 13f else w - 8f - (i % 5) * 13f
        petal(
            edge + 16f * wave(fr * 2f + i * 0.2f), -12f + (h + 24f) * fr, 0.7f + (i % 3) * 0.25f, 360f * fr + i * 47f,
            cos(TAU * (3f * fr + i * 0.11f)), if (i % 3 == 0) Color(0xFFFFC4D4) else Color(0xFFF58CAB), 0.9f * wave(fr / 2f)
        )
    }
}

private fun DrawScope.smoke(p: Float, x: Float, y: Float, dx: Float, dy: Float, ph: Float, c: Color) {
    val path = Path()
    path.moveTo(x, y)
    val s = wave(2f * p + ph) * 9f
    path.cubicTo(x + dx * 0.30f, y + dy * 0.10f - s, x + dx * 0.45f, y + dy * 0.80f + s, x + dx * 0.70f, y + dy * 0.55f)
    path.cubicTo(x + dx * 0.85f, y + dy * 0.40f - s, x + dx * 0.95f, y + dy * 0.80f, x + dx, y + dy + s)
    drawPath(path, c.copy(alpha = 0.16f), style = Stroke(14f, cap = StrokeCap.Round))
    drawPath(path, c.copy(alpha = 0.30f), style = Stroke(6f, cap = StrokeCap.Round))
    drawPath(path, c.copy(alpha = 0.75f), style = Stroke(1.1f, cap = StrokeCap.Round))
}

private fun DrawScope.foxMask(p: Float) {
    withTransform({ translate(44f, 14f); rotate(5f * wave(3f * p), Offset.Zero); translate(0f, 36f) }) {
        withTransform({ translate(0f, 32f); rotate(9f * wave(3f * p - 0.12f), Offset.Zero) }) {
            drawLine(Color(0xFFB8232E), Offset.Zero, Offset(0f, 22f), 1.6f)
            drawCircle(Color(0xFFD9303C), 4f, Offset(0f, 12f))
            drawCircle(Color(0xFFD9303C), 3.2f, Offset(0f, 23f))
            for (i in -3..3) drawLine(Color(0xFFC4232F), Offset(i * 0.6f, 25f), Offset(i * 2f + wave(3f * p + i * 0.07f), 50f), 1.3f, StrokeCap.Round)
        }
        drawPath(MaskPath, Brush.linearGradient(listOf(Color.White, Color(0xFFD8CFCF)), Offset(-20f, -30f), Offset(20f, 34f)))
        drawPath(MaskMarks, Color(0xFFC4232F))
        drawPath(MaskEyes, Color(0xFF1A0A0C))
        drawCircle(Color(0xFF1A0A0C), 2.6f, Offset(0f, 28f))
        val f = window(p, 0.30f, 0.14f)
        if (f >= 0f) {
            val a = wave(f / 2f)
            glow(-11f, 4f, 12f, Color(0xFFFF3B30), a)
            glow(11f, 4f, 12f, Color(0xFFFF3B30), a)
            rgStar(-11f, 4f, 5f * a, Color(0xFFFFB0A0), a, 90f * f)
            rgStar(11f, 4f, 5f * a, Color(0xFFFFB0A0), a, -90f * f)
        }
    }
}

private fun perimeter(t: Float, w: Float, h: Float): Offset {
    var d = frac(t) * 2f * (w + h)
    if (d < w) return Offset(d, 0f)
    d -= w
    if (d < h) return Offset(w, d)
    d -= h
    if (d < w) return Offset(w - d, h)
    return Offset(0f, h - (d - w))
}

private fun DrawScope.foxfire(p: Float, w: Float, h: Float, start: Float) {
    for (i in 15 downTo 0) {
        val q = perimeter(p + start - i * 0.006f, w - 20f, h - 20f)
        val life = 1f - i / 16f
        val x = 10f + q.x + sin(TAU * 18f * p - i * 0.7f) * i * 0.22f
        val y = 10f + q.y + cos(TAU * 14f * p - i * 0.7f) * i * 0.22f
        glow(x, y, 4f + 11f * life, if (i < 3) Color(0xFFFF9A7A) else Color(0xFFE0202E), 0.75f * life)
    }
    val q = perimeter(p + start, w - 20f, h - 20f)
    drawCircle(Color(0xFFFFE9DC), 2.6f, Offset(10f + q.x, 10f + q.y))
}

private fun DrawScope.drawKitsune(p: Float, w: Float, h: Float) {
    val red = Color(0xFFD9222F)
    glow(0f, 0f, 150f, red, 0.28f + 0.08f * wave(2f * p))
    glow(w, h, 160f, red, 0.32f + 0.08f * wave(2f * p + 0.5f))
    smoke(p, -6f, 96f, 190f, -92f, 0f, red)
    smoke(p, -4f, 140f, 60f, -120f, 0.3f, Color(0xFF8E1620))
    smoke(p, w + 6f, h * 0.30f, -36f, h * 0.22f, 0.6f, Color(0xFF8E1620))
    smoke(p, w + 6f, h - 54f, -180f, 50f, 0.15f, red)
    smoke(p, -6f, h - 90f, 70f, 86f, 0.75f, Color(0xFF8E1620))
    for (i in 0 until 9) {
        val fr = frac((1 + i % 2) * p + i * 0.219f)
        val x = if (i % 2 == 0) 10f + (i % 4) * 11f else w - 10f - (i % 4) * 11f
        petal(x + 12f * wave(fr * 2f + i * 0.3f), h + 10f - (h + 20f) * fr, 0.7f + (i % 3) * 0.2f, 40f * i + 180f * fr, 0.45f + 0.2f * wave(2f * fr), red, wave(fr / 2f))
    }
    foxMask(p)
    foxfire(p, w, h, 0f)
    foxfire(p, w, h, 0.5f)
}

private fun DrawScope.lightRays(p: Float, w: Float, h: Float, c: Color) {
    val brush = Brush.verticalGradient(listOf(c.copy(alpha = 0.16f), c.copy(alpha = 0f)), startY = 0f, endY = h)
    for (i in 0 until 3) {
        val bx = w * 0.4f * i + 24f * wave(p + i * 0.2f)
        val a = 0.35f + 0.65f * (0.5f + 0.5f * wave(2f * p + i * 0.31f))
        val path = Path().apply {
            moveTo(w * 0.5f - 3f, -20f)
            lineTo(w * 0.5f + 3f, -20f)
            lineTo(bx + 20f, h)
            lineTo(bx - 20f, h)
            close()
        }
        drawPath(path, brush, alpha = a)
    }
}

private fun DrawScope.sparkles(p: Float, w: Float, h: Float, c: Color) {
    for (i in 0 until 6) {
        val x = frac(i * 0.618f + 0.11f) * w
        val y = frac(i * 0.377f + 0.05f) * h
        val t = (0.5f + 0.5f * wave(3f * p + i * 0.29f)).let { it * it }
        rgStar(x, y, 1.2f + 1.2f * t, c, 0.12f + 0.5f * t, 0f)
    }
}

private fun DrawScope.feather(x: Float, y: Float, s: Float, rot: Float, flip: Float, a: Float) =
    withTransform({ translate(x, y); rotate(rot, Offset.Zero); scale(s * flip, s, Offset.Zero) }) {
        drawPath(FeatherPath, Color.White, alpha = a.coerceIn(0f, 1f))
        drawPath(FeatherPath, Color(0xFFFFE9A8), alpha = 0.5f * a.coerceIn(0f, 1f), style = Stroke(0.5f))
    }

private fun DrawScope.drawSurga(p: Float, w: Float, h: Float) {
    val gold = Color(0xFFE4C77C)
    glow(w * 0.5f, 0f, 200f, gold, 0.24f + 0.08f * wave(2f * p))
    glow(0f, h, 140f, Color(0xFFBFD8FF), 0.14f)
    glow(w, h, 150f, gold, 0.18f + 0.06f * wave(2f * p + 0.5f))
    lightRays(p, w, h, Color(0xFFF1DCA0))
    val fill = Color(0x30FFF1D0)
    val line = Color(0x50FFE9B0)
    cloud(-20f + 8f * wave(p), h - 6f, 1.2f, 1f, fill, line)
    cloud(w + 20f + 8f * wave(p + 0.4f), h - 22f, 1.1f, -1f, fill, line)
    cloud(-30f + 7f * wave(p + 0.7f), h * 0.55f, 0.7f, 1f, fill.copy(alpha = 0.14f), line.copy(alpha = 0.25f))
    for (i in 0 until 6) {
        val fr = frac(p + i * 0.167f)
        val edge = if (i % 2 == 0) 10f + (i % 5) * 14f else w - 10f - (i % 5) * 14f
        feather(
            edge + 18f * wave(fr * 2f + i * 0.2f), -12f + (h + 24f) * fr, 0.55f + (i % 3) * 0.2f,
            70f * wave(fr + i * 0.1f), cos(TAU * (2f * fr + i * 0.11f)), 0.7f * wave(fr / 2f)
        )
    }
    sparkles(p, w, h, Color(0xFFF6E8C0))
}

private fun DrawScope.waveBand(p: Float, w: Float, h: Float, base: Float, amp: Float, ph: Float, c: Color) {
    val path = Path().apply {
        moveTo(0f, h)
        for (i in 0..34) lineTo(i * 10f, base + amp * wave(i * 10f / 110f + 2f * p + ph))
        lineTo(w, h)
        close()
    }
    drawPath(path, c)
}

private fun DrawScope.seaweed(p: Float, x: Float, h: Float, len: Float, ph: Float, c: Color) {
    val path = Path().apply {
        moveTo(x, h + 4f)
        for (i in 1..12) {
            val u = i / 12f
            lineTo(x + 12f * u * wave(2f * p + ph - u * 0.8f), h + 4f - len * u)
        }
    }
    drawPath(path, c.copy(alpha = 0.22f), style = Stroke(8f, cap = StrokeCap.Round))
    drawPath(path, c.copy(alpha = 0.6f), style = Stroke(3f, cap = StrokeCap.Round))
}

private fun DrawScope.fish(x: Float, y: Float, s: Float, dir: Float, rot: Float, c: Color, a: Float) =
    withTransform({ translate(x, y); rotate(rot, Offset.Zero); scale(s * dir, s, Offset.Zero) }) {
        drawPath(FishPath, c, alpha = a)
    }

private fun DrawScope.drawLaut(p: Float, w: Float, h: Float) {
    val aqua = Color(0xFF4FA9B8)
    glow(0f, h, 150f, Color(0xFF1B6E8F), 0.30f + 0.08f * wave(2f * p))
    glow(w, 0f, 130f, aqua, 0.22f + 0.06f * wave(2f * p + 0.5f))
    lightRays(p, w, h, Color(0xFF9ADCE2))
    val f1 = frac(p)
    val f2 = frac(p + 0.5f)
    fish(-24f + (w + 48f) * f1, h * 0.30f + 8f * wave(2f * f1), 1.3f, 1f, 6f * wave(12f * p), Color(0xFFEE8B4B), 0.5f)
    fish(w + 24f - (w + 48f) * f2, h * 0.62f + 8f * wave(2f * f2), 1f, -1f, 6f * wave(12f * p + 0.3f), Color(0xFF8FB4D8), 0.45f)
    val green = Color(0xFF2FAE6B)
    seaweed(p, 16f, h, 90f, 0f, green)
    seaweed(p, 34f, h, 60f, 0.3f, green)
    seaweed(p, w - 18f, h, 100f, 0.6f, green)
    seaweed(p, w - 38f, h, 64f, 0.9f, green)
    for (i in 0 until 8) {
        val fr = frac((1 + i % 2) * p + i * 0.173f)
        val x = frac(i * 0.43f + 0.1f) * w + 7f * wave(fr * 2f + i * 0.3f)
        val r = 1.6f + (i % 3) * 1.1f
        val a = wave(fr / 2f)
        val c = Offset(x, h + 8f - (h + 16f) * fr)
        drawCircle(Color(0xFFE6FBFF), r, c, alpha = 0.6f * a, style = Stroke(0.7f))
        drawCircle(Color(0xFFBFF3FF), r, c, alpha = 0.14f * a)
        drawCircle(Color.White, r * 0.28f, Offset(c.x - r * 0.35f, c.y - r * 0.35f), alpha = 0.85f * a)
    }
    waveBand(p, w, h, h - 26f, 5f, 0f, Color(0x2A1B6E8F))
    waveBand(p, w, h, h - 14f, 4f, 0.35f, Color(0x3A1F5F8F))
    }

@Composable
fun CardFxPreview(id: String, size: Dp) {
    val st = cardStyle(id) ?: return
    val shape = RoundedCornerShape(size * 0.1f)
    Box(Modifier.size(size * 0.82f, size).clip(shape).background(st.bg).border(1.dp, st.edge.copy(alpha = 0.7f), shape), Alignment.TopCenter) {
        CardFx(id, Modifier.matchParentSize())
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(top = size * 0.2f).size(size * 0.28f).border(1.5.dp, st.edge, CircleShape).padding(3.dp).clip(CircleShape).background(Color(0xFF2C2C2E)))
            Box(Modifier.padding(top = size * 0.08f).size(size * 0.42f, size * 0.05f).clip(CircleShape).background(Color(0xB3FFFFFF)))
            Box(Modifier.padding(top = size * 0.05f).size(size * 0.28f, size * 0.04f).clip(CircleShape).background(Color(0x59FFFFFF)))
            Box(Modifier.padding(top = size * 0.14f).size(size * 0.5f, size * 0.12f).clip(CircleShape).background(st.button))
        }
    }
}

// ===== CoralFrame =====
const val CORAL_AVATAR_RATIO = 0.64f

private const val CR_TAU = 6.2831855f
private const val CR_STILL = 0.55f
private const val CR_BUBBLES = 10

@Composable
internal fun CoralFrameArt(art: Dp, animate: Boolean) {
    val img = ImageBitmap.imageResource(R.drawable.frame_coral)
    if (animate) {
        val phase = rememberFramePhase(8000, "coral")
        CoralLayers(img, art) { phase.value }
    } else {
        CoralLayers(img, art) { CR_STILL }
    }
}

@Composable
private fun CoralLayers(img: ImageBitmap, art: Dp, p: () -> Float) {
    Box(Modifier.requiredSize(art)) {
        Canvas(Modifier.fillMaxSize()) { drawCoralAura(p()) }
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) { drawCoralArt(img, p()) }
    }
}

private val CrAuraBrush = Brush.radialGradient(
    0.50f to Color(0x003C8CFF), 0.69f to Color(0x553C8CFF), 0.84f to Color(0x263C8CFF), 1f to Color(0x003C8CFF),
    center = Offset(50f, 50f), radius = 50f
)

private class CrSpark(val x: Float, val y: Float, val ph: Float, val r: Float)

private val CrSparks = arrayOf(
    CrSpark(19.7f, 26.1f, 0.00f, 6.0f),
    CrSpark(27.3f, 15.3f, 0.37f, 4.2f),
    CrSpark(29.6f, 77.4f, 0.62f, 5.0f),
    CrSpark(13.9f, 53.6f, 0.21f, 4.0f),
    CrSpark(75.3f, 72.9f, 0.80f, 3.6f),
    CrSpark(68f, 12.4f, 0.50f, 3.2f),
    CrSpark(85f, 34f, 0.12f, 3.0f),
    CrSpark(80f, 61f, 0.70f, 3.0f)
)

private fun crFract(x: Float): Float = x - floor(x)

private fun DrawScope.drawCoralAura(p: Float) {
    withTransform({ scale(size.width / 100f, size.height / 100f, Offset.Zero) }) {
        val pulse = 0.5f + 0.5f * sin(CR_TAU * 2f * p)
        drawCircle(CrAuraBrush, 50f, Offset(50f, 50f), alpha = 0.55f + 0.45f * pulse)
    }
}

private fun DrawScope.drawCoralArt(img: ImageBitmap, p: Float) {
    val s = size.width
    val breath = 1f + 0.010f * sin(CR_TAU * p)
    withTransform({ scale(breath, breath, Offset(s / 2f, s / 2f)) }) {
        drawImage(
            img, srcOffset = IntOffset.Zero, srcSize = IntSize(img.width, img.height),
            dstOffset = IntOffset.Zero, dstSize = IntSize(s.roundToInt(), s.roundToInt()), filterQuality = FilterQuality.Medium
        )
        val f = (p / 0.40f).coerceAtMost(1f)
        if (f < 1f) {
            val e = f * f * (3f - 2f * f)
            val cx = -0.3f * s + 1.6f * s * e
            val bw = s * 0.15f
            drawRect(
                Brush.linearGradient(listOf(Color.Transparent, Color(0x80CFEFFF), Color.Transparent), Offset(cx - bw, 0f), Offset(cx + bw, s * 0.5f)),
                blendMode = BlendMode.SrcAtop
            )
        }
    }
    withTransform({ scale(s / 100f, s / 100f, Offset.Zero) }) {
        drawBubbles(p)
        drawSparksCoral(p)
    }
}

private fun DrawScope.drawBubbles(p: Float) {
    for (i in 0 until CR_BUBBLES) {
        val left = i % 2 == 0
        val fr = crFract(p + i / CR_BUBBLES.toFloat())
        val fade = sin(CR_TAU / 2f * fr)
        if (fade < 0.02f) continue
        val deg = if (left) 120f + 80f * fr else 60f - 80f * fr
        val rad = deg * (CR_TAU / 360f)
        val r = 44f + 2.5f * sin(CR_TAU * (fr * 2f + i * 0.17f))
        val x = 50f + r * cos(rad)
        val y = 50f + r * sin(rad)
        val b = 0.8f + (i % 3) * 0.45f
        drawCircle(Color(0xFFCCF2FF), b, Offset(x, y), alpha = 0.16f * fade)
        drawCircle(Color(0xFFE6FFFF), b, Offset(x, y), alpha = 0.75f * fade, style = Stroke(0.28f))
        drawCircle(Color.White, b * 0.26f, Offset(x - b * 0.35f, y - b * 0.35f), alpha = 0.95f * fade)
    }
}

private fun DrawScope.drawSparksCoral(p: Float) {
    for (k in CrSparks) {
        val tw = max(0f, sin(CR_TAU * (2f * p + k.ph)))
        val t3 = tw * tw * tw
        if (t3 < 0.03f) continue
        rgStar(k.x, k.y, k.r * (0.35f + 0.65f * t3), Color(0xFFE8F6FF), t3, 45f * tw)
    }
}

// ===== KitsuneFrame =====
// ============================================================================================
// Bingkai Kitsune: memakai ilustrasi bitmap (res/drawable-nodpi/frame_kitsune.webp) + lapisan VFX hidup.
//
// Lapisan (bawah -> atas):
//  1. aura merah yang berdenyut di belakang cincin
//  2. ilustrasi bingkai (napas halus) + kilau diagonal yang HANYA mengenai area gambar (SrcAtop)
//  3. api kecil berkedip di tiga titik nyala (kepala rubah & dua ujung bawah)
//  4. bara api yang naik dan memudar di sekitar cincin
//  5. kelopak sakura melayang mengitari cincin (berputar/membalik)
//  6. kilau bintang berkedip di bunga & mutiara
//
// Semua efek berulang bulat dalam satu siklus 8 dtk (loop mulus). Nilai fase hanya dibaca di fase draw,
// jadi tidak memicu recomposition. Avatar kecil (animate = false) digambar statis.
// Koordinat efek 0..100 (sama dengan ProfileFrames.kt); pusat cincin = (50, 50).
// ============================================================================================


/** Rasio diameter avatar terhadap seluruh gambar bingkai Kitsune (lubang cincin ~0,62). */
const val KITSUNE_AVATAR_RATIO = 0.64f

private const val KT_TAU = 6.2831855f
private const val KT_STILL = 0.55f // fase untuk tampilan statis (di luar jendela kilau)

@Composable
internal fun KitsuneFrameArt(art: Dp, animate: Boolean) {
    val img = ImageBitmap.imageResource(R.drawable.frame_kitsune)
    if (animate) {
        val phase = rememberFramePhase(8000, "kitsune")
        KitsuneLayers(img, art) { phase.value }
    } else {
        KitsuneLayers(img, art) { KT_STILL }
    }
}

@Composable
private fun KitsuneLayers(img: ImageBitmap, art: Dp, p: () -> Float) {
    Box(Modifier.requiredSize(art)) {
        Canvas(Modifier.fillMaxSize()) { drawKitsuneAura(p()) }
        // Offscreen: supaya kilau SrcAtop hanya mewarnai piksel gambar, bukan seluruh kanvas.
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) { drawKitsuneArt(img, p()) }
    }
}

// ---------------------------------------------------------------------------------- bahan
private val KtAuraBrush = Brush.radialGradient(
    0.52f to Color(0x00FF2A44), 0.70f to Color(0x77FF2A44), 0.84f to Color(0x33FF2A44), 1f to Color(0x00FF2A44),
    center = Offset(50f, 50f), radius = 50f
)

/** Glow satuan (radius 1) berpusat di (0,0); diskalakan lewat transform. */
private val KtGlow = Brush.radialGradient(listOf(Color(0xCCFF5A6A), Color(0x00FF5A6A)), center = Offset.Zero, radius = 1f)

private val KtPetal: Path = Path().apply {
    moveTo(0f, -1f)
    cubicTo(0.95f, -0.85f, 1f, 0.55f, 0f, 1f)
    cubicTo(-1f, 0.55f, -0.95f, -0.85f, 0f, -1f)
    close()
}

private class KtSpark(val x: Float, val y: Float, val ph: Float, val r: Float)

private val KtSparks = arrayOf(
    KtSpark(39.1f, 17.3f, 0.00f, 4.2f),  // bunga kiri atas
    KtSpark(69.9f, 17.8f, 0.31f, 3.6f),  // bunga dekat topeng
    KtSpark(80.8f, 34.0f, 0.57f, 3.2f),  // bunga di pipi
    KtSpark(90.8f, 43.2f, 0.18f, 3.0f),  // mutiara
    KtSpark(86.2f, 60.3f, 0.74f, 3.6f),  // bunga kanan bawah
    KtSpark(69.1f, 76.1f, 0.45f, 4.6f),  // bunga besar bawah
    KtSpark(60.3f, 84.0f, 0.88f, 3.4f),  // bunga kecil bawah
)

private class KtFlame(val x: Float, val y: Float, val ph: Float, val r: Float)

private val KtFlames = arrayOf(
    KtFlame(66f, 11f, 0.00f, 8f),
    KtFlame(78f, 81f, 0.37f, 7f),
    KtFlame(30f, 82f, 0.68f, 7f),
)

private const val KT_EMBERS = 12
private const val KT_PETALS = 9

private fun ktFract(x: Float): Float = x - floor(x)

// ---------------------------------------------------------------------------------- aura
private fun DrawScope.drawKitsuneAura(p: Float) {
    withTransform({ scale(size.width / 100f, size.height / 100f, Offset.Zero) }) {
        val pulse = 0.5f + 0.5f * sin(KT_TAU * 2f * p)
        drawCircle(KtAuraBrush, 50f, Offset(50f, 50f), alpha = 0.55f + 0.45f * pulse)
    }
}

// ---------------------------------------------------------------------------------- gambar + vfx
private fun DrawScope.drawKitsuneArt(img: ImageBitmap, p: Float) {
    val s = size.width
    val breath = 1f + 0.012f * sin(KT_TAU * p)
    withTransform({ scale(breath, breath, Offset(s / 2f, s / 2f)) }) {
        drawImage(
            img, srcOffset = IntOffset.Zero, srcSize = IntSize(img.width, img.height),
            dstOffset = IntOffset.Zero, dstSize = IntSize(s.roundToInt(), s.roundToInt()), filterQuality = FilterQuality.Medium
        )
        // kilau diagonal: melintas di 40% awal siklus, sisanya jeda; hanya mewarnai piksel gambar
        val f = (p / 0.40f).coerceAtMost(1f)
        if (f < 1f) {
            val e = f * f * (3f - 2f * f)
            val cx = -0.3f * s + 1.6f * s * e
            val bw = s * 0.16f
            drawRect(
                Brush.linearGradient(listOf(Color.Transparent, Color(0x80FFFFFF), Color.Transparent), Offset(cx - bw, 0f), Offset(cx + bw, s * 0.5f)),
                blendMode = BlendMode.SrcAtop
            )
        }
    }
    withTransform({ scale(s / 100f, s / 100f, Offset.Zero) }) {
        drawFlames(p)
        drawEmbersKitsune(p)
        drawPetalsKitsune(p)
        drawSparksKitsune(p)
    }
}

/** Api kecil berkedip di titik nyala ilustrasi. */
private fun DrawScope.drawFlames(p: Float) {
    for (fl in KtFlames) {
        val a = 0.30f + 0.22f * sin(KT_TAU * (3f * p + fl.ph)) + 0.10f * sin(KT_TAU * (7f * p + fl.ph * 2f))
        val r = fl.r * (1f + 0.12f * sin(KT_TAU * (5f * p + fl.ph)))
        withTransform({ translate(fl.x, fl.y); scale(r, r, Offset.Zero) }) {
            drawCircle(KtGlow, 1f, Offset.Zero, alpha = a.coerceIn(0f, 1f))
        }
    }
}

/** Bara api: lahir di dekat cincin, naik sambil bergoyang, lalu memudar. */
private fun DrawScope.drawEmbersKitsune(p: Float) {
    for (i in 0 until KT_EMBERS) {
        val fr = ktFract(2f * p + i / KT_EMBERS.toFloat())
        val fade = sin(KT_TAU / 2f * fr)
        if (fade < 0.02f) continue
        val th = (i * 137.5f + 20f) * (KT_TAU / 360f)
        val r0 = 36f + (i % 3) * 3.5f
        val r = r0 + 8f * fr
        val x = 50f + r * cos(th) + 1.6f * sin(KT_TAU * (fr * 1.5f + i * 0.17f))
        val y = 50f + r * sin(th) - 9f * fr
        val c = if (i % 2 == 0) Color(0xFFFF6B7A) else Color(0xFFFFC4CB)
        val sz = 0.95f * (1f - 0.55f * fr)
        drawCircle(c, sz * 3f, Offset(x, y), alpha = 0.20f * fade)
        drawCircle(c, sz, Offset(x, y), alpha = 0.95f * fade)
    }
}

/** Kelopak sakura: melayang mengitari cincin sambil berputar dan membalik. */
private fun DrawScope.drawPetalsKitsune(p: Float) {
    for (i in 0 until KT_PETALS) {
        val fr = ktFract(p + i / KT_PETALS.toFloat())
        val fade = sin(KT_TAU / 2f * fr)
        if (fade < 0.02f) continue
        val th = (i * 40f + 15f + 38f * fr) * (KT_TAU / 360f)
        val r = 41f + 6f * sin(KT_TAU * (fr * 1.5f + i * 0.13f))
        val x = 50f + r * cos(th)
        val y = 50f + r * sin(th) + 4f * fr
        val flip = cos(KT_TAU * (fr * 2f + i * 0.21f))
        val sz = 1.5f + (i % 3) * 0.45f
        val c = if (i % 2 == 0) Color(0xFFFFC7D8) else Color(0xFFFFA9C3)
        withTransform({
            translate(x, y)
            rotate(360f * fr * (if (i % 2 == 0) 1f else -1f) + i * 40f, Offset.Zero)
            scale(sz * (0.35f + 0.65f * abs(flip)), sz, Offset.Zero)
        }) {
            drawPath(KtPetal, c, alpha = 0.92f * fade)
        }
    }
}

/** Kilau bintang berkedip di bunga & mutiara. */
private fun DrawScope.drawSparksKitsune(p: Float) {
    for (k in KtSparks) {
        val tw = max(0f, sin(KT_TAU * (2f * p + k.ph)))
        val t3 = tw * tw * tw
        if (t3 < 0.03f) continue
        rgStar(k.x, k.y, k.r * (0.35f + 0.65f * t3), Color(0xFFFFF1F5), t3, 45f * tw)
    }
}

// ===== MomijiFrame =====
// ============================================================================================
// Bingkai Momiji: ilustrasi bitmap (res/drawable-nodpi/frame_momiji.webp) + lapisan VFX hidup.
// Pola sama dengan KitsuneFrame.kt / SakuraFrame.kt.
//
// Lapisan (bawah -> atas):
//  1. aura jingga-merah yang berdenyut di belakang pita
//  2. ilustrasi bingkai (napas halus) + kilau emas diagonal yang hanya mengenai piksel gambar (SrcAtop)
//  3. cahaya torii yang berkedip + kabut putih yang bergeser pelan di empat awan
//  4. bara api naik dari daun & torii
//  5. daun momiji melayang mengitari pita
//  6. kilau bintang merah berkedip
//
// Semua efek berulang bulat dalam satu siklus 8 dtk. Avatar kecil (animate = false) digambar statis.
// Koordinat efek 0..100; pusat = (50, 50).
// ============================================================================================


private const val MJ_TAU = 6.2831855f
private const val MJ_STILL = 0.55f

@Composable
internal fun MomijiFrameArt(art: Dp, animate: Boolean) {
    val img = ImageBitmap.imageResource(R.drawable.frame_momiji)
    if (animate) {
        val phase = rememberFramePhase(8000, "momiji")
        MomijiLayers(img, art) { phase.value }
    } else {
        MomijiLayers(img, art) { MJ_STILL }
    }
}

@Composable
private fun MomijiLayers(img: ImageBitmap, art: Dp, p: () -> Float) {
    Box(Modifier.requiredSize(art)) {
        Canvas(Modifier.fillMaxSize()) { drawMomijiAura(p()) }
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) { drawMomijiArt(img, p()) }
    }
}

// ---------------------------------------------------------------------------------- bahan
private val MjAuraBrush = Brush.radialGradient(
    0.50f to Color(0x00FF7A3C), 0.69f to Color(0x66FF7A3C), 0.84f to Color(0x30FF5A3C), 1f to Color(0x00FF5A3C),
    center = Offset(50f, 50f), radius = 50f
)

private val MjGlowRed = Brush.radialGradient(listOf(Color(0xCCFF4D5E), Color(0x00FF4D5E)), center = Offset.Zero, radius = 1f)
private val MjGlowWhite = Brush.radialGradient(listOf(Color(0xCCFFFFFF), Color(0x00FFFFFF)), center = Offset.Zero, radius = 1f)

/** Daun momiji kecil (bintang 5 sudut bergerigi), ujung ke atas, radius 1. */
private val MjLeaf: Path = Path().apply {
    for (i in 0 until 10) {
        val a = (-90f + i * 36f) * (MJ_TAU / 360f)
        val r = if (i % 2 == 0) 1f else 0.42f
        val x = r * cos(a); val y = r * sin(a)
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private class MjSpark(val x: Float, val y: Float, val ph: Float, val r: Float)

private val MjSparks = arrayOf(
    MjSpark(58.2f, 8.7f, 0.00f, 4.6f),
    MjSpark(66.4f, 11.3f, 0.43f, 3.2f),
    MjSpark(16.3f, 26.6f, 0.71f, 3.8f),
    MjSpark(90.3f, 58.6f, 0.22f, 3.0f),
    MjSpark(10.3f, 55.7f, 0.58f, 2.8f),
)

/** Pusat awan (kabut) & titik asal bara. */
private class MjPt(val x: Float, val y: Float, val ph: Float, val r: Float)

private val MjClouds = arrayOf(
    MjPt(21f, 41.5f, 0.00f, 12f),
    MjPt(77.6f, 23.2f, 0.27f, 11f),
    MjPt(74.7f, 77.6f, 0.55f, 14f),
    MjPt(32.7f, 90.8f, 0.81f, 12f),
)

private val MjEmberSrc = arrayOf(MjPt(82.8f, 45.6f, 0f, 0f), MjPt(28.9f, 71.4f, 0f, 0f), MjPt(31f, 24f, 0f, 0f), MjPt(13.4f, 70.5f, 0f, 0f))

private const val MJ_EMBERS = 12
private const val MJ_LEAVES = 8

private fun mjFract(x: Float): Float = x - floor(x)

// ---------------------------------------------------------------------------------- aura
private fun DrawScope.drawMomijiAura(p: Float) {
    withTransform({ scale(size.width / 100f, size.height / 100f, Offset.Zero) }) {
        val pulse = 0.5f + 0.5f * sin(MJ_TAU * 2f * p)
        drawCircle(MjAuraBrush, 50f, Offset(50f, 50f), alpha = 0.55f + 0.45f * pulse)
    }
}

// ---------------------------------------------------------------------------------- gambar + vfx
private fun DrawScope.drawMomijiArt(img: ImageBitmap, p: Float) {
    val s = size.width
    val breath = 1f + 0.010f * sin(MJ_TAU * p)
    withTransform({ scale(breath, breath, Offset(s / 2f, s / 2f)) }) {
        drawImage(
            img, srcOffset = IntOffset.Zero, srcSize = IntSize(img.width, img.height),
            dstOffset = IntOffset.Zero, dstSize = IntSize(s.roundToInt(), s.roundToInt()), filterQuality = FilterQuality.Medium
        )
        // kilau emas diagonal: melintas di 40% awal siklus; hanya mewarnai piksel gambar
        val f = (p / 0.40f).coerceAtMost(1f)
        if (f < 1f) {
            val e = f * f * (3f - 2f * f)
            val cx = -0.3f * s + 1.6f * s * e
            val bw = s * 0.15f
            drawRect(
                Brush.linearGradient(listOf(Color.Transparent, Color(0x99FFF3C4), Color.Transparent), Offset(cx - bw, 0f), Offset(cx + bw, s * 0.5f)),
                blendMode = BlendMode.SrcAtop
            )
        }
    }
    withTransform({ scale(s / 100f, s / 100f, Offset.Zero) }) {
        drawGlows(p)
        drawEmbersMomiji(p)
        drawLeaves(p)
        drawSparksMomiji(p)
    }
}

/** Cahaya torii berkedip + kabut putih yang bergeser pelan di awan. */
private fun DrawScope.drawGlows(p: Float) {
    val a = 0.28f + 0.16f * sin(MJ_TAU * (3f * p)) + 0.07f * sin(MJ_TAU * (7f * p + 0.3f))
    withTransform({ translate(31f, 24f); scale(13f, 13f, Offset.Zero) }) {
        drawCircle(MjGlowRed, 1f, Offset.Zero, alpha = a.coerceIn(0f, 1f))
    }
    for (c in MjClouds) {
        val x = c.x + 1.8f * sin(MJ_TAU * (p + c.ph))
        val al = 0.16f + 0.10f * sin(MJ_TAU * (2f * p + c.ph))
        withTransform({ translate(x, c.y); scale(c.r, c.r * 0.7f, Offset.Zero) }) {
            drawCircle(MjGlowWhite, 1f, Offset.Zero, alpha = al.coerceIn(0f, 1f))
        }
    }
}

/** Bara api: naik dari daun & torii sambil bergoyang, lalu memudar. */
private fun DrawScope.drawEmbersMomiji(p: Float) {
    for (i in 0 until MJ_EMBERS) {
        val src = MjEmberSrc[i % MjEmberSrc.size]
        val fr = mjFract(2f * p + i / MJ_EMBERS.toFloat())
        val fade = sin(MJ_TAU / 2f * fr)
        if (fade < 0.02f) continue
        val dir = if (i % 2 == 0) 1f else -1f
        val x = src.x + dir * (2f + (i % 4)) * fr + 2f * sin(MJ_TAU * (fr * 1.5f + i * 0.19f))
        val y = src.y - 13f * fr
        val c = if (i % 3 == 0) Color(0xFFFFD27A) else Color(0xFFFF7A4D)
        val sz = 0.9f * (1f - 0.5f * fr)
        drawCircle(c, sz * 3f, Offset(x, y), alpha = 0.20f * fade)
        drawCircle(c, sz, Offset(x, y), alpha = 0.95f * fade)
    }
}

/** Daun momiji kecil: melayang mengitari pita sambil berputar dan membalik. */
private fun DrawScope.drawLeaves(p: Float) {
    for (i in 0 until MJ_LEAVES) {
        val fr = mjFract(p + i / MJ_LEAVES.toFloat())
        val fade = sin(MJ_TAU / 2f * fr)
        if (fade < 0.02f) continue
        val th = (i * 45f + 20f + 40f * fr) * (MJ_TAU / 360f)
        val r = 42f + 6f * sin(MJ_TAU * (fr * 1.5f + i * 0.13f))
        val x = 50f + r * cos(th)
        val y = 50f + r * sin(th) + 5f * fr
        val flip = cos(MJ_TAU * (fr * 2f + i * 0.21f))
        val sz = 1.9f + (i % 3) * 0.6f
        val c = if (i % 2 == 0) Color(0xFFE8283F) else Color(0xFFFF7A3D)
        withTransform({
            translate(x, y)
            rotate(360f * fr * (if (i % 2 == 0) 1f else -1f) + i * 45f, Offset.Zero)
            scale(sz * (0.35f + 0.65f * abs(flip)), sz, Offset.Zero)
        }) {
            drawPath(MjLeaf, c, alpha = 0.92f * fade)
        }
    }
}

/** Kilau bintang merah berkedip. */
private fun DrawScope.drawSparksMomiji(p: Float) {
    for (k in MjSparks) {
        val tw = max(0f, sin(MJ_TAU * (2f * p + k.ph)))
        val t3 = tw * tw * tw
        if (t3 < 0.03f) continue
        rgStar(k.x, k.y, k.r * (0.35f + 0.65f * t3), Color(0xFFFF5470), t3, 45f * tw)
    }
}

// ===== SakuraFrame =====
// ============================================================================================
// Bingkai Sakura: ilustrasi bitmap (res/drawable-nodpi/frame_sakura.webp) + lapisan VFX hidup.
// Pola sama dengan KitsuneFrame.kt.
//
// Lapisan (bawah -> atas):
//  1. aura merah muda yang berdenyut di belakang pita
//  2. ilustrasi bingkai (napas halus) + kilau diagonal yang hanya mengenai piksel gambar (SrcAtop)
//  3. cahaya torii yang berkedip lembut
//  4. kunang-kunang merah muda naik dari bunga
//  5. kelopak sakura melayang mengitari pita
//  6. kilau bintang berkedip di bunga & kuncup
//
// Semua efek berulang bulat dalam satu siklus 8 dtk. Avatar kecil (animate = false) digambar statis.
// Koordinat efek 0..100; pusat = (50, 50).
// ============================================================================================


private const val SK_TAU = 6.2831855f
private const val SK_STILL = 0.55f

@Composable
internal fun SakuraFrameArt(art: Dp, animate: Boolean) {
    val img = ImageBitmap.imageResource(R.drawable.frame_sakura)
    if (animate) {
        val phase = rememberFramePhase(8000, "sakura")
        SakuraLayers(img, art) { phase.value }
    } else {
        SakuraLayers(img, art) { SK_STILL }
    }
}

@Composable
private fun SakuraLayers(img: ImageBitmap, art: Dp, p: () -> Float) {
    Box(Modifier.requiredSize(art)) {
        Canvas(Modifier.fillMaxSize()) { drawSakuraAura(p()) }
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) { drawSakuraArt(img, p()) }
    }
}

// ---------------------------------------------------------------------------------- bahan
private val SkAuraBrush = Brush.radialGradient(
    0.50f to Color(0x00FF6FA8), 0.69f to Color(0x66FF6FA8), 0.84f to Color(0x30FF6FA8), 1f to Color(0x00FF6FA8),
    center = Offset(50f, 50f), radius = 50f
)

private val SkGlow = Brush.radialGradient(listOf(Color(0xCCFF7FB0), Color(0x00FF7FB0)), center = Offset.Zero, radius = 1f)

private val SkPetal: Path = Path().apply {
    moveTo(0f, -1f)
    cubicTo(0.95f, -0.85f, 1f, 0.55f, 0f, 1f)
    cubicTo(-1f, 0.55f, -0.95f, -0.85f, 0f, -1f)
    close()
}

private class SkSpark(val x: Float, val y: Float, val ph: Float, val r: Float)

private val SkSparks = arrayOf(
    SkSpark(33.9f, 12.5f, 0.00f, 5.0f),  // bunga besar atas
    SkSpark(19.2f, 18.8f, 0.29f, 3.6f),
    SkSpark(17.8f, 38.3f, 0.52f, 4.2f),
    SkSpark(62.5f, 8.2f, 0.78f, 3.0f),   // kuncup
    SkSpark(74.3f, 72.8f, 0.14f, 4.8f),  // bunga besar bawah kanan
    SkSpark(81.6f, 67.6f, 0.61f, 3.6f),
    SkSpark(48.5f, 88.7f, 0.40f, 3.8f),
)

private class SkFly(val x: Float, val y: Float)

/** Titik asal kunang-kunang = pusat bunga. */
private val SkFlySrc = arrayOf(
    SkFly(33.9f, 12.5f), SkFly(17.8f, 38.3f), SkFly(74.3f, 72.8f), SkFly(48.5f, 88.7f), SkFly(81.6f, 67.6f), SkFly(19.2f, 18.8f),
)

private const val SK_FLIES = 12
private const val SK_PETALS = 10

private fun skFract(x: Float): Float = x - floor(x)

// ---------------------------------------------------------------------------------- aura
private fun DrawScope.drawSakuraAura(p: Float) {
    withTransform({ scale(size.width / 100f, size.height / 100f, Offset.Zero) }) {
        val pulse = 0.5f + 0.5f * sin(SK_TAU * 2f * p)
        drawCircle(SkAuraBrush, 50f, Offset(50f, 50f), alpha = 0.55f + 0.45f * pulse)
    }
}

// ---------------------------------------------------------------------------------- gambar + vfx
private fun DrawScope.drawSakuraArt(img: ImageBitmap, p: Float) {
    val s = size.width
    val breath = 1f + 0.010f * sin(SK_TAU * p)
    withTransform({ scale(breath, breath, Offset(s / 2f, s / 2f)) }) {
        drawImage(
            img, srcOffset = IntOffset.Zero, srcSize = IntSize(img.width, img.height),
            dstOffset = IntOffset.Zero, dstSize = IntSize(s.roundToInt(), s.roundToInt()), filterQuality = FilterQuality.Medium
        )
        // kilau diagonal: melintas di 40% awal siklus; hanya mewarnai piksel gambar
        val f = (p / 0.40f).coerceAtMost(1f)
        if (f < 1f) {
            val e = f * f * (3f - 2f * f)
            val cx = -0.3f * s + 1.6f * s * e
            val bw = s * 0.15f
            drawRect(
                Brush.linearGradient(listOf(Color.Transparent, Color(0x88FFFFFF), Color.Transparent), Offset(cx - bw, 0f), Offset(cx + bw, s * 0.5f)),
                blendMode = BlendMode.SrcAtop
            )
        }
    }
    withTransform({ scale(s / 100f, s / 100f, Offset.Zero) }) {
        drawTorii(p)
        drawFlies(p)
        drawPetalsSakura(p)
        drawSparksSakura(p)
    }
}

/** Cahaya torii (kiri bawah) berkedip lembut. */
private fun DrawScope.drawTorii(p: Float) {
    val a = 0.30f + 0.16f * sin(SK_TAU * (2f * p + 0.2f)) + 0.06f * sin(SK_TAU * (5f * p))
    withTransform({ translate(21f, 67f); scale(11f, 11f, Offset.Zero) }) {
        drawCircle(SkGlow, 1f, Offset.Zero, alpha = a.coerceIn(0f, 1f))
    }
}

/** Kunang-kunang: naik dari bunga sambil bergoyang, lalu memudar. */
private fun DrawScope.drawFlies(p: Float) {
    for (i in 0 until SK_FLIES) {
        val src = SkFlySrc[i % SkFlySrc.size]
        val fr = skFract(2f * p + i / SK_FLIES.toFloat())
        val fade = sin(SK_TAU / 2f * fr)
        if (fade < 0.02f) continue
        val dir = if (i % 2 == 0) 1f else -1f
        val x = src.x + dir * (3f + (i % 4)) * fr + 2.2f * sin(SK_TAU * (fr * 1.5f + i * 0.19f))
        val y = src.y - 12f * fr - (i % 3) * 1.5f * fr
        val c = if (i % 3 == 0) Color(0xFFFFE3EE) else Color(0xFFFF9CC2)
        val sz = 0.9f * (1f - 0.5f * fr)
        drawCircle(c, sz * 3f, Offset(x, y), alpha = 0.20f * fade)
        drawCircle(c, sz, Offset(x, y), alpha = 0.95f * fade)
    }
}

/** Kelopak sakura: melayang mengitari pita sambil berputar dan membalik. */
private fun DrawScope.drawPetalsSakura(p: Float) {
    for (i in 0 until SK_PETALS) {
        val fr = skFract(p + i / SK_PETALS.toFloat())
        val fade = sin(SK_TAU / 2f * fr)
        if (fade < 0.02f) continue
        val th = (i * 36f + 10f + 42f * fr) * (SK_TAU / 360f)
        val r = 42f + 6f * sin(SK_TAU * (fr * 1.5f + i * 0.11f))
        val x = 50f + r * cos(th)
        val y = 50f + r * sin(th) + 5f * fr
        val flip = cos(SK_TAU * (fr * 2f + i * 0.23f))
        val sz = 1.6f + (i % 3) * 0.5f
        val c = if (i % 2 == 0) Color(0xFFFFC7D8) else Color(0xFFFFB0CB)
        withTransform({
            translate(x, y)
            rotate(360f * fr * (if (i % 2 == 0) 1f else -1f) + i * 36f, Offset.Zero)
            scale(sz * (0.35f + 0.65f * abs(flip)), sz, Offset.Zero)
        }) {
            drawPath(SkPetal, c, alpha = 0.92f * fade)
        }
    }
}

/** Kilau bintang berkedip di bunga & kuncup. */
private fun DrawScope.drawSparksSakura(p: Float) {
    for (k in SkSparks) {
        val tw = max(0f, sin(SK_TAU * (2f * p + k.ph)))
        val t3 = tw * tw * tw
        if (t3 < 0.03f) continue
        rgStar(k.x, k.y, k.r * (0.35f + 0.65f * t3), Color(0xFFFFF1F5), t3, 45f * tw)
    }
}

// ===== WingsFrame =====
const val ANGEL_AVATAR_RATIO = 0.60f

private const val AG_TAU = 6.2831855f
private const val AG_STILL = 0.55f
private const val AG_MOTES = 12
private const val AG_FEATHERS = 5

@Composable
internal fun WingsFrameArt(art: Dp, animate: Boolean) {
    val img = ImageBitmap.imageResource(R.drawable.frame_angel)
    if (animate) {
        val phase = rememberFramePhase(8000, "angel")
        AngelLayers(img, art) { phase.value }
    } else {
        AngelLayers(img, art) { AG_STILL }
    }
}

@Composable
private fun AngelLayers(img: ImageBitmap, art: Dp, p: () -> Float) {
    Box(Modifier.requiredSize(art)) {
        Canvas(Modifier.fillMaxSize()) { drawAngelAura(p()) }
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) { drawAngelArt(img, p()) }
    }
}

private val AgAuraBrush = Brush.radialGradient(
    0.50f to Color(0x00FFD98A), 0.69f to Color(0x55FFD98A), 0.84f to Color(0x26FFD98A), 1f to Color(0x00FFD98A),
    center = Offset(50f, 50f), radius = 50f
)

private val AgGlow = Brush.radialGradient(listOf(Color(0xCCFFD98A), Color(0x00FFD98A)), center = Offset.Zero, radius = 1f)

private val AgFeather: Path = Path().apply {
    moveTo(0f, -1f)
    cubicTo(0.55f, -0.85f, 0.6f, 0.35f, 0f, 1f)
    cubicTo(-0.6f, 0.35f, -0.55f, -0.85f, 0f, -1f)
    close()
}

private class AgSpark(val x: Float, val y: Float, val ph: Float, val r: Float)

private val AgSparks = arrayOf(
    AgSpark(50.7f, 18.9f, 0.00f, 5.4f),
    AgSpark(74.7f, 31.9f, 0.31f, 4.4f),
    AgSpark(21.8f, 39.1f, 0.58f, 4.8f),
    AgSpark(50.1f, 79.3f, 0.17f, 5.4f),
    AgSpark(50.8f, 92.0f, 0.74f, 3.2f),
    AgSpark(34.4f, 11.7f, 0.45f, 4.0f),
    AgSpark(64.4f, 16.1f, 0.88f, 3.2f),
    AgSpark(10.9f, 74.7f, 0.66f, 3.4f)
)

private val AgDustSrc = arrayOf(
    Offset(50.7f, 18.9f), Offset(74.7f, 31.9f), Offset(21.8f, 39.1f),
    Offset(50.1f, 79.3f), Offset(34.4f, 11.7f), Offset(10.9f, 74.7f)
)

private val AgFeatherX = floatArrayOf(14f, 24f, 76f, 86f, 60f)

private fun agFract(x: Float): Float = x - floor(x)

private fun DrawScope.drawAngelAura(p: Float) {
    withTransform({ scale(size.width / 100f, size.height / 100f, Offset.Zero) }) {
        val pulse = 0.5f + 0.5f * sin(AG_TAU * 2f * p)
        drawCircle(AgAuraBrush, 50f, Offset(50f, 50f), alpha = 0.55f + 0.45f * pulse)
    }
}

private fun DrawScope.drawAngelArt(img: ImageBitmap, p: Float) {
    val s = size.width
    val breath = 1f + 0.010f * sin(AG_TAU * p)
    withTransform({ scale(breath, breath, Offset(s / 2f, s / 2f)) }) {
        drawImage(
            img, srcOffset = IntOffset.Zero, srcSize = IntSize(img.width, img.height),
            dstOffset = IntOffset.Zero, dstSize = IntSize(s.roundToInt(), s.roundToInt()), filterQuality = FilterQuality.Medium
        )
        val f = (p / 0.40f).coerceAtMost(1f)
        if (f < 1f) {
            val e = f * f * (3f - 2f * f)
            val cx = -0.3f * s + 1.6f * s * e
            val bw = s * 0.15f
            drawRect(
                Brush.linearGradient(listOf(Color.Transparent, Color(0x88FFF4D6), Color.Transparent), Offset(cx - bw, 0f), Offset(cx + bw, s * 0.5f)),
                blendMode = BlendMode.SrcAtop
            )
        }
    }
    withTransform({ scale(s / 100f, s / 100f, Offset.Zero) }) {
        drawHaloGlow(p)
        drawDust(p)
        drawFeathers(p)
        drawSparksWings(p)
    }
}

private fun DrawScope.drawHaloGlow(p: Float) {
    val a = 0.35f + 0.25f * sin(AG_TAU * 2f * p) + 0.05f * sin(AG_TAU * 5f * p)
    withTransform({ translate(49.5f, 10f); scale(15f, 4.5f, Offset.Zero) }) {
        drawCircle(AgGlow, 1f, Offset.Zero, alpha = a.coerceIn(0f, 1f))
    }
}

private fun DrawScope.drawDust(p: Float) {
    for (i in 0 until AG_MOTES) {
        val src = AgDustSrc[i % AgDustSrc.size]
        val fr = agFract(2f * p + i / AG_MOTES.toFloat())
        val fade = sin(AG_TAU / 2f * fr)
        if (fade < 0.02f) continue
        val dir = if (i % 2 == 0) 1f else -1f
        val x = src.x + dir * (2f + (i % 4)) * fr + 1.8f * sin(AG_TAU * (fr * 1.5f + i * 0.19f))
        val y = src.y - 11f * fr - (i % 3) * 1.2f * fr
        val c = if (i % 3 == 0) Color(0xFFFFF6DC) else Color(0xFFFFD98A)
        val sz = 0.8f * (1f - 0.5f * fr)
        drawCircle(c, sz * 3f, Offset(x, y), alpha = 0.18f * fade)
        drawCircle(c, sz, Offset(x, y), alpha = 0.95f * fade)
    }
}

private fun DrawScope.drawFeathers(p: Float) {
    for (i in 0 until AG_FEATHERS) {
        val fr = agFract(p + i / AG_FEATHERS.toFloat())
        val fade = sin(AG_TAU / 2f * fr)
        if (fade < 0.02f) continue
        val x = AgFeatherX[i] + 4f * sin(AG_TAU * (fr * 1.5f + i * 0.2f))
        val y = 18f + 62f * fr
        val flip = cos(AG_TAU * (fr * 2f + i * 0.23f))
        val sz = 2.6f + (i % 3) * 0.5f
        withTransform({
            translate(x, y)
            rotate(60f * sin(AG_TAU * (fr + i * 0.13f)), Offset.Zero)
            scale(sz * 0.45f * (0.35f + 0.65f * abs(flip)), sz, Offset.Zero)
        }) {
            drawPath(AgFeather, Color(0xFFFFFDF6), alpha = 0.85f * fade)
        }
    }
}

private fun DrawScope.drawSparksWings(p: Float) {
    for (k in AgSparks) {
        val tw = max(0f, sin(AG_TAU * (2f * p + k.ph)))
        val t3 = tw * tw * tw
        if (t3 < 0.03f) continue
        rgStar(k.x, k.y, k.r * (0.35f + 0.65f * t3), Color(0xFFFFF4D0), t3, 45f * tw)
    }
}

// ===== RingFrames =====
// ============================================================================================
// Bingkai avatar bergaya cincin (Emas, Neon, Sakura, Api, Es, Zamrud, Juara 1-3), versi hidup.
//
// Tiap bingkai bukan lagi sekadar cincin tipis yang diam, melainkan terdiri dari beberapa lapisan:
//  1. cahaya luar yang berdenyut (glow)
//  2. alas gelap tipis supaya cincin tetap tegas di latar apa pun
//  3. pita tebal bergradasi yang BERPUTAR (arah putar beda-beda per bingkai) + takik/ukiran di pita
//  4. tepi timbul (bevel) + kilap diam di kiri atas, jadi gradasi yang berputar terlihat seperti logam
//  5. komet cahaya yang meluncur mengitari pita, lengkap dengan ekor yang memudar
//  6. efek khas tiap bingkai: kelopak (Sakura), lidah api + bara (Api), kilau kristal (Es),
//     garis neon putus-putus (Neon), denyut permata (Zamrud), bintang mahkota (Juara)
//  7. bintang kilau yang berkedip di tepi luar
//
// Ringan: satu InfiniteTransition per avatar (0..1 per 6 detik), nilainya hanya dibaca di fase draw,
// semua gerakan berulang dalam bilangan bulat per siklus sehingga loop mulus tanpa lompatan.
// Avatar kecil (<= 36.dp) statis, persis seperti sebelumnya.
// ============================================================================================


private const val RG_TAU = 6.2831855f
private const val RG_STILL = 0.12f
private const val RG_PERIOD = 6000

private const val ST_GOLD = 0
private const val ST_NEON = 1
private const val ST_SAKURA = 2
private const val ST_FLAME = 3
private const val ST_ICE = 4
private const val ST_EMERALD = 5
private const val ST_CHAMP = 6
private const val ST_AURORA = 7
private const val ST_ROYAL = 8

/**
 * Parameter satu bingkai cincin.
 * [thick] tebal pita (fraksi dari diameter), [spin] putaran gradien per siklus (negatif = berlawanan arah jarum jam),
 * [comets] jumlah komet cahaya, [glow] kuat cahaya luar 0..1, [sparks] jumlah bintang kilau.
 */
internal class RingFx(
    val thick: Float,
    val spin: Int,
    val comets: Int,
    val tint: Color,
    val tint2: Color,
    val glow: Float,
    val sparks: Int,
    val sparkTint: Color,
    val style: Int
)

internal fun ringFxOf(id: String): RingFx = when (id) {
    "gold" -> RingFx(0.105f, 1, 1, Color(0xFFFFF6D0), Color(0xFFFFF6D0), 0.30f, 3, Color(0xFFFFF3B0), ST_GOLD)
    "neon" -> RingFx(0.092f, -1, 2, Color(0xFF8CFAFF), Color(0xFFFF8CF6), 0.46f, 2, Color.White, ST_NEON)
    "sakura" -> RingFx(0.100f, 1, 1, Color(0xFFFFF0F5), Color(0xFFFFF0F5), 0.30f, 0, Color.White, ST_SAKURA)
    "flame" -> RingFx(0.108f, 1, 1, Color(0xFFFFF1B0), Color(0xFFFFF1B0), 0.42f, 0, Color.White, ST_FLAME)
    "ice" -> RingFx(0.100f, -1, 1, Color(0xFFFFFFFF), Color(0xFFFFFFFF), 0.32f, 4, Color.White, ST_ICE)
    "emerald" -> RingFx(0.104f, 1, 1, Color(0xFFE6FFE0), Color(0xFFE6FFE0), 0.32f, 3, Color(0xFFD8FFE0), ST_EMERALD)
    "champ1" -> RingFx(0.114f, 1, 2, Color(0xFFFFF6C8), Color(0xFFFFE6A0), 0.44f, 4, Color(0xFFFFF3B0), ST_CHAMP)
    "champ2" -> RingFx(0.110f, 1, 1, Color(0xFFFFFFFF), Color(0xFFFFFFFF), 0.32f, 3, Color.White, ST_CHAMP)
    "champ3" -> RingFx(0.110f, 1, 1, Color(0xFFFFE3C8), Color(0xFFFFE3C8), 0.28f, 2, Color(0xFFFFD9B0), ST_CHAMP)
    "aurora" -> RingFx(0.098f, -1, 1, Color(0xFFBFFFF0), Color(0xFFFFC2EE), 0.50f, 2, Color(0xFFE6D6FF), ST_AURORA)
    "royal" -> RingFx(0.108f, 1, 1, Color(0xFFEAF0FF), Color(0xFFEAF0FF), 0.36f, 3, Color(0xFFDCE6FF), ST_ROYAL)
    else -> RingFx(0.100f, 1, 1, Color.White, Color.White, 0.28f, 2, Color.White, ST_GOLD)
}

/** Jarak pita ke tepi luar + celah ke avatar, dipakai FramedAvatar untuk menghitung diameter foto di dalam. */
internal fun ringInset(fx: RingFx): Float = fx.thick + 0.03f

// ---------------------------------------------------------------------------------- bentuk dasar (dibuat sekali)
private val RgStar: Path = Path().apply {
    moveTo(0f, -1f)
    quadraticBezierTo(0.10f, -0.10f, 1f, 0f)
    quadraticBezierTo(0.10f, 0.10f, 0f, 1f)
    quadraticBezierTo(-0.10f, 0.10f, -1f, 0f)
    quadraticBezierTo(-0.10f, -0.10f, 0f, -1f)
    close()
}

/** Lidah api menghadap ke atas (-y), alasnya di y = 0, lebar 1, tinggi 1.35. */
private val RgFlame: Path = Path().apply {
    moveTo(-0.5f, 0f)
    cubicTo(-0.55f, -0.45f, -0.12f, -0.6f, 0f, -1.35f)
    cubicTo(0.12f, -0.6f, 0.55f, -0.45f, 0.5f, 0f)
    close()
}

private const val RG_TICKS = 24
private val RgCos = FloatArray(RG_TICKS) { cos(RG_TAU * it / RG_TICKS) }
private val RgSin = FloatArray(RG_TICKS) { sin(RG_TAU * it / RG_TICKS) }

private fun rgFract(x: Float): Float = x - floor(x)

// ---------------------------------------------------------------------------------- komponen
/** Kanvas bingkai cincin. [live] = true menjalankan animasi; false menggambar satu pose diam. */
@Composable
internal fun RingFrameCanvas(colors: List<Color>, fx: RingFx, live: Boolean, modifier: Modifier = Modifier) {
    val brush = remember(colors) { Brush.sweepGradient(colors) }
    if (live) {
        val phase = rememberFramePhase(RG_PERIOD, "ring")
        Canvas(modifier) { drawRingFrame(brush, colors, fx, phase.value) }
    } else {
        Canvas(modifier) { drawRingFrame(brush, colors, fx, RG_STILL) }
    }
}

// ---------------------------------------------------------------------------------- gambar
internal fun DrawScope.drawRingFrame(brush: Brush, colors: List<Color>, fx: RingFx, p: Float) {
    val s = size.minDimension
    val cx = size.width / 2f
    val cy = size.height / 2f
    val c = Offset(cx, cy)
    val t = s * fx.thick
    val rc = s / 2f - s * 0.02f - t / 2f
    val spin = 360f * fx.spin * p
    val pulse = 0.5f + 0.5f * sin(RG_TAU * 2f * p)
    // api bergetar tidak beraturan; yang lain berdenyut halus
    val flick = if (fx.style == ST_FLAME) 0.5f + 0.25f * sin(RG_TAU * 3f * p) + 0.25f * sin(RG_TAU * 5f * p + 1.3f) else pulse

    // 1. cahaya luar
    withTransform({ rotate(spin, c) }) {
        drawCircle(brush, rc, c, alpha = fx.glow * (0.45f + 0.55f * flick) * 0.55f, style = Stroke(t * 2.5f))
        drawCircle(brush, rc, c, alpha = fx.glow * (0.45f + 0.55f * flick), style = Stroke(t * 1.6f))
    }

    // 2. alas gelap tipis
    drawCircle(Color.Black, rc, c, alpha = 0.42f, style = Stroke(t + s * 0.03f))

    // 3. pita berputar + ukiran
    withTransform({ rotate(spin, c) }) {
        drawCircle(brush, rc, c, style = Stroke(t))
        when (fx.style) {
            ST_GOLD, ST_CHAMP -> ringTicks(cx, cy, rc, t, Color.Black, 0.22f, s * 0.007f)
            ST_ICE -> ringTicks(cx, cy, rc, t, Color.White, 0.34f, s * 0.006f)
            ST_ROYAL -> ringTicks(cx, cy, rc, t, Color.White, 0.20f, s * 0.006f)
            else -> {}
        }
    }

    // 4. tepi timbul + kilap diam
    drawCircle(Color.White, rc + t * 0.38f, c, alpha = 0.5f, style = Stroke(t * 0.15f))
    drawCircle(Color.Black, rc - t * 0.40f, c, alpha = 0.30f, style = Stroke(t * 0.2f))
    drawArc(
        color = TextMain, startAngle = 200f, sweepAngle = 55f, useCenter = false,
        topLeft = Offset(cx - (rc + t * 0.16f), cy - (rc + t * 0.16f)), size = Size((rc + t * 0.16f) * 2f, (rc + t * 0.16f) * 2f),
        alpha = 0.30f + 0.18f * pulse, style = Stroke(t * 0.22f, cap = StrokeCap.Round)
    )

    // 5. efek khas
    when (fx.style) {
        ST_NEON -> {
            drawCircle(Color.White, rc, c, alpha = 0.50f + 0.28f * pulse, style = Stroke(t * 0.24f)) // inti tabung neon
            val ro = rc + t * 0.5f + s * 0.014f
            val tl = Offset(cx - ro, cy - ro)
            val sz = Size(ro * 2f, ro * 2f)
            for (k in 0 until 8) {
                drawArc(
                    color = if (k % 2 == 0) fx.tint else fx.tint2, startAngle = -360f * p + k * 45f, sweepAngle = 14f, useCenter = false,
                    topLeft = tl, size = sz, alpha = 0.55f + 0.4f * pulse, style = Stroke(s * 0.012f, cap = StrokeCap.Round)
                )
            }
        }
        ST_SAKURA -> {
            for (k in 0 until 5) {
                val ang = 360f * (p + k / 5f)
                val rad = ang * (RG_TAU / 360f)
                val rr = rc + t * 0.52f + s * 0.012f + s * 0.012f * sin(RG_TAU * (3f * p + k * 0.2f))
                val px = cx + rr * cos(rad)
                val py = cy + rr * sin(rad)
                val tilt = ang + 90f + 35f * sin(RG_TAU * (2f * p + k * 0.2f))
                withTransform({ translate(px, py); rotate(tilt, Offset.Zero) }) {
                    drawOval(Color(0xFFFFE4EE), Offset(-s * 0.036f, -s * 0.02f), Size(s * 0.072f, s * 0.04f), alpha = 0.95f)
                    drawOval(colors[1], Offset(-s * 0.02f, -s * 0.011f), Size(s * 0.04f, s * 0.022f), alpha = 0.7f)
                }
            }
        }
        ST_FLAME -> {
            val n = 12
            for (k in 0 until n) {
                val a = 360f * k / n
                val h = t * (0.85f + 0.5f * (0.5f + 0.5f * sin(RG_TAU * (3f * p + k * 0.37f))) + 0.22f * sin(RG_TAU * (5f * p + k * 0.61f)))
                val sway = 7f * sin(RG_TAU * (2f * p + k * 0.23f))
                withTransform({
                    translate(cx, cy); rotate(a + sway, Offset.Zero)
                    translate(0f, -(rc + t * 0.40f)); scale(t * 0.64f, h, Offset.Zero)
                }) {
                    drawPath(RgFlame, colors[1], alpha = 0.92f)
                    withTransform({ scale(0.55f, 0.62f, Offset.Zero) }) { drawPath(RgFlame, colors[0], alpha = 0.95f) }
                }
            }
            for (k in 0 until 6) { // bara naik
                val fr = rgFract(2f * p + k / 6f)
                val a = (k * 61f + 20f) * (RG_TAU / 360f)
                val rr = rc + t * 0.5f + fr * s * 0.07f
                drawCircle(colors[0], s * 0.016f * (1f - fr * 0.5f), Offset(cx + rr * cos(a), cy + rr * sin(a)), alpha = sin(RG_TAU / 2f * fr))
            }
        }
        ST_EMERALD -> {
            drawCircle(colors[0], rc - t * 0.5f, c, alpha = 0.25f + 0.45f * pulse, style = Stroke(s * 0.012f))
        }
        ST_AURORA -> {
            drawCircle(colors[0], rc - t * 0.5f, c, alpha = 0.20f + 0.40f * pulse, style = Stroke(s * 0.010f))
            for (k in 0 until 3) { // tiga bola cahaya mengorbit di tepi pita, warnanya bergantian
                val rad = RG_TAU * (p + k / 3f)
                val rr = rc + t * 0.5f - s * 0.004f + s * 0.008f * sin(RG_TAU * (2f * p + k * 0.33f))
                val o = Offset(cx + rr * cos(rad), cy + rr * sin(rad))
                val tint = colors[k % 3]
                drawCircle(tint, s * 0.050f, o, alpha = 0.16f)
                drawCircle(tint, s * 0.028f, o, alpha = 0.50f)
                drawCircle(Color.White, s * 0.012f, o, alpha = 0.95f)
            }
        }
        ST_ROYAL -> {
            drawCircle(Color.White, rc, c, alpha = 0.16f + 0.12f * pulse, style = Stroke(t * 0.10f)) // garis perak tipis di tengah pita
            val g = s * 0.022f
            for (k in 0 until 8) { // delapan permata, menyala bergantian mengitari cincin
                val rad = RG_TAU * k / 8f
                val glow = max(0f, sin(RG_TAU * (p - k / 8f)))
                val gx = cx + rc * cos(rad)
                val gy = cy + rc * sin(rad)
                withTransform({ translate(gx, gy); rotate(45f + 360f * k / 8f, Offset.Zero) }) {
                    drawRect(Color(0xFF0D1450), Offset(-g * 1.25f, -g * 1.25f), Size(g * 2.5f, g * 2.5f), alpha = 0.55f)
                    drawRect(fx.tint, Offset(-g, -g), Size(g * 2f, g * 2f), alpha = 0.55f + 0.45f * glow)
                    drawRect(Color.White, Offset(-g * 0.45f, -g * 0.45f), Size(g * 0.9f, g * 0.9f), alpha = 0.35f + 0.65f * glow)
                }
            }
        }
        ST_CHAMP -> {
            val ty = cy - (rc + t * 0.5f)
            rgStar(cx, ty, s * 0.085f * (0.72f + 0.28f * pulse), fx.sparkTint, 1f, 0f)
        }
        else -> {}
    }

    // 6. komet cahaya
    for (k in 0 until fx.comets) {
        val tint = if (k % 2 == 0) fx.tint else fx.tint2
        rgComet(cx, cy, rc, t, 360f * (2f * p + k.toFloat() / fx.comets) + 30f, tint, 85f)
    }

    // 7. bintang kilau di tepi luar (berputar berlawanan arah komet)
    if (fx.sparks > 0) {
        val ro = rc + t * 0.5f + s * 0.004f
        for (k in 0 until fx.sparks) {
            val tw = max(0f, sin(RG_TAU * (2f * p + k * 0.37f)))
            val tw3 = tw * tw * tw
            if (tw3 < 0.03f) continue
            val ang = (360f * k / fx.sparks - 360f * p - 40f) * (RG_TAU / 360f)
            rgStar(cx + ro * cos(ang), cy + ro * sin(ang), s * 0.07f * (0.35f + 0.65f * tw3), fx.sparkTint, tw3, 45f * tw)
        }
    }
}

/** Takik/ukiran melintang di pita (ikut berputar bersama pita). */
private fun DrawScope.ringTicks(cx: Float, cy: Float, rc: Float, t: Float, color: Color, alpha: Float, w: Float) {
    val r0 = rc - t * 0.5f
    val r1 = rc + t * 0.5f
    for (i in 0 until RG_TICKS) {
        drawLine(color, Offset(cx + r0 * RgCos[i], cy + r0 * RgSin[i]), Offset(cx + r1 * RgCos[i], cy + r1 * RgSin[i]), strokeWidth = w, alpha = alpha)
    }
}

/** Satu bintang empat sudut (kilau) dengan inti putih. */
internal fun DrawScope.rgStar(x: Float, y: Float, r: Float, tint: Color, a: Float, rot: Float) {
    withTransform({ translate(x, y); rotate(rot, Offset.Zero); scale(r, r, Offset.Zero) }) {
        drawPath(RgStar, tint, alpha = a)
        withTransform({ scale(0.45f, 0.45f, Offset.Zero) }) { drawPath(RgStar, Color.White, alpha = a) }
    }
}

/** Komet cahaya yang meluncur di cincin: ekor memudar sepanjang [tailDeg] derajat, kepala menyala. */
internal fun DrawScope.rgComet(cx: Float, cy: Float, rc: Float, t: Float, headDeg: Float, tint: Color, tailDeg: Float) {
    val steps = 14
    val seg = tailDeg / steps
    val tl = Offset(cx - rc, cy - rc)
    val sz = Size(rc * 2f, rc * 2f)
    val st = Stroke(t * 0.7f)
    for (i in 0 until steps) {
        val k = (i + 1) / steps.toFloat()
        drawArc(color = tint, startAngle = headDeg - tailDeg + i * seg, sweepAngle = seg + 0.8f, useCenter = false, topLeft = tl, size = sz, alpha = k * k * 0.85f, style = st)
    }
    val rad = headDeg * (RG_TAU / 360f)
    val hx = cx + rc * cos(rad)
    val hy = cy + rc * sin(rad)
    drawCircle(tint, t * 1.15f, Offset(hx, hy), alpha = 0.16f)
    drawCircle(tint, t * 0.70f, Offset(hx, hy), alpha = 0.32f)
    drawCircle(Color.White, t * 0.34f, Offset(hx, hy), alpha = 0.95f)
}

// ===== FramePhase =====
/**
 * Fase animasi 0..1 untuk frame avatar / efek kartu yang dekoratif dan bergerak lambat (periode 8-12 detik).
 * Nilainya dibulatkan ke ~[fps] langkah per detik, jadi kanvas hanya digambar ulang segitu kali (bukan tiap frame layar 90/120 Hz).
 * Banyak avatar berframe di daftar komentar/chat/ranking jadi jauh lebih ringan, dan gerakannya yang pelan tetap terlihat mulus.
 */
@Composable
fun rememberFramePhase(periodMs: Int, label: String, fps: Int = 30): State<Float> {
    if (Perf.low) return remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val raw = rememberInfiniteTransition(label = label).animateFloat(
        0f, 1f, infiniteRepeatable(tween(periodMs, easing = LinearEasing), RepeatMode.Restart), label = "${label}_p"
    )
    val steps = (periodMs.toLong() * fps / 1000L).toInt().coerceAtLeast(1)
    return remember(steps) { derivedStateOf { (raw.value * steps).toInt() / steps.toFloat() } }
}
