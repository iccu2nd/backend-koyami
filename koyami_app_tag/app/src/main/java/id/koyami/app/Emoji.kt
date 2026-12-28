package id.koyami.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

// Emoji gaya iOS: gambar dari paket emoji-datasource-apple (jsDelivr), di-cache Coil.
private const val EMOJI_PKG = "https://cdn.jsdelivr.net/npm/emoji-datasource-apple@16.0.0"
private const val EMOJI_DATA = "https://cdnjs.cloudflare.com/ajax/libs/emoji-datasource-apple/16.0.0/emoji.json"

// ---------------------------------------------------------------- deteksi
/** Simbol BMP yang tampil sebagai emoji walau tanpa FE0F. */
private val DEFAULT_EMOJI: Set<Int> = buildSet {
    addAll(0x23E9..0x23EC); addAll(0x2648..0x2653); addAll(0x2753..0x2755); addAll(0x2795..0x2797)
    addAll(listOf(0x231A, 0x231B, 0x23F0, 0x23F3, 0x25FD, 0x25FE, 0x2614, 0x2615, 0x267F, 0x2693, 0x26A1, 0x26AA, 0x26AB, 0x26BD, 0x26BE,
        0x26C4, 0x26C5, 0x26CE, 0x26D4, 0x26EA, 0x26F2, 0x26F3, 0x26F5, 0x26FA, 0x26FD, 0x2705, 0x270A, 0x270B, 0x2728, 0x274C, 0x274E,
        0x2757, 0x27B0, 0x27BF, 0x2B1B, 0x2B1C, 0x2B50, 0x2B55))
}

private fun cpAt(s: String, i: Int): Int = if (i < s.length) s.codePointAt(i) else -1

/** Akhir satu elemen emoji yang mulai di [i], atau -1. */
private fun elementEnd(s: String, i: Int, joined: Boolean): Int {
    val cp = cpAt(s, i)
    if (cp < 0) return -1
    var j = i + Character.charCount(cp)
    val next = cpAt(s, j)
    val symbol = cp in 0x2000..0x2BFF || cp == 0xA9 || cp == 0xAE || cp == 0x3030 || cp == 0x303D || cp == 0x3297 || cp == 0x3299
    val ok = cp in 0x1F000..0x1FAFF || cp in DEFAULT_EMOJI || (symbol && (joined || next == 0xFE0F || next in 0x1F3FB..0x1F3FF))
    if (!ok) return -1
    if (cpAt(s, j) == 0xFE0F) j++
    if (cpAt(s, j) in 0x1F3FB..0x1F3FF) j += 2
    while (cpAt(s, j) in 0xE0020..0xE007F) j += 2
    return j
}

fun emojiRanges(s: String): List<IntRange> {
    val out = ArrayList<IntRange>()
    var i = 0
    while (i < s.length) {
        val cp = s.codePointAt(i)
        var end = -1
        if (cp in 0x1F1E6..0x1F1FF) {
            end = if (cpAt(s, i + 2) in 0x1F1E6..0x1F1FF) i + 4 else i + 2
        } else if (cp == '#'.code || cp == '*'.code || cp in '0'.code..'9'.code) {
            var j = i + 1
            if (cpAt(s, j) == 0xFE0F) j++
            if (cpAt(s, j) == 0x20E3) end = j + 1
        } else {
            end = elementEnd(s, i, false)
            while (end > 0 && cpAt(s, end) == 0x200D) {
                val n = elementEnd(s, end + 1, true)
                if (n < 0) break
                end = n
            }
        }
        if (end > 0) { out += i until end; i = end } else i += Character.charCount(cp)
    }
    return out
}

/** true bila pesan hanya berisi 1-3 emoji (ditampilkan besar seperti di iMessage). */
fun isJumboEmoji(s: String): Boolean {
    val t = s.filterNot { it.isWhitespace() }
    val r = emojiRanges(t)
    return r.size in 1..3 && r.sumOf { it.last - it.first + 1 } == t.length
}

private fun unified(e: String): String {
    val parts = ArrayList<String>()
    var i = 0
    while (i < e.length) { val cp = e.codePointAt(i); parts += "%04x".format(java.util.Locale.US, cp); i += Character.charCount(cp) }
    return parts.joinToString("-")
}

// ---------------------------------------------------------------- tampilan teks
@Composable
private fun EmojiImage(emoji: String, modifier: Modifier = Modifier) {
    var failed by remember(emoji) { mutableStateOf(false) }
    if (failed) androidx.compose.material3.Text(emoji, modifier, fontSize = 18.sp)
    else AsyncImage("$EMOJI_PKG/img/apple/64/${unified(emoji)}.png", emoji, modifier, onError = { failed = true })
}

/** Ganti emoji di [src] dengan gambar. Panjang teks tidak berubah, jadi posisi tautan dan tag tetap pas. */
@Composable
fun emojify(src: AnnotatedString): Pair<AnnotatedString, Map<String, InlineTextContent>> = remember(src) {
    val skip = src.getStringAnnotations(0, src.length)
    val ranges = emojiRanges(src.text).filter { r -> skip.none { r.first < it.end && r.last >= it.start } }
    if (ranges.isEmpty()) return@remember src to emptyMap<String, InlineTextContent>()
    val map = HashMap<String, InlineTextContent>()
    val out = buildAnnotatedString {
        var last = 0
        for (r in ranges) {
            val e = src.text.substring(r.first, r.last + 1)
            append(src.subSequence(last, r.first))
            appendInlineContent(e, e)
            map[e] = InlineTextContent(Placeholder(1.25.em, 1.25.em, PlaceholderVerticalAlign.TextCenter)) { EmojiImage(e, Modifier.fillMaxSize()) }
            last = r.last + 1
        }
        append(src.subSequence(last, src.length))
    }
    out to map
}

