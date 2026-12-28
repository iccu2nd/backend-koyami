package id.koyami.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Request

// ===== Popup =====
private val PopupShape = RoundedCornerShape(24.dp)
private val PopupBg = Color(0xFF2D2D2D)
private val PopupLine = Color(0xFF464646)
val PopupRed = Color(0xFFFF5A52)

@Composable
private fun PopupButton(text: String, color: Color, modifier: Modifier, bold: Boolean, onClick: () -> Unit) =
    Box(modifier.height(52.dp).clickable(onClick = onClick), Alignment.Center) {
        Text(text, color = color, fontSize = 16.sp, maxLines = 1)
    }

@Composable
fun KoPopup(
    title: String, onDismiss: () -> Unit, message: String? = null, confirm: String? = "Mengerti", dismiss: String? = null,
    danger: Boolean = false, cancelable: Boolean = true, onConfirm: () -> Unit = onDismiss,
    header: (@Composable () -> Unit)? = null, content: (@Composable ColumnScope.() -> Unit)? = null
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val p by animateFloatAsState(if (shown) 1f else 0f, tween(160, easing = FastOutSlowInEasing), label = "popup")
    Dialog(onDismissRequest = { if (cancelable) onDismiss() }, properties = DialogProperties(dismissOnBackPress = cancelable, dismissOnClickOutside = cancelable, usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(horizontal = 40.dp).widthIn(max = 320.dp).fillMaxWidth()
                .graphicsLayer { val s = 0.96f + 0.04f * p; alpha = p; scaleX = s; scaleY = s }
                .clip(PopupShape).background(PopupBg)
        ) {
            Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 24.dp, bottom = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (header != null) Box(Modifier.padding(bottom = 14.dp)) { header() }
                Text(title, color = TextMain, fontSize = 19.sp, lineHeight = 25.sp, textAlign = TextAlign.Center)
                if (message != null) Text(message, color = Color(0xFFC7C7CC), fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                content?.invoke(this)
            }
            if (confirm != null || dismiss != null) {
                HorizontalDivider(color = PopupLine)
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    if (dismiss != null) PopupButton(dismiss, Color(0xFFE5E5EA), Modifier.weight(1f), false, onDismiss)
                    if (dismiss != null && confirm != null) Box(Modifier.width(1.dp).fillMaxHeight().background(PopupLine))
                    if (confirm != null) PopupButton(confirm, if (danger) PopupRed else Color.White, Modifier.weight(1f), true, onConfirm)
                }
            }
        }
    }
}

class PopupSpec(
    val title: String, val message: String? = null, val confirm: String = "Mengerti", val dismiss: String? = null,
    val danger: Boolean = false, val key: String = title, val onConfirm: (() -> Unit)? = null
)

object Popups {
    val queue = mutableStateListOf<PopupSpec>()
    fun show(spec: PopupSpec) { if (queue.none { it.key == spec.key }) queue.add(spec) }
    fun info(title: String, message: String) = show(PopupSpec(title, message))
    fun next() { if (queue.isNotEmpty()) queue.removeAt(0) }
}

@Composable
fun PopupHost() {
    GiveawayState.won?.let { (amount, from) -> RewardPopup("Dari $from", amount.toInt(), "Coins") { GiveawayState.won = null } }
    val s = Popups.queue.firstOrNull() ?: return
    key(s) { KoPopup(s.title, { Popups.next() }, s.message, s.confirm, s.dismiss, s.danger, onConfirm = { Popups.next(); s.onConfirm?.invoke() }) }
}

@Composable
private fun PopupStat(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Color.White, icon: (@Composable () -> Unit)? = null) =
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (icon != null) icon()
            Text(value, color = valueColor, fontSize = 20.sp, maxLines = 1)
        }
        Text(label, color = Muted, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
    }

