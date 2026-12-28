package id.koyami.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import retrofit2.HttpException

@Serializable data class GiveawayInfo(val id: Long = 0, val total: Long = 0, val winners: Int = 0, val mode: String = "equal", val claimed: Int = 0, val status: String = "open", val expiresAt: Long = 0)
@Serializable data class GiveawayReq(val total: Long, val winners: Int, val mode: String, val message: String = "")
@Serializable data class GiveawayMade(val message: ChatMsg, val balance: Long = 0)
@Serializable data class GiveawayClaimRes(val amount: Long = 0, val rank: Int = 0, val balance: Long = 0)
@Serializable data class GiveawaySender(val id: Long = 0, val name: String = "")
@Serializable data class GiveawayClaimer(val userId: Long = 0, val name: String = "", val avatarV: Int = 0, val amount: Long = 0, val seq: Int = 0)
@Serializable data class GiveawayDetail(
    val id: Long = 0, val total: Long = 0, val winners: Int = 0, val mode: String = "equal", val claimed: Int = 0, val status: String = "open", val expiresAt: Long = 0,
    val sender: GiveawaySender = GiveawaySender(), val mine: Long? = null, val claims: List<GiveawayClaimer> = emptyList()
)
@Serializable data class CoinBalance(val balance: Long = 0)

private const val GIVE_MAX_WINNERS = 100
private const val GIVE_MAX_TOTAL = 1_000_000L
private const val GIVE_NOTE_MAX = 100

private fun coins(n: Long): String = java.text.NumberFormat.getIntegerInstance(Lang.locale).format(n)

/** Pembagian per urutan klaim; harus sama dengan `splitGiveaway` di server (server yang berwenang, ini hanya pratinjau). */
fun splitGiveaway(total: Long, winners: Int, rank: Boolean): List<Long> {
    if (winners <= 0 || total < winners) return emptyList()
    if (!rank) {
        val base = total / winners
        val extra = (total % winners).toInt()
        return List(winners) { base + if (it < extra) 1 else 0 }
    }
    val rest = total - winners
    val weights = winners.toLong() * (winners + 1) / 2
    val out = MutableList(winners) { 1L + rest * (winners - it) / weights }
    var left = total - out.sum()
    var i = 0
    while (left > 0) { out[i] = out[i] + 1; left--; i = (i + 1) % winners }
    return out
}

object GiveawayState {
    /** id giveaway -> jumlah yang kamu dapat (diisi setelah mengambil atau membuka detail). */
    val mine = mutableStateMapOf<Long, Long>()
    var busy by mutableLongStateOf(0L); private set
    /** id giveaway yang detailnya sedang dibuka; 0 = tutup. */
    var detail by mutableLongStateOf(0L)

    /** (jumlah, nama pengirim) yang baru saja diterima; ditampilkan sebagai popup. */
    var won by mutableStateOf<Pair<Long, String>?>(null)

    fun claim(g: GiveawayInfo, from: String) {
        if (Auth.isGuest) { GuestGate.ask(GUEST_CHAT); return }
        if (busy != 0L) return
        busy = g.id
        MainScope().launch {
            try {
                val r = Net.api.claimGiveaway(g.id).data
                mine[g.id] = r.amount
                CoinStore.set(r.balance)
                if (r.amount > 0) won = r.amount to from
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (e is HttpException && e.code() == 409) runCatching { Net.api.giveaway(g.id).data.mine }.getOrNull()?.let { mine[g.id] = it }
                Popups.info("Tidak bisa mengambil", e.friendly())
            } finally { busy = 0L }
            ChatState.refresh()
        }
    }
}

