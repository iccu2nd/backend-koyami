package id.koyami.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
/** Tema/frame "" = kembali ke bawaan. Hanya field yang diisi yang diubah. */
@Serializable data class StyleReq(val theme: String? = null, val frame: String? = null, val card: String? = null)

/** "Aktif sampai 12 Des 2026" / "Aktif" (pemberian permanen) / null bila tidak Premium. */
fun premiumStatusText(u: AuthUser?): String? = when {
    u == null || !u.premium -> null
    u.premiumUntil > 0 -> "Aktif sampai ${premDate(u.premiumUntil)}"
    else -> "Aktif"
}

private val Gold = Color(0xFFFFC53D)
private val GoldTint = Color(0x14FFC53D)
private val PremiumShape = RoundedCornerShape(16.dp)

private fun premDate(ms: Long): String = SimpleDateFormat("d MMM yyyy", Lang.locale).format(Date(ms))

// ------------------------------------------------------------------ tema profil & frame avatar (id harus sama dengan server)
class ProfileTheme(val name: String, val a: Color, val b: Color)
val ProfileThemes: Map<String, ProfileTheme> = linkedMapOf(
    "ocean" to ProfileTheme("Ocean", Color(0xFF4FC3F7), Color(0xFF1565C0)),
    "sakura" to ProfileTheme("Sakura", Color(0xFFFF9DB8), Color(0xFFB03060)),
    "aurora" to ProfileTheme("Aurora", Color(0xFF7CFFC4), Color(0xFF5B6CFF)),
    "sunset" to ProfileTheme("Sunset", Color(0xFFFFB074), Color(0xFFE0436B)),
    "gold" to ProfileTheme("Gold", Color(0xFFFFE08A), Color(0xFFB8791A)),
    "violet" to ProfileTheme("Violet", Color(0xFFC4B0FF), Color(0xFF5A3FD0))
)

/** Warna pertama = warna terakhir supaya gradasi melingkar tanpa sambungan. */
class AvatarFrame(val name: String, val colors: List<Color>)
val AvatarFrames: Map<String, AvatarFrame> = linkedMapOf(
    "gold" to AvatarFrame("Emas", listOf(Color(0xFFFFE08A), Color(0xFFFFB02E), Color(0xFFB8791A), Color(0xFFFFE08A))),
    "neon" to AvatarFrame("Neon", listOf(Color(0xFF00F0FF), Color(0xFF7A5CFF), Color(0xFFFF3DF2), Color(0xFF00F0FF))),
    "sakura" to AvatarFrame("Sakura", listOf(Color(0xFFFFC1D6), Color(0xFFFF8FB1), Color(0xFFFFD9E6), Color(0xFFFFC1D6))),
    "flame" to AvatarFrame("Api", listOf(Color(0xFFFFD23F), Color(0xFFFF7A18), Color(0xFFFF3D3D), Color(0xFFFFD23F))),
    "ice" to AvatarFrame("Es", listOf(Color(0xFFE0F7FF), Color(0xFF7CD7FF), Color(0xFF4A90FF), Color(0xFFE0F7FF))),
    "emerald" to AvatarFrame("Zamrud", listOf(Color(0xFFA8FFB5), Color(0xFF2EC27E), Color(0xFF0F7A55), Color(0xFFA8FFB5)))
)

/** Frame hadiah juara season (id harus sama dengan server): champ1 = pernah Top 1, champ2 = Top 2 atau lebih baik, champ3 = Top 3 atau lebih baik. Tanpa Premium pun bisa dipakai. */
val ChampFrames: Map<String, AvatarFrame> = linkedMapOf(
    "champ1" to AvatarFrame("Juara 1", listOf(Color(0xFFFFF3B0), Color(0xFFFFC53D), Color(0xFFFF9500), Color(0xFFFFF3B0))),
    "champ2" to AvatarFrame("Juara 2", listOf(Color(0xFFF6F6F6), Color(0xFFA9B6C8), Color(0xFF6F7C90), Color(0xFFF6F6F6))),
    "champ3" to AvatarFrame("Juara 3", listOf(Color(0xFFF6C29B), Color(0xFFC97A3E), Color(0xFF8A4B1E), Color(0xFFF6C29B)))
)
/** Bingkai cincin hidup yang hanya dijual di Shop (bukan bagian dari daftar Premium): id sama dengan server. */
val ShopRingFrames: Map<String, AvatarFrame> = linkedMapOf(
    "aurora" to AvatarFrame("Aurora", listOf(Color(0xFF7CFFE0), Color(0xFF8B5CFF), Color(0xFFFF7AD9), Color(0xFF7CFFE0))),
    "royal" to AvatarFrame("Royal", listOf(Color(0xFFDCE6FF), Color(0xFF4F6BFF), Color(0xFF1B2A8A), Color(0xFF8FA6FF), Color(0xFFDCE6FF)))
)
fun frameOf(id: String): AvatarFrame? = AvatarFrames[id] ?: ChampFrames[id] ?: ShopRingFrames[id]
fun isChampFrame(id: String) = id.startsWith("champ")
/** Frame yang boleh tampil: frame Premium hanya saat Premium aktif; frame juara selalu. */
fun shownFrame(frame: String, premium: Boolean): String = if (premium || isChampFrame(frame) || isArtFrame(frame) || frame in ShopRingFrames) frame else ""

