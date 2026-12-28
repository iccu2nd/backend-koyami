package id.koyami.app

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch


private val R24 = RoundedCornerShape(24.dp)

/**
 * Halaman akun: ikon pengaturan di kanan atas, kartu profil (foto bulat + tombol pensil, nama, @username, kapsul peran + level, bilah XP),
 * kartu streak sendiri, menu berikon dalam kartu berkelompok, lalu kartu Keluar.
 */
@Composable
fun ProfileScreen(onBack: () -> Unit, onEdit: () -> Unit, onAccount: () -> Unit, onRoles: () -> Unit = {}, onAdmin: () -> Unit = {}, onPrivacy: () -> Unit = {}, onStyle: () -> Unit = {}, onStats: () -> Unit = {}, onAbout: () -> Unit = {}, onView: () -> Unit = onEdit, onSettings: () -> Unit = {}, onChat: () -> Unit = {}) {
    val user = Auth.user
    if (user == null) { VisitorProfile(onBack, onAbout, onSettings); return }
    var confirmLogout by remember { mutableStateOf(false) }
    if (confirmLogout) AlertDialog(
        onDismissRequest = { confirmLogout = false }, containerColor = ProfCard, shape = RoundedCornerShape(20.dp),
        title = { Text("Keluar dari akun?", color = TextMain) },
        text = { Text("Kamu perlu masuk lagi untuk memakai akun ini.", color = ProfMuted, fontSize = 14.sp, lineHeight = 20.sp) },
        confirmButton = { TextButton({ confirmLogout = false; Auth.logout() }) { Text("Keluar", color = Color(0xFFF57991)) } },
        dismissButton = { TextButton({ confirmLogout = false }) { Text("Batal", color = TextMain) } }
    )
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val refresh: () -> Unit = { if (!refreshing) { refreshing = true; scope.launch { try { Auth.validate(); NotifState.refresh() } finally { refreshing = false } } } }
    PullRefresh(refreshing, refresh, Modifier.fillMaxSize().background(ProfBg)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = LocalNavSpace.current)) {
            LaunchedEffect(Unit) { while (true) { Streak.refreshDay(); kotlinx.coroutines.delay(60_000) } }
            // ---- baris ikon atas: edit profil di kiri; notifikasi (dengan lencana belum dibaca) dan pengaturan di kanan.
            Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
                IconButton(onEdit) { Icon(Ic.Edit, "Edit profil", tint = TextMain, modifier = Modifier.size(26.dp)) }
                Spacer(Modifier.weight(1f))
                val openNotif = LocalOpenNotif.current
                IconButton(openNotif) {
                    val n = NotifState.unread
                    if (n > 0) BadgedBox({
                        Badge(containerColor = Color(0xFFF0706A), contentColor = Color.White) { Text(if (n > 99) "99+" else "$n") }
                    }) { Icon(Ic.Bell, "Notifikasi", tint = TextMain, modifier = Modifier.size(26.dp)) }
                    else Icon(Ic.Bell, "Notifikasi", tint = TextMain, modifier = Modifier.size(26.dp))
                }
                IconButton(onSettings) { Icon(Ic.Gear, "Pengaturan", tint = TextMain, modifier = Modifier.size(26.dp)) }
            }
            // ---- kartu profil ringkas: foto di kiri, identitas, peran + level, bio, bilah XP, streak. Ketuk kartu = buka profil.
            ProfileCard(user, onView)

            MenuTitle("Aktivitas")
            MenuGroup {
                if (user.premium) PremiumMenuRow(user, onStyle)
                else if (isChampFrame(user.frame)) MenuRow(Ic.Trophy, "Frame Juara", onStyle) // pemenang season tanpa Premium
                MenuRow(Ic.Chart, "Statistik Membaca", onStats)
                MenuRow(Ic.Star, "Peran & Lencana", onRoles)
            }
            MenuTitle("Akun")
            MenuGroup {
                MenuRow(Ic.Person, "Profil", onEdit)
                MenuRow(Ic.Lock, "Privasi", onPrivacy)
                MenuRow(Ic.Shield, "Keamanan & Akun", onAccount)
                MenuRow(Ic.Comment, "Tampilan Chat", onChat)
                LanguageRow()
            }
            MenuTitle("Lainnya")
            MenuGroup {
                MenuRow(Ic.Gear, "Pengaturan Aplikasi", onSettings)
                MenuRow(Ic.Info, "Tentang Koyami", onAbout)
                if (user.isOwner) MenuRow(Ic.Tool, "Panel Admin", onAdmin)
                MenuRow(Ic.Logout, "Keluar", { confirmLogout = true }, Color(0xFFF57991))
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun MenuTitle(text: String) =
    Text(text, color = ProfMuted, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 8.dp))

/** Ikon roda gigi di kanan atas halaman profil: membuka Pengaturan aplikasi (cache, notifikasi, unduhan, dll). */
@Composable
private fun SettingsGear(onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(56.dp).padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
        IconButton(onClick) { Icon(Ic.Gear, "Pengaturan", tint = TextMain, modifier = Modifier.size(28.dp)) }
    }
}

