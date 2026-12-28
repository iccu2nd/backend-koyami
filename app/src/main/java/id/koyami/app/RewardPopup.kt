package id.koyami.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.Text

@Composable
fun RewardPopup(title: String, amount: Int, unit: String, auto: Boolean = false, onClose: () -> Unit) {
    val pop = remember { Animatable(if (auto) 0.92f else 0.7f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = if (auto) Spring.DampingRatioNoBouncy else Spring.DampingRatioMediumBouncy)) }
    if (auto) LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(2200)
        onClose()
    }
    Dialog(onClose) {
        Column(
            Modifier.fillMaxWidth().graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                .clip(RoundedCornerShape(24.dp)).background(CardBg).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(Modifier.size(width = 240.dp, height = 156.dp), Alignment.Center) {
                Box(Modifier.size(156.dp).background(Brush.radialGradient(listOf(CoinGold.copy(alpha = 0.35f), Color.Transparent))))
                CoinIcon(64.dp, Modifier.align(Alignment.BottomStart).padding(start = 0.dp).offset(x = 28.dp, y = (-18).dp))
                CoinIcon(64.dp, Modifier.align(Alignment.BottomEnd).offset(x = (-28).dp, y = (-18).dp))
                CoinIcon(124.dp)
            }
            Text("Hadiah diterima", color = TextMain, fontSize = 18.sp)
            Row(verticalAlignment = Alignment.Bottom) {
                Text("+$amount", color = CoinGold, fontSize = 48.sp, lineHeight = 52.sp)
                Text(unit, color = TextMain, fontSize = 16.sp, modifier = Modifier.padding(start = 8.dp, bottom = 9.dp))
            }
            Text(title, color = Muted, fontSize = 13.sp)
            if (!auto) Box(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(50)).background(Accent).clickable(onClick = onClose), Alignment.Center) {
                Text("Oke", color = OnAccent, fontSize = 15.sp)
            }
        }
    }
}