/** Kartu giveaway di dalam gelembung chat. */
@Composable
fun GiveawayCard(m: ChatMsg, g: GiveawayInfo, modifier: Modifier = Modifier) {
    val got = GiveawayState.mine[g.id]
    val sender = m.user.id == Auth.user?.id
    val state = when {
        got != null -> 1
        g.status == "done" || g.claimed >= g.winners -> 2
        g.status == "expired" -> 3
        sender -> 4
        else -> 0
    }
    val shape = RoundedCornerShape(20.dp)
    val label = when (state) {
        0 -> if (GiveawayState.busy == g.id) "Mengambil…" else "Buka"
        1 -> "Sudah dibuka"
        2 -> "Habis"
        3 -> "Berakhir"
        else -> "Milikmu"
    }
    val live = state == 0 || state == 1 || state == 4
    val body = if (live) Color(0xFFB82A30) else Color(0xFF5A3538)
    val flap = if (live) Color(0xFFD43A3C) else Color(0xFF6B4144)
    val anim = remember(g.id) { Animatable(if (got != null) 1f else 0f) }
    val buzz = rememberBuzz()
    LaunchedEffect(g.id, got) { if (got != null && anim.value < 1f) { buzz(); anim.animateTo(1f, tween(1200, easing = LinearEasing)) } }
    val t = anim.value
    val lid = (t / 0.3f).coerceIn(0f, 1f)
    val pop = ((t - 0.1f) / 0.45f).coerceIn(0f, 1f)
    val burst = ((t - 0.2f) / 0.8f).coerceIn(0f, 1f)
    val count = ((t - 0.2f) / 0.55f).coerceIn(0f, 1f)
    Column(
        modifier.width(200.dp).clip(shape).background(body)
            .drawWithContent {
                val oval = Size(size.width * 1.34f, 126.dp.toPx())
                val at = Offset(-size.width * 0.17f, -68.dp.toPx())
                drawOval(Color(0x40000000).copy(alpha = 0.25f * lid), at, oval)
                drawOval(flap, Offset(at.x, at.y - 46.dp.toPx() * lid), oval)
                val mid = Offset(size.width / 2f, 58.dp.toPx())
                if (lid > 0f) drawCircle(CoinGold.copy(alpha = 0.22f * lid), 44.dp.toPx(), Offset(mid.x, mid.y - 8.dp.toPx() * lid))
                drawContent()
                if (burst > 0f && burst < 1f) repeat(14) { i ->
                    val a = i * 6.2832f / 14f
                    val r = (if (i % 2 == 0) 90 else 64).dp.toPx() * (1f - (1f - burst) * (1f - burst))
                    val c = Offset(mid.x + cos(a) * r, mid.y + sin(a) * r + 70.dp.toPx() * burst * burst)
                    val rad = (if (i % 3 == 0) 5.5f else 4f).dp.toPx()
                    drawCircle(Color(0xFFFFD23F), rad, c, alpha = 1f - burst)
                    drawCircle(Color(0xFFF7A200), rad * 0.6f, c, alpha = 1f - burst)
                }
            }
            .clickable { if (Auth.isGuest) GuestGate.ask(GUEST_CHAT) else GiveawayState.detail = g.id }.padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.padding(top = 16.dp).graphicsLayer {
            val k = 1f + 0.3f * sin(pop * 3.1416f)
            scaleX = k; scaleY = k; translationY = -8.dp.toPx() * pop; rotationY = 360f * pop
        }.size(56.dp).clip(CircleShape).background(CoinGold), Alignment.Center) { CoinIcon(44.dp) }
        Text(if (got != null && t > 0.2f) "+${coins((got * count).toLong())}" else coins(g.total), color = Color(0xFFFFECBE), fontSize = 30.sp, lineHeight = 36.sp, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
        Text(if (got != null && t > 0.2f) "dari ${coins(g.total)} Coins" else "Bagi-bagi Coins", color = Color(0xFFFFD6D6), fontSize = 12.sp, lineHeight = 16.sp)
        Box(
            Modifier.padding(top = 12.dp).fillMaxWidth().height(38.dp).clip(CircleShape).background(if (state == 0) Color(0xFFFFDE8C) else Color(0x33000000))
                .clickable(enabled = state == 0 && GiveawayState.busy == 0L) { GiveawayState.claim(g, m.user.name) },
            Alignment.Center
        ) { Text(label, color = if (state == 0) Color(0xFF781418) else Color(0xFFFFDE8C), fontSize = 14.sp, maxLines = 1) }
        Text("${g.claimed}/${g.winners} diambil · ${if (g.mode == "rank") "Cepat terbanyak" else "Dibagi rata"}", color = Color(0xB3FFFFFF), fontSize = 10.sp, lineHeight = 14.sp, maxLines = 1, modifier = Modifier.padding(top = 8.dp))
    }
}

