@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package id.koyami.app

import androidx.compose.foundation.shape.RoundedCornerShape
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException

private val Outline = Color(0xFF3A3A3C)

/** Pengaturan Profil: foto, nama (nickname), dan username. */
@Composable
fun ProfileEditScreen(onBack: () -> Unit, onStyle: () -> Unit = {}) {
    val user = Auth.user
    if (user == null) { Box(Modifier.fillMaxSize().background(ProfBg)); return }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var busy by remember { mutableStateOf(false) }     // upload/hapus foto -> spinner di foto
    var saving by remember { mutableStateOf(false) }   // simpan nama/username -> spinner di tombol dialog
    var notice by remember { mutableStateOf<String?>(null) }   // pesan gagal
    var photoMenu by remember { mutableStateOf(false) }
    var editName by remember { mutableStateOf(false) }
    var editBio by remember { mutableStateOf(false) }
    var editGender by remember { mutableStateOf(false) }
    var dialogErr by remember { mutableStateOf<String?>(null) }


    fun upload(bytes: ByteArray) {
        busy = true; notice = null
        val oldV = user.avatarV
        val oldLocal = Auth.localAvatar
        val cacheDir = ctx.cacheDir
        kotlinx.coroutines.MainScope().launch {
            try {
                val file = withContext(Dispatchers.IO) { java.io.File(cacheDir, "avatar_${System.currentTimeMillis()}.jpg").apply { writeBytes(bytes) } }
                Auth.localAvatar = user.id to Uri.fromFile(file).toString()
                Auth.previewAvatar(oldV.coerceAtLeast(1))
                val fresh = Net.api.putAvatar(bytes.toRequestBody("image/jpeg".toMediaType())).data
                if (Auth.user?.id == fresh.id) Auth.update(fresh)
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                Auth.localAvatar = oldLocal
                Auth.previewAvatar(oldV)
                notice = e.friendly()
            } finally { busy = false }
        }
    }
    var avatarUri by remember { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        avatarUri = uri
    }
    fun removePhoto() {
        val oldV = user.avatarV
        Auth.localAvatar = null
        Auth.setting({ it.copy(avatarV = 0) }, { it.copy(avatarV = oldV) }, { Net.api.deleteAvatar().data }) { err ->
            if (err != null) notice = err.friendly()
        }
    }

    /** Simpan nama / username. Berhasil -> tutup dialog; gagal -> pesan tampil di dalam dialog. */
    fun save(req: ProfileReq, onOk: () -> Unit) {
        if (req.username == null) {
            // Nama & bio: tampil dan dialog tertutup seketika; server menyusul (gagal -> nilai lama kembali + pesan error).
            val before = user
            Auth.setting(
                { it.copy(displayName = req.displayName ?: it.displayName, bio = req.bio ?: it.bio, gender = req.gender ?: it.gender) },
                { it.copy(displayName = if (req.displayName != null) before.displayName else it.displayName, bio = if (req.bio != null) before.bio else it.bio, gender = if (req.gender != null) before.gender else it.gender) },
                { Net.api.updateProfile(req).data }
            ) { err -> if (err != null) notice = err.friendly() }
            onOk()
            return
        }
        // Username: harus dikonfirmasi server (unik + cooldown), jadi tetap ditunggu.
        saving = true; dialogErr = null
        scope.launch {
            try {
                Auth.update(Net.api.updateProfile(req).data)
                onOk()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                dialogErr = e.friendly()
                // 429 = cooldown masih jalan menurut server (mis. diganti dari perangkat lain): selaraskan waktu lokal.
                if (e is HttpException && e.code() == 429) runCatching { Auth.update(Net.api.me().data) }
            } finally { saving = false }
        }
    }

    fun toggleVerified(hiddenNow: Boolean) {
        val show = hiddenNow // sedang tersembunyi -> tampilkan
        Auth.setting({ it.copy(verifiedHidden = !show) }, { it.copy(verifiedHidden = show) }, { Net.api.updateProfile(ProfileReq(verifiedHidden = !show)).data }) { err ->
            if (err != null) notice = err.friendly()
        }
    }

    Column(Modifier.fillMaxSize().background(ProfBg)) { // inset sudah diberikan Scaffold; jangan dobel
        Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Ic.Left, "Kembali", tint = TextMain) }
            Text("Pengaturan Profil", color = TextMain, fontSize = 20.sp)
        }
        Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 20.dp, bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // ---- foto (gaya TikTok): ikon di tengah foto + teks "Ubah foto"; ketuk untuk ganti/hapus
                // tanpa clip: ornamen frame bergambar menggambar di luar kotak avatar; beri ruang agar tidak menimpa teks di bawahnya
                Box(
                    Modifier.padding(vertical = if (isArtFrame(user.frame)) (if (isBigArt(user.frame)) 30.dp else 22.dp) else 0.dp).size(96.dp)
                        .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, enabled = !busy) { photoMenu = true },
                    Alignment.Center
                ) {
                    FramedAvatar(user.id, user.name, user.avatarV, 96.dp, user.frame)
                    Box(Modifier.size(96.dp).clip(CircleShape).background(Color(0x66000000)), Alignment.Center) {
                        if (busy) CircularProgressIndicator(Modifier.size(28.dp), color = TextMain, strokeWidth = 3.dp)
                        else Icon(Ic.Image, "Ubah foto", tint = TextMain, modifier = Modifier.size(30.dp))
                    }
                }
                Text("Ubah foto", color = TextMain, fontSize = 15.sp,
                    modifier = Modifier.padding(top = 10.dp, bottom = 20.dp).clip(R6).clickable(enabled = !busy) { photoMenu = true }.padding(horizontal = 10.dp, vertical = 4.dp))

                notice?.let { text ->
                    Text(text, color = TextMain, fontSize = 13.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp).border(1.dp, Color.White, R6).padding(10.dp))
                }

                // ---- nama
                TkCard {
                    TkRow("Nama", user.name, onClick = { dialogErr = null; editName = true })
                }

                // ---- info dasar
                Box(Modifier.fillMaxWidth()) { SetHeader("Info dasar") }
                TkCard {
                    TkRow("Bio", user.bio.ifBlank { "Tambahkan bio" }, empty = user.bio.isBlank(), maxLines = 2, onClick = { dialogErr = null; editBio = true })
                    TkRow("Gender", when (user.gender) { "male" -> "Cowok"; "female" -> "Cewek"; else -> "Pilih gender" }, empty = user.gender.isBlank(),
                        valueColor = if (user.gender == "male") Color(0xFF7FB0F0) else Color(0xFFF2799F), onClick = { editGender = true })
                }

                // ---- tampilan (Plus / verified)
                if (user.premium || user.verified) {
                    Box(Modifier.fillMaxWidth()) { SetHeader("Tampilan") }
                    TkCard {
                        if (user.premium) TkRow("Premium", "Tema dan frame avatar", onClick = onStyle)
                        if (user.verified) Row(Modifier.fillMaxWidth().clickable { toggleVerified(user.verifiedHidden) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Centang verified", color = TextMain, fontSize = 15.sp, modifier = Modifier.weight(1f))
                            Switch(!user.verifiedHidden, { toggleVerified(user.verifiedHidden) })
                        }
                    }
                    if (user.verified) Text("Matikan untuk menyembunyikan centang di profil dan komentarmu.", color = ProfMuted, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 8.dp))
                }
            }
        }
    }

    avatarUri?.let { u -> AvatarCropDialog(u, { avatarUri = null }) { bytes -> avatarUri = null; upload(bytes) } }

    // ---------------------------------------------------------------- dialog foto
    if (photoMenu) AlertDialog(
        onDismissRequest = { photoMenu = false }, containerColor = ProfCard, shape = RoundedCornerShape(20.dp),
        title = { Text("Foto profil", color = TextMain) },
        text = {
            Column {
                MenuItem("Pilih dari galeri") { photoMenu = false; picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                if (user.avatarV > 0) MenuItem("Hapus foto") { photoMenu = false; removePhoto() }
            }
        },
        confirmButton = {}, dismissButton = { TextButton({ photoMenu = false }) { Text("Batal", color = ProfMuted) } }
    )

    // ---------------------------------------------------------------- dialog nama
    if (editName) {
        var v by remember { mutableStateOf(user.displayName.ifBlank { user.username }) }
        AlertDialog(
            onDismissRequest = { if (!saving) editName = false }, containerColor = ProfCard, shape = RoundedCornerShape(20.dp),
            title = { Text("Ubah nama", color = TextMain) },
            text = {
                Column {
                    OutlinedTextField(v, { if (it.length <= 30) v = it }, singleLine = true, shape = R6, modifier = Modifier.fillMaxWidth(), colors = fieldColors())
                    Text("${v.length}/30", color = ProfMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                    dialogErr?.let { Text(it, color = TextMain, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp)) }
                }
            },
            confirmButton = {
                TextButton({ save(ProfileReq(displayName = v.trim())) { editName = false } }, enabled = !saving && v.isNotBlank() && v.trim() != user.name) {
                    if (saving) BtnSpinner() else Text("Simpan", color = TextMain)
                }
            },
            dismissButton = { TextButton({ editName = false }, enabled = !saving) { Text("Batal", color = ProfMuted) } }
        )
    }

    // ---------------------------------------------------------------- dialog bio
    if (editBio) {
        var v by remember { mutableStateOf(user.bio) }
        AlertDialog(
            onDismissRequest = { if (!saving) editBio = false }, containerColor = ProfCard, shape = RoundedCornerShape(20.dp),
            title = { Text("Ubah bio", color = TextMain) },
            text = {
                Column {
                    OutlinedTextField(
                        v, { if (it.length <= 150 && it.count { c -> c == '\n' } <= 2) v = it },
                        minLines = 3, maxLines = 5, shape = R6, modifier = Modifier.fillMaxWidth(), colors = fieldColors(),
                        placeholder = { Text("Tulis sesuatu tentangmu…", color = ProfMuted) }
                    )
                    Text("${v.length}/150  ·  Maksimal 3 baris. Kosongkan untuk menghapus.", color = ProfMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                    dialogErr?.let { Text(it, color = TextMain, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp)) }
                }
            },
            confirmButton = {
                TextButton({ save(ProfileReq(bio = v.trim())) { editBio = false } }, enabled = !saving && v.trim() != user.bio) {
                    if (saving) BtnSpinner() else Text("Simpan", color = TextMain)
                }
            },
            dismissButton = { TextButton({ editBio = false }, enabled = !saving) { Text("Batal", color = ProfMuted) } }
        )
    }

    if (editGender) {
        AlertDialog(
            onDismissRequest = { editGender = false }, containerColor = ProfCard, shape = RoundedCornerShape(20.dp),
            title = { Text("Pilih gender", color = TextMain) },
            text = {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(Triple("male", "Cowok", Ic.Male), Triple("female", "Cewek", Ic.Female)).forEach { (key, label, ic) ->
                        val on = user.gender == key
                        val tint = if (key == "male") Color(0xFF7FB0F0) else Color(0xFFF2799F)
                        Column(
                            Modifier.weight(1f).clip(R6).background(if (on) tint.copy(alpha = 0.16f) else Color(0x0FFFFFFF)).border(1.5.dp, if (on) tint else ProfLine, R6)
                                .clickable { if (on) editGender = false else save(ProfileReq(gender = key)) { editGender = false } }.padding(vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(ic, label, tint = tint, modifier = Modifier.size(34.dp))
                            Text(label, color = TextMain, fontSize = 15.sp)
                        }
                    }
                }
            },
            confirmButton = { if (user.gender.isNotEmpty()) TextButton({ save(ProfileReq(gender = "")) { editGender = false } }) { Text("Kosongkan", color = ProfMuted) } },
            dismissButton = { TextButton({ editGender = false }) { Text("Batal", color = ProfMuted) } }
        )
    }

}

