package id.koyami.app

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object UserCache {
    private const val MAX = 150
    private var prefs: SharedPreferences? = null
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
    fun init(ctx: Context) { prefs = ctx.applicationContext.getSharedPreferences("user_cache", Context.MODE_PRIVATE) }
    operator fun get(id: Long): PublicUser? = prefs?.getString("$id", null)?.let { runCatching { json.decodeFromString<PublicUser>(it) }.getOrNull() }
    fun put(u: PublicUser) {
        val p = prefs ?: return
        val edit = p.edit()
        if (!p.contains("${u.id}") && p.all.size >= MAX) edit.clear()
        edit.putString("${u.id}", json.encodeToString(u)).apply()
    }
}
