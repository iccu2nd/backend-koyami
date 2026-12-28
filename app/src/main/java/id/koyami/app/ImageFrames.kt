package id.koyami.app

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import coil.compose.AsyncImage

internal class ImageFrame(val still: Int, val anim: Int, val avatarRatio: Float = 240f / 288f)

internal val ImageFrames: Map<String, ImageFrame> = mapOf(
    "tangan" to ImageFrame(R.drawable.frame_tangan_still, R.raw.frame_tangan),
    "leopard" to ImageFrame(R.drawable.frame_leopard_still, R.raw.frame_leopard, 0.84f),
    "kelinci" to ImageFrame(R.drawable.frame_kelinci_still, R.raw.frame_kelinci),
    "venom" to ImageFrame(R.drawable.frame_venom_still, R.raw.frame_venom),
    "tengkorak" to ImageFrame(R.drawable.frame_tengkorak_still, R.raw.frame_tengkorak),
    "mata" to ImageFrame(R.drawable.frame_mata_still, R.raw.frame_mata)
)

fun isImageFrame(id: String?): Boolean = id != null && id in ImageFrames

@Composable
internal fun ImageFrameArt(frame: ImageFrame, art: Dp, animate: Boolean) {
    val still = painterResource(frame.still)
    if (animate && !Perf.low && Build.VERSION.SDK_INT >= 28) {
        AsyncImage(frame.anim, null, Modifier.requiredSize(art), placeholder = still, error = still)
    } else {
        Image(still, null, Modifier.requiredSize(art))
    }
}
