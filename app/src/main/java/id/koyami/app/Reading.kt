package id.koyami.app

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

// ===== ReadPos =====
/**
 * Posisi baca per chapter (halaman/posisi scroll + persen), disimpan HANYA di perangkat (SharedPreferences) -
 * tidak pernah dikirim ke server/database. Dibatasi [MAX] chapter terbaru supaya tidak membengkak.
 */
object ReadPos {
    class Pos(val index: Int, val offset: Int, val pct: Int, val at: Long)

    private const val MAX = 300
    /** Persen minimal yang dianggap "sudah selesai": dibuka lagi mulai dari atas. */
    const val DONE = 97
    private lateinit var prefs: SharedPreferences
    private val map = LinkedHashMap<String, Pos>(64, 0.75f, true)
    private var dirty = false
    /** Naik tiap kali tersimpan, supaya UI yang membaca [pct] ikut diperbarui. */
    var rev by mutableIntStateOf(0); private set

    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        prefs = ctx.applicationContext.getSharedPreferences("read_pos", Context.MODE_PRIVATE)
        val raw = prefs.getString("v", "") ?: ""
        raw.lineSequence().forEach { line ->
            val p = line.split('\t')
            if (p.size == 5) {
                val i = p[1].toIntOrNull(); val o = p[2].toIntOrNull(); val c = p[3].toIntOrNull(); val t = p[4].toLongOrNull()
                if (i != null && o != null && c != null && t != null) map[p[0]] = Pos(i, o, c, t)
            }
        }
    }

    /** "Ch. 50 · 45%" untuk kartu/daftar; persen hanya muncul bila chapter terakhir belum selesai. */
    fun label(chapterId: String?, number: String?, prefix: String = "Ch. "): String? {
        val n = number?.takeIf { it.isNotBlank() } ?: return null
        val p = chapterId?.let { pct(it) }
        return prefix + n + (p?.let { " · $it%" } ?: "")
    }

    @Synchronized fun get(chapterId: String): Pos? = if (::prefs.isInitialized) map[chapterId] else null

    /** Persen terakhir (0..100) untuk tampilan daftar chapter; null bila belum pernah dibaca / sudah selesai. */
    fun pct(chapterId: String): Int? { rev; return get(chapterId)?.pct?.takeIf { it in 1 until DONE } }

    /** Simpan di memori (murah). Penulisan ke disk lewat [flush]. */
    @Synchronized fun put(chapterId: String, index: Int, offset: Int, pct: Int) {
        if (!::prefs.isInitialized) return
        map.remove(chapterId)
        map[chapterId] = Pos(index, offset, pct.coerceIn(0, 100), System.currentTimeMillis())
        dirty = true
    }

    @Synchronized fun flush() {
        if (!::prefs.isInitialized || !dirty) return
        dirty = false
        while (map.size > MAX) { val k = map.entries.minByOrNull { it.value.at }?.key ?: break; map.remove(k) }
        val sb = StringBuilder()
        for ((k, v) in map) sb.append(k.replace('\t', ' ').replace('\n', ' ')).append('\t').append(v.index).append('\t').append(v.offset).append('\t').append(v.pct).append('\t').append(v.at).append('\n')
        prefs.edit().putString("v", sb.toString()).apply()
        rev++
    }
}

internal fun readPercent(top: Float, bottom: Float, count: Int): Int {
    val remaining = (count - bottom).coerceAtLeast(0f)
    return if (top + remaining <= 0f) 100 else (top * 100f / (top + remaining)).toInt().coerceIn(0, 100)
}

// ===== ReadGuard =====
/**
 * Penjaga Coins chapter: Coins hanya untuk chapter yang benar-benar dibaca. Syarat (semua harus terpenuhi):
 *  - halaman dihitung "dibaca" bila tampil >= [PAGE_MS] saat TIDAK ada auto-scroll (jadi digulir / dipindah manual);
 *    melompat lewat slider atau mengebut ke akhir tidak menandai halaman yang dilewati;
 *  - minimal [MIN_SEEN_PCT]% halaman sudah dibaca, dan halaman terakhir juga dibaca manual;
 *  - chapter sudah terbuka >= [MIN_MS] (waktu di layar);
 *  - sekarang berada di akhir chapter, dan akhir itu tidak dicapai oleh auto-scroll ([autoEnd]).
 * Server tetap yang memberi Coins (sekali per chapter); ini hanya menentukan kapan app boleh melapor `readdone`.
 */
class ReadGuard(val total: Int) {
    private val dwell = LongArray(total.coerceAtLeast(0))

    /** Lama chapter terbuka di layar (ms), termasuk saat auto-scroll. */
    var activeMs = 0L; private set

    /** True bila akhir chapter dicapai oleh auto-scroll; baru dianggap manual lagi setelah pembaca menggulir menjauh dari akhir. */
    var autoEnd = false

    /** Dipanggil berkala: [visible] = indeks halaman yang tampil, [dtMs] = waktu sejak panggilan terakhir, [auto] = auto-scroll sedang jalan. */
    fun tick(visible: List<Int>, dtMs: Long, auto: Boolean) {
        activeMs += dtMs
        if (auto) return
        for (i in visible) if (i in dwell.indices) dwell[i] += dtMs
    }

