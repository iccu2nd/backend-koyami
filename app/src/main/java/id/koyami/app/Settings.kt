package id.koyami.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.imageLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SetShape = RoundedCornerShape(16.dp)
private val SetEdge = Color(0x14FFFFFF)

/**
 * Pengaturan Aplikasi (menu "Lainnya" di tab Profil): notifikasi, penyimpanan (hapus cache, unduhan, riwayat pencarian) dan info versi.
 * Warna dan bentuk bubble chat ada di halaman "Chat" (ChatSettings.kt), menu Akun di tab Profil.
 * Pengaturan akun (hapus akun) tetap di "Keamanan & Akun".
 */
@Composable
fun SettingsScreen(onBack: () -> Unit, onAbout: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    // ---- ukuran cache (dihitung di thread IO; dihitung ulang setelah dibersihkan)
    var cacheSize by remember { mutableStateOf<Long?>(null) }
    var clearing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { cacheSize = withContext(Dispatchers.IO) { Net.cacheBytes(ctx) } }

    var confirmDownloads by remember { mutableStateOf(false) }

    // ---- pembaruan
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<UpdateResult?>(null) }

    Column(Modifier.fillMaxSize().background(ProfBg)) {
        SubTopBar("Pengaturan Aplikasi", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = LocalNavSpace.current)) {

            // ================= Notifikasi
            SetHeader("Notifikasi")
            SetCard {
                var chapters by remember { mutableStateOf(Push.chaptersOn(ctx)) }
                var season by remember { mutableStateOf(Push.seasonOn(ctx)) }
                var streak by remember { mutableStateOf(StreakReminder.enabled) }
                var update by remember { mutableStateOf(AppUpdate.notifyOn(ctx)) }
                SetSwitch("Chapter baru", "Hanya komik yang ada di pustakamu.", chapters) { chapters = it; Push.setChaptersOn(ctx, it) }
                SetDivider()
                SetSwitch("Season", "Season dimulai, segera berakhir, dan hasil juara.", season) { season = it; Push.setSeasonOn(ctx, it) }
                SetDivider()
                SetSwitch("Pengingat streak", "Diingatkan pukul 20.00 WIB bila hari ini belum membaca.", streak) { streak = it; StreakReminder.setEnabled(ctx, it) }
                SetDivider()
                SetSwitch("Pembaruan aplikasi", "Kabar saat versi baru Koyami tersedia.", update) { update = it; AppUpdate.setNotify(ctx, it) }
            }

            // ================= Penyimpanan
            SetHeader("Penyimpanan")
            SetCard {
                SetRow(
                    Ic.Refresh, "Hapus cache",
                    "Gambar dan data sementara" + (cacheSize?.let { "  •  ${fmtBytes(it)}" } ?: ""),
                    onClick = {
                        if (!clearing) {
                            clearing = true
                            scope.launch {
                                try {
                                    val before = cacheSize ?: 0L
                                    withContext(Dispatchers.IO) {
                                        runCatching { ctx.imageLoader.memoryCache?.clear() }
                                        runCatching { ctx.imageLoader.diskCache?.clear() }
                                        runCatching { Net.client.cache?.evictAll() }
                                        runCatching { Net.clearDataCaches() }
                                    }
                                    runCatching { trimReaderTiles() }
                                    val after = withContext(Dispatchers.IO) { Net.cacheBytes(ctx) }
                                    cacheSize = after
                                    toast(ctx, if (before > after) "Cache dibersihkan (${fmtBytes(before - after)})" else "Cache dibersihkan")
                                } catch (e: CancellationException) { throw e } catch (_: Exception) {
                                    toast(ctx, "Gagal membersihkan cache.")
                                } finally { clearing = false }
                            }
                        }
                    }
                ) {
                    if (clearing) CircularProgressIndicator(Modifier.size(20.dp), color = TextMain, strokeWidth = 2.dp)
                    else Icon(Ic.Right, null, tint = ProfMuted, modifier = Modifier.size(22.dp))
                }
                SetDivider()
                val dl = Downloads.items
                SetRow(
                    Ic.Download, "Hapus semua unduhan",
                    if (dl.isEmpty()) "Belum ada chapter yang diunduh" else "${dl.size} chapter  •  ${fmtBytes(Downloads.totalBytes)}",
                    onClick = { if (dl.isEmpty()) toast(ctx, "Belum ada unduhan.") else confirmDownloads = true }
                ) { Icon(Ic.Right, null, tint = ProfMuted, modifier = Modifier.size(22.dp)) }
                SetDivider()
                val hist = SearchHistory.items.size
                SetRow(
                    Ic.Search, "Hapus riwayat pencarian",
                    if (hist == 0) "Riwayat kosong" else "$hist pencarian tersimpan di perangkat ini",
                    onClick = { if (hist == 0) toast(ctx, "Riwayat pencarian sudah kosong.") else { SearchHistory.clear(); toast(ctx, "Riwayat pencarian dihapus") } }
                ) { Icon(Ic.Right, null, tint = ProfMuted, modifier = Modifier.size(22.dp)) }
            }
            Text(
                "Unduhan dan akun tetap aman",
                color = ProfMuted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 8.dp)
            )

            // ================= Aplikasi
            SetHeader("Aplikasi")
            SetCard {
                val status = when {
                    checking -> "Sedang mengecek..."
                    result == UpdateResult.Latest -> "Sudah versi terbaru"
                    result == UpdateResult.Available -> "Versi baru tersedia"
                    result == UpdateResult.Failed -> "Gagal mengecek (${AppUpdate.lastError})"
                    else -> "Versi ${BuildConfig.VERSION_NAME}"
                }
                SetRow(
                    Ic.Download, "Cek pembaruan", status,
                    onClick = {
                        if (!checking) {
                            checking = true; result = null
                            scope.launch { try { result = AppUpdate.checkNow() } finally { checking = false } }
                        }
                    }
                ) {
                    if (checking) CircularProgressIndicator(Modifier.size(20.dp), color = TextMain, strokeWidth = 2.dp)
                    else Icon(if (result == UpdateResult.Latest) Ic.Check else Ic.Right, null, tint = if (result == UpdateResult.Latest) Color.White else ProfMuted, modifier = Modifier.size(22.dp))
                }
                SetDivider()
                SetRow(Ic.Info, "Tentang Koyami", null, onClick = onAbout) { Icon(Ic.Right, null, tint = ProfMuted, modifier = Modifier.size(22.dp)) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmDownloads) AlertDialog(
        onDismissRequest = { confirmDownloads = false }, containerColor = ProfCard, shape = RoundedCornerShape(20.dp),
        title = { Text("Hapus semua unduhan?", color = TextMain) },
        text = { Text("Semua unduhan akan dihapus", color = ProfMuted, fontSize = 14.sp, lineHeight = 20.sp) },
        confirmButton = { TextButton({ confirmDownloads = false; Downloads.deleteAll(); toast(ctx, "Unduhan dihapus") }) { Text("Hapus", color = TextMain) } },
        dismissButton = { TextButton({ confirmDownloads = false }) { Text("Batal", color = ProfMuted) } }
    )
}

@Composable
internal fun SetHeader(title: String) =
    Text(title, color = ProfMuted, fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp, top = 20.dp, bottom = 8.dp))

@Composable
internal fun SetCard(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().glowCard(SetShape), content = content)

@Composable
internal fun SetDivider() = HorizontalDivider(color = ProfLine, thickness = 0.7.dp)

@Composable
private fun SetRow(icon: ImageVector, title: String, sub: String?, onClick: () -> Unit, trailing: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = TextMain, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(title, color = TextMain, fontSize = 15.sp)
            if (sub != null) Text(sub, color = ProfMuted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp))
        }
        trailing()
    }
}

@Composable
internal fun SetSwitch(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, color = TextMain, fontSize = 15.sp)
            Text(sub, color = ProfMuted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp))
        }
        Switch(checked, onChange)
    }
}