private val CardBase = Color(0xFF1B1B1E)
@Composable
fun UserPreviewPopup(
    id: Long, username: String, name: String, avatarV: Int, level: Int, verified: Boolean, isOwner: Boolean, premium: Boolean,
    topRank: Int, rank: Int, xp: Long, xpLabel: String, frame: String, onDismiss: () -> Unit, onOpen: () -> Unit,
    /** Pratinjau efek kartu (mis. dari Shop): dipakai menggantikan efek kartu milik pengguna. */
    cardOverride: String? = null
) {
    // Profil lengkap (bio, streak, komentar, tanggal gabung) dimuat saat popup dibuka; gagal = kartu tetap tampil seperti biasa.
    var full by remember(id) { mutableStateOf(UserCache[id]) }
    var loaded by remember(id) { mutableStateOf(full != null) }
    // Status online hanya dari jawaban server terbaru (bukan cache) supaya tidak menampilkan status lama.
    var online by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) {
        try { full = Net.api.user(id).data.also { online = it.online; UserCache.put(it) } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { }
        loaded = true
    }
    val nf = remember(Lang.choice) { java.text.NumberFormat.getIntegerInstance(Lang.locale) }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val p by animateFloatAsState(if (shown) 1f else 0f, tween(160, easing = FastOutSlowInEasing), label = "profile")
    val shape = RoundedCornerShape(28.dp)
    val self = Auth.user?.takeIf { it.id == id }
    val card = cardOverride ?: self?.card ?: full?.card.orEmpty()
    val fx = cardStyle(card)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.padding(horizontal = 26.dp).widthIn(max = 360.dp).fillMaxWidth()
                .graphicsLayer { val sc = 0.96f + 0.04f * p; alpha = p; scaleX = sc; scaleY = sc }
                .clip(shape).background(fx?.bg ?: CardBase)
                .border(1.dp, fx?.edge?.copy(alpha = 0.7f) ?: Color(0x14FFFFFF), shape)
        ) {
            if (fx != null) CardFx(card, Modifier.matchParentSize())
            else Auth.avatarUrl(id, avatarV)?.let { photo ->
                Box(Modifier.fillMaxWidth().height(170.dp)) {
                    BlurredPhoto(photo, Modifier.matchParentSize())
                    Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.45f), 1f to CardBase)))
                }
            }
            Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val fr = self?.frame ?: full?.frame ?: frame
                Box {
                    ZoomableAvatar(id, avatarV) {
                        if (fr.isNotEmpty()) Box(Modifier.padding(6.dp)) { FramedAvatar(id, username, avatarV, 90.dp, fr) }
                        else Box(Modifier.border(2.5.dp, fx?.edge ?: Color(0xFFE9E9E9), CircleShape).padding(3.dp)) { Avatar(id, username, avatarV, 84.dp) }
                    }
                    // Titik hijau menempel di kanan bawah lingkaran foto.
                    if (online) Box(Modifier.align(Alignment.BottomEnd).padding(if (fr.isNotEmpty()) 9.dp else 3.dp).size(20.dp)
                        .background(CardBase, CircleShape).padding(3.5.dp).background(Color(0xFF34C759), CircleShape))
                }
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, color = TextMain, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    StatusBadges(verified, isOwner, premium, size = 18.dp)
                }
                LevelChip(level, Modifier.padding(top = 8.dp), size = 14)
                if (topRank in 1..3) RankTag(topRank, Modifier.padding(top = 10.dp), 11)

                val bio = (self?.bio ?: full?.bio)?.trim().orEmpty()
                if (loaded) {
                    if (bio.isNotEmpty()) Text(bio, color = Color(0xFFE5E5EA), fontSize = 15.sp, lineHeight = 21.sp, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                    else Text("Belum ada bio.", color = Muted, fontSize = 14.sp, fontStyle = FontStyle.Italic, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
                } else Box(Modifier.padding(top = 10.dp).height(21.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(18.dp), Muted, strokeWidth = 2.dp) }

                // Ringkasan: peringkat (dari papan XP), streak, XP, komentar, bergabung; maksimal 4 kolom agar muat.
                val u = full
                val streak = u?.streak?.takeIf { it.current > 0 }
                val shownXp = if (xp >= 0) xp else u?.xp ?: -1L
                val shownXpLabel = if (xpLabel.isNotBlank()) xpLabel else "Total XP"
                val stats = buildList<@Composable (Modifier) -> Unit> {
                    if (rank > 0) add { PopupStat("Peringkat", "#$rank", it) }
                    if (streak != null) add { PopupStat("Streak", "${streak.current}", it, if (streak.readToday) Color(0xFFFFB02E) else Color.White) { Flame(22.dp, streak.readToday) } }
                    if (shownXp >= 0) add { PopupStat(shownXpLabel, nf.format(shownXp), it) }
                    if (u != null) add { PopupStat("Komentar", nf.format(u.commentCount.toLong()), it) }
                    if (u != null && u.joinedAt > 0) add { PopupStat("Bergabung", remember(u.joinedAt, Lang.choice) { java.text.SimpleDateFormat("MMM yy", Lang.locale).format(java.util.Date(u.joinedAt)) }, it) }
                }.take(4)
                if (stats.isNotEmpty()) Row(Modifier.padding(top = 14.dp).fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    stats.forEach { st ->
                        st(Modifier.weight(1f))
                    }
                }

                Row(Modifier.padding(top = 14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f).height(46.dp).clip(CircleShape).background(Color(0xFF242427)).clickable(onClick = onDismiss), Alignment.Center) {
                        Text("Tutup", color = TextMain, fontSize = 16.sp, maxLines = 1)
                    }
                    Box(Modifier.weight(1f).height(46.dp).clip(CircleShape).background(fx?.button ?: Color(0xFFEFEFEF)).clickable(onClick = onOpen), Alignment.Center) {
                        Text("Lihat Profil", color = fx?.onButton ?: Color.Black, fontSize = 16.sp, maxLines = 1)
                    }
                }
            }
            Icon(Ic.Close, "Tutup", tint = TextMain, modifier = Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 10.dp).size(36.dp).clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = onDismiss).padding(8.dp))
        }
    }
}