/** Teks buatan pengguna dengan emoji iOS (tidak diterjemahkan). */
@Composable
fun EmojiText(
    text: String, color: Color, fontSize: TextUnit, modifier: Modifier = Modifier, lineHeight: TextUnit = TextUnit.Unspecified,
    maxLines: Int = Int.MAX_VALUE, overflow: TextOverflow = TextOverflow.Clip
) {
    val (shown, inline) = emojify(remember(text) { AnnotatedString(text) })
    androidx.compose.material3.Text(shown, modifier, color = color, fontSize = fontSize, lineHeight = lineHeight,
        maxLines = maxLines, overflow = overflow, inlineContent = inline)
}

// ---------------------------------------------------------------- katalog
private data class EmojiItem(val char: String, val name: String, val category: String, val order: Int)

private object EmojiStore {
    var items by mutableStateOf<List<EmojiItem>>(emptyList())
    var failed by mutableStateOf(false)

    suspend fun load(ctx: Context) {
        if (items.isNotEmpty()) return
        failed = false
        val list = withContext(Dispatchers.IO) {
            val file = java.io.File(ctx.filesDir, "emoji_16.json")
            runCatching {
                if (file.exists()) parse(file.readText()) else {
                    val body = okhttp3.OkHttpClient().newCall(okhttp3.Request.Builder().url(EMOJI_DATA).build()).execute().use {
                        check(it.isSuccessful); it.body!!.string()
                    }
                    parse(body).also { file.writeText(body) }
                }
            }.getOrElse { file.delete(); emptyList() }
        }
        items = list
        failed = list.isEmpty()
    }

    private fun parse(json: String): List<EmojiItem> = Json.parseToJsonElement(json).jsonArray.mapNotNull { el ->
        val o = el.jsonObject
        fun str(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
        if ((o["has_img_apple"] as? JsonPrimitive)?.booleanOrNull == false) return@mapNotNull null
        val char = str("unified").split("-").joinToString("") { String(Character.toChars(it.toInt(16))) }
        val names = (o["short_names"] as? JsonArray)?.joinToString(" ") { it.jsonPrimitive.content }.orEmpty()
        EmojiItem(char, "${str("name")} $names".lowercase(java.util.Locale.US), str("category"), str("sort_order").toIntOrNull() ?: 0)
    }.sortedBy { it.order }
}

private val CATEGORIES = listOf(
    "Smileys & Emotion" to "😀", "People & Body" to "👋", "Animals & Nature" to "🐻", "Food & Drink" to "🍔",
    "Travel & Places" to "🚗", "Activities" to "⚽", "Objects" to "💡", "Symbols" to "❤️", "Flags" to "🏁"
)

// ---------------------------------------------------------------- picker
/** Penghubung picker ke kolom tulis: ComposerBar mengisi [insert]. */
class EmojiTarget { var insert: (String) -> Unit = {} }

@Composable
private fun EmojiPanel(target: EmojiTarget) {
    val ctx = LocalContext.current
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(retry) { EmojiStore.load(ctx.applicationContext) }
    var category by remember { mutableStateOf(CATEGORIES[0].first) }
    var query by remember { mutableStateOf("") }
    val all = EmojiStore.items
    val shown = remember(all, category, query) {
        val q = query.trim().lowercase(java.util.Locale.US)
        all.filter { if (q.isEmpty()) it.category == category else q in it.name }
    }
    Column(Modifier.fillMaxSize()) {
        BasicTextField(query, { query = it }, Modifier.fillMaxWidth().padding(8.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF3A3A3C)).padding(horizontal = 12.dp, vertical = 8.dp),
            singleLine = true, textStyle = TextStyle(color = TextMain, fontSize = 13.sp), cursorBrush = SolidColor(Color.White),
            decorationBox = { inner -> Box { if (query.isEmpty()) Text("Cari emoji (bahasa Inggris)", color = Muted, fontSize = 13.sp); inner() } })
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            if (all.isEmpty()) Text(if (EmojiStore.failed) "Gagal memuat, ketuk untuk coba lagi" else "Memuat emoji...", color = Muted, fontSize = 13.sp,
                modifier = Modifier.clickable { retry++ }.padding(12.dp))
            else key(category, query) {
                LazyVerticalGrid(GridCells.Adaptive(42.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 6.dp)) {
                    items(shown, key = { it.char }) { e ->
                        Box(Modifier.aspectRatio(1f).clip(R6).clickable { target.insert(e.char) }.padding(7.dp)) { EmojiImage(e.char, Modifier.fillMaxSize()) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp)) {
            CATEGORIES.forEach { (name, icon) ->
                Box(Modifier.size(36.dp).clip(R6).background(if (name == category && query.isEmpty()) Color(0xFF48484A) else Color.Transparent)
                    .clickable { category = name; query = "" }.padding(7.dp)) { EmojiImage(icon, Modifier.fillMaxSize()) }
            }
        }
    }
}

/** Panel bawah kolom tulis: tab Emoji dan Stiker. */
@Composable
fun MediaPanel(target: EmojiTarget, selectedId: Long?, onPick: (Sticker) -> Unit, modifier: Modifier = Modifier) {
    var stickers by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(false to "Emoji", true to "Stiker").forEach { (tab, label) ->
                Text(label, color = if (stickers == tab) Color.Black else TextMain, fontSize = 12.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (stickers == tab) Color.White else Color(0xFF2C2C2E))
                        .clickable { stickers = tab }.padding(horizontal = 14.dp, vertical = 6.dp))
            }
        }
        if (stickers) StickerPanel(selectedId, onPick)
        else Box(Modifier.fillMaxWidth().height(250.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF2C2C2E))) { EmojiPanel(target) }
    }
}
