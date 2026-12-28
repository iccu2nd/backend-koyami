package id.koyami.app

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.launch


private val AdminPages = listOf("Ringkasan", "Laporan", "Komik", "User", "Komentar", "Stiker", "Chat", "Info", "Popup", "Push", "Database", "Event", "Redeem", "Scraper")
private val AdminIcons = listOf(Ic.Chart, Ic.Flag, Ic.Cards, Ic.Users, Ic.Comment, Ic.Sticker, Ic.Send, Ic.Toa, Ic.Tiles, Ic.Bell, Ic.Gear, Ic.Calendar, Ic.Gift, Ic.Gear)

@Composable
fun AdminScreen(onBack: () -> Unit) {
    var page by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var reports by remember { mutableIntStateOf(0) }
    LaunchedEffect(page) { reports = listOf("comment", "chat", "user").sumOf { kind -> runCatching { Net.api.adminReports(kind, 1, 1).data.total }.getOrDefault(0) } }
    Column(Modifier.fillMaxSize().background(Bg)) {
        SubTopBar("Panel Admin", onBack)
        androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(AdminPages.size) { i ->
                val on = page == i
                val tint = if (on) Color.Black else TextMain
                Row(Modifier.clip(CircleShape).background(if (on) Color.White else CardBg).clickable { page = i }.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(AdminIcons[i], null, tint = tint, modifier = Modifier.size(16.dp))
                    Text(AdminPages[i], color = tint, fontSize = 13.sp, maxLines = 1, modifier = Modifier.padding(start = 6.dp))
                    if (i == 1 && reports > 0) Text(if (reports > 99) "99+" else "$reports", color = Color.White, fontSize = 10.sp, lineHeight = 12.sp,
                        modifier = Modifier.padding(start = 6.dp).clip(CircleShape).background(Color(0xFFE5484D)).padding(horizontal = 6.dp, vertical = 2.dp))
                }
            }
        }
        when (page) {
            0 -> AdminStatsTab()
            1 -> AdminReportsTab()
            2 -> AdminSeriesTab()
            3 -> AdminUsersTab()
            4 -> AdminCommentsTab()
            5 -> AdminStickersTab()
            6 -> AdminChatTab()
            7 -> AdminAnnounceTab()
            8 -> AdminPopupTab()
            9 -> AdminPushTab()
            10 -> AdminDatabaseTab()
            11 -> AdminEventTab()
            12 -> AdminRedeemTab()
            13 -> AdminScraperTab()
        }
    }
}

@Composable
private fun AdminScraperTab() {
    var items by remember { mutableStateOf<List<ProviderHealth>>(emptyList()) }
    var err by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var opened by remember { mutableStateOf(setOf<String>()) }
    fun load() {
        if (loading) return
        loading = true; err = null
        scope.launch {
            try { items = Net.api.adminProviderHealth().data }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { err = e.friendly() }
            loading = false
        }
    }
    LaunchedEffect(Unit) { load() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (loading) "Mengecek scraper…" else "Cek ulang", color = Color.Black, fontSize = 13.sp,
            modifier = Modifier.clip(CircleShape).background(Color.White).clickable(enabled = !loading) { load() }.padding(horizontal = 16.dp, vertical = 9.dp))
        err?.let { Text(it, color = RedText, fontSize = 13.sp) }
        items.forEach { p ->
            val tint = if (p.active) Color(0xFF58C98A) else RedText
            Column(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).background(CardBg).clickable { opened = if (p.key in opened) opened - p.key else opened + p.key }.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(tint))
                    Text(p.name, color = TextMain, fontSize = 15.sp, modifier = Modifier.weight(1f).padding(start = 8.dp))
                    Text(if (p.active) "Aktif" else "Tidak aktif", color = tint, fontSize = 13.sp)
                }
                Text("${p.baseUrl} · ${p.ms / 1000.0} dtk", color = Muted, fontSize = 12.sp)
                if (!p.active) Text("Gagal di ${p.step}: ${p.error}", color = RedText, fontSize = 12.sp)
                if (p.key in opened) {
                    p.log.forEach { Text(it, color = Muted, fontSize = 11.sp) }
                    Text("Salin log", color = Color.Black, fontSize = 12.sp,
                        modifier = Modifier.clip(CircleShape).background(Color.White).clickable { clipboard.setText(androidx.compose.ui.text.AnnotatedString((listOf("${p.name} · ${p.step} · ${p.error}") + p.log).joinToString("\n"))) }.padding(horizontal = 12.dp, vertical = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun AdminStatsTab() {
    var stats by remember { mutableStateOf<AdminStats?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    fun load() {
        loading = true; err = null
        scope.launch {
            runCatching { Net.api.adminStats().data }
                .onSuccess { stats = it; loading = false }
                .onFailure { err = it.friendly(); loading = false }
        }
    }
    LaunchedEffect(Unit) { load() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        if (loading) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally), color = Accent)
        else if (err != null) Text(err!!, color = Color(0xFFF0706A))
        else stats?.let { s ->
            Text("Kontrol penuh database & konten", color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("Seri", s.series.toString(), Modifier.weight(1f))
                StatCard("Chapter", s.chapters.toString(), Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("User", s.users.toString(), Modifier.weight(1f))
                StatCard("Komentar", s.comments.toString(), Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("Genre", s.genres.toString(), Modifier.weight(1f))
                StatCard("Views 7h", s.views_7d.toString(), Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("Diblokir", s.banned.toString(), Modifier.weight(1f))
                StatCard("Dibisukan", s.muted.toString(), Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            WsStatusCard()
            Spacer(Modifier.height(16.dp))
            TextButton({ load() }) { Icon(Ic.Refresh, null, tint = Accent); Spacer(Modifier.width(6.dp)); Text("Refresh", color = Accent) }
        }
    }
}

/** Status koneksi WebSocket dari sisi aplikasi ini (diperbarui tiap detik). */
@Composable
private fun WsStatusCard() {
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { tick = System.currentTimeMillis(); delay(1_000) } }
    val up = tick >= 0 && DmSocket.up
    val fmt = { ms: Long -> if (ms > 0) agoText(ms) else "-" }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(CardBg).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(if (up) Color(0xFF58C98A) else Color(0xFFF0706A)))
            Text("WebSocket: " + if (up) "Tersambung" else "Terputus", color = TextMain, fontSize = 15.sp, modifier = Modifier.padding(start = 8.dp))
        }
        Text("Tersambung: ${fmt(DmSocket.connectedAt)} · Event terakhir: ${fmt(DmSocket.lastEventAt)}", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        if (!up) Text("Gagal berturut-turut: ${DmSocket.fails}" + (DmSocket.lastError.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""), color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        if (!up) Text("Chat memakai polling cadangan. HTTP 404 = server mode serverless / proxy belum meneruskan WebSocket.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun StatCard(label: String, value: String, mod: Modifier) {
    Column(mod.clip(R6).background(CardBg).padding(14.dp)) {
        Text(label, color = Muted, fontSize = 12.sp)
        Text(value, color = TextMain, fontSize = 22.sp)
    }
}

@Composable
private fun AdminSeriesTab() {
    var q by remember { mutableStateOf("") }
    var page by remember { mutableIntStateOf(1) }
    var data by remember { mutableStateOf<AdminSeriesPage?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var editId by remember { mutableStateOf<Long?>(null) }
    fun load(p: Int = 1) {
        loading = true; err = null; page = p
        scope.launch {
            runCatching { Net.api.adminSeries(q = q.ifBlank { null }, page = p).data }
                .onSuccess { data = it; loading = false }
                .onFailure { err = it.friendly(); loading = false }
        }
    }
    LaunchedEffect(Unit) { load() }
    if (editId != null) {
        AdminSeriesEditScreen(editId!!, { editId = null; load(page) })
        return
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                q, { q = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Cari judul / ref…", color = Muted) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, unfocusedBorderColor = CardLine, focusedTextColor = Color.White, unfocusedTextColor = Color.White)
            )
            IconButton({ load(1) }) { Icon(Ic.Search, null, tint = Accent) }
        }
        if (loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent) }
        else if (err != null) Text(err!!, color = Color(0xFFF0706A), modifier = Modifier.padding(16.dp))
        else {
            val items = data?.items.orEmpty()
            Text("Total: ${data?.total ?: 0}", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp))
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                items(items, key = { it.id }) { s ->
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(R6).background(CardBg)
                            .clickable { editId = s.id }.padding(12.dp)
                    ) {
                        Text(s.title, color = TextMain, maxLines = 2)
                        Text("${s.provider} · ${s.status ?: "?"} · ${s.chapterN} ch", color = Muted, fontSize = 12.sp)
                        if (s.genres.isNotEmpty()) Text(s.genres.joinToString(", "), color = Accent, fontSize = 11.sp, maxLines = 1)
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton({ if (page > 1) load(page - 1) }, enabled = page > 1) { Text("Prev", color = Accent) }
                        Text("Hal $page", color = Muted)
                        TextButton({ if (data?.hasMore == true) load(page + 1) }, enabled = data?.hasMore == true) { Text("Next", color = Accent) }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminSeriesEditScreen(id: Long, onBack: () -> Unit) {
    var s by remember { mutableStateOf<AdminSeries?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var fixing by remember { mutableStateOf(false) }
    var fixLog by remember { mutableStateOf<String?>(null) }
    val broken = remember { mutableStateListOf<Long>() }
    var title by remember { mutableStateOf("") }
    var synopsis by remember { mutableStateOf("") }
    var author by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }
    var cover by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("") }
    var genres by remember { mutableStateOf("") }
    var year by remember { mutableStateOf("") }
    fun load() {
        loading = true
        scope.launch {
            runCatching { Net.api.adminSeriesDetail(id).data }
                .onSuccess {
                    s = it
                    title = it.title; synopsis = it.synopsis; author = it.author; artist = it.artist
                    cover = it.cover; status = it.status ?: ""; type = it.type ?: ""
                    genres = it.genres.joinToString(", "); year = it.year?.toString() ?: ""
                    loading = false
                }
                .onFailure { err = it.friendly(); loading = false }
        }
    }
    LaunchedEffect(id) { load() }
    fun save() {
        saving = true; msg = null
        scope.launch {
            val patch = AdminSeriesPatch(
                title = title.ifBlank { null },
                synopsis = synopsis,
                author = author,
                artist = artist,
                cover = cover.ifBlank { null },
                status = status.ifBlank { null },
                type = type.ifBlank { null },
                year = year.toIntOrNull(),
                genres = genres.split(",").map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { null }
            )
            runCatching { Net.api.adminUpdateSeries(id, patch).data }
                .onSuccess { s = it; msg = "Tersimpan"; saving = false }
                .onFailure { msg = it.friendly(); saving = false }
        }
    }
    fun fixAll() {
        val list = s?.chapters?.filter { !it.fixed } ?: return
        if (list.isEmpty()) { fixLog = "Semua chapter sudah tersimpan"; return }
        fixing = true; broken.clear()
        scope.launch {
            var ok = 0
            var done = 0
            val queue = java.util.concurrent.ConcurrentLinkedQueue(list)
            fixLog = "Memeriksa 0/${list.size}…"
            List(2) {
                launch {
                    while (true) {
                        val ch = queue.poll() ?: break
                        val r = runCatching { Net.slowApi.adminFixChapter(ch.id).data }.getOrNull()
                        if (r?.status == "ok") {
                            ok++
                            s = s?.let { cur -> cur.copy(chapters = cur.chapters.map { if (it.id == ch.id) it.copy(fixed = true) else it }) }
                        } else broken.add(ch.id)
                        done++
                        fixLog = "Memeriksa $done/${list.size} · tersimpan $ok · masih eror ${broken.size}"
                    }
                }
            }.forEach { it.join() }
            fixLog = "Selesai: $ok tersimpan ke DB & cache, ${broken.size} masih eror"
            fixing = false
        }
    }
    fun delete() {
        scope.launch {
            runCatching { Net.api.adminDeleteSeries(id) }
                .onSuccess { onBack() }
                .onFailure { msg = it.friendly() }
        }
    }
    Column(Modifier.fillMaxSize().background(Bg)) {
        Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Ic.Left, null, tint = TextMain) }
            Text("Edit Komik", color = TextMain, fontSize = 18.sp, modifier = Modifier.weight(1f))
            TextButton({ save() }, enabled = !saving) { Text(if (saving) "…" else "Simpan", color = Accent) }
        }
        HorizontalDivider(color = Line)
        if (loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent) }
        else if (err != null) Text(err!!, color = Color(0xFFF0706A), modifier = Modifier.padding(16.dp))
        else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (msg != null) Text(msg!!, color = if (msg == "Tersimpan") Color(0xFF58C98A) else Color(0xFFF0706A))
                Text("ID: ${s?.unifiedId} · DB #${s?.id}", color = Muted, fontSize = 12.sp)
                Field("Judul", title) { title = it }
                Field("Sinopsis", synopsis, single = false) { synopsis = it }
                Field("Author", author) { author = it }
                Field("Artist", artist) { artist = it }
                Field("Cover URL", cover) { cover = it }
                Field("Status (ongoing/completed/hiatus)", status) { status = it }
                Field("Type", type) { type = it }
                Field("Tahun", year) { year = it }
                Field("Genre (pisah koma)", genres) { genres = it }
                Spacer(Modifier.height(8.dp))
                Text("Chapter (${s?.chapters?.size ?: 0})", color = TextMain)
                TextButton({ fixAll() }, enabled = !fixing) {
                    if (fixing) CircularProgressIndicator(color = Accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    else Icon(Ic.Refresh, null, tint = Accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (fixing) "Memperbaiki…" else "Perbaiki chapter eror", color = Accent)
                }
                fixLog?.let { Text(it, color = Muted, fontSize = 12.sp) }
                s?.chapters?.take(30)?.forEach { ch ->
                    val mark = if (ch.fixed) "✓ " else if (ch.id in broken) "✗ " else "• "
                    Text("$mark${ch.numberText} ${ch.title}".trim(), color = if (ch.fixed) Color(0xFF58C98A) else if (ch.id in broken) Color(0xFFF0706A) else Muted, fontSize = 12.sp)
                }
                if ((s?.chapters?.size ?: 0) > 30) Text("… dan ${(s?.chapters?.size ?: 0) - 30} lainnya", color = Muted, fontSize = 11.sp)
                Spacer(Modifier.height(16.dp))
                TextButton({ delete() }) {
                    Icon(Ic.Trash, null, tint = Color(0xFFF0706A))
                    Spacer(Modifier.width(6.dp))
                    Text("Hapus seri dari DB", color = Color(0xFFF0706A))
                }
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String, single: Boolean = true, supporting: String? = null, isError: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange,
        label = { Text(label) },
        supportingText = supporting?.let { { Text(it) } },
        isError = isError,
        modifier = Modifier.fillMaxWidth(),
        singleLine = single,
        minLines = if (single) 1 else 3,
        maxLines = if (single) 1 else 8,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Accent, unfocusedBorderColor = CardLine,
            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
            focusedLabelColor = Accent, unfocusedLabelColor = Muted
        )
    )
}

private val UserFilters = listOf("" to "Semua", "banned" to "Diblokir", "muted" to "Dibisukan", "verified" to "Verified", "premium" to "Koyami Premium", "avatar" to "Berfoto", "owner" to "Owner")
private val RedText = Color(0xFFF0706A)
private val AmberText = Color(0xFFFFB86B)

/** Dialog konfirmasi aksi berbahaya. */
@Composable
private fun AdminConfirm(title: String, text: String, confirm: String, onOk: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel, containerColor = CardBg, shape = RoundedCornerShape(20.dp),
        title = { Text(title, color = TextMain) },
        text = { Text(text, color = Muted) },
        confirmButton = { TextButton(onOk) { Text(confirm, color = RedText) } },
        dismissButton = { TextButton(onCancel) { Text("Batal", color = Muted) } }
    )
}

/** Dialog alasan (+ pilihan lama bisu bila [durations] diisi). onSubmit(alasan, hari?) — hari null = permanen. */
@Composable
private fun AdminReasonDialog(title: String, confirm: String, durations: List<Pair<String, Int?>>?, onSubmit: (String, Int?) -> Unit, onCancel: () -> Unit) {
    var reason by remember { mutableStateOf("") }
    var pick by remember { mutableIntStateOf(0) }
    AlertDialog(
        onDismissRequest = onCancel, containerColor = CardBg, shape = RoundedCornerShape(20.dp),
        title = { Text(title, color = TextMain) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (durations != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    durations.forEachIndexed { i, d ->
                        AdminChip(d.first, pick == i, Modifier.weight(1f)) { pick = i }
                    }
                }
                Field("Alasan (opsional)", reason) { if (it.length <= 200) reason = it }
            }
        },
        confirmButton = { TextButton({ onSubmit(reason.trim(), durations?.getOrNull(pick)?.second) }) { Text(confirm, color = RedText) } },
        dismissButton = { TextButton(onCancel) { Text("Batal", color = Muted) } }
    )
}

@Composable
private fun AdminChip(label: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        label, color = if (on) Color.Black else Color.White, fontSize = 12.sp, maxLines = 1,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = modifier.clip(R6).then(if (on) Modifier.background(Accent) else Modifier.background(CardBg, R6))
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 7.dp)
    )
}