/** Kartu profil ringkas di bagian atas tab Profil. */
@Composable
private fun ProfileCard(user: AuthUser, onOpen: () -> Unit) {
    val pill = androidx.compose.foundation.shape.CircleShape
    val frac = (user.levelXp.toFloat() / user.levelNeed.coerceAtLeast(1)).coerceIn(0f, 1f)
    // Kartu abu senada dengan menu di bawahnya: identitas di atas, garis tipis, lalu baris peran/level/XP dan bilah XP. Ketuk = buka profil.
    // Tidak di-clip supaya bingkai avatar yang meluber tetap utuh.
    val cardShape = RoundedCornerShape(20.dp)
    Box(Modifier.fillMaxWidth().padding(top = 4.dp).background(ProfCard, cardShape)
        .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = onOpen)) {
    Auth.avatarUrl(user.id, user.avatarV)?.let { photo ->
        Box(Modifier.matchParentSize().clip(cardShape)) {
            BlurredPhoto(photo, Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.45f), 1f to ProfCard)))
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(if (isBigArt(user.frame)) 104.dp else 80.dp), Alignment.Center) { FramedAvatar(user.id, user.name, user.avatarV, 72.dp, user.frame,
                if (isArtFrame(user.frame) || frameOf(user.frame) != null) Modifier else Modifier.border(2.dp, Color(0xFF6E6E73), pill)) }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Text(user.name, color = TextMain, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (user.verified && !user.verifiedHidden) VerifiedBadge(Modifier.padding(start = 3.dp), 17.dp)
                GenderMark(user.gender, Modifier.padding(start = 6.dp), 17.dp)
            }
            if (user.bio.isNotBlank()) Text(user.bio, color = ProfMuted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
            StatusLabels(user.isOwner, user.premium, Modifier.fillMaxWidth().padding(top = 8.dp), iconSize = 16.dp, textSize = 11)
        }
        Box(Modifier.padding(vertical = 14.dp).fillMaxWidth().height(0.5.dp).background(ProfLine))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                RoleTag(user.level, Modifier.weight(1f, fill = false), iconSize = 18.dp, textSize = 13)
                Text("·", color = ProfMuted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp))
                LevelChip(user.level, Modifier, size = 11)
            }
            Text("${user.levelXp} / ${user.levelNeed} XP", color = ProfMuted, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
        }
        Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(6.dp).clip(pill).background(ProfLine)) {
            if (frac > 0f) Box(Modifier.fillMaxWidth(frac).fillMaxHeight().clip(pill).background(TextMain))
        }
    }
    }
}

@Composable
private fun PremiumMenuRow(user: AuthUser, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 13.dp, horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(20.dp), Alignment.Center) { PremiumBadge(size = 20.dp) }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text("Premium", color = TextMain, fontSize = 15.sp)
            premiumStatusText(user)?.let { Text(it, color = Color(0xFFFFC53D), fontSize = 11.sp) }
        }
        Icon(Ic.Right, null, tint = ProfMuted, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun VisitorProfile(onBack: () -> Unit, onAbout: () -> Unit, onSettings: () -> Unit) {
    Column(Modifier.fillMaxSize().background(ProfBg)) {
        SettingsGear(onSettings)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = LocalNavSpace.current)) {
            GuestCard(Ic.Person, "Halo, Pengunjung", "Masuk untuk berkomentar, dapat XP, dan menyimpan pustaka.")
            Spacer(Modifier.height(14.dp))
            MenuGroup { LanguageRow(); MenuRow(Ic.Info, "Tentang Koyami", onAbout) }
        }
    }
}

@Composable
private fun MenuGroup(content: @Composable () -> Unit) {
    // Gaya TikTok: kartu datar tanpa gradasi, bingkai, maupun garis pemisah.
    val shape = RoundedCornerShape(16.dp)
    val ys = remember { mutableStateOf<List<Int>>(emptyList()) }
    val inset = with(androidx.compose.ui.platform.LocalDensity.current) { 52.dp.toPx() }
    val edge = with(androidx.compose.ui.platform.LocalDensity.current) { 16.dp.toPx() }
    androidx.compose.ui.layout.Layout(
        content,
        Modifier.fillMaxWidth().glowCard(shape).menuDividers(ys, 0f, 0f)
    ) { measurables, cs ->
        val ps = measurables.map { it.measure(cs.copy(minWidth = cs.maxWidth, maxWidth = cs.maxWidth, minHeight = 0)) }.filter { it.height > 0 } // dialog tertutup = tanpa tinggi, tak diberi garis
        val lines = ArrayList<Int>()
        var y = 0
        ps.forEachIndexed { i, p -> if (i > 0) lines.add(y); y += p.height }
        if (lines != ys.value) ys.value = lines
        layout(cs.maxWidth, y) { var py = 0; ps.forEach { it.placeRelative(0, py); py += it.height } }
    }
}