object UserPreview {
    var user by mutableStateOf<CommentUser?>(null)
    fun show(u: CommentUser) { if (u.id > 0) user = u }
}

@Composable
fun UserPreviewHost(onOpen: (Long) -> Unit) {
    val u = UserPreview.user ?: return
    UserPreviewPopup(u.id, u.username, u.name, u.avatarV, u.level, u.verified, u.isOwner, u.premium, u.topRank, 0, -1L, "", u.frame, onDismiss = { UserPreview.user = null }, onOpen = { UserPreview.user = null; onOpen(u.id) })
}

// ===== AppPopup =====
/**
 * Popup saat aplikasi dibuka (berita, info event, dll). Isinya diatur dari Panel Admin › Popup.
 * Popup "sekali saja" diingat per perangkat setelah ditutup; popup "tiap buka" muncul lagi di pembukaan app berikutnya,
 * tetapi tidak berulang selama aplikasi yang sama masih berjalan.
 */
object AppPopups {
    private const val KEY_SEEN = "seen"
    val queue = mutableStateListOf<AppPopup>()
    private var fetched = false
    /** id yang sudah ditampilkan pada proses ini, supaya popup "tiap buka" tidak muncul lagi setelah ditutup. */
    private val shownNow = HashSet<Long>()

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("koyami_popup", Context.MODE_PRIVATE)
    private fun seen(ctx: Context): Set<Long> = prefs(ctx).getStringSet(KEY_SEEN, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()

    suspend fun load(ctx: Context) {
        if (fetched) return
        val all = try { Net.api.popups().data } catch (e: CancellationException) { throw e } catch (_: Exception) { return }
        fetched = true
        val seenIds = seen(ctx)
        // Id yang sudah tidak aktif dibuang dari ingatan supaya daftarnya tidak membengkak.
        prefs(ctx).edit().putStringSet(KEY_SEEN, seenIds.filter { id -> all.any { it.id == id } }.map { it.toString() }.toSet()).apply()
        queue.clear()
        queue.addAll(all.filter { it.title.isNotBlank() && (it.repeat || it.id !in seenIds) })
    }

    fun dismiss(ctx: Context, p: AppPopup) {
        shownNow += p.id
        queue.removeAll { it.id == p.id }
        if (!p.repeat) prefs(ctx).edit().putStringSet(KEY_SEEN, seen(ctx).plus(p.id).map { it.toString() }.toSet()).apply()
    }
}

private val PopupCardBg = Color(0xFF262626)
private val PopupCardLine = Color(0xFF3A3A3C)

@Composable
fun AppPopupHost() {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { AppPopups.load(ctx) }
    // Jangan bertumpuk dengan dialog update aplikasi; popup menunggu sampai update ditutup.
    if (AppUpdate.info != null) return
    val p = AppPopups.queue.firstOrNull() ?: return
    var ready by remember(p.id) { mutableStateOf(false) }
    LaunchedEffect(p.id) { delay(500); ready = true }
    if (!ready) return
    AppPopupDialog(p, ctx)
}

@Composable
private fun AppPopupDialog(p: AppPopup, ctx: Context) {
    var shown by remember(p.id) { mutableStateOf(false) }
    LaunchedEffect(p.id) { shown = true }
    val a by animateFloatAsState(if (shown) 1f else 0f, tween(200, easing = FastOutSlowInEasing), label = "appPopup")
    var imageOk by remember(p.id) { mutableStateOf(true) }
    val close = { AppPopups.dismiss(ctx, p) }
    val link = p.buttonUrl?.takeIf { it.isNotBlank() }
    val shape = RoundedCornerShape(28.dp)

    Dialog(close, DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true, usePlatformDefaultWidth = false)) {
        Box(
            Modifier.padding(horizontal = 28.dp).widthIn(max = 360.dp).fillMaxWidth()
                .graphicsLayer { val s = 0.95f + 0.05f * a; alpha = a; scaleX = s; scaleY = s }
                .clip(shape).background(PopupCardBg)
        ) {
            Column(Modifier.fillMaxWidth()) {
                val img = p.imageUrl?.takeIf { it.isNotBlank() }
                if (img != null && imageOk) AsyncImage(
                    img, null, Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF1C1C1C)),
                    contentScale = ContentScale.Crop, onError = { imageOk = false }
                )
                Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = if (img != null && imageOk) 20.dp else 40.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(p.title, color = TextMain, fontSize = 21.sp, lineHeight = 27.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = if (img == null || !imageOk) 12.dp else 0.dp))
                    if (p.body.isNotBlank()) Column(Modifier.padding(top = 10.dp).heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                        Text(boldText(p.body.trim()), color = Color(0xFFC7C7CC), fontSize = 14.sp, lineHeight = 21.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    }
                    Box(
                        Modifier.padding(top = 22.dp).fillMaxWidth().height(50.dp).clip(CircleShape).background(Accent).clickable {
                            if (link != null) runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            close()
                        },
                        Alignment.Center
                    ) { Text(p.buttonText?.takeIf { it.isNotBlank() } ?: if (link != null) "Buka" else "Tutup", color = OnAccent, fontSize = 16.sp, maxLines = 1) }
                }
            }
            Box(
                Modifier.align(Alignment.TopEnd).padding(10.dp).size(34.dp).clip(CircleShape).background(Color(0x66000000))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = close),
                Alignment.Center
            ) { Icon(Ic.Close, "Tutup", tint = TextMain, modifier = Modifier.size(18.dp)) }
        }
    }
}