@Composable
private fun ActionRow(label: String, color: Color = Color.White, onClick: () -> Unit) {
    Text(label, color = color, fontSize = 14.sp,
        modifier = Modifier.fillMaxWidth().clip(R6).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp))
}

private sealed interface UserDialog {
    data class Ban(val u: AdminUser) : UserDialog
    data class Mute(val u: AdminUser) : UserDialog
    data class Photo(val u: AdminUser) : UserDialog
    data class Xp(val u: AdminUser) : UserDialog
    data class Coins(val u: AdminUser) : UserDialog
    data class Chat(val u: AdminUser) : UserDialog
    data class Comments(val u: AdminUser) : UserDialog
    data class Delete(val u: AdminUser) : UserDialog
    data class Logout(val u: AdminUser) : UserDialog
    data object LogoutAll : UserDialog
}

private fun commentTargetLabel(t: String): String = when {
    t.startsWith("c:") -> "Chapter · ${t.removePrefix("c:").substringAfterLast(':').take(24)}"
    t.startsWith("s:") -> "Komik · ${t.removePrefix("s:").substringAfterLast(':').take(24)}"
    else -> t.take(32)
}

/** Laporan dari user: komentar atau pesan chat, paling banyak dilaporkan di atas. Tiap baris: Abaikan (hapus laporannya) atau Hapus (hapus isinya). */
@Composable
private fun AdminReportsTab() {
    val openUser = LocalOpenUser.current
    var kind by remember { mutableStateOf("comment") }
    var items by remember { mutableStateOf<List<AdminReport>>(emptyList()) }
    var total by remember { mutableIntStateOf(0) }
    var page by remember { mutableIntStateOf(1) }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var err by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var delete by remember { mutableStateOf<AdminReport?>(null) }
    val scope = rememberCoroutineScope()
    fun load(p: Int = 1) {
        loading = true; err = null
        val k = kind
        scope.launch {
            runCatching { Net.api.adminReports(k, p).data }
                .onSuccess { r -> if (k == kind) { items = if (p == 1) r.items else items + r.items; total = r.total; hasMore = r.hasMore; page = p } }
                .onFailure { err = it.friendly() }
            loading = false
        }
    }
    LaunchedEffect(kind) { items = emptyList(); total = 0; hasMore = false; load() }
    fun gone(r: AdminReport, msg: String) { items = items.filterNot { it.id == r.id }; total = (total - 1).coerceAtLeast(0); info = msg }

    delete?.let { r ->
        AdminConfirm("Hapus ${if (r.kind == "chat") "pesan" else "komentar"}?", "Milik ${r.displayName}, dihapus permanen" + if (r.kind == "comment" && r.parentId == null) " beserta balasannya." else ".", "Hapus", {
            delete = null
            scope.launch {
                runCatching { if (r.kind == "chat") Net.api.deleteChat(r.id) else Net.api.adminDeleteComment(r.id) }
                    .onSuccess { gone(r, "Dihapus") }
                    .onFailure { info = it.friendly() }
            }
        }, { delete = null })
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AdminChip("Komentar", kind == "comment") { if (kind != "comment") kind = "comment" }
            AdminChip("Chat", kind == "chat") { if (kind != "chat") kind = "chat" }
            AdminChip("Profil", kind == "user") { if (kind != "user") kind = "user" }
            Spacer(Modifier.weight(1f))
            Text("$total dilaporkan", color = Muted, fontSize = 12.sp)
        }
        info?.let { Text(it, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) }
        err?.let { Text(it, color = RedText, fontSize = 13.sp, modifier = Modifier.padding(16.dp)) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp)) {
            items(items, key = { "${it.kind}-${it.id}" }) { r ->
                Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(r.userId, r.username, r.avatarV, 28.dp, Modifier.clickable { openUser(r.userId) })
                        Text(r.displayName.ifBlank { r.username }, color = TextMain, fontSize = 13.sp, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 10.dp))
                        Text("${r.reports} laporan", color = if (r.reports >= 3) RedText else Muted, fontSize = 12.sp)
                    }
                    if (r.body.isNotBlank()) Text(r.body, color = Color(0xFFD9D9D9), fontSize = 14.sp, lineHeight = 20.sp, maxLines = 6, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    r.sticker?.let { StickerImage(it, Modifier.padding(top = 6.dp).size(72.dp), px = 192) }
                    Text(listOfNotNull(if (r.parentId != null) "Balasan" else null, when (r.kind) { "comment" -> commentTargetLabel(r.target); "user" -> "Profil"; else -> "Global Chat" }, agoText(r.createdAt)).joinToString(" · "),
                        color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                    if (r.reasons.isNotEmpty()) Text("Alasan: " + r.reasons.joinToString { mapOf("spam" to "Spam", "harassment" to "Pelecehan", "inappropriate" to "Tidak pantas", "spoiler" to "Spoiler", "impersonation" to "Menyamar").getOrDefault(it, "Lainnya") }, color = RedText, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton({
                            scope.launch { runCatching { Net.api.adminDismissReport(r.kind, r.id) }.onSuccess { gone(r, "Laporan diabaikan") }.onFailure { info = it.friendly() } }
                        }) { Text("Abaikan", color = Muted, fontSize = 13.sp) }
                        if (r.kind == "user") TextButton({ openUser(r.userId) }) { Text("Lihat profil", color = TextMain, fontSize = 13.sp) }
                        else TextButton({ delete = r }) { Text("Hapus", color = RedText, fontSize = 13.sp) }
                    }
                    HorizontalDivider(color = Line)
                }
            }
            item("more") {
                Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), Alignment.Center) {
                    when {
                        loading -> CircularProgressIndicator(Modifier.size(22.dp), color = Accent, strokeWidth = 2.dp)
                        hasMore -> TextButton({ load(page + 1) }) { Text("Muat lagi", color = Accent) }
                        items.isEmpty() && err == null -> Text("Tidak ada laporan.", color = Muted, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

/** Semua komentar dari semua pengguna (terbaru dulu), dengan pencarian dan hapus per komentar. */
@Composable
private fun AdminCommentsTab() {
    val openUser = LocalOpenUser.current
    var q by remember { mutableStateOf("") }
    var items by remember { mutableStateOf<List<AdminComment>>(emptyList()) }
    var total by remember { mutableIntStateOf(0) }
    var page by remember { mutableIntStateOf(1) }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var infoBad by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf<AdminComment?>(null) }
    val scope = rememberCoroutineScope()
    fun load(p: Int = 1) {
        loading = true; err = null
        scope.launch {
            runCatching { Net.api.adminComments(q = q.trim().ifBlank { null }, page = p).data }
                .onSuccess { r -> items = if (p == 1) r.items else items + r.items; total = r.total; hasMore = r.hasMore; page = p }
                .onFailure { err = it.friendly() }
            loading = false
        }
    }
    LaunchedEffect(Unit) { load() }

    delete?.let { c ->
        AdminConfirm("Hapus komentar?", "Komentar ${c.displayName} dihapus permanen" + if (c.parentId == null) " beserta balasannya." else ".", "Hapus", {
            delete = null
            scope.launch {
                runCatching { Net.api.adminDeleteComment(c.id) }
                    .onSuccess { load(1); info = "Komentar dihapus"; infoBad = false }
                    .onFailure { info = it.friendly(); infoBad = true }
            }
        }, { delete = null })
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                q, { q = it }, modifier = Modifier.weight(1f),
                placeholder = { Text("Cari isi komentar / nama…", color = Muted) }, singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, unfocusedBorderColor = CardLine, focusedTextColor = Color.White, unfocusedTextColor = Color.White)
            )
            IconButton({ load(1) }) { Icon(Ic.Search, null, tint = Accent) }
        }
        info?.let { Text(it, color = if (infoBad) RedText else Color(0xFF58C98A), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) }
        err?.let { Text(it, color = RedText, modifier = Modifier.padding(16.dp)) }
        Text("Total: $total komentar", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp))
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            items(items, key = { it.id }) { c ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(R6).background(CardBg).padding(12.dp), verticalAlignment = Alignment.Top) {
                    Avatar(c.userId, c.username, c.avatarV, 38.dp, Modifier.clickable { openUser(c.userId) })
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(c.displayName.ifBlank { c.username }, color = TextMain, fontSize = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        if (c.body.isNotBlank()) Text(c.body, color = Color(0xFFD9D9D9), fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
                        c.sticker?.let { StickerImage(it, Modifier.padding(top = 4.dp).size(64.dp), px = 160) }
                        Text((if (c.parentId != null) "Balasan · " else "") + commentTargetLabel(c.target) + " · " + agoText(c.createdAt), color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                    IconButton({ delete = c }, Modifier.size(36.dp)) { Icon(Ic.Trash, "Hapus", tint = RedText) }
                }
            }
            item("more") {
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), Alignment.Center) {
                    when {
                        loading -> CircularProgressIndicator(Modifier.size(24.dp), color = Accent, strokeWidth = 2.dp)
                        hasMore -> TextButton({ load(page + 1) }) { Text("Muat lagi", color = Accent) }
                        items.isEmpty() && err == null -> Text("Belum ada komentar.", color = Muted, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminUsersTab() {
    val openUser = LocalOpenUser.current
    var q by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf("") }
    var page by remember { mutableIntStateOf(1) }
    var data by remember { mutableStateOf<AdminUsersPage?>(null) }
    var items by remember { mutableStateOf<List<AdminUser>>(emptyList()) }
    var err by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var infoBad by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var openId by remember { mutableStateOf<Long?>(null) }
    var dialog by remember { mutableStateOf<UserDialog?>(null) }
    val scope = rememberCoroutineScope()
    fun load(p: Int = 1) {
        loading = true; err = null; page = p
        scope.launch {
            runCatching { Net.api.adminUsers(q = q.ifBlank { null }, filter = filter.ifBlank { null }, sort = sort.ifBlank { null }, page = p).data }
                .onSuccess { data = it; items = it.items; loading = false }
                .onFailure { err = it.friendly(); loading = false }
        }
    }
    /** Jalankan satu aksi moderasi; hasilnya (user terbaru) menggantikan barisnya tanpa memuat ulang daftar. */
    fun act(done: String, call: suspend () -> AdminUser) {
        if (busy) return
        busy = true; info = null
        scope.launch {
            runCatching { call() }
                .onSuccess { n ->
                    items = items.map { if (it.id == n.id) n else it }; info = done; infoBad = false
                    if (n.id == Auth.user?.id) Auth.refreshUser(0) // mengubah akun sendiri: langsung berlaku
                }
                .onFailure { info = it.friendly(); infoBad = true }
            busy = false
        }
    }
    LaunchedEffect(filter, sort) { load() }

    dialog?.let { d ->
        val close = { dialog = null }
        when (d) {
            is UserDialog.Ban -> AdminReasonDialog("Blokir ${d.u.displayName}?", "Blokir", null, { r, _ ->
                close(); act("${d.u.displayName} diblokir") { Net.api.adminModerateUser(d.u.id, AdminUserPatch(banned = true, banReason = r.ifBlank { null })).data }
            }, close)
            is UserDialog.Mute -> AdminReasonDialog("Bisukan ${d.u.displayName}?", "Bisukan",
                listOf("1 hari" to 1, "7 hari" to 7, "30 hari" to 30, "Permanen" to null), { r, days ->
                close(); act("${d.u.displayName} dibisukan") { Net.api.adminModerateUser(d.u.id, AdminUserPatch(muted = true, muteDays = days, muteReason = r.ifBlank { null })).data }
            }, close)
            is UserDialog.Xp -> AdminXpDialog(d.u, { patch ->
                close(); act("Level/EXP ${d.u.displayName} diperbarui") { Net.api.adminSetXp(d.u.id, patch).data }
            }, close)
            is UserDialog.Coins -> AdminCoinDialog(d.u, { patch ->
                close(); act("Coins ${d.u.displayName} diperbarui") {
                    val balance = Net.api.adminSetCoins(d.u.id, patch).data.balance
                    if (d.u.id == Auth.user?.id) runCatching { Auth.update(Net.api.me().data) }
                    d.u.copy(coins = balance)
                }
            }, close)
            is UserDialog.Chat -> AdminConfirm("Hapus semua chat user?", "Semua pesan Global Chat ${d.u.displayName} dihapus.", "Hapus", {
                close(); act("Chat ${d.u.displayName} dihapus") { Net.api.adminDeleteUserChat(d.u.id); d.u }
            }, close)
            is UserDialog.Photo -> AdminConfirm("Hapus foto profil?", "Foto ${d.u.displayName} dihapus dan kembali ke inisial.", "Hapus", {
                close(); act("Foto ${d.u.displayName} dihapus") { Net.api.adminClearUserAvatar(d.u.id).data }
            }, close)
            is UserDialog.Comments -> AdminConfirm("Hapus semua komentar?", "Semua komentar dan balasan ${d.u.displayName} (${d.u.commentCount}) dihapus permanen.", "Hapus semua", {
                close(); act("Komentar ${d.u.displayName} dihapus") { Net.api.adminDeleteUserComments(d.u.id); d.u.copy(commentCount = 0) }
            }, close)
            is UserDialog.Logout -> AdminConfirm("Paksa keluar?", "${d.u.displayName} akan keluar dari semua perangkat dan harus masuk lagi.", "Keluarkan", {
                close()
                if (!busy) {
                    busy = true; info = null
                    scope.launch {
                        runCatching { Net.api.adminLogoutUser(d.u.id) }
                            .onSuccess { info = "${d.u.displayName} dikeluarkan dari semua perangkat"; infoBad = false }
                            .onFailure { info = it.friendly(); infoBad = true }
                        busy = false
                    }
                }
            }, close)
            is UserDialog.LogoutAll -> AdminConfirm("Keluarkan semua pengguna?", "Semua akun (kecuali akun admin yang sedang dipakai) keluar dari semua perangkat dan harus masuk lagi.", "Keluarkan semua", {
                close()
                if (!busy) {
                    busy = true; info = null
                    scope.launch {
                        runCatching { Net.api.adminLogoutAll().data }
                            .onSuccess { info = "${it.revoked} akun dikeluarkan dari semua perangkat"; infoBad = false }
                            .onFailure { info = it.friendly(); infoBad = true }
                        busy = false
                    }
                }
            }, close)
            is UserDialog.Delete -> AdminConfirm("Hapus akun?", "Akun ${d.u.displayName} beserta komentar, XP, dan datanya dihapus permanen. Tidak bisa dibatalkan.", "Hapus akun", {
                close()
                busy = true
                scope.launch {
                    runCatching { Net.api.adminDeleteUser(d.u.id) }
                        .onSuccess { items = items.filter { it.id != d.u.id }; info = "Akun ${d.u.displayName} dihapus"; infoBad = false; openId = null }
                        .onFailure { info = it.friendly(); infoBad = true }
                    busy = false
                }
            }, close)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                q, { q = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Cari nama / email…", color = Muted) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, unfocusedBorderColor = CardLine, focusedTextColor = Color.White, unfocusedTextColor = Color.White)
            )
            IconButton({ load(1) }) { Icon(Ic.Search, null, tint = Accent) }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            UserFilters.forEach { (key, label) -> AdminChip(label, filter == key) { filter = key } }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Urutkan:", color = Muted, fontSize = 12.sp)
            AdminChip("Terbaru", sort == "") { sort = "" }
            AdminChip("EXP tertinggi", sort == "xp") { sort = "xp" }
        }
        TextButton({ dialog = UserDialog.LogoutAll }, enabled = !busy, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Keluarkan semua pengguna (logout semua sesi)", color = AmberText, fontSize = 13.sp) }
        info?.let { Text(it, color = if (infoBad) RedText else Color(0xFF58C98A), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) }
        if (loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent) }
        else if (err != null) Text(err!!, color = RedText, modifier = Modifier.padding(16.dp))
        else {
            Text("Total: ${data?.total ?: 0}", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp))
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                items(items, key = { it.id }) { u ->
                    val open = openId == u.id
                    val mutedNow = u.mutedUntil > System.currentTimeMillis()
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(R6).border(1.dp, if (u.banned) RedText.copy(alpha = 0.6f) else Color.Transparent, R6).background(CardBg)) {
                        Row(Modifier.fillMaxWidth().clickable { openId = if (open) null else u.id }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(u.id, u.username, u.avatarV, 44.dp)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(u.displayName.ifBlank { u.username }, color = TextMain, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                    StatusBadges(u.verified, u.isOwner, u.premium, size = 14.dp)
                                }
                                Text("Lv ${u.level} · XP ${u.xp} · ${u.coins} Coins · ${u.commentCount} komentar", color = Muted, fontSize = 12.sp)
                                if (u.email != null) Text(u.email, color = Muted, fontSize = 11.sp)
                                if (u.banned) Text("Diblokir" + if (u.banReason.isNotBlank()) ": ${u.banReason}" else "", color = RedText, fontSize = 12.sp)
                                if (mutedNow) Text("Dibisukan ${muteUntilText(u.mutedUntil)}" + if (u.muteReason.isNotBlank()) " · ${u.muteReason}" else "", color = AmberText, fontSize = 12.sp)
                            }
                        }
                        if (open) {
                            HorizontalDivider(color = Line)
                            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Centang verified", color = TextMain, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                    Switch(u.verified, { v -> act(if (v) "Verified diberikan" else "Verified dicabut") { Net.api.adminModerateUser(u.id, AdminUserPatch(verified = v)).data } },
                                        enabled = !busy && !u.isOwner, colors = SwitchDefaults.colors(checkedTrackColor = Accent))
                                }
                                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Koyami Premium", color = TextMain, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                    Switch(u.premium, { v -> act(if (v) "Koyami Premium diberikan" else "Koyami Premium dicabut") { Net.api.adminModerateUser(u.id, AdminUserPatch(premium = v)).data } },
                                        enabled = !busy, colors = SwitchDefaults.colors(checkedTrackColor = Accent))
                                }
                                ActionRow("Lihat profil") { openUser(u.id) }
                                ActionRow("Atur level / EXP (Lv ${u.level} · ${u.xp} XP)", Accent) { dialog = UserDialog.Xp(u) }
                                ActionRow("Atur Coins (${u.coins})", Accent) { dialog = UserDialog.Coins(u) }
                                if (u.hasAvatar) ActionRow("Hapus foto profil") { dialog = UserDialog.Photo(u) }
                                if (u.displayName.isNotBlank()) ActionRow("Reset nama tampilan") { act("Nama ${u.displayName} direset") { Net.api.adminModerateUser(u.id, AdminUserPatch(clearName = true)).data } }
                                if (u.bio.isNotBlank()) ActionRow("Hapus bio") { act("Bio ${u.displayName} dihapus") { Net.api.adminModerateUser(u.id, AdminUserPatch(clearBio = true)).data } }
                                if (!u.isOwner) {
                                    if (mutedNow) ActionRow("Buka bisu", AmberText) { act("${u.displayName} boleh berkomentar lagi") { Net.api.adminModerateUser(u.id, AdminUserPatch(muted = false)).data } }
                                    else ActionRow("Bisukan (tidak bisa komentar)", AmberText) { dialog = UserDialog.Mute(u) }
                                    if (u.banned) ActionRow("Buka blokir", Color(0xFF58C98A)) { act("Blokir ${u.displayName} dibuka") { Net.api.adminModerateUser(u.id, AdminUserPatch(banned = false)).data } }
                                    else ActionRow("Blokir akun", RedText) { dialog = UserDialog.Ban(u) }
                                    ActionRow("Hapus semua pesan chat", RedText) { dialog = UserDialog.Chat(u) }
                                    if (u.commentCount > 0) ActionRow("Hapus semua komentar", RedText) { dialog = UserDialog.Comments(u) }
                                    ActionRow("Paksa keluar dari semua perangkat", AmberText) { dialog = UserDialog.Logout(u) }
                                    ActionRow("Hapus akun permanen", RedText) { dialog = UserDialog.Delete(u) }
                                }
                                Text("Bergabung: ${u.createdAt?.take(10) ?: "-"} · ID ${u.id}", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(vertical = 6.dp))
                            }
                        }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton({ if (page > 1) load(page - 1) }, enabled = page > 1) { Text("Prev", color = Accent) }
                        Text("Hal $page", color = Muted)
                        TextButton({ if (data?.hasMore == true) load(page + 1) }, enabled = data?.hasMore == true) { Text("Next", color = Accent) }
                    }
                }
            }
        }
    }
}

