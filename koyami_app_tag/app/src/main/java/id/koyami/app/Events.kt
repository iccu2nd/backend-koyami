package id.koyami.app

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable data class KEvent(
    val id: Long = 0, val title: String = "", val description: String = "", val target: Int = 1, val streakDays: Int = 0,
    val rewardType: String = "coins", val rewardAmount: Int = 0, val maxWinners: Int = 0, val winners: Int = 0,
    val startsAt: Long = 0, val endsAt: Long = 0, val progress: Int = 0, val streak: Int = 0,
    val claimed: Boolean = false, val claimable: Boolean = false
) {
    val reward: String get() = if (rewardType == "premium") "Koyami Premium $rewardAmount hari" else "$rewardAmount Coins"
}
@Serializable data class NewEventReq(
    val title: String, val description: String, val target: Int, val days: Int, val streakDays: Int,
    val rewardType: String, val rewardAmount: Int, val maxWinners: Int
)
@Serializable data class EventClaim(val claimed: Boolean = false)

private val Card16 = RoundedCornerShape(16.dp)
private fun Modifier.card() = clip(Card16).background(CardBg)

private fun timeLeft(end: Long): String {
    val ms = end - System.currentTimeMillis()
    return when {
        ms <= 0 -> "Selesai"
        ms < 86_400_000 -> "Sisa ${ms / 3_600_000 + 1} jam"
        else -> "Sisa ${ms / 86_400_000 + 1} hari"
    }
}

@Composable
fun EventCard(e: KEvent, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, onClaim: (() -> Unit)? = null) {
    val frac = (e.progress.toFloat() / e.target.coerceAtLeast(1)).coerceIn(0f, 1f)
    Box(modifier.fillMaxWidth().glass().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(e.title, color = TextMain, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(timeLeft(e.endsAt), color = Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(50)).background(Color(0x14FFFFFF)).padding(horizontal = 10.dp, vertical = 4.dp))
        }
        if (e.description.isNotBlank()) Text(e.description, color = Muted, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(Line)) {
            if (frac > 0f) Box(Modifier.fillMaxWidth(frac).fillMaxHeight().clip(RoundedCornerShape(50)).background(Accent))
        }
        val streak = if (e.streakDays > 0) " · streak ${e.streak.coerceAtMost(e.streakDays)}/${e.streakDays} hari" else ""
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoinIcon(18.dp, Modifier.padding(end = 8.dp))
            Text("${e.progress.coerceAtMost(e.target)}/${e.target} chapter$streak", color = TextMain, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text("${(frac * 100).toInt()}%", color = Muted, fontSize = 12.sp)
        }
        val quota = if (e.maxWinners > 0) " · sisa ${(e.maxWinners - e.winners).coerceAtLeast(0)} kuota" else ""
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x0FFFFFFF)).padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Ic.Gift, null, tint = Muted, modifier = Modifier.size(18.dp))
            Text("Hadiah ${e.reward}$quota", color = TextMain, fontSize = 13.sp, modifier = Modifier.weight(1f).padding(start = 8.dp))
            if (onClick != null) Icon(Ic.Right, null, tint = TextMain, modifier = Modifier.size(18.dp))
        }
        if (e.claimed) Box(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(50)).background(TextMain.copy(alpha = 0.08f)), Alignment.Center) { Text("Sudah diklaim", color = Muted, fontSize = 13.sp) }
        else if (e.claimable && onClaim != null) Button(onClaim, Modifier.fillMaxWidth().height(46.dp), colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent)) { Text("Ambil hadiah") }
    }
    }
}

object EventStore {
    private var mem by mutableStateOf<Pair<Long, List<KEvent>>?>(null)
    private val claiming = mutableSetOf<Long>()
    private val ser = kotlinx.serialization.builtins.ListSerializer(KEvent.serializer())
    private val scope = kotlinx.coroutines.MainScope()
    private fun uid() = Auth.user?.id?.toLong() ?: 0L
    private fun key(u: Long) = "home-events-$u"

    @Composable
    fun list(): List<KEvent>? {
        val u = uid()
        val disk = remember(u) { Net.readSnap(key(u), ser) }
        return mem?.takeIf { it.first == u }?.second ?: disk
    }

    private fun put(u: Long, v: List<KEvent>) {
        mem = u to v.map { if (it.id in claiming) it.copy(claimed = true, claimable = false) else it }
        Net.writeSnap(key(u), ser, v)
    }

