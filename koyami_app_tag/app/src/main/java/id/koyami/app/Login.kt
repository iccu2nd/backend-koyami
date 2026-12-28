package id.koyami.app

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.drawscope.translate
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ===== AuthScreen =====
internal fun Context.findActivity(): Activity? {
    var c = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

internal suspend fun googleSignIn(ctx: Context, clientId: String?, keep: Boolean) {
    val id = clientId ?: Net.api.authConfig().data.google ?: throw IllegalStateException("Masuk dengan Google belum diaktifkan di server")
    val act = ctx.findActivity() ?: throw IllegalStateException("Activity tidak ditemukan")
    val r = Net.api.googleLogin(GoogleReq(googleIdToken(act, id))).data
    // Akun baru: pakai penanda server bila ada; kalau tidak, tanggal bergabung dalam 10 menit terakhir.
    val fresh = r.isNew ?: runCatching {
        val joined = Net.api.user(r.user.id).data.joinedAt
        joined > 0 && System.currentTimeMillis() - joined < 10 * 60_000L
    }.getOrDefault(false)
    Auth.save(r, keep, fresh)
}

internal fun Throwable.googleError(): String? = when (this) {
    is GetCredentialCancellationException -> null
    is GetCredentialException -> "Masuk dengan Google gagal. Pastikan ada akun Google di perangkat. (${message ?: type})"
    else -> friendly()
}


private const val BTN_H = 60

/** Muncul bertahap (naik + memudar masuk) mengikuti progres [s] 0..1; item ke-[i] menyusul sedikit setelah sebelumnya. */
private fun Modifier.rise(s: () -> Float, i: Int, n: Int = 3): Modifier = graphicsLayer {
    val e = FastOutSlowInEasing.transform(((s() - 0.18f * i) / (1f - 0.18f * (n - 1))).coerceIn(0f, 1f))
    alpha = e
    translationY = (1f - e) * 28.dp.toPx()
}

/**
 * Layar masuk Koyami. Satu layar, tanpa tahap: logo dan nama dari intro naik ke atas,
 * lalu muncul tombol "Masuk dengan Google" dan "Lanjut tanpa masuk". "Ingat saya" selalu aktif.
 * Intro diputar sekali per peluncuran aplikasi; setelah itu (mis. keluar akun) layar langsung tampil lengkap.
 */
@Composable
fun AuthScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    // Client ID diambil di latar belakang agar ketukan pertama terasa instan; bila belum siap, diambil saat tombol ditekan.
    val config by produceState<AuthConfig?>(null) { value = runCatching { Net.api.authConfig().data }.getOrNull() }

    fun google() {
        if (busy) return
        msg = null; busy = true
        scope.launch {
            try { googleSignIn(ctx, config?.google, true) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { msg = e.googleError() } finally { busy = false }
        }
    }

    val playIntro = remember { !IntroState.played }
    val mark = remember { MarkAnim(done = !playIntro) }
    val settle = remember { Animatable(if (playIntro) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (playIntro) {
            mark.play(MARK_OPEN)
            IntroState.played = true
            settle.animateTo(1f, tween(450, easing = FastOutSlowInEasing))
        }
    }
    val ready by remember { derivedStateOf { settle.value > 0.9f } }

    BoxWithConstraints(Modifier.fillMaxSize().background(Bg)) {
        LoginPosters(Modifier.fillMaxSize().graphicsLayer { alpha = settle.value })
        var panelH by remember { mutableIntStateOf(0) }

        // logo: di tengah layar saat intro, lalu pindah tepat di atas judul
        KoyamiMark(mark, Modifier.align(Alignment.Center).graphicsLayer {
            val s = settle.value
            translationY = s * (maxHeight.toPx() / 2f - panelH - 128.dp.toPx())
            val k = lerp(1f, 0.85f, s)
            scaleX = k; scaleY = k
        })

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { panelH = it.height }.systemBarsPadding().padding(start = 28.dp, end = 28.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Mulai membaca", color = TextMain, fontSize = 30.sp, letterSpacing = (-0.5).sp, textAlign = TextAlign.Center,
                modifier = Modifier.rise({ settle.value }, 0))
            Text("Masuk dengan akun Google untuk mulai membaca komik favoritmu.", color = Muted, fontSize = 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp, start = 8.dp, end = 8.dp).rise({ settle.value }, 0))
            Spacer(Modifier.height(28.dp))
            msg?.let {
                Text(it, color = TextMain, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(bottom = 14.dp).clip(R6).background(Color(0x33FF453A)).padding(14.dp))
            }
            Button(
                onClick = { google() }, enabled = ready && !busy, shape = R6,
                modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().height(BTN_H.dp).rise({ settle.value }, 1),
                colors = ButtonDefaults.buttonColors(containerColor = TextMain, contentColor = Color(0xFF1F1F1F), disabledContainerColor = Color.White, disabledContentColor = Color(0xFF1F1F1F)),
                contentPadding = PaddingValues(horizontal = 20.dp)
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Color(0xFF1F1F1F), strokeWidth = 2.dp)
                else {
                    Image(painterResource(R.drawable.ic_google), null, Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("Masuk dengan Google", fontSize = 16.sp)
                }
            }
            // tanpa kotak: teks biasa + panah
            Row(
                Modifier.padding(top = 10.dp).rise({ settle.value }, 2).clip(R6)
                    .clickable(enabled = ready && !busy, interactionSource = remember { MutableInteractionSource() }, indication = null) { Auth.startVisitor() }
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Lanjut tanpa masuk", color = Muted, fontSize = 15.sp)
                Spacer(Modifier.width(6.dp))
                Icon(Ic.Right, null, tint = Muted, modifier = Modifier.size(16.dp))
            }
            Text("App ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", color = Muted.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp).rise({ settle.value }, 2))
        }
    }
}