/** Pilihan dua mode pembagian dalam satu jalur (segmented): yang aktif putih, yang lain menyatu dengan jalur. */
@Composable
private fun GiveModeSwitch(rank: Boolean, enabled: Boolean, onPick: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(CircleShape).background(Bg).padding(3.dp)) {
        listOf(false to "Dibagi rata", true to "Cepat terbanyak").forEach { (isRank, label) ->
            val on = rank == isRank
            Box(
                Modifier.weight(1f).height(36.dp).clip(CircleShape).background(if (on) Color.White else Color.Transparent).clickable(enabled = enabled) { onPick(isRank) },
                Alignment.Center
            ) { Text(label, color = if (on) Color.Black else Muted, fontSize = 13.sp, maxLines = 1) }
        }
    }
}

/** Form membuat giveaway: total Coins, jumlah pemenang, mode pembagian, pesan opsional. */
@Composable
fun GiveDialog(onDismiss: () -> Unit) {
    var total by remember { mutableStateOf("") }
    var winners by remember { mutableStateOf("5") }
    var rank by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    val balance = CoinStore.balance
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { CoinStore.refresh() }

    val t = total.toLongOrNull()
    val w = winners.toIntOrNull()
    val sized = t != null && w != null && w in 1..GIVE_MAX_WINNERS && t >= w && t <= GIVE_MAX_TOTAL
    val bal = balance
    val affordable = t == null || bal == null || t <= bal
    val valid = sized && affordable
    val parts = if (sized) splitGiveaway(t!!, w!!, rank) else emptyList()
    // Tinggi isi dibatasi sebagian layar (bukan angka tetap) supaya tidak terpotong di HP kecil, dan tetap bisa digulir.
    val maxBody = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.6f).dp

    KoPopup(
        "Bagi-bagi Coins", onDismiss, confirm = if (busy) "Mengirim…" else "Kirim", dismiss = "Batal", cancelable = !busy,
        onConfirm = {
            if (valid && !busy) {
                busy = true; err = null
                scope.launch {
                    try {
                        val r = Net.api.createGiveaway(GiveawayReq(t!!, w!!, if (rank) "rank" else "equal", note.trim())).data
                        ChatState.merge(r.message)
                        CoinStore.set(r.balance)
                        onDismiss()
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { err = e.friendly() }
                    finally { busy = false }
                }
            }
        }
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = maxBody).verticalScroll(rememberScrollState()).padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.align(Alignment.CenterHorizontally).clip(CircleShape).background(Bg).padding(start = 10.dp, end = 14.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                CoinIcon(16.dp)
                Text("Saldo ${bal?.let { coins(it) } ?: "…"}", color = TextMain, fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    total, { v -> total = v.filter { it.isDigit() }.take(7) }, Modifier.weight(1.3f), singleLine = true, shape = R6, enabled = !busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), label = { Text("Total Coins", color = Muted) }, colors = fieldColors()
                )
                OutlinedTextField(
                    winners, { v -> winners = v.filter { it.isDigit() }.take(3) }, Modifier.weight(1f), singleLine = true, shape = R6, enabled = !busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), label = { Text("Pemenang", color = Muted) }, colors = fieldColors()
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GiveModeSwitch(rank, !busy) { rank = it }
                Text(
                    if (rank) "Pengambil pertama dapat paling banyak" else "Semua pemenang dapat sama banyak",
                    color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
                )
            }
            OutlinedTextField(
                note, { note = it.take(GIVE_NOTE_MAX) }, Modifier.fillMaxWidth(), singleLine = true, shape = R6, enabled = !busy,
                label = { Text("Pesan (opsional)", color = Muted) }, colors = fieldColors()
            )
            val hint = when {
                parts.isNotEmpty() && !affordable -> "Saldo Coins tidak cukup"
                parts.isNotEmpty() && rank -> "Pengambil pertama dapat ${coins(parts.first())}, terakhir ${coins(parts.last())} Coins"
                parts.isNotEmpty() -> "Tiap pemenang dapat ${coins(parts.first())} Coins"
                t != null && w != null -> "Minimal 1 Coins per pemenang, maksimal $GIVE_MAX_WINNERS pemenang"
                else -> "Coins langsung dipotong. Sisa yang tidak diambil dalam 24 jam dikembalikan."
            }
            val good = parts.isNotEmpty() && affordable
            val bad = parts.isNotEmpty() && !affordable
            Box(
                Modifier.fillMaxWidth().clip(R6).background(if (good) CoinGold.copy(alpha = 0.12f) else if (bad) PopupRed.copy(alpha = 0.12f) else Color(0x0FFFFFFF)).padding(horizontal = 12.dp, vertical = 10.dp),
                Alignment.Center
            ) { Text(hint, color = if (good) CoinGold else if (bad) PopupRed else Muted, fontSize = 12.sp, lineHeight = 17.sp, textAlign = TextAlign.Center) }
            err?.let { Text(it, color = PopupRed, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
        }
    }
}

