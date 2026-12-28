package id.koyami.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable data class Mission(val id: String, val title: String, val target: Int, val reward: Int, val progress: Int = 0, val claimed: Boolean = false)
@Serializable data class MissionClaim(val reward: Int, val balance: Long)

private val Gold = Color(0xFFE3B44C)
private val SoftText = Color(0xFFDCDCDC)
private val SoftLine = Color(0xFF222222)
object MissionStore {
    private var cache by mutableStateOf<Pair<Any?, List<Mission>>?>(null)
    var items: List<Mission>?
        get() = cache?.takeIf { it.first == Auth.user?.id }?.second
        set(value) { cache = value?.let { Auth.user?.id to it } }
    val claimable: Boolean get() = items?.any { !it.claimed && it.progress >= it.target } == true
    suspend fun refresh() {
        val uid = Auth.user?.id
        val fresh = Net.api.missions().data
        if (uid == Auth.user?.id) items = fresh
    }
}
private val missionScope = kotlinx.coroutines.MainScope()

@Composable
fun MissionsScreen(onBack: () -> Unit) {
    val items = MissionStore.items
    var msg by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var won by remember { mutableStateOf<Mission?>(null) }
    won?.let { RewardPopup(it.title, it.reward, "Coins", auto = true) { won = null } }
    LaunchedEffect(reload) {
        if (Auth.isGuest) return@LaunchedEffect
        try { MissionStore.refresh(); msg = null }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { msg = e.friendly() }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar("Misi Harian", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)) {
            if (Auth.isGuest) GuestCard(Ic.Task, "Misi harian", "Masuk untuk menyelesaikan misi dan mengumpulkan koin.")
            else {
                Image(painterResource(R.drawable.banner_misi), "Selesaikan misi, kumpulkan koin. Reset tiap 00.00 WIB",
                    modifier = Modifier.fillMaxWidth().aspectRatio(984f / 420f).clip(RoundedCornerShape(8.dp)))
                msg?.let { Text(it, color = TextMain, modifier = Modifier.clickable { msg = null; reload++ }) }
                if (items == null && msg == null) Text("Memuat...", color = TextMain)
                items?.let { list ->
                    fun claim(m: Mission) {
                        fun mark(done: Boolean) {
                            MissionStore.items = MissionStore.items?.map { if (it.id == m.id) it.copy(claimed = done) else it }
                        }
                        mark(true)
                        won = m
                        missionScope.launch {
                            try { Net.api.claimMission(m.id); Auth.validate(); CoinStore.refresh(); reload++ }
                            catch (e: CancellationException) { throw e }
                            catch (e: Exception) { mark(false); won = null; msg = e.friendly() }
                        }
                    }
                    val groups = listOf(
                        "Bisa diklaim" to list.filter { !it.claimed && it.progress >= it.target },
                        "Belum selesai" to list.filter { !it.claimed && it.progress < it.target },
                        "Sudah diklaim" to list.filter { it.claimed }
                    )
                    groups.forEach { (label, group) ->
                        if (group.isNotEmpty()) {
                            Text(label, color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 22.dp, bottom = 4.dp))
                            group.forEachIndexed { i, m ->
                                if (i > 0) HorizontalDivider(thickness = 0.5.dp, color = SoftLine)
                                MissionRow(m) { claim(m) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MissionRow(m: Mission, onClaim: () -> Unit) {
    val ready = !m.claimed && m.progress >= m.target
    Row(Modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(m.title, color = if (m.claimed) Muted else SoftText, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                CoinIcon(13.dp)
                Text("+${m.reward}", color = if (m.claimed) Muted else Gold, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp))
            }
            if (!m.claimed && !ready && m.progress > 0) Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Line)) {
                Box(Modifier.fillMaxWidth((m.progress.toFloat() / m.target.coerceAtLeast(1)).coerceIn(0f, 1f)).fillMaxHeight().background(Gold))
            }
        }
        Box(Modifier.width(76.dp), Alignment.CenterEnd) {
            when {
                ready -> Box(Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(8.dp)).background(Gold).clickable(onClick = onClaim), Alignment.Center) {
                    Text("Klaim", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                m.claimed -> Icon(Ic.Check, "Sudah diklaim", tint = Muted, modifier = Modifier.size(20.dp))
                else -> Text("${m.progress}/${m.target}", color = Muted, fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}