private const val INFO_TITLE_MAX = 120
private const val INFO_BODY_MAX = 1500

/** Lama berlaku informasi: label -> jumlah hari (0 = tanpa batas). */
private val InfoLifetimes = listOf("Selamanya" to 0, "1 hari" to 1, "7 hari" to 7, "30 hari" to 30)

private fun isoUtc(ms: Long): String =
    java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(ms))

@Composable
private fun LifetimeChips(days: Int, onPick: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Berlaku", color = Muted, fontSize = 12.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InfoLifetimes.forEach { (label, d) ->
                val on = days == d
                Text(label, color = if (on) OnAccent else Color.White, fontSize = 13.sp,
                    modifier = Modifier.clip(R6).background(if (on) Accent else Color.Transparent).border(1.dp, if (on) Accent else Color.Transparent, R6)
                        .clickable { onPick(d) }.padding(horizontal = 14.dp, vertical = 7.dp))
            }
        }
    }
}

@Composable
private fun PublishButton(enabled: Boolean, sending: Boolean, done: Boolean, label: String, onClick: () -> Unit) {
    Button(
        onClick, Modifier.fillMaxWidth().height(46.dp), enabled = enabled, shape = R6,
        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent, disabledContainerColor = CardLine, disabledContentColor = Muted)
    ) {
        if (sending) CircularProgressIndicator(Modifier.size(18.dp), OnAccent, strokeWidth = 2.dp)
        else Text(if (done) "Terkirim ✓" else label)
    }
}

