package id.koyami.app

import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import com.github.penfeizhou.animation.apng.APNGDrawable
import com.github.penfeizhou.animation.loader.ResourceStreamLoader

internal class ImageFrame(val still: Int, val anim: Int, val avatarRatio: Float = 0.80f)

internal val ImageFrames: Map<String, ImageFrame> = mapOf(
    "tangan" to ImageFrame(R.drawable.frame_tangan_still, R.raw.frame_tangan, 0.76f),
    "leopard" to ImageFrame(R.drawable.frame_leopard_still, R.raw.frame_leopard),
    "kelinci" to ImageFrame(R.drawable.frame_kelinci_still, R.raw.frame_kelinci),
    "venom" to ImageFrame(R.drawable.frame_venom_still, R.raw.frame_venom),
    "tengkorak" to ImageFrame(R.drawable.frame_tengkorak_still, R.raw.frame_tengkorak),
    "mata" to ImageFrame(R.drawable.frame_mata_still, R.raw.frame_mata)
)

fun isImageFrame(id: String?): Boolean = id != null && id in ImageFrames

@Composable
internal fun ImageFrameArt(frame: ImageFrame, art: Dp, animate: Boolean) {
    if (animate && !Perf.low) key(frame.anim) {
        AndroidView({ ImageView(it).apply { setImageDrawable(APNGDrawable(ResourceStreamLoader(it, frame.anim)).apply { setLoopLimit(-1) }) } }, Modifier.requiredSize(art))
    } else Image(painterResource(frame.still), null, Modifier.requiredSize(art))
}