// ===== LoginPosters =====
private const val COUNT = 15

/**
 * Kolase poster miring (diam) dari cover komik populer, bagian bawah memudar ke warna latar.
 * Daftar cover disimpan, jadi peluncuran berikutnya langsung tampil (gambarnya dari cache disk Coil).
 */
@Composable
fun LoginPosters(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("login_posters", Context.MODE_PRIVATE) }
    // tiap baris: provider<TAB>url cover
    val covers by produceState(prefs.getString("covers", "").orEmpty().lines().filter { '\t' in it }) {
        if (value.isNotEmpty()) return@produceState
        val fresh = runCatching { Net.api.popular(limit = COUNT).data }.getOrNull().orEmpty()
            .filter { it.cover.isNotBlank() }.map { "${it.provider}\t${it.cover}" }
        if (fresh.isNotEmpty()) {
            prefs.edit().putString("covers", fresh.joinToString("\n")).apply()
            value = fresh
        }
    }
    if (covers.isEmpty()) return

    BoxWithConstraints(modifier.clipToBounds()) {
        val gap = 10.dp
        val w = maxWidth / 2.8f
        val h = w * 1.45f
        val cols = 5
        val rows = (maxHeight * 0.75f / (h + gap)).toInt() + 3
        val startX = (maxWidth - (w + gap) * cols) / 2
        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = -15f }) {
            for (c in 0 until cols) for (r in 0 until rows) {
                val item = covers[(c * rows + r) % covers.size]
                Img(
                    item.substringAfter('\t'), item.substringBefore('\t'),
                    Modifier
                        .offset(x = startX + (w + gap) * c, y = -h + (h + gap) * r + if (c % 2 == 0) 0.dp else h * 0.4f)
                        .size(w, h)
                        .clip(RoundedCornerShape(14.dp)),
                    maxW = 360
                )
            }
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Bg.copy(alpha = 0.35f), 0.35f to Bg.copy(alpha = 0.45f), 0.72f to Bg, 1f to Bg)))
    }
}

// ===== Onboarding =====
/** Genre favorit per akun (disimpan di HP) + penanda langkah perkenalan yang belum selesai. */
object Taste {
    private lateinit var prefs: SharedPreferences
    private var version by mutableIntStateOf(0)

    fun init(ctx: Context) { prefs = ctx.getSharedPreferences("taste", Context.MODE_PRIVATE) }

