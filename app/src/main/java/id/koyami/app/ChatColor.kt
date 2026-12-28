package id.koyami.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb

/**
 * Warna bubble pesan KITA sendiri, dipakai di Public Chat dan chat teman.
 * Disimpan di perangkat saja (tidak dikirim ke server): orang lain tetap melihat bubble-mu dengan warna bawaan
 * di layar mereka, dan kamu melihat bubble-mu sendiri dengan warna pilihanmu. null = warna bawaan.
 */
object ChatColor {
    private var prefs: SharedPreferences? = null
    var custom by mutableStateOf<Color?>(null); private set

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("chat_color", Context.MODE_PRIVATE).also { prefs = it }
        if (p.contains("mine")) custom = Color(p.getInt("mine", 0))
    }

    /** Ubah warna di layar saja (dipakai saat slider digeser); panggil [commit] setelah selesai agar tersimpan. */
    fun preview(c: Color) { custom = c.copy(alpha = 1f) }

    fun commit() { custom?.let { prefs?.edit()?.putInt("mine", it.toArgb())?.apply() } }

    fun set(c: Color) { preview(c); commit() }

    fun reset() { custom = null; prefs?.edit()?.remove("mine")?.apply() }

    fun isLight(c: Color) = c.luminance() > 0.5f

    /** Warna teks yang terbaca di atas bubble berwarna [bg]. */
    fun fg(bg: Color): Color = if (isLight(bg)) OnAccent else Color(0xFFF2F4F8)
}

/** Pilihan bentuk bubble. [Default] = bentuk lama (Public Chat: sudut atas lancip di pesan pertama; chat teman: rata). */
enum class BubbleStyle(val label: String) { Default("Bawaan"), Round("Bulat"), Sharp("Tajam"), Phone("iPhone"), TopTail("Flick") }

/**
 * Bentuk bubble SEMUA pesan di Public Chat dan chat teman (milikmu dan milik orang lain), disimpan di perangkat ini saja.
 * [head] = pesan pertama dalam kelompok (hanya dipakai gaya Bawaan di Public Chat; chat teman memanggil dengan false).
 */
object ChatShape {
    private var prefs: SharedPreferences? = null
    var style by mutableStateOf(BubbleStyle.Default); private set

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("chat_color", Context.MODE_PRIVATE).also { prefs = it }
        style = BubbleStyle.values().firstOrNull { it.name == p.getString("shape", null) } ?: BubbleStyle.Default
    }

    fun set(s: BubbleStyle) { style = s; prefs?.edit()?.putString("shape", s.name)?.apply() }

    /** Ruang di sisi pengirim untuk ekor gaya Flick; ada di SEMUA bubble (bukan hanya yang berekor) supaya badan bubble sejajar. 0 untuk gaya lain. */
    fun tailSide(s: BubbleStyle = style): Dp = if (s == BubbleStyle.TopTail) TT_TAIL_W.dp else 0.dp

    fun shape(mine: Boolean, head: Boolean = false, s: BubbleStyle = style): Shape {
        // sudut: kiri-atas, kanan-atas, kanan-bawah, kiri-bawah; "ekor" = sudut yang menghadap pengirim
        fun r(big: Float, tail: Float, tailTop: Boolean) = when {
            mine && tailTop -> RoundedCornerShape(big.dp, tail.dp, big.dp, big.dp)
            mine -> RoundedCornerShape(big.dp, big.dp, tail.dp, big.dp)
            tailTop -> RoundedCornerShape(tail.dp, big.dp, big.dp, big.dp)
            else -> RoundedCornerShape(big.dp, big.dp, big.dp, tail.dp)
        }
        return when (s) {
            BubbleStyle.Default -> if (head) r(16f, 6f, true) else RoundedCornerShape(16.dp)
            BubbleStyle.Round -> RoundedCornerShape(22.dp)
            BubbleStyle.Sharp -> RoundedCornerShape(5.dp)
            BubbleStyle.Phone -> r(PHONE_R, 4f, false) // iPhone polos: sudut bulat sedang, sudut bawah dekat pengirim lancip
            BubbleStyle.TopTail -> TopTailBubbleShape(mine, head) // ekor kecil di sudut atas pada pesan pertama kelompok
        }
    }
}

private const val PHONE_R = 14f      // radius sudut gaya iPhone (dp): membulat tapi ujungnya bukan pil

private const val TT_R = 14f      // radius sudut gaya Flick (dp)
private const val TT_TAIL_W = 5f  // lebar ekor di sisi pengirim (dp), diukur dari screenshot acuan
private const val TT_TAIL_H = 7f  // tinggi ekor (dp)

/**
 * Bubble Flick: badan membulat dan, pada pesan pertama dalam kelompok ([head]), ekor kecil runcing di sudut atas
 * yang menghadap pengirim (kiri untuk pesan orang lain, kanan untuk pesanmu). Ruang ekor selalu disisakan di sisi pengirim
 * pada semua bubble; isi bubble perlu padding ekstra [ChatShape.tailSide] di sisi itu. Seluruh ekor berada di dalam kotak bubble.
 */
private class TopTailBubbleShape(private val mine: Boolean, private val head: Boolean) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val u = density.density
        val w = size.width
        val h = size.height
        val t = TT_TAIL_W * u
        val th = TT_TAIL_H * u
        val r = minOf(TT_R * u, (h - 0f) / 2f)
        // koordinat dasar: ekor di KIRI (pesan orang lain); pesanmu dicerminkan
        fun x(v: Float) = if (mine) w - v else v
        val path = Path()
        fun corner(cx: Float, cy: Float, start: Float, sweep: Float, move: Boolean) {
            val c = x(cx)
            path.arcTo(Rect(c - r, cy - r, c + r, cy + r), if (mine) 180f - start else start, if (mine) -sweep else sweep, move)
        }
        if (head) {
            path.moveTo(x(0f), 0f)            // ujung ekor, rata dengan sisi atas bubble
            path.lineTo(x(w - r), 0f)
        } else {
            corner(t + r, r, 180f, 90f, true) // pesan lanjutan: sudut atas dekat pengirim tetap bulat
            path.lineTo(x(w - r), 0f)
        }
        corner(w - r, r, 270f, 90f, false)
        path.lineTo(x(w), h - r)
        corner(w - r, h - r, 0f, 90f, false)
        path.lineTo(x(t + r), h)
        corner(t + r, h - r, 90f, 90f, false)
        if (head) {
            path.lineTo(x(t), th)
            path.lineTo(x(0f), 0f) // sisi bawah ekor: garis miring lurus ke ujung
        }
        path.close()
        return Outline.Generic(path)
    }
}
