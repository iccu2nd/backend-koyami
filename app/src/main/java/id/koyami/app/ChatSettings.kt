package id.koyami.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val PublicDefault = Color(0xFF3A3A3C)
private val FriendDefault = Color(0xFF3A3A3C)        // bawaan bubble sendiri di chat teman
private val IPhoneColors = listOf(Color(0xFF0A84FF), Color(0xFF30D158), Color(0xFF3A3A3C))
private val MoreColors = listOf(
    Color(0xFF5E5CE6), Color(0xFFBF5AF2), Color(0xFFFF375F), Color(0xFFFF453A), Color(0xFFFF9F0A), Color(0xFFFFD60A),
    Color(0xFF64D2FF), Color(0xFF40C8E0), Color(0xFF66D4CF), Color(0xFFAC8E68), Color(0xFF1C1C1E), Color(0xFFFFFFFF)
)

/**
 * Halaman "Tampilan Chat" (menu Profil): warna dan bentuk bubble. Urutannya sengaja dibuat sederhana:
 * pratinjau langsung di atas, lalu pilih warna (satu ketukan), lalu pilih bentuk (satu ketukan). Slider hanya muncul bila ingin meracik warna sendiri.
 * Semua tersimpan di perangkat ini saja.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatSettingsScreen(onBack: () -> Unit) {
    val cur = if (Auth.user?.premium == true) ChatColor.custom else null
    val style = ChatShape.style
    val tick = rememberTick()
    fun hsvOf(c: Color): FloatArray = FloatArray(3).also { android.graphics.Color.colorToHSV(c.toArgb(), it) }
    val init = remember { hsvOf(cur ?: PublicDefault) }
    var h by remember { mutableFloatStateOf(init[0]) }
    var sat by remember { mutableFloatStateOf(init[1]) }
    var v by remember { mutableFloatStateOf(init[2]) }
    var mix by remember { mutableStateOf(false) }
    val plus = Auth.user?.premium == true
    val openPlus = LocalOpenPlus.current
    fun sync(c: Color) { val a = hsvOf(c); h = a[0]; sat = a[1]; v = a[2] }
    val sliderColors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color(0xFF3E3E3E))

    Column(Modifier.fillMaxSize().background(ProfBg)) {
        SubTopBar("Tampilan Chat", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = LocalNavSpace.current)) {
            Spacer(Modifier.height(16.dp))

            // ---- pratinjau langsung: satu percakapan saja (warna dan bentuk ini berlaku di Public Chat dan chat teman)
            Column(Modifier.fillMaxWidth().glowCard(RoundedCornerShape(24.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PreviewBubble(false, Color(0xFF262628), 0.66f, 64.dp, head = true)
                PreviewBubble(true, cur ?: PublicDefault, 0.52f, 52.dp, head = true)
            }

            // ---- warna
            SetHeader("Warna bubble pesanmu")
            Box {
                SetCard {
                    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 28.dp, bottom = 16.dp)) {
                        val dots = buildList<@Composable () -> Unit> {
                            add { ColorDot(Brush.linearGradient(listOf(PublicDefault, FriendDefault)), cur == null) { tick(); ChatColor.reset(); sync(PublicDefault) } }
                            (IPhoneColors + MoreColors).forEach { c ->
                                add { ColorDot(SolidColor(c), cur != null && cur.toArgb() == c.toArgb()) { tick(); if (plus) { ChatColor.set(c); sync(c) } else openPlus() } }
                            }
                            add { ColorDot(Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)), mix) { tick(); if (plus) mix = !mix else openPlus() } }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            dots.chunked(DotColumns).forEach { rowDots ->
                                Row(Modifier.fillMaxWidth()) {
                                    rowDots.forEach { dot -> Box(Modifier.weight(1f), Alignment.Center) { dot() } }
                                    repeat(DotColumns - rowDots.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                        Text(
                            "Lingkaran pertama untuk warna bawaan, lingkaran pelangi untuk racik warna sendiri.",
                            color = ProfMuted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 16.dp, start = 4.dp, end = 4.dp)
                        )
                        if (mix) {
                            Text("Warna", color = ProfMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
                            Slider(h, { h = it; ChatColor.preview(Color.hsv(h, sat, v)) }, onValueChangeFinished = { ChatColor.commit(); tick() }, valueRange = 0f..360f, colors = sliderColors)
                            Text("Pekat", color = ProfMuted, fontSize = 12.sp)
                            Slider(sat, { sat = it; ChatColor.preview(Color.hsv(h, sat, v)) }, onValueChangeFinished = { ChatColor.commit(); tick() }, valueRange = 0f..1f, colors = sliderColors)
                            Text("Terang", color = ProfMuted, fontSize = 12.sp)
                            Slider(v, { v = it; ChatColor.preview(Color.hsv(h, sat, v)) }, onValueChangeFinished = { ChatColor.commit(); tick() }, valueRange = 0f..1f, colors = sliderColors)
                        }
                    }
                }
                if (!plus) PlusTag(Modifier.align(Alignment.TopEnd).padding(end = 14.dp).offset(y = (-10).dp))
            }

            // ---- bentuk
            SetHeader("Bentuk bubble")
            SetCard {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BubbleStyle.values().toList().chunked(3).forEach { rowItems ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowItems.forEach { st ->
                                val on = st == style
                                val edge = RoundedCornerShape(14.dp)
                                Column(
                                    Modifier.weight(1f).clip(edge).border(if (on) 2.dp else 1.dp, if (on) Color.White else Color(0x33FFFFFF), edge)
                                        .clickable { tick(); ChatShape.set(st) }.padding(vertical = 12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(Modifier.width(54.dp).height(34.dp).clip(ChatShape.shape(true, true, st)).background(cur ?: PublicDefault))
                                    Text(st.label, color = if (on) TextMain else ProfMuted, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(top = 8.dp))
                                }
                            }
                            repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) } // baris terakhir: sisakan ruang agar ukuran kartu sama
                        }
                    }
                }
            }

            Text(
                "Cuma terlihat di HP kamu",
                color = ProfMuted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 8.dp)
            )

            // ---- kembali ke awal
            Spacer(Modifier.height(12.dp))
            SetCard {
                Row(
                    Modifier.fillMaxWidth().clickable { tick(); ChatColor.reset(); ChatShape.set(BubbleStyle.Default); sync(PublicDefault) }.padding(horizontal = 16.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Ic.Refresh, null, tint = TextMain, modifier = Modifier.size(24.dp))
                    Text("Kembalikan ke bawaan", color = TextMain, fontSize = 16.sp, modifier = Modifier.weight(1f).padding(start = 16.dp))
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Bubble contoh tanpa teks: hanya warna dan bentuk yang sedang dipilih. */
@Composable
private fun PreviewBubble(mine: Boolean, bg: Color, widthFraction: Float, height: Dp, head: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Box(Modifier.fillMaxWidth(widthFraction).height(height).clip(ChatShape.shape(mine, head)).background(bg))
    }
}

private const val DotColumns = 6

@Composable
private fun ColorDot(fill: Brush, selected: Boolean, onClick: () -> Unit) =
    Box(
        Modifier.size(42.dp).clip(CircleShape).background(fill)
            .border(if (selected) 2.5.dp else 1.dp, if (selected) Color.White else Color(0x33FFFFFF), CircleShape)
            .clickable(onClick = onClick)
    )
