package id.koyami.app

import android.os.Handler
import android.os.Looper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Banner pesan pribadi & tag/balasan Chat Global yang turun dari atas (gaya TikTok): hilang sendiri, ketuk = buka chatnya, geser ke atas = tutup. */
object ChatBanner {
    data class Item(val from: Long, val name: String, val avatarV: Int, val text: String, val msgId: Long)

    var current by mutableStateOf<Item?>(null); private set
    private val main = Handler(Looper.getMainLooper())
    private val lastId = HashMap<Long, Long>() // pesan yang sama bisa datang dari WebSocket dan push

    fun show(from: Long, text: String, msgId: Long, name: String = "") {
        main.post {
            if (from <= 0 || text.isBlank() || !Fg.on || DmState.openWith == from) return@post
            if (from in FriendPrefs.muted || from in FriendStore.blocked) return@post
            if (msgId > 0) {
                if (msgId <= (lastId[from] ?: 0L)) return@post
                lastId[from] = msgId
            }
            val f = FriendStore.data?.friends?.firstOrNull { it.id == from }
            val title = name.ifBlank { f?.displayName.orEmpty() }.ifBlank { f?.username.orEmpty() }.ifBlank { tr("Teman") }
            current = Item(from, title, f?.avatarV ?: 0, text, msgId)
        }
    }

    private var lastPublic = 0L

    /** Tag (@username) atau balasan di Chat Global. from = 0 menandai banner Chat Global. */
    fun showPublic(title: String, text: String, msgId: Long) {
        main.post {
            if (text.isBlank() || !Fg.on || ChatState.visible) return@post
            if (msgId > 0) {
                if (msgId <= lastPublic) return@post
                lastPublic = msgId
            }
            current = Item(0L, title, 0, text, msgId)
        }
    }

    fun dismiss() { current = null }
}

private fun open(b: ChatBanner.Item) {
    ChatBanner.dismiss()
    if (b.from > 0) Updates.pendingDm = b.from else Updates.pendingChat = true
}

@Composable
fun ChatBannerHost() {
    val item = ChatBanner.current
    var shown by remember { mutableStateOf<ChatBanner.Item?>(null) } // isi tetap ada selama animasi keluar
    if (item != null) shown = item

    LaunchedEffect(item) {
        if (item != null) { delay(4_000); ChatBanner.dismiss() }
    }

    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = item != null,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(horizontal = 10.dp, vertical = 6.dp),
            enter = slideInVertically { -it * 2 } + fadeIn(),
            exit = slideOutVertically { -it * 2 } + fadeOut()
        ) {
            val b = shown ?: return@AnimatedVisibility
            val online = FriendStore.data?.friends?.any { it.id == b.from && it.online } == true
            val shape = RoundedCornerShape(22.dp)
            Row(
                Modifier.fillMaxWidth().shadow(8.dp, shape).clip(shape).background(Color(0xFF262628))
                    .clickable { open(b) }
                    .pointerInput(Unit) { detectVerticalDragGestures { change, dy -> if (dy < -4f) { change.consume(); ChatBanner.dismiss() } } }
                    .padding(start = 12.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    Avatar(b.from, b.name, b.avatarV, 44.dp)
                    if (online) Box(Modifier.align(Alignment.BottomEnd).size(13.dp).background(Color(0xFF262628), CircleShape).padding(2.5.dp).background(Color(0xFF34C759), CircleShape))
                }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(b.name, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(b.text, color = Color(0xFFC7C7CC), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("Balas", color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(50)).clickable { open(b) }.padding(horizontal = 12.dp, vertical = 10.dp))
            }
        }
    }
}
