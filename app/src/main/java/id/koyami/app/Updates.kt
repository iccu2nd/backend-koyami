package id.koyami.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class UpdateWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        Updates.check(applicationContext, notify = true)
        return Result.success()
    }
}

object Updates {
    private const val CHANNEL = "updates"
    /** Channel untuk balasan chat & pengingat streak. */
    const val SOCIAL = "social"
    private lateinit var prefs: SharedPreferences
    private val mutex = Mutex()
    private var lastRun = 0L

    var fresh by mutableStateOf<Map<String, Int>>(emptyMap()); private set
    var pendingOpen by mutableStateOf<String?>(null)
    var pendingUser by mutableStateOf<Long?>(null)
    var askNotif: (() -> Unit)? = null
    /** Notifikasi balasan chat diketuk -> buka layar Chat. */
    var pendingChat by mutableStateOf(false)
    /** Notifikasi balasan komentar diketuk -> buka layar Notifikasi. */
    var pendingNotif by mutableStateOf(false)
    var pendingInfo by mutableStateOf(false)
    /** Tab awal layar Notifikasi (0 = Aktivitas, 1 = Informasi); dipakai sekali lalu kembali ke 0. */
    var notifTab = 0
    fun takeNotifTab(): Int { val t = notifTab; notifTab = 0; return t }
    /** Notifikasi permintaan teman diketuk -> buka halaman daftar permintaan (terima / tolak). */
    var pendingFriends by mutableStateOf(false)
    /** Notifikasi pesan teman diketuk -> buka chat pribadi dengan id ini. */
    var pendingDm by mutableStateOf<Long?>(null)

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("updates", Context.MODE_PRIVATE)
        fresh = load()
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "Chapter baru", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Pemberitahuan chapter baru dari komik di bookmark"
        })
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(SOCIAL, "Balasan & pengingat", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Balasan pesan di Chat Global, balasan komentar, permintaan teman, pesan dari teman, dan pengingat streak membaca"
        })
    }

    fun schedule(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<UpdateWorker>(3, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("updates", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    private fun load(): Map<String, Int> =
        prefs.all.mapNotNull { (k, v) -> if (k.startsWith("n:") && v is Int && v > 0) k.removePrefix("n:") to v else null }.toMap()

    fun ensurePermission(ctx: Context) {
        if (Build.VERSION.SDK_INT < 33 || prefs.getBoolean("asked", false)) return
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        prefs.edit().putBoolean("asked", true).apply()
        askNotif?.invoke()
    }

    /** Dipanggil saat halaman komik di bookmark dibuka: semua chapter yang ada dianggap sudah dilihat. */
    fun markSeen(id: String, d: Detail) {
        val newest = d.chapters.firstOrNull()?.id ?: return
        prefs.edit().putString("s:$id", newest).putString("l:$id", newest).remove("n:$id").apply()
        fresh = fresh - id
    }

    /** Dipanggil saat chapter komik dibuka. */
    fun clear(id: String) {
        if (!::prefs.isInitialized) return
        val l = prefs.getString("l:$id", null)
        prefs.edit().apply { if (l != null) putString("s:$id", l); remove("n:$id") }.apply()
        if (id in fresh) fresh = fresh - id
    }

    suspend fun checkIfStale(ctx: Context) { if (System.currentTimeMillis() - lastRun > 30 * 60_000L) check(ctx, notify = false) }

    suspend fun check(ctx: Context, notify: Boolean) = withContext(Dispatchers.IO) {
        mutex.withLock {
            lastRun = System.currentTimeMillis()
            val found = ArrayList<Pair<LibEntry, String>>()
            for (e in Library.entries.values.filter { it.bookmarked }.take(40)) {
                val d = try { Net.api.detailFresh(e.id, 0).data } catch (c: CancellationException) { throw c } catch (_: Exception) { continue }
                val newest = d.chapters.firstOrNull() ?: continue
                val base = prefs.getString("s:${e.id}", null)
                if (base == null) { prefs.edit().putString("s:${e.id}", newest.id).putString("l:${e.id}", newest.id).apply(); continue }
                val idx = d.chapters.indexOfFirst { it.id == base }
                val count = if (idx > 0) idx else if (idx < 0 && newest.id != base) 1 else 0
                val ed = prefs.edit().putString("l:${e.id}", newest.id)
                if (count > 0) ed.putInt("n:${e.id}", count) else ed.remove("n:${e.id}")
                if (count > 0 && prefs.getString("t:${e.id}", null) != newest.id) {
                    ed.putString("t:${e.id}", newest.id)
                    found += e to newest.number
                }
                ed.apply()
            }
            fresh = load()
            if (notify && found.isNotEmpty()) notifyNew(ctx, found)
        }
    }

    /** Push FCM masuk: tampilkan notifikasi + badge, dan catat supaya pengecekan berkala tidak mengulang notifikasi yang sama. */
    fun onPush(ctx: Context, seriesId: String, title: String, number: String, chapterId: String) {
        if (!::prefs.isInitialized) init(ctx)
        val dup = chapterId.isNotBlank() && prefs.getString("t:$seriesId", null) == chapterId
        if (!dup) {
            val ed = prefs.edit()
            if (chapterId.isNotBlank()) ed.putString("t:$seriesId", chapterId)
            ed.putInt("n:$seriesId", prefs.getInt("n:$seriesId", 0) + 1).apply()
            fresh = load()
        }
        val nm = NotificationManagerCompat.from(ctx)
        if (dup || !nm.areNotificationsEnabled()) return
        val open = Intent(ctx, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP; putExtra("series", seriesId) }
        val pi = PendingIntent.getActivity(ctx, seriesId.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif).setAutoCancel(true).setContentIntent(pi)
            .setContentTitle(title.ifBlank { trc(ctx, "Chapter baru") }).setContentText(trc(ctx, if (number.isBlank()) "Chapter baru sudah tersedia" else "Chapter $number sudah tersedia")).build()
        runCatching { nm.notify(seriesId.hashCode(), n) }
    }

    /** Notifikasi manual dari admin (topic "all"). */
    fun onBroadcast(ctx: Context, title: String, body: String, seriesId: String?) {
        if (!::prefs.isInitialized) init(ctx)
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled() || title.isBlank()) return
        val open = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!seriesId.isNullOrBlank()) putExtra("series", seriesId) else putExtra("open", "info")
            putExtra("readInfo", true)
        }
        val pi = PendingIntent.getActivity(ctx, (title + body).hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif).setAutoCancel(true).setContentIntent(pi)
            .setContentTitle(title).setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body)).build()
        runCatching { nm.notify((title + body).hashCode(), n) }
    }

    /** Ada yang membalas pesanmu di Public Chat (topic pribadi `u_<id>`). Tidak ditampilkan bila layar Chat sedang terbuka di depan. */
    fun onChatReply(ctx: Context, name: String, body: String, msgId: Long) {
        if (!::prefs.isInitialized) init(ctx)
        if (Fg.on && ChatState.visible) return
        if (Fg.on) { ChatBanner.showPublic(trc(ctx, "${name.ifBlank { "Seseorang" }} membalas pesanmu"), body, msgId); return }
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled() || body.isBlank()) return
        val open = Intent(ctx, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP; putExtra("open", "chat") }
        val pi = PendingIntent.getActivity(ctx, 3001, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, SOCIAL).setSmallIcon(R.drawable.ic_notif).setAutoCancel(true).setContentIntent(pi)
            .setContentTitle(trc(ctx, "${name.ifBlank { "Seseorang" }} membalas pesanmu")).setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body)).build()
        runCatching { nm.notify("chatreply", (msgId % 100_000L).toInt(), n) }
    }

    /** Ada yang menyebutmu (@username) di Public Chat (topic pribadi `u_<id>`). Tidak ditampilkan bila layar Chat sedang terbuka di depan. */
    fun onChatMention(ctx: Context, name: String, body: String, msgId: Long) {
        if (!::prefs.isInitialized) init(ctx)
        if (Fg.on && ChatState.visible) return
        if (Fg.on) { ChatBanner.showPublic(trc(ctx, "${name.ifBlank { "Seseorang" }} menyebutmu di Chat Global"), body, msgId); return }
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled() || body.isBlank()) return
        val open = Intent(ctx, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP; putExtra("open", "chat") }
        val pi = PendingIntent.getActivity(ctx, 3001, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, SOCIAL).setSmallIcon(R.drawable.ic_notif).setAutoCancel(true).setContentIntent(pi)
            .setContentTitle(trc(ctx, "${name.ifBlank { "Seseorang" }} menyebutmu di Chat Global")).setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body)).build()
        runCatching { nm.notify("chatmention", (msgId % 100_000L).toInt(), n) }
    }

    /** Ada yang membalas komentarmu (topic pribadi `u_<id>`). Ketuk = buka layar Notifikasi; angka belum dibaca ikut disegarkan. */
    fun onCommentReply(ctx: Context, name: String, body: String, commentId: Long) {
        if (!::prefs.isInitialized) init(ctx)
        MainScope().launch { NotifState.refresh() }
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled() || body.isBlank()) return
        val open = Intent(ctx, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP; putExtra("open", "notif") }
        val pi = PendingIntent.getActivity(ctx, 3002, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, SOCIAL).setSmallIcon(R.drawable.ic_notif).setAutoCancel(true).setContentIntent(pi)
            .setContentTitle(trc(ctx, "${name.ifBlank { "Seseorang" }} membalas komentarmu")).setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body)).build()
        runCatching { nm.notify("commentreply", (commentId % 100_000L).toInt(), n) }
    }

    /** Ada yang ingin berteman denganmu (topic pribadi `u_<id>`). Ketuk = buka halaman permintaan teman; pil merah & daftar permintaan ikut disegarkan. */
    fun onFriendRequest(ctx: Context, name: String, fromId: Long) {
        if (!::prefs.isInitialized) init(ctx)
        MainScope().launch { NotifState.refresh(); FriendStore.refresh() }
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled()) return
        val open = Intent(ctx, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP; putExtra("open", "friends") }
        val pi = PendingIntent.getActivity(ctx, 3003, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val who = name.ifBlank { "Seseorang" }
        val n = NotificationCompat.Builder(ctx, SOCIAL).setSmallIcon(R.drawable.ic_notif).setAutoCancel(true).setContentIntent(pi)
            .setContentTitle(trc(ctx, "Permintaan pertemanan")).setContentText(trc(ctx, "$who ingin berteman denganmu")).setStyle(NotificationCompat.BigTextStyle().bigText(trc(ctx, "$who ingin berteman denganmu. Ketuk untuk menerima atau menolak."))).build()
        runCatching { nm.notify("friendreq", (fromId % 100_000L).toInt(), n) }
    }

    /**
     * Teman mengirim pesan pribadi (topic pribadi `u_<id>`). Titik merah di Public Chat ikut disegarkan; notifikasi tidak muncul bila
     * chat dengan teman itu sedang terbuka di depan, atau bila temannya kamu bisukan / blokir. Ketuk = buka chat dengan teman itu.
     */
    fun onDirectMessage(ctx: Context, fromId: Long, name: String, body: String, msgId: Long) {
        if (!::prefs.isInitialized) init(ctx)
        DmBus.notifyNew()
        FriendStore.setLastIncoming(fromId, msgId, body)
        MainScope().launch { FriendStore.refresh() }
        if (fromId <= 0 || body.isBlank()) return
        if (Fg.on && DmState.openWith == fromId) return
        FriendPrefs.init(ctx, Auth.user?.id)
        if (fromId in FriendPrefs.muted || fromId in FriendStore.blocked) return
        // App sedang dibuka: cukup banner di dalam app, tanpa notifikasi ganda di bilah status.
        if (Fg.on) { ChatBanner.show(fromId, body, msgId, name); return }
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled()) return
        val open = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open", "dm"); putExtra("dmId", fromId)
        }
        val pi = PendingIntent.getActivity(ctx, (4000L + fromId % 100_000L).toInt(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, SOCIAL).setSmallIcon(R.drawable.ic_notif).setAutoCancel(true).setContentIntent(pi)
            .setContentTitle(name.ifBlank { trc(ctx, "Teman") }).setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body)).build()
        runCatching { nm.notify("dm", (fromId % 100_000L).toInt(), n) }
    }

    /** Chat dengan [fromId] dibaca di dalam app: hapus notifikasi pesan pribadinya dari bilah notifikasi. */
    fun clearDirectMessage(ctx: Context, fromId: Long) {
        if (fromId <= 0) return
        runCatching { NotificationManagerCompat.from(ctx.applicationContext).cancel("dm", (fromId % 100_000L).toInt()) }
    }

    /** Juara papan XP season (topic pribadi `u_<id>`): satu notifikasi per season. Ketuk = buka app di tab Ranking. */
    fun onTopRank(ctx: Context, rank: Int, seasonXp: Int, season: Int) {
        if (rank !in 1..3) return
        if (!::prefs.isInitialized) init(ctx)
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled()) return
        val open = Intent(ctx, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP }
        val pi = PendingIntent.getActivity(ctx, 2000 + rank, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val title = trc(ctx, if (season > 0) "Kamu masuk Top $rank Season $season!" else "Kamu masuk Top $rank season lalu!")
        val body = trc(ctx, "Selamat! Kamu juara $rank di papan XP season dengan ${java.text.NumberFormat.getIntegerInstance(Lang.locale).format(seasonXp)} XP. Tag Top $rank dan Frame Juara terpasang di profilmu.")
        val n = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif).setAutoCancel(true).setContentIntent(pi)
            .setContentTitle(title).setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body)).build()
        runCatching { nm.notify(2000 + rank, n) }
    }

    /** Season baru dimulai (siaran, topic `all`). */
    fun onSeasonStart(ctx: Context, season: Int) {
        if (!::prefs.isInitialized) init(ctx)
        seasonNote(ctx, 2100, if (season > 0) "Season $season dimulai!" else "Season baru dimulai!", "Semua mulai dari 0 XP. Kejar Top 3 dan dapatkan Frame Juara.")
    }

    /** Season segera berakhir (personal): peringkat sekarang + selisih XP ke peringkat di atas. gap = 0 berarti sudah #1. */
    fun onSeasonEnding(ctx: Context, season: Int, rank: Int, gap: Int, days: Int) {
        if (rank <= 0) return
        if (!::prefs.isInitialized) init(ctx)
        val d = days.coerceAtLeast(1)
        val title = if (season > 0) "Season $season berakhir $d hari lagi" else "Season berakhir $d hari lagi"
        val body = when {
            rank == 1 -> "Kamu #1 sekarang. Pertahankan posisimu sampai akhir season!"
            rank > 3 -> "Kamu #$rank, $gap XP lagi untuk naik ke #${rank - 1}. Top 3 dapat Frame Juara."
            else -> "Kamu #$rank, $gap XP lagi untuk naik ke #${rank - 1}."
        }
        seasonNote(ctx, 2101, title, body)
    }

    private fun seasonNote(ctx: Context, id: Int, title: String, body: String) {
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled()) return
        val open = Intent(ctx, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP }
        val pi = PendingIntent.getActivity(ctx, id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif).setAutoCancel(true).setContentIntent(pi)
            .setContentTitle(trc(ctx, title)).setContentText(trc(ctx, body)).setStyle(NotificationCompat.BigTextStyle().bigText(trc(ctx, body))).build()
        runCatching { nm.notify(id, n) }
    }

    private fun notifyNew(ctx: Context, found: List<Pair<LibEntry, String>>) {
        if (!Push.chaptersOn(ctx)) return
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled()) return
        val first = found.first().first
        val open = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (found.size == 1) putExtra("series", first.id)
        }
        val pi = PendingIntent.getActivity(ctx, found.size, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val b = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif).setAutoCancel(true).setContentIntent(pi)
        if (found.size == 1) b.setContentTitle(first.title).setContentText(trc(ctx, "Chapter ${found[0].second} sudah tersedia"))
        else {
            b.setContentTitle(trc(ctx, "${found.size} komik punya chapter baru")).setContentText(found.joinToString(", ") { it.first.title })
            b.setStyle(NotificationCompat.InboxStyle().also { s -> found.take(6).forEach { (e, n) -> s.addLine("${e.title} - Ch. $n") } })
        }
        runCatching { nm.notify(1001, b.build()) }
    }
}
