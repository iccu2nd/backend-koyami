package id.koyami.app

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    val user = Auth.user
    if (user == null) { Box(Modifier.fillMaxSize().background(ProfBg)); return }
    val scope = rememberCoroutineScope()
    var notice by remember { mutableStateOf<String?>(null) }

    fun setVisibility(v: String) {
        val old = user.profileVisibility
        if (v == old) return
        Auth.setting({ it.copy(profileVisibility = v) }, { it.copy(profileVisibility = old) }, { Net.api.updateProfile(ProfileReq(profileVisibility = v)).data }) { err ->
            if (err != null) notice = err.friendly()
        }
    }

    fun setReadingHidden(hidden: Boolean) {
        // Saklar berpindah seketika; server menyusul di latar belakang (gagal -> saklar kembali + pesan error).
        Auth.setting({ it.copy(readingHidden = hidden) }, { it.copy(readingHidden = !hidden) }, { Net.api.updateProfile(ProfileReq(readingHidden = hidden)).data }) { err ->
            if (err != null) notice = err.friendly()
        }
    }

    fun setFavoritesHidden(hidden: Boolean) {
        Auth.setting({ it.copy(favoritesHidden = hidden) }, { it.copy(favoritesHidden = !hidden) }, { Net.api.updateProfile(ProfileReq(favoritesHidden = hidden)).data }) { err ->
            if (err != null) notice = err.friendly()
        }
    }

    fun setLastSeenHidden(hidden: Boolean) {
        Auth.setting({ it.copy(lastSeenHidden = hidden) }, { it.copy(lastSeenHidden = !hidden) }, { Net.api.updateProfile(ProfileReq(lastSeenHidden = hidden)).data }) { err ->
            if (err != null) notice = err.friendly() else scope.launch { FriendStore.refresh() }
        }
    }

    Column(Modifier.fillMaxSize().background(ProfBg)) {
        SubTopBar("Privasi", onBack)
        Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
                // Gaya sama dengan Pengaturan Aplikasi: judul bagian di atas, isinya dalam kartu membulat.
                SetHeader("Profil publik")
                SetCard {
                    SetSwitch("Akun privat", "Hanya teman yang dapat melihat profile kamu", user.profileVisibility != "public") { setVisibility(if (it) "friends" else "public") }
                    SetDivider()
                    SetSwitch("Sembunyikan History", "Sembunyikan riwayat baca", user.readingHidden) { setReadingHidden(it) }
                    SetDivider()
                    SetSwitch("Sembunyikan Favorit", "Sembunyikan favorit", user.favoritesHidden) { setFavoritesHidden(it) }
                }
                SetHeader("Aktivitas")
                SetCard {
                    SetSwitch("Sembunyikan terakhir dilihat", "Sembunyikan status online kamu dan teman", user.lastSeenHidden) { setLastSeenHidden(it) }
                }
                BlockedUsersSection()
                notice?.let { text ->
                    Text(text, color = TextMain, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 20.dp).border(1.dp, Color.White, androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).padding(12.dp))
                }
            }
        }
    }
}

/** Daftar pengguna yang kamu blokir, dengan tombol buka blokir. */
@Composable
private fun BlockedUsersSection() {
    val ids = FriendStore.blocked.toList().sorted()
    var info by remember { mutableStateOf<Map<Long, PublicUser?>>(emptyMap()) }
    LaunchedEffect(Unit) { FriendStore.refresh() }
    LaunchedEffect(ids) {
        ids.filter { it !in info }.forEach { id ->
            val u = try { Net.api.user(id).data } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
            info = info + (id to u)
        }
    }
    SetHeader("Pengguna diblokir")
    SetCard {
        if (ids.isEmpty()) Text("Belum ada yang diblokir", color = ProfMuted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(16.dp))
        ids.forEachIndexed { i, id ->
            val u = info[id]
            if (i > 0) SetDivider()
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (u != null) FramedAvatar(u.id, u.name, u.avatarV, 40.dp, "")
                else Box(Modifier.size(40.dp).background(ProfBg, androidx.compose.foundation.shape.CircleShape))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(u?.name ?: "Pengguna #$id", color = TextMain, fontSize = 15.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                TextButton({ FriendStore.unblock(id) }) { Text("Buka blokir", color = Accent) }
            }
        }
    }
}