/** Foto profil + frame Premium (bila ada). Tanpa frame = [Avatar] biasa, ukuran & tata letak tidak berubah. */
@Composable
fun FramedAvatar(userId: Long, username: String, version: Int, size: Dp, frame: String, modifier: Modifier = Modifier, animate: Boolean? = null) {
    if (isArtFrame(frame)) {
        if (animate == null) ProfileFrame(frame, size, modifier) { Avatar(userId, username, version, size) }
        else ProfileFrame(frame, size, modifier, animate) { Avatar(userId, username, version, size) }
        return
    }
    val f = frameOf(frame)
    if (f == null) { Avatar(userId, username, version, size, modifier); return }
    // Bingkai cincin hidup (lihat RingFrames.kt): pita tebal berputar + komet cahaya + efek khas per bingkai.
    // Avatar kecil (<= 36.dp) tetap statis supaya daftar tetap ringan, kecuali [animate] diisi eksplisit.
    val fx = remember(frame) { ringFxOf(frame) }
    val inner = size - size * ringInset(fx) * 2f
    Box(modifier.size(size), Alignment.Center) {
        RingFrameCanvas(f.colors, fx, animate ?: (size > 36.dp), Modifier.fillMaxSize())
        Avatar(userId, username, version, inner)
    }
}

/**
 * Avatar + frame di dalam slot berukuran tetap ([slot] > [size]) untuk daftar (komentar): ornamen frame bergambar yang menjorok keluar
 * (~21% dari [size] per sisi) mendapat ruang sendiri, dan posisi teks di sebelahnya sama untuk semua baris, berframe atau tidak.
 */
@Composable
fun FramedAvatarSlot(userId: Long, username: String, version: Int, size: Dp, slot: Dp, frame: String, modifier: Modifier = Modifier, animate: Boolean? = null) {
    Box(Modifier.size(slot), Alignment.Center) { FramedAvatar(userId, username, version, size, frame, modifier, animate) }
}

/** Latar header profil berwarna tema; memudar ke [fade] di bawah. Tanpa tema = kosong. */
@Composable
fun ProfileBackdrop(theme: String, height: Dp, modifier: Modifier = Modifier, fade: Color? = CardBg) {
    val t = ProfileThemes[theme] ?: return
    Box(modifier.then(if (height == Dp.Unspecified) Modifier else Modifier.fillMaxWidth().height(height)).clipToBounds()) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(t.a.copy(0.42f), t.b.copy(0.16f)))))
        if (fade != null) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, fade))))
    }
}