    /** Dipanggil tiap login Google; hanya akun yang baru pertama kali daftar yang diminta memilih nama & genre. */
    fun onLogin(userId: Long, newAccount: Boolean) {
        if (newAccount && !prefs.contains("g$userId")) prefs.edit().putBoolean("p$userId", true).apply()
        else if (!newAccount) prefs.edit().remove("p$userId").apply()
        version++
    }

    val pending: Boolean get() { version; val id = Auth.user?.id ?: return false; return prefs.getBoolean("p$id", false) }

    val genres: List<String> get() {
        version
        val id = Auth.user?.id ?: return emptyList()
        return prefs.getString("g$id", "").orEmpty().split(',').filter { it.isNotBlank() }
    }

    fun finish(picked: Collection<String>) {
        val id = Auth.user?.id ?: return
        prefs.edit().putString("g$id", picked.sorted().joinToString(",")).remove("p$id").apply()
        version++
    }

    /** Rekomendasi: komik populer dari tiap genre pilihan, diselang-seling. */
    suspend fun page(picked: List<String>, page: Int, limit: Int): List<Series> {
        val each = (limit / picked.size).coerceAtLeast(4)
        val lists = picked.map { g -> runCatching { Net.browse(page, each, g, "popular") } }
        if (lists.all { it.isFailure }) lists.first().getOrThrow()
        val ok = lists.map { it.getOrDefault(emptyList()) }
        return (0 until (ok.maxOfOrNull { it.size } ?: 0)).flatMap { i -> ok.mapNotNull { it.getOrNull(i) } }.distinctBy { it.id }
    }
}

private const val MAX_PICK = 5

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen() {
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf(Auth.user?.let { it.displayName.ifBlank { it.username } }.orEmpty()) }
    var picked by rememberSaveable { mutableStateOf(listOf<String>()) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val genres by produceState(Net.genresSnap(), reload) { runCatching { Net.genres() }.onSuccess { value = it } }
    BackHandler(step == 1) { step = 0; error = null }

    fun saveName() {
        val n = name.trim()
        if (n == Auth.user?.displayName) { step = 1; return }
        saving = true; error = null
        scope.launch {
            try { Auth.update(Net.api.updateProfile(ProfileReq(displayName = n)).data); step = 1 }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.friendly() } finally { saving = false }
        }
    }

    Column(Modifier.fillMaxSize().background(Bg).systemBarsPadding().imePadding().padding(horizontal = 28.dp, vertical = 20.dp)) {
        // dua garis penanda langkah
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(2) { Box(Modifier.weight(1f).height(3.dp).clip(R6).background(if (it <= step) TextMain else CardBg)) }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 40.dp)) {
            Text(if (step == 0) "Mau dipanggil siapa?" else "Kamu suka genre apa?", color = TextMain, fontSize = 28.sp, lineHeight = 36.sp)
            Text(
                if (step == 0) "Nama ini yang dilihat pembaca lain. Bisa diubah lagi di profil." else "Pilih 1 sampai $MAX_PICK. Rekomendasi di Beranda mengikuti pilihanmu.",
                color = Muted, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 8.dp, bottom = 28.dp)
            )
            if (step == 0) {
                TextField(
                    name, { name = it.take(30).replace("\n", ""); error = null }, singleLine = true, shape = R6,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                    colors = TextFieldDefaults.colors(focusedContainerColor = CardBg, unfocusedContainerColor = CardBg,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = TextMain)
                )
            } else if (genres.isEmpty()) {
                Text("Daftar genre belum termuat. Ketuk untuk coba lagi.", color = Muted, fontSize = 14.sp,
                    modifier = Modifier.clickable { reload++ }.padding(vertical = 12.dp))
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    genres.sortedByDescending { it.count }.take(30).forEach { g ->
                        val on = g.slug in picked
                        Text(g.name, color = if (on) Bg else TextMain, fontSize = 14.sp,
                            modifier = Modifier.clip(R6).background(if (on) TextMain else CardBg)
                                .clickable { if (on) picked = picked - g.slug else if (picked.size < MAX_PICK) picked = picked + g.slug }
                                .padding(horizontal = 16.dp, vertical = 11.dp))
                    }
                }
            }
            error?.let { Text(it, color = Color(0xFFFF6961), fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp)) }
        }
        Button(
            onClick = { if (step == 0) saveName() else Taste.finish(picked) },
            enabled = !saving && if (step == 0) name.isNotBlank() else picked.isNotEmpty(),
            shape = R6, modifier = Modifier.fillMaxWidth().height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = TextMain, contentColor = Color(0xFF1F1F1F))
        ) {
            if (saving) CircularProgressIndicator(Modifier.size(22.dp), color = TextMain, strokeWidth = 2.dp)
            else Text(if (step == 0) "Lanjut" else "Mulai baca", fontSize = 16.sp)
        }
        TextButton({ error = null; if (step == 0) step = 1 else Taste.finish(emptyList()) }, enabled = !saving, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp)) {
            Text("Lewati", color = Muted, fontSize = 15.sp)
        }
    }
}