/** Satu baris di daftar aktif (Informasi): judul, cuplikan isi, meta, tombol hapus. */
@Composable
private fun AdminNoticeRow(n: Notice, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(R6).background(CardBg).padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(plainText(n.title), color = TextMain, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (n.body.isNotBlank()) Text(plainText(n.body), color = Muted, fontSize = 12.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            val meta = (if (n.createdAt > 0) "Terbit ${dateText(n.createdAt)}" else "Terbit") + "  ·  " + (n.expiresAt?.let { "Berakhir ${dateText(it)}" } ?: "Tanpa batas waktu")
            Text(meta, color = Muted, fontSize = 11.sp)
        }
        IconButton(onDelete) { Icon(Ic.Trash, "Hapus", tint = RedText) }
    }
}

private val HttpRx = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE)

/** Tab Informasi: pengumuman biasa (Notifikasi › Informasi). */
@Composable
private fun AdminAnnounceTab() {
    var list by remember { mutableStateOf<List<Notice>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var days by remember { mutableIntStateOf(0) }
    var sending by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf<Notice?>(null) }
    val scope = rememberCoroutineScope()
    fun load() {
        scope.launch {
            runCatching { Net.api.adminAnnouncements().data }
                .onSuccess { list = it; err = null }
                .onFailure { err = it.friendly() }
        }
    }
    LaunchedEffect(Unit) { load() }
    LaunchedEffect(done) { if (done) { kotlinx.coroutines.delay(2500); done = false } }

    val urlBad = url.isNotBlank() && !HttpRx.matches(url.trim())
    val valid = title.isNotBlank() && !urlBad && !sending

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(Modifier.fillMaxWidth().clip(R6).background(CardBg).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Informasi baru", color = TextMain, fontSize = 16.sp)
                Text("Muncul di Notifikasi › Informasi untuk semua akun, dengan pil merah bagi yang belum membaca. Tidak tampil di Home.", color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
            }
            Field("Judul", title, supporting = "${title.length}/$INFO_TITLE_MAX") { title = it.take(INFO_TITLE_MAX) }
            Field("Isi (opsional)", body, single = false, supporting = "${body.length}/$INFO_BODY_MAX · **tebal** didukung") { body = it.take(INFO_BODY_MAX) }
            Field("Tautan (opsional)", url, supporting = if (urlBad) "Harus diawali http:// atau https://" else null, isError = urlBad) { url = it }
            LifetimeChips(days) { days = it }
            if (title.isNotBlank()) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Pratinjau", color = Muted, fontSize = 12.sp)
                Column(Modifier.fillMaxWidth().clip(R6).background(Bg)) {
                    NoticeRow(Notice(title = title.trim(), body = body.trim(), url = url.trim().ifBlank { null }), unread = true)
                }
            }
            PublishButton(valid, sending, done, "Terbitkan") {
                sending = true; err = null
                scope.launch {
                    val exp = if (days > 0) isoUtc(System.currentTimeMillis() + days * 86_400_000L) else null
                    runCatching { Net.api.adminCreateAnnouncement(AdminAnnounceReq(title.trim(), body.trim().ifBlank { null }, url.trim().ifBlank { null }, exp)).data }
                        .onSuccess { title = ""; body = ""; url = ""; days = 0; done = true; load() }
                        .onFailure { err = it.friendly() }
                    sending = false
                }
            }
            if (err != null) Text(err!!, color = RedText, fontSize = 13.sp)
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Aktif${list?.let { " (${it.size})" }.orEmpty()}", color = TextMain, fontSize = 15.sp)
            val items = list
            when {
                items == null && err == null -> Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), Accent, strokeWidth = 2.dp) }
                items.isNullOrEmpty() -> Text("Belum ada informasi aktif.", color = Muted, fontSize = 13.sp)
                else -> items.forEach { n -> AdminNoticeRow(n) { delete = n } }
            }
        }
    }
    delete?.let { n ->
        AdminConfirm("Hapus informasi?", "\"${plainText(n.title)}\" akan hilang dari tab Informasi semua akun.", "Hapus", {
            delete = null
            scope.launch { if (n.id > 0) runCatching { Net.api.adminDeleteAnnouncement(n.id) }.onSuccess { load() }.onFailure { err = it.friendly() } }
        }, { delete = null })
    }
}

