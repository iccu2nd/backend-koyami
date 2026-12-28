package id.koyami.app

import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Komik yang dipilih untuk dibagikan di chat umum (belum terkirim). */
class ComicRef(val id: String, val provider: String, val title: String, val cover: String)

private const val CHAT_COMIC_TAG_MAX = 300
private const val COMIC_PREFIX = "koyami://komik?"

/** Tautan komik (satu baris) yang ditempel di akhir pesan chat. */
fun comicTag(c: ComicRef): String = ComicShare.encode(Series(id = c.id, provider = c.provider, title = c.title, cover = c.cover), CHAT_COMIC_TAG_MAX)

/** Pisahkan isi pesan menjadi (teks pendamping, komik yang dibagikan atau null). */
fun splitComic(body: String): Pair<String, SharedComic?> {
    val lines = body.lines()
    val i = lines.indexOfLast { it.trim().startsWith(COMIC_PREFIX) }
    if (i < 0) return body to null
    val c = ComicShare.decode(lines[i].trim()) ?: return body to null
    val caption = lines.filterIndexed { k, _ -> k != i }.joinToString("\n").trim()
    return caption to c
}

/** Teks polos pesan (untuk kutipan, salin, dan pratinjau): tautan komik diganti "Komik: judul". */
/** Tag disimpan sebagai `@[Nama|id]`; ditampilkan sebagai `@Nama`. */
val TAG_RE = Regex("""@\[([^\]|\n]{1,40})\|(\d{1,10})\]""")
fun plainTags(text: String): String = TAG_RE.replace(text) { "@" + it.groupValues[1] }

fun plainChat(body: String): String {
    val (caption, comic) = splitComic(plainTags(body))
    if (comic == null) return plainTags(body)
    val label = "Komik: ${comic.title.ifBlank { "tanpa judul" }}"
    return if (caption.isBlank()) label else "$label\n$caption"
}

/** Pratinjau komik yang menunggu dikirim, di atas kolom tulis. */
@Composable
fun ComicDraft(c: ComicRef, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x33000000)).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(36.dp).height(52.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF2C2C2E))) {
            if (c.cover.isNotBlank()) Img(c.cover, c.provider, Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text("Komik", color = Muted, fontSize = 11.sp)
            Text(c.title.ifBlank { "Komik" }, color = TextMain, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(Ic.Close, "Hapus komik", tint = Muted, modifier = Modifier.size(32.dp).clickable(onClick = onRemove).padding(8.dp))
    }
}

/** Pilih komik untuk dibagikan: cari judul di server, atau pilih dari pustaka (bookmark dan riwayat baca). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ComicPicker(onPick: (ComicRef) -> Unit, onDismiss: () -> Unit) {
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Series>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val typed = q.trim()
    val library = remember { Library.entries.values.sortedWith(compareByDescending<LibEntry> { it.bookmarked }.thenByDescending { it.readAt }) }
    LaunchedEffect(typed) {
        failed = false
        if (typed.length < 2) { results = emptyList(); loading = false; return@LaunchedEffect }
        loading = true
        delay(400)
        try { results = Net.search(typed) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { results = emptyList(); failed = true }
        loading = false
    }
    val rows = if (typed.length >= 2) results.map { ComicRef(it.id, it.provider, it.title, it.cover) }
        else library.map { ComicRef(it.id, it.provider, it.title, it.cover) }
    androidx.compose.material3.ModalBottomSheet(
        onDismiss, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), containerColor = Color(0xFF1E1E1E), contentColor = Color.White
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.55f)) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                Row(
                    Modifier.weight(1f).height(40.dp).clip(CircleShape).background(CardBg).padding(start = 14.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Ic.Search, null, tint = Muted, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f), Alignment.CenterStart) {
                        if (q.isEmpty()) Text("Cari judul komik", color = Muted, fontSize = 14.sp, maxLines = 1)
                        BasicTextField(
                            q, { q = it.take(60) }, Modifier.fillMaxWidth(), singleLine = true,
                            textStyle = LocalTextStyle.current.copy(color = TextMain, fontSize = 14.sp),
                            cursorBrush = SolidColor(Accent)
                        )
                    }
                    if (loading) CircularProgressIndicator(Modifier.padding(end = 10.dp).size(18.dp), Color.White, strokeWidth = 2.dp)
                    else if (q.isNotEmpty()) Icon(Ic.Close, "Hapus", tint = Muted, modifier = Modifier.size(36.dp).clip(CircleShape).clickable { q = "" }.padding(9.dp))
                }
            }
            when {
                rows.isEmpty() && loading -> Spacer(Modifier.weight(1f))
                rows.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth().padding(32.dp), Alignment.Center) {
                    Text(
                        when {
                            failed -> "Gagal mencari. Coba lagi."
                            typed.length >= 2 -> "Komik tidak ditemukan."
                            else -> "Belum ada komik di pustaka. Ketik judul untuk mencari."
                        },
                        color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center
                    )
                }
                else -> LazyVerticalGrid(
                    GridCells.Adaptive(76.dp), Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(rows, key = { "${it.provider}:${it.id}" }) { c ->
                        Column(Modifier.pressScale(0.95f).clip(RoundedCornerShape(10.dp)).clickable { onPick(c) }) {
                            Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(CardBg)) {
                                if (c.cover.isNotBlank()) Img(c.cover, c.provider, Modifier.fillMaxSize())
                            }
                            Text(c.title.ifBlank { "Komik" }, color = TextMain, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        }
    }
}
