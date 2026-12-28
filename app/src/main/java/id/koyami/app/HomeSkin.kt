package id.koyami.app

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val HomeSurface = Color(0xFF2E2E2E)
val HomeEdge = Color(0x14FFFFFF)

fun Modifier.glass(radius: Dp = 16.dp): Modifier {
    val shape = RoundedCornerShape(radius)
    return clip(shape).background(HomeSurface)
}