    suspend fun refresh(): Throwable? {
        val u = uid()
        return runCatching { Net.api.events().data }.onSuccess { put(u, it) }.exceptionOrNull()
    }

    fun claim(e: KEvent, current: List<KEvent>, done: (String) -> Unit) {
        if (!claiming.add(e.id)) return
        val u = uid()
        put(u, current)
        scope.launch {
            val error = runCatching { Net.api.claimEvent(e.id) }.exceptionOrNull()
            claiming.remove(e.id)
            if (error != null) {
                put(u, current)
                done(error.friendly())
            } else {
                put(u, current.map { if (it.id == e.id) it.copy(claimed = true, claimable = false) else it })
                Auth.validate()
            }
            refresh()
        }
    }
}

@Composable
fun EventScreen(onBack: () -> Unit) {
    val list = EventStore.list()
    var msg by remember { mutableStateOf<String?>(null) }
    var won by remember { mutableStateOf<KEvent?>(null) }
    won?.let { RewardPopup(it.title, it.rewardAmount, if (it.rewardType == "premium") "hari Premium" else "Coins") { won = null } }
    LaunchedEffect(Auth.token) { EventStore.refresh()?.let { msg = it.friendly() } }
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar("Event", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (Auth.token == null) GuestBar("Masuk supaya bacaanmu dihitung")
            msg?.let { Text(it, color = TextMain, fontSize = 13.sp) }
            if (list?.isEmpty() == true) Text("Belum ada event. Cek lagi nanti.", color = Muted)
            list?.forEach { e ->
                EventCard(e, onClaim = { won = e; EventStore.claim(e, list.orEmpty()) { msg = it; won = null } })
            }
            Text("Hanya chapter baru yang dibaca sampai habis", color = Muted, fontSize = 12.sp)
        }
    }
}

