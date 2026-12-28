package id.koyami.app

import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val FOLDER_NAME_MAX = 30

@Composable
private fun FolderRow(icon: ImageVector, label: String, trailing: String?, selected: Boolean, danger: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val ink = if (danger) PopupRed else if (selected) OnAccent else Color.White
    Row(
        Modifier.fillMaxWidth().height(56.dp).clip(shape)
            .background(if (selected) Accent else if (danger) PopupRed.copy(alpha = 0.10f) else Color(0xFF2C2C2C))
            .clickable(onClick = onClick).padding(start = 10.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(ink.copy(alpha = 0.10f)), Alignment.Center) {
            Icon(icon, null, tint = ink, modifier = Modifier.size(20.dp))
        }
        Text(label, color = ink, fontSize = 15.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 12.dp))
        if (trailing != null) Text(trailing, color = if (selected) OnAccent.copy(alpha = 0.6f) else Muted, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(start = 10.dp))
        if (selected) Icon(Ic.Check, null, tint = OnAccent, modifier = Modifier.padding(start = 10.dp).size(18.dp))
    }
}

@Composable
fun FolderPickerDialog(current: String?, saved: Boolean, onPick: (String?) -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    var creating by remember { mutableStateOf(false) }
    if (creating) FolderNameDialog("Folder Baru", "", "Buat", { creating = false }) { name -> onPick(Library.createFolder(name).id) }
    else {
        val folders = Library.folders
        val counts = Library.entries.values.filter { it.bookmarked && it.folder != null }.groupingBy { it.folder }.eachCount()
        val here = current?.takeIf { id -> folders.any { it.id == id } }
        Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
            val shape = RoundedCornerShape(26.dp)
            Column(
                Modifier.padding(horizontal = 28.dp).widthIn(max = 380.dp).fillMaxWidth().clip(shape)
                    .background(CardBg).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Simpan ke Folder", color = TextMain, fontSize = 18.sp, modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 4.dp))
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FolderRow(Ic.Folder, "Tanpa Folder", null, saved && here == null) { onPick(null) }
                    folders.forEach { f -> FolderRow(Ic.Folder, f.name, "${counts[f.id] ?: 0} manga", here == f.id) { onPick(f.id) } }
                }
                HorizontalDivider(color = Line)
                FolderRow(Ic.FolderPlus, "Buat Folder Baru", null, false) { creating = true }
                if (saved) FolderRow(Ic.Trash, "Hapus dari Koleksi", null, false, danger = true, onClick = onRemove)
            }
        }
    }
}

@Composable
fun FolderNameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onSubmit: suspend (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    KoPopup(title, onDismiss, confirm = confirm, dismiss = "Batal", cancelable = !busy, onConfirm = {
        val n = name.trim()
        if (n.isNotEmpty() && !busy) {
            busy = true; err = null
            scope.launch {
                try { onSubmit(n); onDismiss() }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { err = e.friendly() }
                finally { busy = false }
            }
        }
    }) {
        OutlinedTextField(name, { if (it.length <= FOLDER_NAME_MAX) name = it }, Modifier.fillMaxWidth().padding(top = 16.dp), singleLine = true, shape = R6, enabled = !busy,
            placeholder = { Text("Nama folder", color = Muted) }, colors = fieldColors())
        err?.let { Text(it, color = PopupRed, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) }
    }
}

@Composable
fun FolderActions(syncing: Boolean, onSync: () -> Unit) {
    var creating by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.clip(CircleShape).background(CardBg).clickable { creating = true }.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Ic.FolderPlus, null, tint = TextMain, modifier = Modifier.size(18.dp))
            Text("Buat Folder", color = TextMain, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
        }
        Spacer(Modifier.weight(1f))
        Text(if (syncing) "Menyinkronkan..." else "Sinkronkan", color = Muted, fontSize = 13.sp, modifier = Modifier.clip(CircleShape).clickable(enabled = !syncing, onClick = onSync).padding(horizontal = 12.dp, vertical = 9.dp))
    }
    if (creating) FolderNameDialog("Folder Baru", "", "Buat", { creating = false }) { name -> Library.createFolder(name) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderCard(folder: LibFolder, count: Int, onOpen: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<LibFolder?>(null) }
    var deleting by remember { mutableStateOf<LibFolder?>(null) }
    val shape = RoundedCornerShape(14.dp)
    Box {
        Column(Modifier.fillMaxWidth().clip(shape).background(CardBg).combinedClickable(onLongClick = { menu = true }, onClick = onOpen).padding(14.dp)) {
            Icon(Ic.Folder, null, tint = TextMain, modifier = Modifier.size(34.dp))
            Text(folder.name, color = TextMain, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 12.dp))
            Text("$count komik", color = Muted, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
        }
        KoMenu(menu, { menu = false }) {
            KoMenuItem("Ubah nama", Ic.Edit) { menu = false; renaming = folder }
            KoMenuItem("Hapus folder", Ic.Trash, danger = true) { menu = false; deleting = folder }
        }
    }
    FolderDialogs(renaming, deleting, { renaming = null; deleting = null }) { }
}

@Composable
private fun FolderDialogs(renaming: LibFolder?, deleting: LibFolder?, onClose: () -> Unit, onDeleted: (String) -> Unit) {
    renaming?.let { f -> FolderNameDialog("Ubah Nama Folder", f.name, "Simpan", onClose) { name -> Library.renameFolder(f.id, name) } }
    deleting?.let { f ->
        KoPopup("Hapus folder?", onClose, message = "Folder \"${f.name}\" akan dihapus. Komik di dalamnya tetap ada di Bookmark.", confirm = "Hapus", dismiss = "Batal", danger = true, onConfirm = {
            onClose()
            Library.deleteFolder(f.id)
            onDeleted(f.id)
        })
    }
}

@Composable
fun FolderHeader(folder: LibFolder, count: Int, onBack: () -> Unit, onDeleted: () -> Unit) {
    var renaming by remember { mutableStateOf<LibFolder?>(null) }
    var deleting by remember { mutableStateOf<LibFolder?>(null) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Ic.Left, "Kembali", tint = TextMain) }
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(folder.name, color = TextMain, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("$count komik", color = Muted, fontSize = 12.sp)
            }
            IconButton({ renaming = folder }) { Icon(Ic.Edit, "Ubah nama", tint = TextMain, modifier = Modifier.size(22.dp)) }
            IconButton({ deleting = folder }) { Icon(Ic.Trash, "Hapus folder", tint = PopupRed, modifier = Modifier.size(22.dp)) }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
    }
    FolderDialogs(renaming, deleting, { renaming = null; deleting = null }) { onDeleted() }
}