/** Popup detail: siapa saja yang sudah mengambil dan berapa. Dibuka dengan mengetuk kartu. */
@Composable
fun GiveawayDetailHost() {
    val id = GiveawayState.detail
    if (id == 0L) return
    var d by remember(id) { mutableStateOf<GiveawayDetail?>(null) }
    var err by remember(id) { mutableStateOf<String?>(null) }
    LaunchedEffect(id) {
        try { Net.api.giveaway(id).data.also { d = it; it.mine?.let { v -> GiveawayState.mine[id] = v } } }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { err = e.friendly() }
    }
    KoPopup("Detail Giveaway", { GiveawayState.detail = 0L }, confirm = "Tutup") {
        val data = d
        Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when {
                data != null -> {
                    Text("Dari ${data.sender.name}", color = Muted, fontSize = 13.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CoinIcon(15.dp)
                        Text("${coins(data.total)} · ${data.claimed}/${data.winners} sudah ambil", color = TextMain, fontSize = 14.sp, modifier = Modifier.padding(start = 5.dp))
                    }
                    Text(
                        when (data.status) { "done" -> "Sudah habis diambil"; "expired" -> "Berakhir, sisa Coins dikembalikan ke pengirim"; else -> "Masih berlangsung" },
                        color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center
                    )
                    data.mine?.let { Text("Kamu dapat ${coins(it)} Coins", color = CoinGold, fontSize = 14.sp) }
                    if (data.claims.isNotEmpty()) Column(Modifier.fillMaxWidth().heightIn(max = 240.dp).padding(top = 6.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        data.claims.forEach { c ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("#${c.seq}", color = Muted, fontSize = 12.sp, modifier = Modifier.widthIn(min = 28.dp))
                                Text(c.name, color = TextMain, fontSize = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text("+${coins(c.amount)}", color = CoinGold, fontSize = 13.sp)
                            }
                        }
                    }
                }
                err != null -> Text(err.orEmpty(), color = PopupRed, fontSize = 13.sp, textAlign = TextAlign.Center)
                else -> CircularProgressIndicator(Modifier.size(24.dp), Color.White, strokeWidth = 2.dp)
            }
        }
    }
}
