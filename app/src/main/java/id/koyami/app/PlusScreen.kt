package id.koyami.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

val LocalOpenPlus = staticCompositionLocalOf<() -> Unit> { {} }

private val Blue = Color(0xFF45BDF2)
private val BlueLight = Color(0xFFA6E9FF)
private val BlueDeep = Color(0xFF2196DC)
private val Ink = Color(0xFF04131F)
private val Panel = Color(0xFF141416)
private val PanelLine = Brush.verticalGradient(listOf(Color(0x4045BDF2), Color(0x0D45BDF2)))

/** Halaman benefit Koyami Premium. Belum ada pembayaran di aplikasi, jadi pembelian lewat admin. */
@Composable
fun PlusScreen(onBack: () -> Unit) {
    val openUser = LocalOpenUser.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    val active = Auth.user?.premium == true
    LaunchedEffect(Unit) { Auth.refreshUser(0) }
    Column(Modifier.fillMaxSize().background(Bg)) {
        SubTopBar("Premium", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Hero(active)
            Text("Yang kamu dapat", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp, start = 4.dp))
            WideBenefit(Ic.Download, "Unduh sekaligus", "5, 10, atau semua chapter sekali ketuk")
            TileRow {
                Tile(Ic.Comment, "Warna bubble chat", "Pilih warna gelembung pesanmu")
                Tile(Ic.Person, "Tema & frame profil", "Tampilan profil khusus Premium")
            }
            TileRow {
                Tile(Ic.Gift, "Bagi-bagi Coins", "Kirim hadiah Coins di Chat Global")
                Tile(Ic.Check, "Badge Premium", "Tanda khusus di samping namamu")
            }
        }
        if (!active) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            error?.let { Text(it, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp)) }
            Box(
                Modifier.fillMaxWidth().height(52.dp).clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(BlueLight, Blue, BlueDeep)))
                    .clickable { scope.launch { runCatching { Net.api.developer().data.id }.onSuccess(openUser).onFailure { error = it.friendly() } } },
                contentAlignment = Alignment.Center
            ) { Text("Beli Koyami Premium", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
            Text("Pembelian lewat admin", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun Hero(active: Boolean) {
    val shape = RoundedCornerShape(24.dp)
    val float by rememberInfiniteTransition(label = "gem").animateFloat(
        -1f, 1f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "float"
    )
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF0C2233), Panel)))
            .border(1.dp, Brush.verticalGradient(listOf(Blue.copy(alpha = 0.8f), Blue.copy(alpha = 0.12f))), shape)
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(112.dp).drawBehind {
                drawCircle(Brush.radialGradient(listOf(Color(0x5545BDF2), Color.Transparent), radius = size.minDimension * 0.75f), radius = size.minDimension * 0.75f)
            },
            contentAlignment = Alignment.Center
        ) {
            PremiumBadge(Modifier.graphicsLayer { translationY = float * 5.dp.toPx() }, size = 76.dp)
        }
        Text(
            "Koyami Premium",
            style = TextStyle(brush = Brush.horizontalGradient(listOf(BlueLight, Blue, BlueLight))),
            fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp)
        )
        Text("Baca lebih nyaman, tampil lebih beda", color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
        if (active) Text(
            "Sudah aktif di akunmu", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 14.dp).clip(CircleShape).background(Blue).padding(horizontal = 14.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun IconBubble(icon: ImageVector) {
    Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(Blue.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Blue, modifier = Modifier.size(22.dp))
    }
}

private fun Modifier.panel(): Modifier {
    val shape = RoundedCornerShape(18.dp)
    return clip(shape).background(Panel).border(1.dp, PanelLine, shape)
}

@Composable
private fun WideBenefit(icon: ImageVector, title: String, desc: String) {
    Row(Modifier.fillMaxWidth().panel().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBubble(icon)
        Column(Modifier.padding(start = 14.dp)) {
            Text(title, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(desc, color = Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun TileRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

@Composable
private fun RowScope.Tile(icon: ImageVector, title: String, desc: String) {
    Column(Modifier.weight(1f).fillMaxHeight().panel().padding(14.dp)) {
        IconBubble(icon)
        Text(title, color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
        Text(desc, color = Muted, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp))
    }
}