private fun Modifier.menuDividers(ys: androidx.compose.runtime.State<List<Int>>, inset: Float, edge: Float): Modifier =
    this.drawBehind {
        val c = ProfLine
        ys.value.forEach { y -> drawLine(c, androidx.compose.ui.geometry.Offset(inset, y.toFloat()), androidx.compose.ui.geometry.Offset(size.width - edge, y.toFloat()), 0.7.dp.toPx()) }
    }

@Composable
fun SubTopBar(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack) { Icon(Ic.Left, "Kembali", tint = TextMain) }
        Text(title, color = TextMain, fontSize = 20.sp)
    }
}

@Composable
private fun MenuRow(icon: ImageVector, label: String, onClick: () -> Unit, color: Color = Color.White) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 13.dp, horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
        Text(label, color = color, fontSize = 15.sp, modifier = Modifier.weight(1f).padding(start = 14.dp))
        Icon(Ic.Right, null, tint = ProfMuted, modifier = Modifier.size(19.dp))
    }
}

/** Pengaturan Akun: hapus akun (butuh mengetik HAPUS sebagai konfirmasi). */
@Composable
fun AccountSettingsScreen(onBack: () -> Unit) {
    val user = Auth.user
    if (user == null) { Box(Modifier.fillMaxSize().background(ProfBg)); return }
    val scope = rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().background(ProfBg)) {
        SubTopBar("Pengaturan Akun", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().glowCard(RoundedCornerShape(16.dp)).clickable { err = null; confirm = true }.padding(vertical = 16.dp, horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Ic.Trash, null, tint = TextMain, modifier = Modifier.size(20.dp))
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text("Hapus Akun", color = TextMain, fontSize = 15.sp)
                    Text("Akun, XP, dan komentarmu dihapus permanen.", color = ProfMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                }
                Icon(Ic.Right, null, tint = ProfMuted, modifier = Modifier.size(18.dp))
            }
        }
    }

    if (confirm) {
        var v by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!busy) confirm = false }, containerColor = ProfCard, shape = RoundedCornerShape(20.dp),
            title = { Text("Hapus akun?", color = TextMain) },
            text = {
                Column {
                    Text("Akun ${user.name} beserta XP dan datanya akan dihapus permanen dan tidak bisa dikembalikan.\n\nKetik HAPUS untuk melanjutkan.",
                        color = ProfMuted, fontSize = 14.sp, lineHeight = 20.sp)
                    if (user.premium) Text("Koyami Premium yang masih aktif ikut hilang tanpa pengembalian dana.", color = TextMain, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 10.dp))
                    OutlinedTextField(v, { v = it }, singleLine = true, shape = R6, enabled = !busy, colors = fieldColors(),
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                    err?.let { Text(it, color = TextMain, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp)) }
                }
            },
            confirmButton = {
                TextButton({
                    busy = true; err = null
                    scope.launch {
                        try {
                            try { Net.api.deleteAccount("HAPUS") }
                            // 401/404 = akun sudah tidak ada di server (mis. permintaan sebelumnya sudah berhasil tapi jawabannya hilang): anggap selesai, jangan buat pengguna terjebak.
                            catch (e: retrofit2.HttpException) { if (e.code() != 401 && e.code() != 404) throw e }
                            CommentHistory.clear()
                            clearGoogleCredential(ctx)
                            Auth.logout()
                        } catch (e: CancellationException) { throw e } catch (e: Exception) { err = e.friendly() } finally { busy = false }
                    }
                }, enabled = !busy && v.trim().equals("HAPUS", ignoreCase = true)) { Text("Hapus", color = TextMain) }
            },
            dismissButton = { TextButton({ confirm = false }, enabled = !busy) { Text("Batal", color = ProfMuted) } }
        )
    }
}

@Composable
private fun LanguageRow() {
    var open by remember { mutableStateOf(false) }
    val current = Lang.options.firstOrNull { it.code == Lang.choice }?.label ?: tr("Ikuti bahasa perangkat")
    Row(Modifier.fillMaxWidth().clickable { open = true }.padding(vertical = 10.dp, horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Ic.Globe, null, tint = TextMain, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text("Bahasa", color = TextMain, fontSize = 15.sp)
            Text(current, color = ProfMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Ic.Right, null, tint = ProfMuted, modifier = Modifier.size(19.dp))
    }
    if (open) KoPopup("Pilih bahasa", { open = false }, confirm = "Tutup") {
        Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            LangChoice("Ikuti bahasa perangkat", Lang.choice.isEmpty()) { Lang.set(""); open = false }
            Lang.options.forEach { o -> LangChoice(o.label, Lang.choice == o.code) { Lang.set(o.code); open = false } }
        }
    }
}

@Composable
private fun LangChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick)
        Text(label, color = TextMain, fontSize = 15.sp, modifier = Modifier.padding(start = 8.dp))
    }
}