// ===== Intro =====
/** Penanda intro sudah diputar pada proses ini (diputar sekali per peluncuran aplikasi, bukan tiap rotasi layar). */
object IntroState {
    var played = false
    var reveal by mutableFloatStateOf(1f)
}

@Stable
class MarkAnim(done: Boolean = false) {
    val t = Animatable(if (done) 1f else 0f)
    suspend fun play(ms: Int = MARK_MS) {
        t.animateTo(ms.toFloat() / MARK_MS, tween((ms - t.value * MARK_MS).toInt().coerceAtLeast(0), easing = LinearEasing))
    }
    fun phase(from: Int, length: Int, easing: Easing = FastOutSlowInEasing) = easing.transform(((t.value * MARK_MS - from) / length).coerceIn(0f, 1f))
}

private const val MARK_MS = 1800
private const val MARK_OPEN = 1800
private val MARK_SIZE = 180.dp
private val Glide = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val Pop = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)

private val Outlines by lazy {
    listOf(
        "M405.9,484.9 L406.2,482.2 L411.3,489.2 L416.4,496.2 L416.1,491.1 Q415.9,485.9 414.0,483.5 L412.1,481.1 L410.5,480.8 L408.9,480.5 L411.3,480.0 L413.7,479.5 L414.8,477.9 Q415.9,476.2 416.7,467.1 L417.5,457.9 L412.1,469.0 L406.7,480.0 L406.2,478.7 Q405.6,477.3 407.0,460.1 Q408.3,442.8 414.5,418.3 Q420.7,393.8 433.4,361.7 Q446.0,329.6 452.8,309.7 Q459.5,289.8 462.2,275.5 Q464.9,261.2 465.2,251.0 Q465.4,240.7 464.1,231.8 Q462.7,222.9 459.8,214.9 Q456.8,206.8 450.6,197.6 Q444.4,188.5 438.0,182.8 Q431.5,177.1 424.5,173.1 Q417.5,169.1 406.7,165.5 Q395.9,162.0 386.5,160.7 Q377.1,159.4 363.9,159.4 Q350.7,159.4 337.7,161.5 Q324.8,163.7 314.3,166.9 Q303.8,170.1 289.8,176.6 Q275.7,183.1 264.7,190.6 Q253.6,198.2 244.8,206.5 Q235.9,214.9 228.0,225.4 Q220.2,235.9 217.0,241.8 Q213.8,247.7 210.8,255.5 Q207.8,263.4 206.0,274.1 Q204.1,284.9 204.3,298.4 Q204.6,311.9 207.0,323.5 Q209.5,335.0 211.9,342.0 Q214.3,349.1 218.6,358.2 Q222.9,367.4 231.6,380.6 Q240.2,393.8 249.3,404.6 Q258.5,415.3 274.1,429.3 Q289.8,443.4 303.2,452.5 Q316.7,461.7 331.3,469.5 L345.8,477.3 L337.2,477.6 Q328.6,477.9 312.4,479.7 Q296.2,481.6 279.8,485.4 Q263.3,489.2 244.5,496.4 Q225.6,503.7 217.5,508.0 Q209.5,512.3 200.3,518.5 Q191.1,524.7 184.1,530.4 Q177.1,536.1 170.4,543.1 Q163.6,550.1 155.0,562.5 Q146.4,574.9 143.2,581.9 Q139.9,588.9 137.0,598.8 Q134.0,608.8 132.9,616.9 Q131.9,625.0 131.9,631.4 Q131.9,637.9 133.5,648.2 Q135.1,658.4 139.1,669.4 Q143.2,680.5 148.3,688.3 Q153.4,696.1 163.1,705.3 Q172.8,714.4 177.9,717.7 Q183.0,720.9 191.1,724.4 Q199.2,727.9 206.8,729.5 Q214.3,731.1 224.5,731.7 Q234.8,732.2 242.3,731.4 Q249.9,730.6 258.8,728.2 Q267.7,725.8 276.8,721.4 Q286.0,717.1 291.4,713.6 L296.8,710.1 L297.8,722.5 Q298.9,734.9 300.8,743.5 Q302.7,752.2 306.7,761.6 Q310.8,771.0 315.9,778.6 Q321.0,786.1 327.7,792.3 Q334.5,798.5 343.9,803.9 Q353.3,809.3 365.2,812.3 Q377.1,815.2 386.5,815.5 Q395.9,815.8 405.1,814.4 Q414.2,813.1 420.7,810.9 Q427.2,808.7 433.4,805.5 Q439.6,802.3 446.3,797.4 Q453.0,792.6 458.7,786.4 Q464.4,780.2 468.9,772.4 Q473.5,764.6 476.5,756.5 Q479.5,748.4 480.8,740.6 Q482.1,732.8 481.6,719.8 Q481.1,706.9 477.3,692.6 Q473.5,678.3 467.1,663.8 Q460.6,649.2 446.3,622.0 Q432.0,594.8 425.6,578.4 Q419.1,561.9 413.7,540.9 Q408.3,519.9 407.0,503.7 Q405.6,487.6 405.9,484.9 Z",
        "M406.2,491.1 L406.2,482.2 L420.4,500.5 Q434.7,518.8 474.6,566.5 Q514.5,614.2 546.3,649.8 Q578.1,685.3 601.8,708.5 Q625.5,731.7 636.0,740.0 Q646.5,748.4 653.8,753.0 Q661.1,757.6 673.2,762.9 Q685.3,768.3 696.4,771.3 Q707.4,774.3 717.7,775.1 Q727.9,775.9 741.9,774.5 Q755.9,773.2 769.1,768.9 Q782.3,764.6 793.9,757.8 Q805.5,751.1 813.0,744.3 Q820.6,737.6 825.4,732.0 Q830.3,726.3 833.0,722.0 Q835.7,717.7 838.9,710.7 Q842.1,703.7 843.5,699.1 Q844.8,694.5 845.9,688.0 Q847.0,681.6 847.0,672.9 Q847.0,664.3 844.8,654.1 Q842.7,643.8 838.6,634.7 Q834.6,625.5 827.9,615.3 Q821.1,605.0 811.4,595.1 Q801.7,585.1 792.6,577.8 Q783.4,570.5 767.5,560.8 Q751.6,551.1 734.9,543.3 Q718.2,535.5 703.6,530.1 Q689.1,524.7 667.5,518.0 Q646.0,511.3 622.8,505.9 Q599.6,500.5 573.5,495.9 Q547.4,491.3 530.4,489.2 Q513.4,487.0 487.8,484.9 Q462.2,482.7 445.8,481.9 Q429.3,481.1 421.5,481.4 Q413.7,481.6 411.3,481.1 L408.9,480.5 L426.1,476.5 L443.3,472.5 L427.2,472.2 L411.0,471.9 L409.1,475.7 L407.2,479.5 L406.7,479.5 L406.2,479.5 L405.9,477.9 L405.6,476.2 L403.5,479.7 Q401.3,483.2 401.0,487.8 Q400.8,492.4 403.5,496.2 L406.2,499.9 L406.2,491.1 Z",
        "M405.9,483.5 L406.2,482.2 L408.6,485.7 L411.0,489.2 L412.6,489.4 Q414.2,489.7 430.4,485.9 L446.6,482.2 L430.1,481.9 Q413.7,481.6 411.3,481.1 L408.9,480.5 L427.4,476.2 Q446.0,471.9 477.6,463.3 Q509.1,454.7 543.0,444.7 Q577.0,434.7 601.2,426.7 Q625.5,418.6 652.2,407.5 Q678.9,396.5 693.4,388.9 Q708.0,381.4 722.2,372.5 Q736.5,363.6 744.1,357.7 Q751.6,351.7 762.9,340.2 Q774.2,328.6 778.3,322.6 Q782.3,316.7 787.2,304.9 Q792.0,293.0 793.4,283.3 Q794.7,273.6 793.6,263.1 Q792.6,252.6 789.1,242.6 Q785.6,232.6 780.4,223.5 Q775.3,214.3 766.2,204.1 Q757.0,193.8 750.8,189.0 Q744.6,184.1 734.6,179.3 Q724.7,174.4 711.7,171.5 Q698.8,168.5 686.7,168.8 Q674.5,169.1 665.4,171.2 Q656.2,173.4 646.0,177.1 Q635.7,180.9 623.6,188.2 Q611.5,195.5 597.2,206.8 Q582.9,218.1 565.1,236.4 Q547.4,254.7 531.5,274.7 Q515.6,294.6 498.9,319.1 Q482.1,343.7 467.3,368.5 Q452.5,393.2 437.7,420.2 Q422.9,447.1 414.8,463.6 L406.7,480.0 L406.2,477.9 Q405.6,475.7 406.4,465.5 L407.2,455.2 L403.7,462.5 Q400.2,469.8 400.2,473.5 Q400.2,477.3 402.9,481.1 L405.6,484.9 L405.9,483.5 Z"
    ).map { PathParser().parsePathString(it).toPath() }
}
/** Mulai dari layar kosong, lalu kelopak logo mekar satu per satu dan nama muncul. */
@Composable
fun KoyamiMark(a: MarkAnim, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(MARK_SIZE)) {
            val hub = Offset(408f, 481f)
            scale(size.width / 1000f, Offset.Zero) {
                Outlines.forEachIndexed { i, blade ->
                    val open = a.phase(150 + i * 170, 620, Pop)
                    if (open > 0f) rotate(-110f * (1f - open), hub) { scale(open, hub) { drawPath(blade, Color.White) } }
                }
                // satu gelombang tipis saat mekar
                val wave = a.phase(200, 800, Glide)
                if (wave > 0f && wave < 1f) drawCircle(Color.White.copy(alpha = 0.3f * (1f - wave)), 80f + 620f * wave, hub, style = Stroke(8f))
            }
        }
        // nama naik huruf demi huruf, di bawah logo
        Row(Modifier.offset(y = 96.dp)) {
            "KOYAMI".forEachIndexed { i, c ->
                Text(c.toString(), color = TextMain, fontSize = 34.sp,
                    modifier = Modifier.padding(horizontal = 3.dp).graphicsLayer {
                        val p = a.phase(720 + i * 80, 420, Glide)
                        alpha = p
                        translationY = (1f - p) * 14.dp.toPx()
                    })
            }
        }
    }
}

