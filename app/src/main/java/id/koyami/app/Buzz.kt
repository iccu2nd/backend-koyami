package id.koyami.app

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator

/** Getaran pendek saat pesan ditahan. Lewat Vibrator supaya tetap terasa walau "getar saat disentuh" di HP mati. */
@Suppress("DEPRECATION")
fun buzz(ctx: Context) {
    val v = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
    if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(35, VibrationEffect.DEFAULT_AMPLITUDE))
    else v.vibrate(35)
}