/** Tab Popup: pesan di tengah layar saat aplikasi dibuka (berita, event, info). Gambar & tombol opsional. */
@Composable
private fun AdminPopupTab() {
    var list by remember { mutableStateOf<List<AppPopup>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var image by remember { mutableStateOf("") }
    var btnText by remember { mutableStateOf("") }
    var btnUrl by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf(false) }
    var days by remember { mutableIntStateOf(0) }
    var sending by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf<AppPopup?>(null) }
    var preview by remember { mutableStateOf<AppPopup?>(null) }
    val scope = rememberCoroutineScope()
    fun load() {
        scope.launch {
            runCatching { Net.api.adminPopups().data }
                .onSuccess { list = it; err = null }
                .onFailure { err = it.friendly() }
        }
    }
    LaunchedEffect(Unit) { load() }
    LaunchedEffect(done) { if (done) { kotlinx.coroutines.delay(2500); done = false } }

    val imageBad = image.isNotBlank() && !HttpRx.matches(image.trim())
    val urlBad = btnUrl.isNotBlank() && !HttpRx.matches(btnUrl.trim())
    val valid = title.isNotBlank() && !imageBad && !urlBad && !sending

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(Modifier.fillMaxWidth().clip(R6).background(CardBg).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Popup baru", color = TextMain, fontSize = 16.sp)
                Text("Muncul di tengah layar saat aplikasi dibuka, untuk semua pengguna. Cocok untuk berita, event, atau fitur baru.", color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
            }
            Field("Judul", title, supporting = "${title.length}/$INFO_TITLE_MAX") { title = it.take(INFO_TITLE_MAX) }
            Field("Isi (opsional)", body, single = false, supporting = "${body.length}/$INFO_BODY_MAX · **tebal** didukung") { body = it.take(INFO_BODY_MAX) }
            Field("Tautan gambar (opsional)", image, supporting = if (imageBad) "Harus diawali http:// atau https://" else "Gambar lebar 16:9 paling rapi", isError = imageBad) { image = it }
            Field("Teks tombol (opsional)", btnText, supporting = "Kosong = \"Tutup\" (atau \"Buka\" bila ada tautan)") { btnText = it.take(30) }
            Field("Tautan tombol (opsional)", btnUrl, supporting = if (urlBad) "Harus diawali http:// atau https://" else null, isError = urlBad) { btnUrl = it }
            LifetimeChips(days) { days = it }
            Row(Modifier.fillMaxWidth().clip(R6).clickable { repeat = !repeat }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Tampil setiap aplikasi dibuka", color = TextMain, fontSize = 14.sp)
                    Text(if (repeat) "Muncul lagi di tiap pembukaan, sampai kedaluwarsa atau dihapus." else "Hanya sekali per perangkat, setelah ditutup tidak muncul lagi.", color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
                }
                Switch(repeat, { repeat = it }, colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = OnAccent))
            }
            if (title.isNotBlank()) TextButton({
                preview = AppPopup(title = title.trim(), body = body.trim(), imageUrl = image.trim().ifBlank { null }, buttonText = btnText.trim().ifBlank { null }, buttonUrl = btnUrl.trim().ifBlank { null })
            }) { Text("Pratinjau popup", color = TextMain) }
            PublishButton(valid, sending, done, "Terbitkan") {
                sending = true; err = null
                scope.launch {
                    val exp = if (days > 0) isoUtc(System.currentTimeMillis() + days * 86_400_000L) else null
                    val req = AdminPopupReq(
                        title.trim(), body.trim().ifBlank { null }, image.trim().ifBlank { null }, btnText.trim().ifBlank { null },
                        btnUrl.trim().ifBlank { null }, repeat, exp
                    )
                    runCatching { Net.api.adminCreatePopup(req).data }
                        .onSuccess { title = ""; body = ""; image = ""; btnText = ""; btnUrl = ""; repeat = false; days = 0; done = true; load() }
                        .onFailure { err = it.friendly() }
                    sending = false
                }
            }
            if (err != null) Text(err!!, color = RedText, fontSize = 13.sp)
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Aktif${list?.let { " (${it.size})" }.orEmpty()}", color = TextMain, fontSize = 15.sp)
            val items = list
            when {
                items == null && err == null -> Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), Accent, strokeWidth = 2.dp) }
                items.isNullOrEmpty() -> Text("Belum ada popup aktif.", color = Muted, fontSize = 13.sp)
                else -> items.forEach { p ->
                    Row(Modifier.fillMaxWidth().clip(R6).background(CardBg).clickable { preview = p }.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(plainText(p.title), color = TextMain, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            if (p.body.isNotBlank()) Text(plainText(p.body), color = Muted, fontSize = 12.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            val meta = (if (p.repeat) "Tiap dibuka" else "Sekali saja") + "  ·  " + (p.expiresAt?.let { "Berakhir ${dateText(it)}" } ?: "Tanpa batas waktu")
                            Text(meta, color = Muted, fontSize = 11.sp)
                        }
                        IconButton({ delete = p }) { Icon(Ic.Trash, "Hapus", tint = RedText) }
                    }
                }
            }
        }
    }
    preview?.let { p -> AdminPopupPreview(p) { preview = null } }
    delete?.let { p ->
        AdminConfirm("Hapus popup?", "\"${plainText(p.title)}\" tidak akan muncul lagi di aplikasi.", "Hapus", {
            delete = null
            scope.launch { if (p.id > 0) runCatching { Net.api.adminDeletePopup(p.id) }.onSuccess { load() }.onFailure { err = it.friendly() } }
        }, { delete = null })
    }
}

/** Pratinjau popup di dalam panel admin; tombolnya hanya menutup (tidak membuka tautan, tidak menandai "sudah dilihat"). */
@Composable
private fun AdminPopupPreview(p: AppPopup, onClose: () -> Unit) {
    KoPopup(
        p.title, onClose, p.body.takeIf { it.isNotBlank() }?.let { plainText(it) }, confirm = p.buttonText?.takeIf { it.isNotBlank() } ?: "Tutup", dismiss = null,
        header = p.imageUrl?.let { u -> { AsyncImage(u, null, Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop) } }
    )
}

