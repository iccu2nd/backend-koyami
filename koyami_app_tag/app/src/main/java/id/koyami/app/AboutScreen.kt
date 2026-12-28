package id.koyami.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private const val CHANNEL_URL = "https://whatsapp.com/channel/0029VbEIujQHltY0sROpPg1l"
private const val SUPPORT_URL = "https://sociabuzz.com/reyzdesu/tribe"
private const val DEV_NAME = "reyzdesu"
private const val DEV_AVATAR_URL = "https://i.ibb.co/MD9YkDgG/be2b77aa5965f530cd92f2acc2e5dceb.jpg"
private const val DEV_ROLE = "Developer"
private const val TIKTOK_URL = "https://tiktok.com/@reyzstars"
private val AboutShape = RoundedCornerShape(16.dp)

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<UpdateResult?>(null) }
    var notify by remember { mutableStateOf(AppUpdate.notifyOn(ctx)) }
    val toggle = { on: Boolean -> notify = on; AppUpdate.setNotify(ctx, on) }
    val check = { if (!checking) { checking = true; result = null; scope.launch { try { result = AppUpdate.checkNow() } finally { checking = false } } }; Unit }
    val open = { url: String -> runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.onFailure { toast(ctx, "Tidak bisa membuka link.") }; Unit }
    Column(Modifier.fillMaxSize().background(ProfBg)) {
        SubTopBar("Tentang Koyami", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Image(painterResource(R.drawable.logo), null, Modifier.padding(top = 32.dp).size(88.dp).clip(RoundedCornerShape(22.dp)))
            Text("Koyami", color = TextMain, fontSize = 26.sp, modifier = Modifier.padding(top = 14.dp))
            Text("Versi ${BuildConfig.VERSION_NAME}", color = ProfMuted, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp))
            AboutSection("Pembaruan") {
                val status = when {
                    checking -> "Sedang mengecek..."
                    result == UpdateResult.Latest -> "Sudah versi terbaru"
                    result == UpdateResult.Available -> "Versi baru tersedia"
                    result == UpdateResult.Failed -> "Gagal mengecek (${AppUpdate.lastError})"
                    else -> null
                }
                AboutRow(Ic.Refresh, "Cek pembaruan", status, check) {
                    if (checking) CircularProgressIndicator(Modifier.size(20.dp), color = TextMain, strokeWidth = 2.dp)
                    else Icon(if (result == UpdateResult.Latest) Ic.Check else Ic.Right, null, tint = if (result == UpdateResult.Latest) Color.White else ProfMuted, modifier = Modifier.size(22.dp))
                }
                AboutDivider()
                AboutRow(Ic.Bell, "Notifikasi pembaruan", null, { toggle(!notify) }) { Switch(notify, toggle, colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = OnAccent)) }
            }
            AboutSection("Komunitas") {
                AboutRow(Ic.Users, "Saluran WhatsApp", "Info update terbaru Koyami", { open(CHANNEL_URL) }) { Icon(Ic.Right, null, tint = ProfMuted, modifier = Modifier.size(22.dp)) }
            }
            AboutSection("Developer") {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Foto developer disimpan permanen di HP (lihat DevAvatar); huruf "R" hanya tampil sebelum unduhan pertama / bila gagal.
                    Box(Modifier.size(52.dp).clip(CircleShape).background(Accent), Alignment.Center) {
                        Text(DEV_NAME.take(1).uppercase(), color = OnAccent, fontSize = 22.sp)
                        DevAvatar()
                    }
                    Column(Modifier.padding(start = 14.dp)) {
                        Text(DEV_NAME, color = TextMain, fontSize = 17.sp)
                        Text(DEV_ROLE, color = ProfMuted, fontSize = 13.sp)
                    }
                }
                AboutDivider()
                AboutRow(Ic.TikTok, "TikTok", "@reyzstars", { open(TIKTOK_URL) }) { Icon(Ic.Right, null, tint = ProfMuted, modifier = Modifier.size(22.dp)) }
                AboutDivider()
                AboutRow(Ic.Heart, "Dukung developer", "Lewat SociaBuzz", { open(SUPPORT_URL) }) { Icon(Ic.Right, null, tint = ProfMuted, modifier = Modifier.size(22.dp)) }
            }
            Spacer(Modifier.height(24.dp + LocalNavSpace.current))
        }
    }
}

@Composable
private fun AboutSection(title: String, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().padding(top = 24.dp)) {
        Text(title, color = ProfMuted, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
        Column(Modifier.fillMaxWidth().glowCard(AboutShape), content = content)
    }

@Composable
private fun AboutDivider() = HorizontalDivider(color = ProfLine, thickness = 0.7.dp)

@Composable
private fun AboutRow(icon: ImageVector, label: String, sub: String?, onClick: () -> Unit, trailing: @Composable () -> Unit) =
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = TextMain, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(label, color = TextMain, fontSize = 15.sp)
            sub?.let { Text(it, color = ProfMuted, fontSize = 12.sp) }
        }
        trailing()
    }

private fun decodeAvatar(f: File) = if (f.exists()) BitmapFactory.decodeFile(f.path)?.asImageBitmap() else null

/** Diunduh sekali ke filesDir (bukan cache gambar, yang bisa terdesak halaman komik atau dihapus lewat "Hapus cache"). Ganti URL = unduh lagi. */
@Composable
private fun DevAvatar() {
    val ctx = LocalContext.current
    val file = remember { File(ctx.filesDir, "dev_avatar_${DEV_AVATAR_URL.hashCode()}.jpg") }
    var bitmap by remember { mutableStateOf(decodeAvatar(file)) }
    LaunchedEffect(Unit) {
        if (bitmap == null) bitmap = withContext(Dispatchers.IO) {
            runCatching {
                Net.client.newCall(okhttp3.Request.Builder().url(DEV_AVATAR_URL).build()).execute().use { res ->
                    check(res.isSuccessful)
                    val tmp = File(file.path + ".tmp")
                    tmp.writeBytes(res.body!!.bytes())
                    check(decodeAvatar(tmp) != null && tmp.renameTo(file))
                }
                decodeAvatar(file)
            }.getOrNull()
        }
    }
    bitmap?.let { Image(it, DEV_NAME, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}
