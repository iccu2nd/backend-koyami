package id.koyami.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text

/** Popup hadiah: muncul dengan fade singkat, ditutup lewat ikon X atau ketuk di luar. */
@Composable
fun RewardPopup(title: String, amount: Int, unit: String, onClose: () -> Unit) {
    val fade = remember { Animatable(0f) }
    LaunchedEffect(Unit) { fade.animateTo(1f, tween(150)) }
    Dialog(onClose) {
        Box(Modifier.fillMaxWidth().graphicsLayer { alpha = fade.value }.clip(RoundedCornerShape(20.dp)).background(CardBg)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (unit == "Coins") CoinIcon(56.dp)
                Text("Hadiah diterima", color = TextMain, fontSize = 17.sp)
                Text("+$amount $unit", color = CoinGold, fontSize = 30.sp, lineHeight = 36.sp)
                Text(title, color = Muted, fontSize = 13.sp)
            }
            Icon(Ic.Close, "Tutup", tint = Muted, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(36.dp).clip(RoundedCornerShape(50)).clickable(onClick = onClose).padding(9.dp))
        }
    }
}