    val seen: Int get() = dwell.count { it >= PAGE_MS }

    /**
     * Kemajuan 0..1 menuju syarat Coins (untuk lingkaran progres di layar baca): yang terendah antara persen halaman terbaca dan lama baca.
     * Tertahan di 0.97 sampai halaman terakhir benar-benar dibaca; penuh (1) diatur pemanggil saat [qualifies] terpenuhi.
     */
    fun progress(): Float {
        if (total <= 0) return 0f
        val need = kotlin.math.ceil(total * MIN_SEEN_PCT / 100.0).toInt().coerceAtLeast(1)
        val p = minOf(seen.toFloat() / need, activeMs.toFloat() / MIN_MS).coerceIn(0f, 1f)
        return if (p >= 1f && dwell[total - 1] < PAGE_MS) 0.97f else p
    }

    fun qualifies(atEnd: Boolean): Boolean =
        total > 0 && atEnd && !autoEnd && activeMs >= MIN_MS && dwell[total - 1] >= PAGE_MS && seen * 100 >= total * MIN_SEEN_PCT

    companion object {
        const val PAGE_MS = 350L
        const val MIN_MS = 25_000L
        const val MIN_SEEN_PCT = 85
    }
}

// ===== Reminder =====
private const val REM_WIB_MS = 7 * 3_600_000L
private const val REM_DAY_MS = 86_400_000L

/** Aplikasi sedang tampil (ada Activity yang started)? Dipakai agar notifikasi tidak muncul untuk hal yang sedang dilihat. */
object Fg {
    @Volatile var started = 0
    val on: Boolean get() = started > 0
}

/**
 * Pengingat streak: sekali sehari pukul 20.00 WIB (streak dihitung per hari WIB), hanya bila streak masih ada tetapi hari ini belum membaca.
 * Berjalan lokal lewat WorkManager (tanpa backend); angka terbaru diambil dari server bila bisa, kalau gagal memakai data di perangkat.
 */
object StreakReminder {
    private const val WORK = "streak-reminder"
    private const val HOUR_WIB = 20
    private const val NOTIF_ID = 3000
    private lateinit var prefs: SharedPreferences

    /** Pengaturan pengguna; bawaan hidup. */
    var enabled by mutableStateOf(true); private set

    fun init(ctx: Context) {
        prefs = ctx.applicationContext.getSharedPreferences("reminder", Context.MODE_PRIVATE)
        enabled = prefs.getBoolean("on", true)
    }

    private fun delayToNextMs(): Long {
        val wibNow = System.currentTimeMillis() + REM_WIB_MS
        var target = wibNow - wibNow % REM_DAY_MS + HOUR_WIB * 3_600_000L
        if (target <= wibNow) target += REM_DAY_MS
        return target - wibNow
    }

    private fun enqueue(ctx: Context, policy: ExistingPeriodicWorkPolicy) {
        val req = PeriodicWorkRequestBuilder<StreakReminderWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(delayToNextMs(), TimeUnit.MILLISECONDS).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(WORK, policy, req)
    }

    /** Dipanggil saat aplikasi dibuka: jadwal yang sudah ada dibiarkan (KEEP), bila mati dipastikan tidak ada jadwal. */
    fun schedule(ctx: Context) {
        if (enabled) enqueue(ctx.applicationContext, ExistingPeriodicWorkPolicy.KEEP)
        else WorkManager.getInstance(ctx.applicationContext).cancelUniqueWork(WORK)
    }

    fun setEnabled(ctx: Context, on: Boolean) {
        enabled = on
        prefs.edit().putBoolean("on", on).apply()
        if (on) enqueue(ctx.applicationContext, ExistingPeriodicWorkPolicy.UPDATE)
        else WorkManager.getInstance(ctx.applicationContext).cancelUniqueWork(WORK)
    }

    suspend fun run(ctx: Context) {
        if (!enabled || Auth.token == null || Auth.isGuest) return
        try { Streak.set(Net.api.streak().data) } catch (e: CancellationException) { throw e } catch (_: Exception) {}
        Streak.refreshDay()
        val n = Streak.current
        if (n <= 0 || Streak.hot) return
        val day = (System.currentTimeMillis() + REM_WIB_MS) / REM_DAY_MS
        if (prefs.getLong("last", -1L) == day) return
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled()) return
        val open = Intent(ctx, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP }
        val pi = PendingIntent.getActivity(ctx, NOTIF_ID, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val body = trc(ctx, "Streak $n harimu menunggu. Baca satu chapter sebelum tengah malam (WIB) supaya tidak putus.")
        val notif = NotificationCompat.Builder(ctx, Updates.SOCIAL).setSmallIcon(R.drawable.ic_notif).setAutoCancel(true).setContentIntent(pi)
            .setContentTitle(trc(ctx, "Apimu belum menyala hari ini")).setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body)).build()
        if (runCatching { nm.notify(NOTIF_ID, notif) }.isSuccess) prefs.edit().putLong("last", day).apply()
    }
}

class StreakReminderWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        StreakReminder.run(applicationContext)
        return Result.success()
    }
}