/** Tab Push: hidup/mati notifikasi, kirim notifikasi manual ke semua perangkat, dan riwayat. */
@Composable
private fun AdminPushTab() {
    var data by remember { mutableStateOf<AdminPush?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var seriesId by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { runCatching { Net.api.adminPush().data }.onSuccess { data = it; err = null }.onFailure { err = it.friendly() } }
    LaunchedEffect(done) { if (done) { kotlinx.coroutines.delay(2500); done = false } }
    fun save(p: AdminPushPatch) {
        scope.launch { runCatching { Net.api.adminPushSave(p).data }.onSuccess { data = it; err = null }.onFailure { err = it.friendly() } }
    }
    val d = data
    val idBad = seriesId.isNotBlank() && !Regex("^[A-Za-z]+:\\S+$").matches(seriesId.trim())
    val ready = d != null && d.configured && d.settings.enabled
    val valid = title.isNotBlank() && !idBad && !sending && ready

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(Modifier.fillMaxWidth().clip(R6).background(CardBg).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Pengaturan", color = TextMain, fontSize = 16.sp)
            if (d == null) {
                if (err == null) Box(Modifier.fillMaxWidth().padding(8.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), Accent, strokeWidth = 2.dp) }
            } else {
                if (!d.configured) Text("FIREBASE_SERVICE_ACCOUNT belum diisi di server, jadi push belum aktif.", color = AmberText, fontSize = 12.sp, lineHeight = 17.sp)
                PushSwitch("Push aktif", "Saklar utama. Mati = tidak ada notifikasi push sama sekali.", d.settings.enabled) { save(AdminPushPatch(enabled = it)) }
                PushSwitch("Notifikasi chapter baru", "Kirim ke pembaca yang mem-bookmark komiknya.", d.settings.newChapter, d.settings.enabled) { save(AdminPushPatch(newChapter = it)) }
            }
        }

        Column(Modifier.fillMaxWidth().clip(R6).background(CardBg).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Kirim notifikasi", color = TextMain, fontSize = 16.sp)
                Text("Dikirim ke semua perangkat yang memasang aplikasi. Tautan komik (opsional) membuka halaman komik itu saat diketuk.", color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
            }
            Field("Judul", title, supporting = "${title.length}/65") { title = it.take(65) }
            Field("Isi (opsional)", body, single = false, supporting = "${body.length}/240") { body = it.take(240) }
            Field("ID komik (opsional)", seriesId, supporting = if (idBad) "Format: provider:id, mis. lumos:solo-leveling" else null, isError = idBad) { seriesId = it }
            PublishButton(valid, sending, done, "Kirim ke semua") { confirm = true }
            if (err != null) Text(err!!, color = RedText, fontSize = 13.sp)
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Riwayat", color = TextMain, fontSize = 15.sp)
            val log = d?.log.orEmpty()
            if (log.isEmpty()) Text("Belum ada pengiriman manual atau kegagalan.", color = Muted, fontSize = 13.sp)
            log.forEach { l ->
                Column(Modifier.fillMaxWidth().clip(R6).background(CardBg).padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(l.title, color = TextMain, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    if (l.body.isNotBlank()) Text(l.body, color = Muted, fontSize = 12.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    val st = if (l.ok) "Terkirim" else "Gagal: ${l.error.orEmpty()}"
                    Text("${if (l.kind == "broadcast") "Manual" else "Chapter baru"} · $st · ${agoText(l.createdAt)}", color = if (l.ok) Muted else RedText, fontSize = 11.sp)
                }
            }
        }
    }
    if (confirm) AdminConfirm("Kirim ke semua perangkat?", "\"${title.trim()}\" akan langsung muncul sebagai notifikasi di semua pengguna. Tidak bisa ditarik kembali.", "Kirim", {
        confirm = false; sending = true; err = null
        scope.launch {
            runCatching { Net.api.adminPushSend(AdminPushSend(title.trim(), body.trim().ifBlank { null }, seriesId.trim().ifBlank { null })).data }
                .onSuccess { title = ""; body = ""; seriesId = ""; done = true; data = data?.copy(log = it.log) }
                .onFailure { err = it.friendly() }
            sending = false
        }
    }, { confirm = false })
}

@Composable
private fun PushSwitch(label: String, hint: String, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, color = TextMain, fontSize = 14.sp)
            Text(hint, color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Switch(on, onChange, enabled = enabled, colors = SwitchDefaults.colors(checkedThumbColor = OnAccent, checkedTrackColor = Accent, uncheckedThumbColor = Color.White, uncheckedTrackColor = CardLine))
    }
}


// ---------------------------------------------------------------- database

private val DbLocale = java.util.Locale("id", "ID")
private fun dbBytes(n: Long): String = when {
    n >= 1_000_000_000L -> "%.2f GB".format(DbLocale, n / 1_000_000_000.0)
    n >= 1_000_000L -> "%.1f MB".format(DbLocale, n / 1_000_000.0)
    n >= 1_000L -> "%d KB".format(DbLocale, n / 1_000)
    else -> "$n B"
}
private fun dbCount(n: Long): String = java.text.NumberFormat.getIntegerInstance(DbLocale).format(n)
private fun dbPct(f: Double): String = "%.1f%%".format(DbLocale, f * 100)
private fun dbLevelColor(level: String): Color = when (level) {
    "notice" -> Color(0xFFE8C972); "warning" -> AmberText; "high" -> Color(0xFFFF8A5B); "critical" -> RedText; else -> Color(0xFF6BD08A)
}
private fun dbLevelLabel(level: String): String = when (level) {
    "notice" -> "Perhatian"; "warning" -> "Waspada"; "high" -> "Tinggi"; "critical" -> "Kritis"; else -> "Aman"
}
private fun isoMs(s: String?): Long? = s?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }

@Composable
private fun UsageBar(fraction: Float, color: Color, modifier: Modifier = Modifier, height: androidx.compose.ui.unit.Dp = 8.dp) {
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(50)).background(Color(0x1FFFFFFF))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).clip(RoundedCornerShape(50)).background(color))
    }
}

@Composable
private fun DbCard(title: String, hint: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(R6).background(CardBg).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = TextMain, fontSize = 16.sp)
            if (hint != null) Text(hint, color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
        }
        content()
    }
}

@Composable
private fun DbLine(label: String, value: String, valueColor: Color = Color.White) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(value, color = valueColor, fontSize = 13.sp)
    }
}

