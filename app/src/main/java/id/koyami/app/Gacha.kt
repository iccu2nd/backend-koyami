package id.koyami.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val gachaSorts = listOf("popular", "rating", "latest")
private val gachaTypeNames = mapOf("manga" to "Manga", "manhwa" to "Manhwa", "manhua" to "Manhua", "comic" to "Komik", "novel" to "Novel")
private val CoverW = 104.dp
private val CoverH = 156.dp
private const val ShuffleSteps = 10

private suspend fun gachaPool(): List<Series> {
    suspend fun load(p: Int, sort: String) = runCatching { Net.browse(p, 30, null, sort, null, null) }.getOrDefault(emptyList())
    var l = load((1..5).random(), gachaSorts.random())
    if (l.isEmpty()) l = load(1, "popular")
    return l.filter { it.type?.lowercase() != "novel" }.let { c -> c.filter { it.cover.isNotBlank() }.ifEmpty { c } }
}

@Composable
private fun GachaButton(text: String, primary: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Text(text, color = if (primary) OnAccent else Color.White, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 1,
        modifier = modifier.alpha(if (enabled) 1f else 0.5f).clip(shape).background(if (primary) Accent else Color.Transparent).border(1.dp, if (primary) Accent else Color.Transparent, shape)
            .clickable(enabled = enabled, onClick = onClick).padding(vertical = 11.dp, horizontal = 12.dp))
}

@Composable
fun ComicGacha(onOpen: (Series) -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var shown by remember { mutableStateOf<Series?>(null) }
    var rolling by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    fun roll() {
        if (rolling) return
        scope.launch {
            rolling = true
            failed = false
            val pool = gachaPool()
            if (pool.isEmpty()) {
                failed = true
                rolling = false
                return@launch
            }
            val picked = pool.random()
            repeat(ShuffleSteps) { i ->
                shown = pool.random()
                delay(80L + i * 18L)
            }
            shown = picked
            rolling = false
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    val shape = RoundedCornerShape(16.dp)
    val coverShape = RoundedCornerShape(10.dp)

    Column(modifier.fillMaxWidth()) {
        Text("Gacha Komik", color = TextMain, fontSize = 20.sp, modifier = Modifier.padding(top = 24.dp, bottom = 12.dp))
        Row(Modifier.fillMaxWidth().clip(shape).background(CardBg).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(CoverW, CoverH).clip(coverShape).background(Color(0xFF1C1C1E)).alpha(if (rolling) 0.65f else 1f), Alignment.Center) {
                val s = shown
                if (s != null) key(s.id) { Img(s.cover, s.provider, Modifier.fillMaxSize(), maxW = 320) }
                else Text("?", color = Muted, fontSize = 36.sp)
            }
            Column(Modifier.weight(1f).height(CoverH), verticalArrangement = Arrangement.SpaceBetween) {
                val s = shown
                Column {
                    if (s == null) {
                        Text("Bingung mau baca apa?", color = TextMain, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(if (failed) "Gagal memuat, coba lagi." else "Kocok dan biarkan Koyami memilihkan satu komik.", color = if (failed) PopupRed else Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                    } else {
                        Text(s.title, color = TextMain, fontSize = 17.sp, lineHeight = 22.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            s.rating?.takeIf { it > 0 }?.let {
                                Icon(Ic.StarOn, null, tint = Star, modifier = Modifier.size(14.dp))
                                Text("%.1f".format(it), color = TextMain, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, end = 8.dp))
                            }
                            Text(gachaTypeNames[s.type?.lowercase()] ?: s.type.orEmpty().replaceFirstChar { it.uppercase() }, color = Muted, fontSize = 13.sp, maxLines = 1)
                        }
                        if (failed) Text("Gagal memuat, coba lagi.", color = PopupRed, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                }
                if (s == null) GachaButton(if (rolling) "Mengocok..." else "Kocok", true, Modifier.fillMaxWidth(), enabled = !rolling) { roll() }
                else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GachaButton(if (rolling) "Mengocok..." else "Kocok lagi", false, Modifier.weight(1f), enabled = !rolling) { roll() }
                    GachaButton("Baca", true, Modifier.weight(1f), enabled = !rolling) { onOpen(s) }
                }
            }
        }
    }
}
