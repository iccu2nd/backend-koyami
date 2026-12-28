package id.koyami.app

import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

/** Bungkus avatar: ketuk = foto profil tampil besar di tengah layar. Tanpa foto (version 0) tidak bisa diketuk. */
@Composable
fun ZoomableAvatar(userId: Long, version: Int, content: @Composable () -> Unit) {
    val url = Auth.avatarUrl(userId, version)
    var open by remember(url) { mutableStateOf(false) }
    Box(
        if (url == null) Modifier else Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null, onClickLabel = "Lihat foto profil"
        ) { open = true }
    ) { content() }
    if (open && url != null) AvatarViewer(url) { open = false }
}

/** Latar buram (blur) + foto bulat besar. Cubit untuk memperbesar; ketuk latar, tombol X, atau back untuk menutup. */
@Composable
private fun AvatarViewer(url: String, onDismiss: () -> Unit) {
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        val p by animateFloatAsState(if (shown) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 380f), label = "avatarZoom")
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        val none = remember { MutableInteractionSource() }
        // Halaman di belakang dibuat buram lewat blur jendela (Android 12+ bila perangkat mengizinkan). Selain itu: latar gelap pekat seperti biasa.
        val view = LocalView.current
        val blur = remember { Build.VERSION.SDK_INT >= 31 && view.context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true }
        SideEffect {
            val w = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            if (blur && Build.VERSION.SDK_INT >= 31) {
                w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                w.attributes = w.attributes.also { it.blurBehindRadius = (40f * p.coerceIn(0f, 1f)).toInt() }
            }
        }
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = (if (blur) 0.45f else 0.9f) * p.coerceIn(0f, 1f)))
                .clickable(interactionSource = none, indication = null, onClick = onDismiss),
            Alignment.Center
        ) {
            Box(
                Modifier.padding(28.dp).widthIn(max = 420.dp).fillMaxWidth().aspectRatio(1f)
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 4f)
                            val max = size.width * (scale - 1f) / 2f
                            offset = if (scale <= 1f) Offset.Zero else Offset((offset.x + pan.x * scale).coerceIn(-max, max), (offset.y + pan.y * scale).coerceIn(-max, max))
                        }
                    }
                    .graphicsLayer {
                        val s = (0.4f + 0.6f * p) * scale
                        scaleX = s; scaleY = s; alpha = p.coerceIn(0f, 1f)
                        translationX = offset.x; translationY = offset.y
                    }
                    .clip(CircleShape)
                    .clickable(interactionSource = none, indication = null) {}
            ) { Img(url, "", Modifier.fillMaxSize(), ContentScale.Crop) }
            Box(
                Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(16.dp).size(44.dp).clickable(onClick = onDismiss),
                Alignment.Center
            ) { Icon(Ic.Close, "Tutup", tint = TextMain, modifier = Modifier.size(22.dp)) }
        }
    }
}