/** Tab Database: ukuran database, pemakaian terhadap batas, rincian data/index/lampiran, ukuran per tabel, foto profil, dan backup. Hanya lihat. */
@Composable
private fun AdminDatabaseTab() {
    var data by remember { mutableStateOf<AdminStorage?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var samples by remember { mutableStateOf<List<Pair<Long, Long>>>(emptyList()) }
    var busy by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var confirm by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun load() {
        loading = true; err = null
        scope.launch {
            runCatching { Net.api.adminStorage().data }
                .onSuccess { data = it; loading = false }
                .onFailure { err = it.friendly(); loading = false }
            // Tren ukuran: sample per jam yang dicatat server (tidak ada di mode serverless). Gagal = grafik kosong, bukan error halaman.
            runCatching { Net.api.adminStorageEvents(48, "sample").data }.onSuccess { ev ->
                samples = ev.mapNotNull { e -> val t = isoMs(e.createdAt); val b = e.dbBytes; if (t != null && b != null) t to b else null }.sortedBy { it.first }
            }
        }
    }
    /** kind: "auto" | "aggressive" (pembersihan) | "backup". Pakai klien lambat: pembersihan + VACUUM bisa makan puluhan detik. */
    fun runAction(kind: String) {
        busy = kind; info = null
        scope.launch {
            runCatching {
                if (kind == "backup") Net.slowApi.adminStorageBackup().data.let { "Backup dibuat: ${it.name} (${dbBytes(it.bytes)})" }
                else Net.slowApi.adminStorageMaintain(StorageMaintainReq(kind)).data.let { r ->
                    val before = r.beforeBytes; val after = r.afterBytes
                    when {
                        r.skipped -> "Dilewati: pembersihan lain sedang berjalan, atau pemantauan dimatikan di server."
                        before != null && after != null && before > after -> "Selesai: ${dbBytes(before)} → ${dbBytes(after)} (hemat ${dbBytes(before - after)})"
                        after != null -> "Selesai: tidak ada yang bisa dibersihkan, ukuran ${dbBytes(after)}."
                        else -> "Selesai."
                    }
                }
            }.onSuccess { info = true to it; load() }.onFailure { info = false to it.friendly() }
            busy = null
        }
    }
    LaunchedEffect(Unit) { load() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (loading && data == null) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally), color = Accent)
        if (err != null) Text(err!!, color = RedText, fontSize = 13.sp)
        data?.let { d ->
            val used = d.usedBytes
            val limit = d.limitBytes
            val color = dbLevelColor(d.level)

            DbCard("Penggunaan database", "Ukuran seluruh database PostgreSQL dibanding batas paket hosting.") {
                if (used == null) {
                    Text("Ukuran belum bisa dibaca dari server.", color = AmberText, fontSize = 13.sp)
                } else {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(dbBytes(used), color = TextMain, fontSize = 28.sp)
                        Text("dari ${dbBytes(limit)}", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp, bottom = 5.dp))
                    }
                    val frac = if (limit > 0) used.toDouble() / limit else 0.0
                    UsageBar(frac.toFloat(), color, height = 10.dp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${dbPct(d.usedPercent?.div(100) ?: frac)} terpakai", color = TextMain, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text(dbLevelLabel(d.level), color = Color(0xFF000000), fontSize = 11.sp,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(color).padding(horizontal = 10.dp, vertical = 3.dp))
                    }
                    DbLine("Sisa ruang", dbBytes((limit - used).coerceAtLeast(0)))
                    DbLine("Batas level", "Perhatian ${(d.thresholds.notice * 100).toInt()}% · Waspada ${(d.thresholds.warning * 100).toInt()}% · Tinggi ${(d.thresholds.high * 100).toInt()}% · Kritis ${(d.thresholds.critical * 100).toInt()}%")
                    val f = d.forecast
                    when {
                        f == null -> {}
                        f.hoursToCritical != null -> DbLine("Pertumbuhan", "+${dbBytes(f.bytesPerHour.toLong())}/jam · kritis ±${maxOf(1L, Math.round(f.hoursToCritical))} jam", AmberText)
                        else -> DbLine("Pertumbuhan", "Stabil (24 jam terakhir)")
                    }
                    isoMs(d.checkedAt)?.let { DbLine("Diperiksa", agoText(it)) }
                    if (!d.enabled) Text("Pemantauan & pembersihan otomatis dimatikan di server.", color = AmberText, fontSize = 12.sp)
                }
            }

            DbCard("Tren ukuran", "Dicatat server tiap jam (sampai 48 sample terakhir).") {
                if (samples.size < 2) Text("Belum cukup data. Grafik muncul setelah server mencatat minimal 2 sample (tiap jam; tidak ada di mode serverless).", color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
                else {
                    DbSizeChart(samples)
                    val lo = samples.minOf { it.second }; val hi = samples.maxOf { it.second }
                    Row(Modifier.fillMaxWidth()) {
                        Text(agoText(samples.first().first), color = Muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        Text("sekarang", color = Muted, fontSize = 11.sp)
                    }
                    DbLine("Terendah", dbBytes(lo))
                    DbLine("Tertinggi", dbBytes(hi))
                    val delta = samples.last().second - samples.first().second
                    DbLine("Perubahan", (if (delta >= 0) "+" else "−") + dbBytes(Math.abs(delta)), if (delta > 0) AmberText else Color(0xFF6BD08A))
                }
            }

            val tables = d.tables
            if (used != null && tables.isNotEmpty()) {
                val heap = tables.sumOf { it.heapBytes }; val idx = tables.sumOf { it.indexBytes }; val toast = tables.sumOf { it.toastBytes }
                val other = (used - heap - idx - toast).coerceAtLeast(0)
                DbCard("Rincian ukuran", "Data = isi baris, Index = pencarian cepat, Lampiran = kolom besar (mis. foto). Lainnya = sistem, log, dan tabel kecil.") {
                    listOf(
                        Triple("Data tabel", heap, Color(0xFF7CB7FF)), Triple("Index", idx, Color(0xFFC4B0FF)),
                        Triple("Lampiran (TOAST)", toast, Color(0xFFE8C972)), Triple("Lainnya", other, Color(0xFF848484))
                    ).forEach { (label, size, c) ->
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(Modifier.fillMaxWidth()) {
                                Text(label, color = TextMain, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                Text("${dbBytes(size)} · ${dbPct(if (used > 0) size.toDouble() / used else 0.0)}", color = Muted, fontSize = 12.sp)
                            }
                            UsageBar(if (used > 0) size.toFloat() / used else 0f, c, height = 5.dp)
                        }
                    }
                }
            }

            d.blobs?.let { b ->
                DbCard("Foto profil", "Disimpan langsung di database (kolom avatar).") {
                    DbLine("Jumlah foto", dbCount(b.avatars.count.toLong()))
                    DbLine("Total ukuran", dbBytes(b.avatars.bytes))
                    if (b.avatars.count > 0) DbLine("Rata-rata per foto", dbBytes(b.avatars.bytes / b.avatars.count))
                }
            }

            DbCard("Ukuran per tabel (${tables.size})", "Diurutkan dari yang terbesar. Jumlah baris adalah perkiraan PostgreSQL.") {
                if (tables.isEmpty()) Text("Belum ada data tabel.", color = Muted, fontSize = 13.sp)
                val top = tables.firstOrNull()?.totalBytes?.coerceAtLeast(1) ?: 1
                tables.forEachIndexed { i, t ->
                    if (i > 0) HorizontalDivider(color = Line)
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(t.name, color = TextMain, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(dbBytes(t.totalBytes), color = TextMain, fontSize = 14.sp)
                        }
                        UsageBar(t.totalBytes.toFloat() / top, Accent, height = 4.dp)
                        Text("≈${dbCount(t.rows)} baris · data ${dbBytes(t.heapBytes)} · index ${dbBytes(t.indexBytes)} · lampiran ${dbBytes(t.toastBytes)}", color = Muted, fontSize = 11.sp, lineHeight = 15.sp)
                        if (t.deadRows > 0) Text("${dbCount(t.deadRows)} baris mati (menunggu dibersihkan)", color = if (t.deadRows > t.rows && t.deadRows > 1000) AmberText else Muted, fontSize = 11.sp)
                    }
                }
            }

            DbCard("Pemeliharaan", "Pembersihan juga jalan otomatis di server; tombol ini untuk menjalankannya sekarang.") {
                if (d.serverless) Text("Mode serverless: backup ke disk tidak tersedia (pakai endpoint export).", color = Muted, fontSize = 13.sp)
                else {
                    DbLine("Backup otomatis", if (d.backups.enabled) "Aktif" else "Mati")
                    DbLine("Jumlah berkas", d.backups.items.size.toString())
                    d.backups.items.firstOrNull()?.let { b ->
                        DbLine("Terbaru", "${dbBytes(b.bytes)} · ${isoMs(b.createdAt)?.let { agoText(it) } ?: "-"}")
                    }
                }
                val m = d.lastMaintenance
                DbLine("Pembersihan terakhir", m?.let { x -> isoMs(x.createdAt)?.let { agoText(it) } } ?: "Belum pernah")
                val canRun = busy == null && d.enabled
                Button(
                    { confirm = "auto" }, Modifier.fillMaxWidth().height(46.dp), enabled = canRun, shape = R6,
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent, disabledContainerColor = CardLine, disabledContentColor = Muted)
                ) {
                    if (busy == "auto") CircularProgressIndicator(Modifier.size(18.dp), OnAccent, strokeWidth = 2.dp)
                    else Text("Bersihkan sekarang")
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        { confirm = "aggressive" }, Modifier.weight(1f).height(44.dp), enabled = canRun, shape = R6,
                        border = androidx.compose.foundation.BorderStroke(1.dp, CardLine),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = RedText, disabledContentColor = Muted)
                    ) { if (busy == "aggressive") CircularProgressIndicator(Modifier.size(18.dp), RedText, strokeWidth = 2.dp) else Text("Agresif") }
                    OutlinedButton(
                        { runAction("backup") }, Modifier.weight(1f).height(44.dp), enabled = busy == null && !d.serverless, shape = R6,
                        border = androidx.compose.foundation.BorderStroke(1.dp, CardLine),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White, disabledContentColor = Muted)
                    ) { if (busy == "backup") CircularProgressIndicator(Modifier.size(18.dp), Color.White, strokeWidth = 2.dp) else Text("Backup sekarang") }
                }
                info?.let { (ok, text) -> Text(text, color = if (ok) Color(0xFF6BD08A) else RedText, fontSize = 13.sp, lineHeight = 18.sp) }
                if (busy != null) Text("Sedang berjalan, bisa sampai beberapa menit. Jangan tutup panel ini.", color = Muted, fontSize = 12.sp)
            }

            TextButton({ load() }, enabled = !loading) { Icon(Ic.Refresh, null, tint = Accent); Spacer(Modifier.width(6.dp)); Text(if (loading) "Memuat…" else "Refresh", color = Accent) }
        }
    }
    when (confirm) {
        "auto" -> AdminConfirm(
            "Bersihkan database sekarang?",
            "Menghapus data lama sesuai level saat ini: catatan view lama, riwayat XP harian lama, dan cache chapter komik yang lama tidak dibuka. Akun, komentar, pustaka, dan progres baca tidak disentuh. Bisa memakan waktu beberapa menit.",
            "Jalankan", { confirm = null; runAction("auto") }, { confirm = null }
        )
        "aggressive" -> AdminConfirm(
            "Pembersihan agresif?",
            "Memakai aturan level Kritis: retensi paling pendek (view 30 hari, riwayat XP 14 hari), cache chapter dibuang lebih banyak (dalam kondisi darurat bisa dikosongkan penuh; terisi lagi otomatis dari sumber), dan seri basi 30 hari yang tidak dibaca atau disimpan siapa pun ikut dihapus. Pakai hanya saat database hampir penuh.",
            "Jalankan", { confirm = null; runAction("aggressive") }, { confirm = null }
        )
    }
}

/** Grafik garis ukuran database ([points] = (waktu ms, byte), urut waktu). Skala otomatis dari terendah ke tertinggi. */
@Composable
private fun DbSizeChart(points: List<Pair<Long, Long>>, modifier: Modifier = Modifier) {
    val lo = points.minOf { it.second }
    val span = (points.maxOf { it.second } - lo).coerceAtLeast(1L)
    val t0 = points.first().first
    val t1 = points.last().first.coerceAtLeast(t0 + 1)
    androidx.compose.foundation.Canvas(modifier.fillMaxWidth().height(110.dp)) {
        val pad = 6.dp.toPx()
        fun x(t: Long) = (t - t0).toFloat() / (t1 - t0) * size.width
        fun y(v: Long) = size.height - pad - (v - lo).toFloat() / span * (size.height - 2 * pad)
        val line = androidx.compose.ui.graphics.Path()
        points.forEachIndexed { i, p -> if (i == 0) line.moveTo(x(p.first), y(p.second)) else line.lineTo(x(p.first), y(p.second)) }
        val area = androidx.compose.ui.graphics.Path().apply { addPath(line); lineTo(x(t1), size.height); lineTo(x(t0), size.height); close() }
        drawPath(area, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Accent.copy(alpha = 0.32f), Color.Transparent)))
        drawPath(line, Accent, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}


// ---------------------------------------------------------------- level / EXP

/** Batas XP = XP minimum Lv. 10.000 (sama dengan server). */
private val ADMIN_XP_MAX = Levels.XP_MAX
private fun adminXpForLevel(level: Int): Long = Levels.xpFor(level)
private fun adminLevelOf(xp: Long): Int = Levels.of(xp)

/** Dialog atur level / EXP: pilih mode, isi angka, lihat pratinjau hasil, lalu terapkan. */
@Composable
private fun AdminXpDialog(u: AdminUser, onApply: (AdminXpPatch) -> Unit, onCancel: () -> Unit) {
    var mode by remember { mutableIntStateOf(0) } // 0 level, 1 EXP total, 2 tambah/kurangi
    var text by remember { mutableStateOf("") }
    val n = text.toLongOrNull()
    val result: Long? = when (mode) {
        0 -> n?.takeIf { it in 1..Levels.MAX.toLong() }?.let { adminXpForLevel(it.toInt()) }
        1 -> n?.takeIf { it in 0..ADMIN_XP_MAX }
        else -> n?.takeIf { it in -ADMIN_XP_MAX..ADMIN_XP_MAX }?.let { (u.xp + it).coerceIn(0L, ADMIN_XP_MAX) }
    }
    AlertDialog(
        onDismissRequest = onCancel, containerColor = CardBg, shape = RoundedCornerShape(20.dp),
        title = { Text("Level & EXP ${u.displayName}", color = TextMain) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Sekarang: Level ${u.level} · ${u.xp} XP", color = Muted, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AdminChip("Level", mode == 0) { mode = 0; text = "" }
                    AdminChip("EXP total", mode == 1) { mode = 1; text = "" }
                    AdminChip("+/- EXP", mode == 2) { mode = 2; text = "" }
                }
                OutlinedTextField(
                    text, { v -> text = v.filter { it.isDigit() || (it == '-' && mode == 2 && v.indexOf('-') == 0) }.take(13) },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    label = { Text(when (mode) { 0 -> "Level baru (1–${Levels.MAX})"; 1 -> "EXP total baru"; else -> "Tambah / kurangi (mis. 500 atau -200)" }, color = Muted) },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, unfocusedBorderColor = CardLine, focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                )
                if (result != null) Text("Hasil: Level ${adminLevelOf(result)} · $result XP", color = Color(0xFF58C98A), fontSize = 13.sp)
                else if (text.isNotEmpty()) Text("Angka tidak valid", color = RedText, fontSize = 12.sp)
                Text("Level dihitung dari total EXP; mengubah level berarti mengatur EXP ke batas bawah level itu. Papan peringkat season tidak berubah.", color = Muted, fontSize = 11.sp, lineHeight = 15.sp)
            }
        },
        confirmButton = {
            TextButton({
                n?.let { v -> onApply(when (mode) { 0 -> AdminXpPatch(level = v.toInt()); 1 -> AdminXpPatch(xp = v); else -> AdminXpPatch(delta = v) }) }
            }, enabled = result != null) { Text("Terapkan", color = Accent) }
        },
        dismissButton = { TextButton(onCancel) { Text("Batal", color = Muted) } }
    )
}