/** Baris info rata kiri-kanan: label kecil di atas, nilai di bawah, ikon pensil di kanan (gembok bila terkunci). */
/** Spinner kecil pengganti teks tombol saat menyimpan. */
@Composable
private fun BtnSpinner() = CircularProgressIndicator(Modifier.size(18.dp), color = TextMain, strokeWidth = 2.dp)

/** Kartu pengelompokan gaya TikTok: sudut besar, tanpa garis tepi dan tanpa pemisah. */
@Composable
private fun TkCard(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().glowCard(RoundedCornerShape(16.dp)), content = content)

/** Baris pengaturan: label di kiri, nilai di kolom kanan, panah di ujung (gembok bila terkunci). */
@Composable
private fun TkRow(label: String, value: String, onClick: () -> Unit, empty: Boolean = false, locked: Boolean = false, valueColor: Color = TextMain, maxLines: Int = 1) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = TextMain, fontSize = 15.sp, modifier = Modifier.width(104.dp))
        Text(value, color = if (empty) ProfMuted else valueColor, fontSize = 15.sp,
            maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Icon(if (locked) Ic.Lock else Ic.Right, null, tint = ProfMuted, modifier = Modifier.padding(start = 8.dp).size(18.dp))
    }
}

@Composable
private fun MenuItem(text: String, onClick: () -> Unit) =
    Text(text, color = TextMain, fontSize = 16.sp, modifier = Modifier.fillMaxWidth().clip(R6).clickable(onClick = onClick).padding(vertical = 14.dp, horizontal = 4.dp))

@Composable
internal fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White, unfocusedTextColor = Color.White, disabledTextColor = ProfMuted,
    focusedBorderColor = Color.White, unfocusedBorderColor = Outline, disabledBorderColor = ProfLine, errorBorderColor = Color.White,
    cursorColor = Color.White, errorCursorColor = Color.White, errorTextColor = Color.White
)
