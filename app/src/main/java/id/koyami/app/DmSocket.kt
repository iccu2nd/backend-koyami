package id.koyami.app

import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

/** Koneksi WebSocket realtime: Public Chat (tamu juga) serta chat pribadi (pesan baru, centang dibaca, hapus). Putus/tidak tersedia -> polling lama tetap jalan. */
object DmSocket {
    @Volatile var up = false; private set
    /** Diagnostik untuk Panel Admin: kapan terakhir tersambung, kegagalan terakhir, dan jumlah gagal berturut-turut. */
    @Volatile var connectedAt = 0L; private set
    @Volatile var lastError = ""; private set
    @Volatile var fails = 0; private set
    @Volatile var lastEventAt = 0L; private set
    val resync = AtomicBoolean(false)
    @Volatile private var current: WebSocket? = null

    /** Beri tahu server lewat WebSocket bahwa pesan [peer] sampai [upTo] sudah tampil di layar (centang biru pengirim berubah seketika). false = socket tidak tersedia. */
    fun sendRead(peer: Long, upTo: Long): Boolean = current?.send("{\"t\":\"read\",\"peer\":$peer,\"upTo\":$upTo}") ?: false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    suspend fun run() {
        var fails = 0
        while (true) {
            val token = Auth.token
            if (!Fg.on) { delay(500); continue }
            val closed = CompletableDeferred<Unit>()
            var opened = false
            val http = Net.client.newBuilder().pingInterval(25, TimeUnit.SECONDS).readTimeout(0, TimeUnit.MILLISECONDS).build()
            val req = Request.Builder().url("${BuildConfig.API_BASE_URL}v1/ws" + (token?.let { "?token=${android.net.Uri.encode(it)}" } ?: "")).build()
            val ws = http.newWebSocket(req, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) { opened = true; up = true; current = webSocket; connectedAt = System.currentTimeMillis(); lastError = ""; resync.set(true); DmBus.notifyNew(); ChatBus.notifyNew(); scope.launch { FriendStore.refresh() } }
                override fun onMessage(webSocket: WebSocket, text: String) { lastEventAt = System.currentTimeMillis(); handle(text) }
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { closed.complete(Unit) }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { lastError = response?.let { "HTTP ${it.code}" } ?: (t.message ?: t.javaClass.simpleName); closed.complete(Unit) }
            })
            try {
                while (!closed.isCompleted && Fg.on && Auth.token == token) delay(1_000)
            } finally {
                ws.cancel(); up = false; current = null; ChatState.online = null
            }
            fails = if (opened) 0 else fails + 1
            this.fails = fails
            delay(minOf(30_000L, 1_000L shl minOf(fails, 5)))
        }
    }

    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    private fun handle(text: String) {
        val o = runCatching { JSONObject(text) }.getOrNull() ?: return
        when (o.optString("t")) {
            "chat" -> ChatBus.notifyNew()
            "online" -> ChatState.online = o.optInt("n").takeIf { it > 0 }
            // Teman online/offline: langsung diubah di daftar.
            "presence" -> FriendStore.setPresence(o.optLong("from"), o.optBoolean("online"))
            "read" -> {
                val from = o.optLong("from"); val upTo = o.optLong("upTo")
                if (upTo > 0) { DmBus.reads.tryEmit(from to upTo); FriendStore.markRead(from, upTo) } else resync.set(true)
                DmBus.notifyNew()
            }
            "del" -> { resync.set(true); DmBus.notifyNew() }
            "dm" -> {
                val from = o.optLong("from")
                // Isi pesan ikut terkirim: langsung tampil di chat & daftar teman. Request berikutnya hanya menandainya dibaca.
                o.optJSONObject("msg")?.let { m ->
                    runCatching { json.decodeFromString(DirectMessage.serializer(), m.toString()) }.getOrNull()?.let {
                        DmBus.incoming.tryEmit(from to it); FriendStore.setLast(from, it)
                        if (!it.mine) ChatBanner.show(from, dmPreview(it), it.id)
                        if (DmState.openWith != from) FriendStore.bumpUnread(from) // chat-nya tidak sedang dibuka: tambah angka belum dibaca seketika
                    }
                }
                DmBus.notifyNew()
                scope.launch { FriendStore.refresh() } // badge belum dibaca & pesan baru dari teman yang belum ada di daftar
            }
            else -> DmBus.notifyNew()
        }
    }
}