private const val ADMIN_COIN_MAX = 1_000_000_000_000L

@Composable
private fun AdminCoinDialog(u: AdminUser, onApply: (AdminCoinPatch) -> Unit, onCancel: () -> Unit) {
    var mode by remember { mutableIntStateOf(0) }
    var text by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val n = text.toLongOrNull()
    val result: Long? = when (mode) {
        0 -> n?.takeIf { it in 0..ADMIN_COIN_MAX }
        else -> n?.takeIf { it in -ADMIN_COIN_MAX..ADMIN_COIN_MAX && u.coins + it >= 0 }?.let { (u.coins + it).coerceAtMost(ADMIN_COIN_MAX) }
    }
    AlertDialog(
        onDismissRequest = onCancel, containerColor = CardBg, shape = RoundedCornerShape(20.dp),
        title = { Text("Coins ${u.displayName}", color = TextMain) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Saldo sekarang: ", color = Muted, fontSize = 13.sp)
                    CoinIcon(16.dp)
                    Text(" ${u.coins}", color = TextMain, fontSize = 13.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AdminChip("Atur saldo", mode == 0) { mode = 0; text = "" }
                    AdminChip("+/- Coins", mode == 1) { mode = 1; text = "" }
                }
                OutlinedTextField(
                    text, { v -> text = v.filter { it.isDigit() || (it == '-' && mode == 1 && v.indexOf('-') == 0) }.take(13) },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    label = { Text(if (mode == 0) "Saldo baru" else "Tambah / kurangi (mis. 500 atau -200)", color = Muted) },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, unfocusedBorderColor = CardLine, focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                )
                OutlinedTextField(
                    note, { note = it.take(200) }, singleLine = true,
                    label = { Text("Catatan (opsional)", color = Muted) },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, unfocusedBorderColor = CardLine, focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                )
                if (result != null) Text("Hasil: $result Coins", color = Color(0xFF58C98A), fontSize = 13.sp)
                else if (text.isNotEmpty()) Text("Angka tidak valid atau saldo jadi minus", color = RedText, fontSize = 12.sp)
            }
        },
        confirmButton = {
            TextButton({
                n?.let { v -> onApply(AdminCoinPatch(balance = if (mode == 0) v else null, delta = if (mode == 1) v else null, note = note.ifBlank { null })) }
            }, enabled = result != null) { Text("Terapkan", color = Accent) }
        },
        dismissButton = { TextButton(onCancel) { Text("Batal", color = Muted) } }
    )
}

// ---------------------------------------------------------------- Global Chat

@Composable
private fun AdminChatTab() {
    val openUser = LocalOpenUser.current
    var items by remember { mutableStateOf<List<ChatMsg>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var err by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var confirmAll by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun load() {
        loading = true; err = null
        scope.launch {
            runCatching { Net.api.chat().data }
                .onSuccess { items = it.reversed(); loading = false }
                .onFailure { err = it.friendly(); loading = false }
        }
    }
    LaunchedEffect(Unit) { load() }
    if (confirmAll) AdminConfirm("Kosongkan Global Chat?", "Semua pesan di Global Chat dihapus permanen.", "Hapus semua", {
        confirmAll = false; busy = true
        scope.launch {
            runCatching { Net.api.adminClearChat().data }
                .onSuccess { items = emptyList(); info = "${it.deleted} pesan dihapus" }
                .onFailure { info = it.friendly() }
            busy = false
        }
    }, { confirmAll = false })
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Global Chat (${items.size} pesan)", color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
            TextButton({ load() }, enabled = !loading) { Text("Muat ulang", color = Accent) }
            TextButton({ confirmAll = true }, enabled = !busy && items.isNotEmpty()) { Text("Kosongkan", color = RedText) }
        }
        info?.let { Text(it, color = Color(0xFF58C98A), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp)) }
        if (loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent) }
        else if (err != null) Text(err!!, color = RedText, modifier = Modifier.padding(16.dp))
        else LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            items(items, key = { it.id }) { m ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(R6).background(CardBg).padding(10.dp), verticalAlignment = Alignment.Top) {
                    Avatar(m.user.id, m.user.name, m.user.avatarV, 36.dp, Modifier.clickable { openUser(m.user.id) })
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text("${m.user.name} · Lv ${m.user.level}", color = TextMain, fontSize = 13.sp)
                        Text(m.body, color = TextMain, fontSize = 14.sp)
                    }
                    TextButton({
                        scope.launch {
                            runCatching { Net.api.deleteChat(m.id) }
                                .onSuccess { items = items.filter { it.id != m.id }; info = "Pesan dihapus" }
                                .onFailure { info = it.friendly() }
                        }
                    }) { Text("Hapus", color = RedText) }
                }
            }
        }
    }
}

/**
 * Katalog stiker komentar (hanya owner): tambah lewat URL https langsung ke gambar/GIF/WebP, dengan pratinjau dulu supaya
 * tidak salah tautan, lalu daftar stiker dengan tombol hapus. Server hanya menyimpan teks URL (tidak ada unggahan file).
 */
@Composable
private fun AdminStickersTab() {
    val ctx = LocalContext.current
    var url by remember { mutableStateOf("") }
    var checked by remember { mutableStateOf("") }      // URL yang sudah lewat jeda ketik; dipakai pratinjau
    var preview by remember { mutableIntStateOf(0) }    // 0 = belum, 1 = memuat, 2 = berhasil, 3 = gagal
    var adding by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }
    var infoBad by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf<Sticker?>(null) }
    val scope = rememberCoroutineScope()
    val items = StickerStore.items
    val clean = url.trim()
    val urlOk = clean.length <= 500 && Regex("^https://[^\\s/]+\\.[^\\s/]+\\S*$").matches(clean)
    LaunchedEffect(Unit) { StickerStore.refresh(force = true) }
    LaunchedEffect(clean) {
        preview = 0; checked = ""
        if (urlOk) { preview = 1; kotlinx.coroutines.delay(500); checked = clean }
    }

    delete?.let { st ->
        AdminConfirm("Hapus stiker?", "Stiker dihapus dari katalog. Komentar lama yang sudah memakainya tetap menampilkannya.", "Hapus", {
            delete = null
            scope.launch {
                runCatching { Net.api.adminDeleteSticker(st.id) }
                    .onSuccess { StickerStore.removed(st.id); info = "Stiker dihapus"; infoBad = false }
                    .onFailure {
                        if (it is retrofit2.HttpException && it.code() == 404) { StickerStore.removed(st.id); info = "Stiker sudah tidak ada"; infoBad = false }
                        else { info = it.friendly(); infoBad = true }
                    }
            }
        }, { delete = null })
    }

    LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "form", span = { GridItemSpan(maxLineSpan) }, contentType = "form") {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Field("URL stiker (https)", url, supporting = "Tautan langsung ke gambar / GIF / WebP. Hanya URL yang disimpan di server.", isError = clean.isNotEmpty() && !urlOk) { url = it }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(104.dp).clip(R6).background(CardBg), Alignment.Center) {
                        if (checked.isEmpty()) Text(if (clean.isEmpty()) "Pratinjau" else if (!urlOk) "URL belum valid" else "Memuat…", color = Muted, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        else {
                            val req = remember(checked) { ImageRequest.Builder(ctx).data(checked).size(256).build() }
                            AsyncImage(req, null, Modifier.fillMaxSize().padding(6.dp), contentScale = ContentScale.Fit, onSuccess = { preview = 2 }, onError = { preview = 3 })
                        }
                    }
                    Text(
                        when (preview) {
                            2 -> "Pratinjau berhasil. Stiker siap ditambahkan."
                            3 -> "Gambar tidak dapat dimuat. Pastikan URL langsung ke file gambar, bukan halaman web."
                            else -> "Tempel URL; pratinjau muncul otomatis. Tombol tambah aktif setelah gambar berhasil dimuat."
                        },
                        color = if (preview == 3) RedText else Muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.weight(1f)
                    )
                }
                PublishButton(urlOk && preview == 2 && !adding, adding, false, "Tambah stiker") {
                    adding = true; info = null
                    scope.launch {
                        runCatching { Net.api.adminAddSticker(StickerAddReq(clean)).data }
                            .onSuccess { StickerStore.added(it); url = ""; info = "Stiker ditambahkan"; infoBad = false }
                            .onFailure { info = it.friendly(); infoBad = true }
                        adding = false
                    }
                }
                info?.let { Text(it, color = if (infoBad) RedText else Color(0xFF58C98A), fontSize = 12.sp) }
                Text("Katalog: ${items.size} stiker", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
        items(items, key = { it.id }, contentType = { "sticker" }) { st ->
            Box(Modifier.aspectRatio(1f).clip(R6).background(CardBg)) {
                StickerImage(st.url, Modifier.fillMaxSize().padding(8.dp), px = 192)
                IconButton({ delete = st }, Modifier.align(Alignment.TopEnd).size(34.dp)) { Icon(Ic.Trash, "Hapus", tint = RedText, modifier = Modifier.size(18.dp)) }
            }
        }
        if (items.isEmpty()) item(key = "empty", span = { GridItemSpan(maxLineSpan) }, contentType = "msg") {
            Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) {
                if (StickerStore.loading) CircularProgressIndicator(Modifier.size(22.dp), color = Accent, strokeWidth = 2.dp)
                else Text(StickerStore.error ?: "Belum ada stiker.", color = Muted, fontSize = 13.sp)
            }
        }
    }
}