// ===== UpdateDialog =====
private val SheetShape = RoundedCornerShape(24.dp)

@Composable
fun AppUpdateHost() {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { AppUpdate.check(AppUpdate.notifyOn(ctx)) }
    val i = AppUpdate.info ?: return
    val progress = AppUpdate.progress
    val file = AppUpdate.ready(i)
    val error = AppUpdate.downloadError
    val busy = progress != null
    val notes = remember(i.notes) { i.notes.split('\n', '•').map { it.trim() }.filter { it.isNotEmpty() } }
    Dialog({ if (!i.force) AppUpdate.dismiss() }, DialogProperties(dismissOnBackPress = !i.force && !busy, dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 32.dp).widthIn(max = 380.dp).fillMaxWidth().clip(SheetShape).background(CardBg).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.logo), null, Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)))
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(if (i.force) "Update wajib" else "Update tersedia", color = TextMain, fontSize = 19.sp)
                    Text("${BuildConfig.VERSION_NAME}  →  ${i.versionName}", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                }
            }
            if (notes.isNotEmpty()) {
                Text("Yang baru", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
                Column(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 220.dp).clip(RoundedCornerShape(14.dp)).background(Bg).verticalScroll(rememberScrollState()).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    notes.forEach {
                        Row {
                            Box(Modifier.padding(top = 7.dp).size(5.dp).clip(CircleShape).background(TextMain))
                            Text(it, color = Color(0xFFE5E5EA), fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(start = 10.dp))
                        }
                    }
                }
            }
            if (error.isNotEmpty()) Text("Gagal: $error", color = PopupRed, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
            else Text("Pasang langsung di atas aplikasi lama. Jangan di-uninstall dulu, supaya komik unduhan dan datamu tetap ada.", color = Muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 12.dp))
            Box(Modifier.padding(top = 18.dp).fillMaxWidth().height(50.dp).clip(CircleShape).background(if (busy) Line else Accent)
                .clickable(enabled = !busy) { if (file != null) AppUpdate.install(ctx, file) else AppUpdate.download(ctx) }) {
                if (progress != null) Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).background(Color(0xFF5F5F5F)))
                Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
                    if (!busy) Icon(Ic.Download, null, tint = OnAccent, modifier = Modifier.padding(end = 8.dp).size(20.dp))
                    Text(
                        when {
                            progress != null -> "${(progress * 100).toInt()}%  ${AppUpdate.sizeText}"
                            file != null -> "Pasang sekarang"
                            error.isNotEmpty() -> "Coba lagi"
                            else -> "Update sekarang"
                        },
                        color = if (busy) Color.White else OnAccent, fontSize = 15.sp
                    )
                }
            }
            if (!i.force && !busy) Text("Nanti saja", color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp).fillMaxWidth().clip(CircleShape).clickable { AppUpdate.dismiss() }.padding(vertical = 10.dp))
            Text("Unduh lewat browser", color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp).fillMaxWidth().clip(CircleShape).clickable { AppUpdate.openWeb(ctx) }.padding(vertical = 8.dp))
        }
    }
}