@Composable
fun PremiumStyleScreen(onBack: () -> Unit) {
    val user = Auth.user
    if (user == null) { Box(Modifier.fillMaxSize().background(Bg)); return }
    val on = user.premium
    var notice by remember { mutableStateOf<String?>(null) }
    // Peringkat juara terbaik (1..3; 99 = belum pernah) -> frame juara mana yang sudah terbuka.
    var best by remember { mutableStateOf(99) }
    LaunchedEffect(user.id) {
        runCatching { Net.api.userChampions(user.id).data }.onSuccess { best = if (it.first > 0) 1 else if (it.second > 0) 2 else if (it.third > 0) 3 else 99 }
    }

    fun save(req: StyleReq, apply: (AuthUser) -> AuthUser, undo: (AuthUser) -> AuthUser) {
        // Tanpa Premium hanya boleh: mengosongkan frame atau memakai frame juara.
        val free = req.theme == null && req.frame != null && (req.frame.isEmpty() || isChampFrame(req.frame) || isArtFrame(req.frame) || req.frame in ShopRingFrames)
        if (!on && !free) { notice = "Tema dan frame khusus akun Koyami Premium."; return }
        notice = null
        Auth.setting(apply, undo, { Net.api.updateStyle(req).data }) { e -> if (e != null) notice = e.friendly() }
    }

    Column(Modifier.fillMaxSize().background(Bg)) {
        SubTopBar("Tampilan Koyami Premium", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).padding(bottom = 16.dp)) {
            if (!on) Row(Modifier.fillMaxWidth().padding(bottom = 14.dp).clip(R6).background(GoldTint).border(1.dp, Color(0x55FFC53D), R6).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                PremiumBadge(size = 22.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("Khusus Koyami Premium", color = TextMain, fontSize = 14.sp)
                    Text("Status Koyami Premium diberikan oleh admin. Tema dan frame tampil lagi saat Koyami Premium aktif.", color = Muted, fontSize = 12.sp)
                }
            }

            Box(Modifier.fillMaxWidth().clip(PremiumShape).background(CardBg)) {
                Auth.avatarUrl(user.id, user.avatarV)?.let { photo ->
                    BlurredPhoto(photo, Modifier.matchParentSize())
                    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.45f)))
                }
                ProfileBackdrop(user.theme, Dp.Unspecified, Modifier.matchParentSize(), fade = null)
                Column(Modifier.fillMaxWidth().padding(vertical = if (isArtFrame(user.frame)) (if (isBigArt(user.frame)) 32.dp else 26.dp) else 18.dp, horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    FramedAvatar(user.id, user.name, user.avatarV, 88.dp, user.frame)
                    Text(user.name, color = TextMain, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = if (isArtFrame(user.frame)) (if (isBigArt(user.frame)) 32.dp else 26.dp) else 10.dp))
                }
            }
            notice?.let { text ->
                Text(text, color = TextMain, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).border(1.dp, Color.White, R6).padding(10.dp))
            }

            StyleLabel("Tema profil")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item("none") { ThemeSwatch("", user.theme.isEmpty()) { val old = user.theme; save(StyleReq(theme = ""), { it.copy(theme = "") }, { it.copy(theme = old) }) } }
                items(ProfileThemes.keys.toList(), key = { it }) { id ->
                    ThemeSwatch(id, user.theme == id) { val old = user.theme; save(StyleReq(theme = id), { it.copy(theme = id) }, { it.copy(theme = old) }) }
                }
            }

            StyleLabel("Frame avatar")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item("none") { FrameSwatch("", user.frame.isEmpty()) { val old = user.frame; save(StyleReq(frame = ""), { it.copy(frame = "") }, { it.copy(frame = old) }) } }
                items(ChampFrames.keys.filter { it.removePrefix("champ").toInt() >= best } + AvatarFrames.keys, key = { it }) { id ->
                    FrameSwatch(id, user.frame == id) { val old = user.frame; save(StyleReq(frame = id), { it.copy(frame = id) }, { it.copy(frame = old) }) }
                }
            }
            Text("Tema dan frame terlihat oleh orang lain di profilmu.", color = Muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 14.dp))
        }
    }
}

@Composable
private fun StyleLabel(text: String) = Text(text, color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 22.dp, bottom = 10.dp))

@Composable
private fun ThemeSwatch(id: String, selected: Boolean, onClick: () -> Unit) {
    val t = ProfileThemes[id]
    Column(Modifier.width(60.dp).clip(R6).clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(Brush.linearGradient(if (t != null) listOf(t.a, t.b) else listOf(Color(0xFF2C2C2E), Color(0xFF2C2C2E))))
            .border(if (selected) 2.dp else 1.dp, if (selected) Color.White else Color.Transparent, CircleShape), Alignment.Center) {
            if (t == null) Text("–", color = Muted, fontSize = 18.sp)
        }
        Text(t?.name ?: "Tanpa", color = if (selected) Color.White else Muted, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun FrameSwatch(id: String, selected: Boolean, onClick: () -> Unit) {
    val f = frameOf(id)
    Column(Modifier.width(60.dp).clip(R6).clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(48.dp).then(if (selected) Modifier.border(1.5.dp, Color.White, CircleShape) else Modifier), Alignment.Center) {
            if (f != null) RingFrameCanvas(f.colors, remember(id) { ringFxOf(id) }, selected, Modifier.fillMaxSize())
            else Box(Modifier.fillMaxSize().clip(CircleShape).background(CardBg, CircleShape))
            Box(Modifier.size(34.dp).clip(CircleShape).background(Color(0xFF2C2C2E)))
        }
        Text(f?.name ?: "Tanpa", color = if (selected) Color.White else Muted, fontSize = 11.sp, maxLines = 1,
            modifier = Modifier.padding(top = 4.dp))
    }
}