@Composable
fun KoyamiIntro(onReady: () -> Unit, onDone: () -> Unit) {
    val a = remember { MarkAnim() }
    val exit = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        a.play()
        onReady()
        delay(600)
        exit.animateTo(1f, tween(420, easing = LinearEasing)) { IntroState.reveal = Glide.transform(value) }
        IntroState.reveal = 1f
        onDone()
    }
    Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }
        .graphicsLayer { alpha = 1f - FastOutSlowInEasing.transform(exit.value) }.background(Bg)) {
        KoyamiMark(a, Modifier.align(Alignment.Center))
        Text("App ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", color = Muted, fontSize = 12.sp,
            modifier = Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(bottom = 20.dp).graphicsLayer { alpha = a.phase(100, 400) })
    }
}

// ===== Welcome =====
/** Isi aplikasi masuk dengan zoom lembut bila baru login. (Animasi sambutan lama sudah diganti layar pembuka di AuthScreen.) */
@Composable
fun AppEntrance(content: @Composable () -> Unit) {
    val animate = remember { Auth.pendingEntrance.also { Auth.pendingEntrance = false } }
    val s = remember { Animatable(if (animate) 0.94f else 1f) }
    LaunchedEffect(Unit) { if (animate) s.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
    Box(Modifier.fillMaxSize().then(if (animate) Modifier.graphicsLayer { scaleX = s.value; scaleY = s.value } else Modifier)) { content() }
}