// ===== AppUpdate =====
/** Isi file JSON di UPDATE_URL: {"versionCode":67,"versionName":"1.67","url":"https://.../koyami.apk","notes":"...","force":false} */
@Serializable
data class UpdateInfo(val versionCode: Int = 0, val versionName: String = "", val url: String = "", val notes: String = "", val force: Boolean = false)

enum class UpdateResult { Latest, Available, Failed }

object AppUpdate {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("app_update", Context.MODE_PRIVATE)
    fun notifyOn(ctx: Context) = prefs(ctx).getBoolean("notify", true)
    fun setNotify(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("notify", on).apply()
    var info by mutableStateOf<UpdateInfo?>(null); private set
    /** true hanya setelah server benar-benar menjawab (sukses atau tidak ada update); gagal jaringan = boleh dicoba lagi. */
    private var checked = false
    var lastError = ""; private set
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; isLenient = true }

    /** Satu kali percobaan. Return true bila server menjawab dengan JSON valid. */
    private suspend fun fetchOnce(notify: Boolean): Boolean {
        // ?t= menembus cache CDN raw.githubusercontent (±5 menit) & cache HTTP OkHttp
        val url = BuildConfig.UPDATE_URL.let { it + (if (it.contains('?')) "&" else "?") + "t=" + System.currentTimeMillis() }
        val body = withContext(Dispatchers.IO) {
            val req = Request.Builder().url(url).header("Cache-Control", "no-cache").header("Pragma", "no-cache").build()
            Net.client.newCall(req).execute().use { r -> if (!r.isSuccessful) lastError = "HTTP ${r.code}"; if (r.isSuccessful) r.body?.string() else null }
        } ?: return false
        val i = json.decodeFromString<UpdateInfo>(body.trim().removePrefix("﻿"))
        if (i.versionCode > BuildConfig.VERSION_CODE && i.url.startsWith("http") && (notify || i.force)) info = i
        return true
    }

    suspend fun checkNow(): UpdateResult {
        lastError = ""
        if (BuildConfig.UPDATE_URL.isBlank()) { lastError = "UPDATE_URL kosong"; return UpdateResult.Failed }
        if (Uri.parse(BuildConfig.UPDATE_URL).host?.endsWith(".invalid") == true) { lastError = "dimatikan di build test"; return UpdateResult.Failed }
        return try { if (!fetchOnce(true)) UpdateResult.Failed else if (info != null) UpdateResult.Available else UpdateResult.Latest }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { lastError = "${e.javaClass.simpleName}: ${e.message.orEmpty().take(120)}"; UpdateResult.Failed }
    }

    suspend fun check(notify: Boolean) {
        if (checked || BuildConfig.UPDATE_URL.isBlank()) return
        // Coba sampai 3x (jaringan sering belum siap saat aplikasi baru dibuka).
        repeat(3) { n ->
            try { if (fetchOnce(notify)) { checked = true; return } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) {}
            if (n < 2) kotlinx.coroutines.delay(4_000L * (n + 1))
        }
    }

