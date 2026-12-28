package id.koyami.app

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Keadaan kosong yang hidup: ikon dalam lingkaran lembut yang melayang naik-turun dan bergoyang pelan,
 * dengan bayangan kecil di bawahnya yang mengecil saat ikon naik. Dipakai di Pustaka, Notifikasi, dan riwayat komentar.
 */
@Composable
fun EmptyState(icon: ImageVector, text: String) {
    val t = rememberInfiniteTransition(label = "emptyState")
    val bob by t.animateFloat(-1f, 1f, infiniteRepeatable(tween(1900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bob")
    val sway by t.animateFloat(-1f, 1f, infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "sway")
    Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Box(
            Modifier.size(84.dp).graphicsLayer { translationY = bob * 6.dp.toPx(); rotationZ = sway * 5f }
                .clip(CircleShape).background(Color(0x14FFFFFF)),
            Alignment.Center
        ) { Icon(icon, null, tint = Muted, modifier = Modifier.size(40.dp)) }
        Box(
            Modifier.padding(top = 14.dp).width(44.dp).height(6.dp)
                .graphicsLayer { scaleX = 1f + bob * 0.14f; alpha = 0.55f + bob * 0.15f } // bob -1 = ikon di atas: bayangan lebih kecil dan pudar
                .clip(CircleShape).background(Color(0x22FFFFFF))
        )
        Text(text, color = Muted, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 18.dp))
    }
}