@Composable
fun HomeMenu(onEvent: () -> Unit, onFriends: () -> Unit, onShop: () -> Unit, onMissions: () -> Unit) {
    // Segarkan jumlah pesan teman, permintaan pertemanan, dan status misi selama Home tampil.
    LaunchedEffect(Auth.token) {
        while (!Auth.isGuest) { if (Fg.started > 0) { runCatching { FriendStore.refresh() }; runCatching { MissionStore.refresh() } }; kotlinx.coroutines.delay(15_000) }
    }
    val pending = if (Auth.isGuest) 0 else FriendStore.unreadChats + FriendStore.requests
    val claimable = !Auth.isGuest && MissionStore.claimable
    val items: List<Triple<String, ImageVector, () -> Unit>> = listOf(
        Triple("Event", Ic.Calendar, onEvent), Triple("Teman", Ic.Users, onFriends), Triple("Shop", Ic.Shop, onShop),
        Triple("Misi", Ic.Task, onMissions)
    )
    Row(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp).fillMaxWidth().padding(vertical = 6.dp)) {
        items.forEach { (label, icon, go) ->
            Column(
                Modifier.weight(1f).pressScale(0.93f).clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = go),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(Modifier.size(width = 40.dp, height = 28.dp), Alignment.Center) {
                    Icon(icon, null, tint = TextMain, modifier = Modifier.size(24.dp))
                    if (label == "Teman" && pending > 0) Box(
                        Modifier.align(Alignment.TopEnd).height(16.dp).widthIn(min = 16.dp)
                            .clip(RoundedCornerShape(50)).background(Color(0xFFF0706A)).padding(horizontal = 4.dp), Alignment.Center
                    ) { Text(if (pending > 99) "99+" else "$pending", color = TextMain, fontSize = 10.sp, lineHeight = 10.sp, maxLines = 1) }
                    if (label == "Misi" && claimable) Box(Modifier.align(Alignment.TopEnd).size(10.dp).clip(RoundedCornerShape(50)).background(Color(0xFFF0706A)))
                }
                Text(label, color = TextMain, fontSize = 12.sp, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun RedeemDialog(onClose: () -> Unit) {
    var code by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val buzz = rememberBuzz()
    AlertDialog(
        onDismissRequest = onClose, containerColor = CardBg,
        title = { Text("Tukar kode redeem") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (Auth.isGuest) Text("Masuk dulu untuk menukar kode.", color = Muted)
                else OutlinedTextField(code, { code = it.uppercase().take(32) }, label = { Text("Kode") }, singleLine = true)
                msg?.let { Text(it, color = TextMain, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && code.isNotBlank() && !Auth.isGuest, onClick = {
                busy = true
                scope.launch {
                    runCatching { Net.api.redeem(RedeemReq(code.trim())).data }
                        .onSuccess {
                            msg = "Berhasil, ${if (it.rewardType == "premium") "Koyami Premium ${it.rewardAmount} hari" else "${it.rewardAmount} Coins"} sudah masuk"
                            code = ""; buzz(); runCatching { Auth.validate() }; CoinStore.refresh()
                        }
                        .onFailure { msg = it.friendly() }
                    busy = false
                }
            }) { Text("Tukar") }
        },
        dismissButton = { TextButton(onClose) { Text("Tutup") } }
    )
}

@Serializable data class RedeemReq(val code: String)
@Serializable data class RedeemRes(val rewardType: String = "coins", val rewardAmount: Int = 0)
@Serializable data class NewCodeReq(val code: String, val rewardType: String, val rewardAmount: Int, val maxUses: Int, val days: Int)
@Serializable data class RedeemCode(
    val id: Long = 0, val code: String = "", val rewardType: String = "coins", val rewardAmount: Int = 0,
    val maxUses: Int = 1, val uses: Int = 0, val expiresAt: Long = 0
)

@Serializable data class RedeemUse(val userId: Long = 0, val username: String = "", val displayName: String = "", val usedAt: Long = 0)

private enum class CodeState(val label: String, val color: Color) {
    Active("Aktif", Color(0xFF58C98A)), Full("Habis", Color(0xFFFFB86B)), Expired("Kedaluwarsa", Color(0xFFF0706A))
}
private fun RedeemCode.state(): CodeState = when {
    expiresAt <= System.currentTimeMillis() -> CodeState.Expired
    uses >= maxUses -> CodeState.Full
    else -> CodeState.Active
}

/** Tab "Redeem" di Panel Admin: buat kode (satu atau banyak sekaligus), lihat status/pemakai, salin, hapus. */
@Composable
fun AdminRedeemTab() {
    var code by remember { mutableStateOf("") }
    var premium by remember { mutableStateOf(true) }
    var amount by remember { mutableStateOf("3") }
    var uses by remember { mutableStateOf("1") }
    var days by remember { mutableStateOf("7") }
    var count by remember { mutableStateOf("1") }
    var list by remember { mutableStateOf(emptyList<RedeemCode>()) }
    var filter by remember { mutableIntStateOf(0) }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<Long?>(null) }
    var users by remember { mutableStateOf<Map<Long, List<RedeemUse>?>>(emptyMap()) }
    var delete by remember { mutableStateOf<RedeemCode?>(null) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    suspend fun load() { runCatching { Net.api.adminCodes().data }.onSuccess { list = it }.onFailure { msg = it.friendly() } }
    LaunchedEffect(Unit) { load() }
    LaunchedEffect(open) {
        val id = open ?: return@LaunchedEffect
        if (users[id] == null) runCatching { Net.api.adminCodeUses(id).data }.onSuccess { users = users + (id to it) }.onFailure { msg = it.friendly() }
    }
    @Composable fun number(label: String, value: String, set: (String) -> Unit) = OutlinedTextField(
        value, { set(it.filter(Char::isDigit).take(6)) }, Modifier.fillMaxWidth(), label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
    )
    val dateFmt = remember { java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale("id")) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Buat kode redeem", color = TextMain, fontSize = 17.sp)
        OutlinedTextField(code, { code = it.uppercase().filter { c -> c.isLetterOrDigit() || c == '-' }.take(32) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Kode (kosongkan untuk acak)") })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(premium, { premium = true; amount = "3" }, { Text("Koyami Premium") })
            FilterChip(!premium, { premium = false; amount = "100" }, { Text("Coins") })
        }
        number(if (premium) "Lama Koyami Premium (hari)" else "Jumlah Coins", amount) { amount = it }
        number("Batas pemakai per kode", uses) { uses = it }
        number("Berlaku berapa hari", days) { days = it }
        if (code.isBlank()) number("Jumlah kode acak (maks. 20)", count) { count = it }
        val a = amount.toIntOrNull() ?: 0
        val u = uses.toIntOrNull() ?: 0
        val d = days.toIntOrNull() ?: 0
        val n = if (code.isBlank()) (count.toIntOrNull() ?: 0) else 1
        Button({
            busy = true; msg = null
            scope.launch {
                var made = 0; var last = ""; var fail: String? = null
                repeat(n) {
                    runCatching { Net.api.adminCreateCode(NewCodeReq(code, if (premium) "premium" else "coins", a, u, d)).data }
                        .onSuccess { made++; last = it.code }.onFailure { fail = it.friendly() }
                }
                if (made > 0) { if (n == 1) code = ""; msg = if (made == 1) "Kode dibuat: $last" else "$made kode dibuat" } else msg = fail
                load(); busy = false
            }
        }, Modifier.fillMaxWidth(), enabled = !busy && a >= 1 && (!premium || a <= 365) && u in 1..100_000 && d in 1..365 && n in 1..20,
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent)) { Text(if (n > 1) "Buat $n kode" else "Buat kode") }
        msg?.let { Text(it, color = TextMain, fontSize = 13.sp) }

        HorizontalDivider(color = Line, modifier = Modifier.padding(vertical = 6.dp))
        val shown = list.filter { when (filter) { 1 -> it.state() == CodeState.Active; 2 -> it.state() == CodeState.Full; 3 -> it.state() == CodeState.Expired; else -> true } }
        Text("Daftar kode (${shown.size})", color = TextMain, fontSize = 17.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Semua", "Aktif", "Habis", "Kedaluwarsa").forEachIndexed { i, l -> FilterChip(filter == i, { filter = i }, { Text(l) }) }
        }
        if (shown.isEmpty()) Text(if (list.isEmpty()) "Belum ada kode." else "Tidak ada kode di filter ini.", color = Muted, fontSize = 13.sp)
        shown.forEach { k ->
            val st = k.state()
            val expanded = open == k.id
            Column(Modifier.fillMaxWidth().card().clickable { open = if (expanded) null else k.id }.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(k.code, color = TextMain, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val reward = if (k.rewardType == "premium") "Koyami Premium ${k.rewardAmount} hari" else "${k.rewardAmount} Coins"
                        Text("$reward · " + if (st == CodeState.Expired) "kedaluwarsa" else timeLeft(k.expiresAt), color = Muted, fontSize = 12.sp)
                    }
                    Text(st.label, color = st.color, fontSize = 11.sp,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(st.color.copy(alpha = 0.15f)).padding(horizontal = 10.dp, vertical = 4.dp))
                }
                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)).background(Color(0x1FFFFFFF))) {
                    Box(Modifier.fillMaxWidth((k.uses.toFloat() / k.maxUses.coerceAtLeast(1)).coerceIn(0f, 1f)).fillMaxHeight().background(st.color))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Dipakai ${k.uses}/${k.maxUses}", color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton({ clipboard.setText(androidx.compose.ui.text.AnnotatedString(k.code)); msg = "Kode ${k.code} disalin" }) { Text("Salin", color = Accent) }
                    IconButton({ delete = k }) { Icon(Ic.Trash, "Hapus kode", tint = Color(0xFFF0706A)) }
                }
                if (expanded) {
                    HorizontalDivider(color = Line)
                    val who = users[k.id]
                    when {
                        who == null -> Text("Memuat pemakai...", color = Muted, fontSize = 12.sp)
                        who.isEmpty() -> Text("Belum ada yang memakai kode ini.", color = Muted, fontSize = 12.sp)
                        else -> who.forEach { w ->
                            Row(Modifier.fillMaxWidth()) {
                                Text(w.displayName, color = TextMain, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text(dateFmt.format(java.util.Date(w.usedAt)), color = Muted, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
    delete?.let { k ->
        AlertDialog(
            onDismissRequest = { delete = null }, containerColor = CardBg,
            title = { Text("Hapus kode ${k.code}?") }, text = { Text("Kode tidak bisa dipakai lagi. Hadiah yang sudah diambil tidak ditarik.") },
            confirmButton = { TextButton({ delete = null; scope.launch { runCatching { Net.api.adminDeleteCode(k.id) }.onFailure { msg = it.friendly() }; load() } }) { Text("Hapus") } },
            dismissButton = { TextButton({ delete = null }) { Text("Batal") } }
        )
    }
}

/** Podium tiga besar: juara 1 di tengah, tanpa kotak bergaris. */
@Composable
fun TopReaders(list: List<RankEntry>, onAll: () -> Unit) {
    Column(Modifier.padding(horizontal = 12.dp)) {
        SectionTitle("Top Pembaca", onAll)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            listOf(1, 0, 2).forEach { i ->
                val r = list.getOrNull(i)
                if (r == null) Spacer(Modifier.weight(1f)) else {
                    val first = i == 0
                    Column(Modifier.weight(1f).clickable(onClick = onAll), horizontalAlignment = Alignment.CenterHorizontally) {
                        FramedAvatar(r.id, r.name, r.avatarV, if (first) 68.dp else 52.dp, r.frame)
                        Text(r.name, color = TextMain, fontSize = 13.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp))
                        Text("Lv. ${r.level}", color = Muted, fontSize = 11.sp)
                        Box(
                            Modifier.padding(top = 8.dp).fillMaxWidth().height(if (first) 64.dp else if (i == 1) 48.dp else 36.dp)
                                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)).background(if (first) Accent else CardBg),
                            Alignment.Center
                        ) { Text("${i + 1}", color = if (first) OnAccent else Color.White, fontSize = if (first) 24.sp else 18.sp) }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminEventTab() {
    var title by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("10") }
    var days by remember { mutableStateOf("1") }
    var needStreak by remember { mutableStateOf(false) }
    var streak by remember { mutableStateOf("1") }
    var premium by remember { mutableStateOf(true) }
    var amount by remember { mutableStateOf("3") }
    var quota by remember { mutableStateOf("0") }
    var list by remember { mutableStateOf(emptyList<KEvent>()) }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf<KEvent?>(null) }
    val scope = rememberCoroutineScope()
    suspend fun load() { runCatching { Net.api.events().data }.onSuccess { list = it }.onFailure { msg = it.friendly() } }
    LaunchedEffect(Unit) { load() }

    @Composable fun input(label: String, value: String, number: Boolean, set: (String) -> Unit) = OutlinedTextField(
        value, { v -> set(if (number) v.filter(Char::isDigit).take(7) else v) }, Modifier.fillMaxWidth(), label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text)
    )

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        input("Judul event", title, false) { title = it.take(80) }
        input("Keterangan (opsional)", desc, false) { desc = it.take(300) }
        input("Target chapter", target, true) { target = it }
        input("Durasi (hari, 1 = sampai malam ini)", days, true) { days = it }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Wajib streak", color = TextMain, modifier = Modifier.weight(1f))
            Switch(needStreak, { needStreak = it }, colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = OnAccent))
        }
        if (needStreak) input("Hari berturut-turut (maks. durasi)", streak, true) { streak = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(premium, { premium = true; amount = "3" }, { Text("Hadiah Koyami Premium") })
            FilterChip(!premium, { premium = false; amount = "100" }, { Text("Hadiah Coins") })
        }
        input(if (premium) "Lama Koyami Premium (hari)" else "Jumlah Coins", amount, true) { amount = it }
        input("Kuota pemenang (0 = tanpa batas)", quota, true) { quota = it }
        val t = target.toIntOrNull() ?: 0
        val d = days.toIntOrNull() ?: 0
        val s = if (needStreak) streak.toIntOrNull() ?: 0 else 0
        val a = amount.toIntOrNull() ?: 0
        val valid = title.isNotBlank() && t in 1..10_000 && d in 1..90 && s in 0..d && (!needStreak || s > 0) && a >= 1 && (!premium || a <= 365)
        Button({
            busy = true
            scope.launch {
                val req = NewEventReq(title.trim(), desc.trim(), t, d, s, if (premium) "premium" else "coins", a, (quota.toIntOrNull() ?: 0).coerceAtMost(10_000))
                runCatching { Net.api.adminCreateEvent(req) }
                    .onSuccess { title = ""; desc = ""; msg = "Event diterbitkan"; load() }
                    .onFailure { msg = it.friendly() }
                busy = false
            }
        }, Modifier.fillMaxWidth(), enabled = valid && !busy, colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent)) { Text("Terbitkan event") }
        msg?.let { Text(it, color = TextMain, fontSize = 13.sp) }
        list.forEach { e ->
            Row(Modifier.fillMaxWidth().card().padding(start = 14.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(e.title, color = TextMain)
                    Text("${e.target} chapter, ${e.reward}, ${e.winners} pemenang, ${timeLeft(e.endsAt)}", color = Muted, fontSize = 12.sp)
                }
                IconButton({ delete = e }) { Icon(Ic.Trash, "Hapus", tint = Color(0xFFF0706A)) }
            }
        }
    }
    delete?.let { e ->
        AlertDialog(
            onDismissRequest = { delete = null }, containerColor = CardBg,
            title = { Text("Hapus event?") }, text = { Text("Hadiah yang sudah diambil tidak ditarik.") },
            confirmButton = { TextButton({ delete = null; scope.launch { runCatching { Net.api.adminDeleteEvent(e.id) }.onFailure { msg = it.friendly() }; load() } }) { Text("Hapus") } },
            dismissButton = { TextButton({ delete = null }) { Text("Batal") } }
        )
    }
}