    fun dismiss() { if (progress == null) info = null }

    var progress by mutableStateOf<Float?>(null); private set
    var apk by mutableStateOf<File?>(null); private set
    var sizeText by mutableStateOf(""); private set
    var downloadError by mutableStateOf(""); private set
    private var apkCode = 0
    private val scope = MainScope()

    /** Sidik jari (SHA-256) sertifikat penanda tangan; kosong bila tidak terbaca. */
    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo?): Set<String> {
        if (info == null) return emptySet()
        val sigs = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory } else info.signatures
        return sigs.orEmpty().map { s -> MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()
    }

    @Suppress("DEPRECATION")
    private fun codeOf(info: PackageInfo): Long = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()

    /**
     * Pastikan APK hasil unduhan BENAR-BENAR bisa menimpa aplikasi terpasang (nama paket sama, versi tidak lebih rendah, kunci tanda tangan cocok).
     * Bila tidak, Android menolak "update" dan satu-satunya jalan yang terlihat pengguna adalah uninstall, yang menghapus semua komik unduhan.
     * Mengembalikan pesan galat, atau null bila aman. Bila info tidak terbaca, tidak memblokir.
     */
    @Suppress("DEPRECATION")
    private fun overwriteProblem(app: Context, path: String): String? = runCatching {
        val pm = app.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val apkInfo = pm.getPackageArchiveInfo(path, flags) ?: return@runCatching null
        val cur = pm.getPackageInfo(app.packageName, flags)
        if (codeOf(apkInfo) < codeOf(cur)) return@runCatching "APK ini versinya lebih lama dari yang terpasang, jadi tidak bisa menimpanya. Jangan uninstall (unduhan hilang)."
        val a = signers(apkInfo); val b = signers(cur)
        if (a.isNotEmpty() && b.isNotEmpty() && a.intersect(b).isEmpty()) return@runCatching "Kunci tanda tangan APK beda dengan aplikasi terpasang, jadi tidak bisa menimpanya. Jangan uninstall (unduhan hilang), hubungi admin."
        null
    }.getOrNull()

    fun ready(i: UpdateInfo) = apk?.takeIf { apkCode == i.versionCode && it.exists() }

    fun download(ctx: Context) {
        val i = info ?: return
        if (progress != null) return
        progress = 0f; sizeText = ""; apk = null; downloadError = ""
        val app = ctx.applicationContext
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    val dir = File(app.cacheDir, "update").apply { mkdirs() }
                    val out = File(dir, "koyami.apk")
                    val http = Net.client.newBuilder().callTimeout(0, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
                    http.newCall(Request.Builder().url(i.url).header("Cache-Control", "no-store").build()).execute().use { r ->
                        if (!r.isSuccessful) error("HTTP ${r.code}")
                        val body = r.body ?: error("File kosong")
                        val total = body.contentLength()
                        body.byteStream().use { input -> out.outputStream().use { output ->
                            val buf = ByteArray(64 * 1024); var done = 0L
                            while (true) {
                                val n = input.read(buf); if (n < 0) break
                                output.write(buf, 0, n); done += n
                                if (total > 0) { progress = done.toFloat() / total; sizeText = "%.1f / %.1f MB".format(done / 1048576f, total / 1048576f) }
                            }
                        } }
                    }
                    if (app.packageManager.getPackageArchiveInfo(out.path, 0)?.packageName != app.packageName) { out.delete(); error("File APK tidak valid") }
                    overwriteProblem(app, out.path)?.let { out.delete(); error(it) }
                    out
                }
                apkCode = i.versionCode; apk = file
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { downloadError = e.message.orEmpty().take(200).ifBlank { "Unduhan gagal" } }
            finally { progress = null }
        }
    }

    fun install(ctx: Context, file: File) {
        runCatching {
            if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
                toast(ctx, "Aktifkan izin pasang aplikasi, lalu kembali dan tekan Pasang.")
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } else {
                val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.update", file)
                ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }.onFailure { toast(ctx, "Tidak bisa membuka pemasang.") }
    }

    fun openWeb(ctx: Context) {
        val i = info ?: return
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(i.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
