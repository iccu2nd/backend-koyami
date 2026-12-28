package id.koyami.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp

private val Ink = SolidColor(Color.Black)
private fun icon(name: String, mirror: Boolean = false, b: ImageVector.Builder.() -> Unit) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirror).apply(b).build()
private fun ImageVector.Builder.line(d: String, w: Float) = addPath(addPathNodes(d), stroke = Ink, strokeLineWidth = w, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
private fun ImageVector.Builder.solid(d: String) = addPath(addPathNodes(d), fill = Ink)
private fun ImageVector.Builder.eo(d: String) = addPath(addPathNodes(d), pathFillType = PathFillType.EvenOdd, fill = Ink)
private fun ImageVector.Builder.both(d: String, w: Float) = addPath(addPathNodes(d), fill = Ink, stroke = Ink, strokeLineWidth = w, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)

/** Set ikon Koyami: gaya outline tipis, ujung membulat, kotak 24x24 (varian "On" = versi terisi untuk status aktif). */
/** Set ikon Koyami: gaya outline tipis, ujung membulat, kotak 24x24 (varian "On" = versi terisi untuk status aktif). */
object Ic {
    val Left = icon("Left", true) { line("M14.6 5.4L8 12l6.6 6.6", 2.2f) }
    val Right = icon("Right", true) { line("M9.4 5.4L16 12l-6.6 6.6", 2.2f) }
    // Pesawat kertas menghadap lurus ke kanan (arah kirim), outline 1.7 membulat seperti ikon lain; garis tengah = lipatan.
    val Send = icon("Send") { line("M2.9 4.4L21.3 12L2.9 19.6L5.4 12z", 1.8f); line("M5.4 12h8.8", 1.8f) }
    val Image = icon("Image") { line("M6 3.6h12a2.4 2.4 0 0 1 2.4 2.4v12a2.4 2.4 0 0 1-2.4 2.4H6A2.4 2.4 0 0 1 3.6 18V6A2.4 2.4 0 0 1 6 3.6z", 1.8f); line("M3.8 16.4l4.6-4.6 3.6 3.6 3-3 5.4 5.4", 1.8f); line("M9 7.5a1.3 1.3 0 1 0 0 2.6a1.3 1.3 0 0 0 0-2.6z", 1.6f) }
    // Stiker bulat: lingkaran r=9 yang sudut kanan-bawahnya terkelupas (garis potong simetris di diagonal), lipatannya melengkung ke dalam + wajah tersenyum.
    val Sticker = icon("Sticker") { line("M20.69 14.33A9 9 0 1 0 14.33 20.69z", 1.8f); line("M20.69 14.33C16.8 14.5 14.5 16.8 14.33 20.69", 1.8f); line("M8.8 9.8v.01M13.2 9.8v.01", 2.4f); line("M8.6 13.2c.9 1.2 2 1.8 3.2 1.8", 1.8f) }
    val Male = icon("Male") { line("M10 9.2a5 5 0 1 0 0 10a5 5 0 0 0 0-10z", 1.9f); line("M13.6 10.6L20 4.2", 1.9f); line("M15 4h5v5", 1.9f) }
    val Female = icon("Female") { line("M12 3.6a5 5 0 1 0 0 10a5 5 0 0 0 0-10z", 1.9f); line("M12 13.6v7", 1.9f); line("M9 17.4h6", 1.9f) }
    val At = icon("At") { line("M12 8.6a3.4 3.4 0 1 0 0 6.8a3.4 3.4 0 0 0 0-6.8z", 1.8f); line("M15.4 12v1.4a2.2 2.2 0 0 0 4.4 0V12a7.8 7.8 0 1 0-3.1 6.2", 1.8f) }
    val Mic = icon("Mic") { line("M12 3.4a3 3 0 0 0-3 3v5.2a3 3 0 0 0 6 0V6.4a3 3 0 0 0-3-3z", 1.8f); line("M5.8 11.2a6.2 6.2 0 0 0 12.4 0", 1.8f); line("M12 17.4v3.2", 1.8f) }
    val PlusCircle = icon("PlusCircle") { line("M12 2.8a9.2 9.2 0 1 0 0 18.4a9.2 9.2 0 0 0 0-18.4z", 1.8f); line("M12 8v8M8 12h8", 1.8f) }
    val ArrowUp = icon("ArrowUp") { line("M12 19V5", 2.4f); line("M5.8 11.2L12 5l6.2 6.2", 2.4f) }
    val Folder = icon("Folder") { line("M3.6 7.4a2.6 2.6 0 0 1 2.6-2.6h3.1c.6 0 1.2.3 1.6.7l.9 1.1c.3.4.8.6 1.3.6h4.7a2.6 2.6 0 0 1 2.6 2.6v7.4a2.6 2.6 0 0 1-2.6 2.6H6.2a2.6 2.6 0 0 1-2.6-2.6z", 1.7f); line("M9.6 14h4.8", 1.7f) }
    val FolderPlus = icon("FolderPlus") { line("M3.6 7.4a2.6 2.6 0 0 1 2.6-2.6h3.1c.6 0 1.2.3 1.6.7l.9 1.1c.3.4.8.6 1.3.6h4.7a2.6 2.6 0 0 1 2.6 2.6v7.4a2.6 2.6 0 0 1-2.6 2.6H6.2a2.6 2.6 0 0 1-2.6-2.6z", 1.7f); line("M12 11.6v4.8M9.6 14h4.8", 1.7f) }
    val Sort = icon("Sort") { line("M7.6 19V5M4.4 8.2L7.6 5l3.2 3.2", 1.9f); line("M16.4 5v14M13.2 15.8l3.2 3.2 3.2-3.2", 1.9f) }
    val More = icon("More") { line("M5.5 12v.01M12 12v.01M18.5 12v.01", 3.2f) }
    val Plus = icon("Plus") { line("M12 5v14M5 12h14", 2.1f) }
    val Down = icon("Down") { line("M5.4 9.4L12 16l6.6-6.6", 2.2f) }
    val Up = icon("Up") { line("M5.4 14.6L12 8l6.6 6.6", 2.2f) }
    val Search = icon("Search") { line("M11 3.8a7.2 7.2 0 1 0 0 14.4a7.2 7.2 0 0 0 0-14.4z", 1.7f); line("M20.2 20.2l-3.9-3.9", 2.0f) }
    val Home = icon("Home") { line("M3.5 10.6c0-.7.3-1.3.9-1.8l6.4-5.1a2 2 0 0 1 2.4 0l6.4 5.1c.6.5.9 1.1.9 1.8v6.9a3.2 3.2 0 0 1-3.2 3.2H6.7a3.2 3.2 0 0 1-3.2-3.2z", 1.7f); line("M10 20.7v-3.4a2 2 0 0 1 4 0v3.4", 1.7f) }
    val HomeOn = icon("HomeOn") { eo("M3.5 10.6c0-.7.3-1.3.9-1.8l6.4-5.1a2 2 0 0 1 2.4 0l6.4 5.1c.6.5.9 1.1.9 1.8v6.9a3.2 3.2 0 0 1-3.2 3.2H6.7a3.2 3.2 0 0 1-3.2-3.2zM10 20.7v-3.4a2 2 0 0 1 4 0v3.4z") }
    val Grid = icon("Grid") { line("M7.4 4.7a2.7 2.7 0 1 0 0 5.4a2.7 2.7 0 0 0 0-5.4zM7.4 13.9a2.7 2.7 0 1 0 0 5.4a2.7 2.7 0 0 0 0-5.4zM16.6 4.7a2.7 2.7 0 1 0 0 5.4a2.7 2.7 0 0 0 0-5.4zM16.6 13.9a2.7 2.7 0 1 0 0 5.4a2.7 2.7 0 0 0 0-5.4z", 1.7f) }
    val GridOn = icon("GridOn") { eo("M7.4 4.7a2.7 2.7 0 1 0 0 5.4a2.7 2.7 0 0 0 0-5.4zM7.4 13.9a2.7 2.7 0 1 0 0 5.4a2.7 2.7 0 0 0 0-5.4zM16.6 4.7a2.7 2.7 0 1 0 0 5.4a2.7 2.7 0 0 0 0-5.4zM16.6 13.9a2.7 2.7 0 1 0 0 5.4a2.7 2.7 0 0 0 0-5.4z") }
    val Flame = icon("Flame") { line("M12 2.8c.5 3.2 5.6 5.4 5.6 10.6a5.6 5.6 0 0 1-11.2 0c0-2.2 1-3.8 2.3-5.2.3 1.7 1.2 2.7 2.4 3.1-.7-3-.5-5.6.9-8.5z", 1.7f) }
    val FlameOn = icon("FlameOn") { both("M12 2.8c.5 3.2 5.6 5.4 5.6 10.6a5.6 5.6 0 0 1-11.2 0c0-2.2 1-3.8 2.3-5.2.3 1.7 1.2 2.7 2.4 3.1-.7-3-.5-5.6.9-8.5z", 1.7f) }
    val Compass = icon("Compass") { line("M12 2.8a9.2 9.2 0 1 0 0 18.4a9.2 9.2 0 0 0 0-18.4z", 1.7f); line("M15.6 8.4l-2 5.2-5.2 2 2-5.2z", 1.7f) }
    val CompassOn = icon("CompassOn") { eo("M12 2.4a9.6 9.6 0 1 0 0 19.2a9.6 9.6 0 0 0 0-19.2zM15.6 8.4l-2 5.2-5.2 2 2-5.2z") }
    val Heart = icon("Heart") { line("M12 20.3C6.4 16.6 3.4 13.3 3.4 9.4A4.7 4.7 0 0 1 8.1 4.7c1.6 0 3 .8 3.9 2.1.9-1.3 2.3-2.1 3.9-2.1A4.7 4.7 0 0 1 20.6 9.4c0 3.9-3 7.2-8.6 10.9z", 1.7f) }
    val HeartOn = icon("HeartOn") { both("M12 20.3C6.4 16.6 3.4 13.3 3.4 9.4A4.7 4.7 0 0 1 8.1 4.7c1.6 0 3 .8 3.9 2.1.9-1.3 2.3-2.1 3.9-2.1A4.7 4.7 0 0 1 20.6 9.4c0 3.9-3 7.2-8.6 10.9z", 1.7f) }
    val Bookmark = icon("Bookmark") { line("M7.5 3.6H16.5A2.6 2.6 0 0 1 19.1 6.2V19.4a.8.8 0 0 1-1.25.65L12.9 16.5a1.6 1.6 0 0 0-1.8 0L6.15 20.05A.8.8 0 0 1 4.9 19.4V6.2A2.6 2.6 0 0 1 7.5 3.6z", 1.7f) }
    val BookmarkOn = icon("BookmarkOn") { both("M7.5 3.6H16.5A2.6 2.6 0 0 1 19.1 6.2V19.4a.8.8 0 0 1-1.25.65L12.9 16.5a1.6 1.6 0 0 0-1.8 0L6.15 20.05A.8.8 0 0 1 4.9 19.4V6.2A2.6 2.6 0 0 1 7.5 3.6z", 1.7f) }
    val Bell = icon("Bell") { line("M12 3.4c-3.4 0-5.9 2.6-5.9 5.9v2.7c0 .7-.2 1.4-.6 2l-.9 1.5c-.8 1.3-.1 3 1.4 3.4 3.9 1.1 8.1 1.1 12 0 1.5-.4 2.2-2.1 1.4-3.4l-.9-1.5c-.4-.6-.6-1.3-.6-2V9.3c0-3.3-2.5-5.9-5.9-5.9z", 1.7f); line("M9.6 20.4a2.4 1.7 0 0 0 4.8 0", 1.7f) }
    val Person = icon("Person") { line("M12 3.8a4.2 4.2 0 1 0 0 8.4a4.2 4.2 0 0 0 0-8.4z", 1.7f); line("M4.8 20.4c.4-3.2 3.5-5.3 7.2-5.3c3.7 0 6.8 2.1 7.2 5.3", 1.7f) }
    val PersonOn = icon("PersonOn") { both("M12 3.8a4.2 4.2 0 1 0 0 8.4a4.2 4.2 0 0 0 0-8.4z", 1.7f); both("M4.8 20.4c.4-3.2 3.5-5.3 7.2-5.3c3.7 0 6.8 2.1 7.2 5.3z", 1.7f) }
    // Orang + tanda plus (Add Teman), dua orang (jumlah teman), jam (permintaan terkirim).
    val PersonAdd = icon("PersonAdd") { line("M9.6 3.9a4 4 0 1 0 0 8a4 4 0 0 0 0-8z", 1.8f); line("M2.8 20.2c.4-3.1 3.2-5.1 6.8-5.1c1.5 0 2.9.3 4 .9", 1.8f); line("M18.4 9.2v6.4M15.2 12.4h6.4", 2f) }
    val Users = icon("Users") { line("M9 4.4a3.6 3.6 0 1 0 0 7.2a3.6 3.6 0 0 0 0-7.2z", 1.8f); line("M2.6 19.6c.3-3 2.9-4.8 6.4-4.8s6.1 1.8 6.4 4.8", 1.8f); line("M15.4 4.8a3.3 3.3 0 0 1 0 6.4", 1.8f); line("M17.6 15.2c2 .5 3.6 1.9 3.8 4.4", 1.8f) }
    val Clock = icon("Clock") { line("M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18z", 1.8f); line("M12 7.4V12l3.2 2", 1.8f) }
    val Star = icon("Star") { line("M12 3.6l2.5 5.2 5.7.8-4.1 4 1 5.7L12 16.6l-5.1 2.7 1-5.7-4.1-4 5.7-.8z", 1.7f) }
    val StarOn = icon("StarOn") { both("M12 3.6l2.5 5.2 5.7.8-4.1 4 1 5.7L12 16.6l-5.1 2.7 1-5.7-4.1-4 5.7-.8z", 1.7f) }
    val Gear = icon("Gear") { line("M10.23 4.92 L10.53 2.72 L13.47 2.72 L13.77 4.92 L15.76 5.74 L17.53 4.40 L19.60 6.47 L18.26 8.24 L19.08 10.23 L21.28 10.53 L21.28 13.47 L19.08 13.77 L18.26 15.76 L19.60 17.53 L17.53 19.60 L15.76 18.26 L13.77 19.08 L13.47 21.28 L10.53 21.28 L10.23 19.08 L8.24 18.26 L6.47 19.60 L4.40 17.53 L5.74 15.76 L4.92 13.77 L2.72 13.47 L2.72 10.53 L4.92 10.23 L5.74 8.24 L4.40 6.47 L6.47 4.40 L8.24 5.74z", 1.7f); line("M12 9a3 3 0 1 0 0 6a3 3 0 0 0 0-6z", 1.7f) }
    val Shield = icon("Shield") { line("M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z", 1.7f); line("M9 12l2 2 4-4", 1.8f) }
    val Lock = icon("Lock") { line("M7 10.5h10a2.5 2.5 0 0 1 2.5 2.5v5a2.5 2.5 0 0 1-2.5 2.5H7A2.5 2.5 0 0 1 4.5 18v-5A2.5 2.5 0 0 1 7 10.5z", 1.7f); line("M7.8 10.5V8a4.2 4.2 0 0 1 8.4 0v2.5", 1.7f); line("M12 14.6v2", 2.2f) }
    val Eye = icon("Eye") { line("M2.6 12S6 5.8 12 5.8 21.4 12 21.4 12 18 18.2 12 18.2 2.6 12 2.6 12z", 1.8f); line("M12 9.3a2.7 2.7 0 1 0 0 5.4a2.7 2.7 0 0 0 0-5.4z", 1.8f) }
    val Close = icon("Close") { line("M6.5 6.5l11 11M17.5 6.5l-11 11", 2.1f) }
    val Edit = icon("Edit") { line("M4.6 19.4l3.9-.9L19 8a2.1 2.1 0 0 0 0-3l-.1-.1a2.1 2.1 0 0 0-3 0L5.5 15.5z", 1.7f); line("M14.2 7.2l2.6 2.6", 1.7f) }
    val Trash = icon("Trash") { line("M4.5 6.6h15", 1.8f); line("M9.4 6.6V5.3c0-.9.7-1.6 1.6-1.6h2c.9 0 1.6.7 1.6 1.6v1.3", 1.7f); line("M6.4 6.6l.8 11.6a2.2 2.2 0 0 0 2.2 2.1h5.2a2.2 2.2 0 0 0 2.2-2.1l.8-11.6", 1.7f); line("M10 10.6v5.6M14 10.6v5.6", 1.7f) }
    val Refresh = icon("Refresh") { line("M19.6 12a7.6 7.6 0 1 1-2.2-5.4L19.6 8.6", 1.8f); line("M19.6 4v4.6H15", 1.8f) }
    val Comment = icon("Comment") { line("M12 3.6a8.4 8.4 0 0 0-7.2 12.7l-1 4 4.1-1A8.4 8.4 0 1 0 12 3.6z", 1.7f); line("M8.6 12v.01M12 12v.01M15.4 12v.01", 2.4f) }
    val Refetch = icon("Refetch") { line("M3.8 12a8.2 8.2 0 0 1 14.2-5.6L20.2 8.6", 1.7f); line("M20.2 4v4.6h-4.6", 1.7f); line("M20.2 12a8.2 8.2 0 0 1-14.2 5.6L3.8 15.4", 1.7f); line("M3.8 20v-4.6h4.6", 1.7f) }
    // Logo TikTok resmi (nada musik), versi terisi, diperkecil 80% agar sebanding dengan ikon lain — bukan gaya outline seperti ikon lain.
    val TikTok = icon("TikTok") { group(pivotX = 12f, pivotY = 12f, scaleX = 0.8f, scaleY = 0.8f) { solid("M12.525.02c1.31-.02 2.61-.01 3.91-.02.08 1.53.63 3.09 1.75 4.17 1.12 1.11 2.7 1.62 4.24 1.79v4.03c-1.44-.05-2.89-.35-4.2-.97-.57-.26-1.1-.59-1.62-.93-.01 2.92.01 5.84-.02 8.75-.08 1.4-.54 2.79-1.35 3.94-1.31 1.92-3.58 3.17-5.91 3.21-1.43.08-2.86-.31-4.08-1.03-2.02-1.19-3.44-3.37-3.65-5.71-.02-.5-.03-1-.01-1.49.18-1.9 1.12-3.72 2.58-4.96 1.66-1.44 3.98-2.13 6.15-1.72.02 1.48-.04 2.96-.04 4.44-.99-.32-2.15-.23-3.02.37-.63.41-1.11 1.04-1.36 1.75-.21.51-.15 1.07-.14 1.61.24 1.64 1.82 3.02 3.5 2.87 1.12-.01 2.19-.66 2.77-1.61.19-.33.4-.67.41-1.06.1-1.79.06-3.57.07-5.36.01-4.03-.01-8.05.02-12.07z") } }
    val Play = icon("Play") { both("M8.4 6.1v11.8c0 .9 1 1.4 1.7.9l8.5-5.9c.6-.4.6-1.3 0-1.7L10.1 5.2c-.7-.5-1.7 0-1.7.9z", 1.8f) }
    val Info = icon("Info") { line("M12 2.8a9.2 9.2 0 1 0 0 18.4a9.2 9.2 0 0 0 0-18.4z", 1.7f); line("M12 11v5.2", 2.0f); line("M12 7.8v.01", 2.4f) }
    val Tool = icon("Tool") { line("M14.7 6.3a1 1 0 0 0 0 1.4l1.6 1.6a1 1 0 0 0 1.4 0l3.77-3.77a6 6 0 0 1-7.94 7.94l-6.91 6.91a2.12 2.12 0 0 1-3-3l6.91-6.91a6 6 0 0 1 7.94-7.94l-3.76 3.76z", 1.7f) }
    val Logout = icon("Logout", true) { line("M9.8 4.4H7.4A2.4 2.4 0 0 0 5 6.8v10.4a2.4 2.4 0 0 0 2.4 2.4h2.4", 1.7f); line("M10.4 12h9.4M16.4 8.6L19.8 12l-3.4 3.4", 1.7f) }
    val Tiles = icon("Tiles") { line("M4.4 4.4h5.8v5.8H4.4zM13.8 4.4h5.8v5.8h-5.8zM4.4 13.8h5.8v5.8H4.4zM13.8 13.8h5.8v5.8h-5.8z", 1.8f) }
    val Cards = icon("Cards") { line("M4.6 5.2h5.2v13.6H4.6zM14.2 5.2h5.2v13.6h-5.2z", 1.8f) }
    val List = icon("List", true) { line("M9 7h11M9 12h11M9 17h11", 1.8f); line("M4.8 7v.01M4.8 12v.01M4.8 17v.01", 3.2f) }
    val ThumbUp = icon("ThumbUp") { line("M14 9.2V5.4a2.9 2.9 0 0 0-2.9-2.9L7.2 11.3v10.2h10.6a2 2 0 0 0 2-1.7l1.3-8.5a2 2 0 0 0-2-2.3z", 1.7f); line("M7.2 21.5H4.3a2 2 0 0 1-2-2v-6.2a2 2 0 0 1 2-2h2.9", 1.7f) }
    val ThumbUpOn = icon("ThumbUpOn") { both("M14 9.2V5.4a2.9 2.9 0 0 0-2.9-2.9L7.2 11.3v10.2h10.6a2 2 0 0 0 2-1.7l1.3-8.5a2 2 0 0 0-2-2.3z", 1.7f); both("M7.2 21.5H4.3a2 2 0 0 1-2-2v-6.2a2 2 0 0 1 2-2h2.9", 1.7f) }
    val Share = icon("Share") { line("M13.5 8.5V4.5L21 11.2l-7.5 6.8v-4.2C8.5 13.8 5.3 15.6 3 19.5c0-6.3 3.9-10.6 10.5-11z", 1.8f) }
    val UserShare = icon("UserShare") { line("M10 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z", 1.7f); line("M3 21v-1a6 6 0 0 1 6-6h3", 1.7f); line("M14 18h7", 1.7f); line("M18 15l3 3-3 3", 1.7f) }
    val Ticket = icon("Ticket") { line("M3 7h18v3a2 2 0 0 0 0 4v3H3v-3a2 2 0 0 0 0-4z", 1.7f); line("M14 7v2M14 11v2M14 15v2", 1.7f) }
    val Toa = icon("Toa") { line("M3.5 9.5h4L17 4.5v15l-9.5-5h-4z", 1.7f); line("M7 14.5l1.5 5h2.5l-1-4.5", 1.7f); line("M20 9.5a4 4 0 0 1 0 5", 1.7f) }
    val Calendar = icon("Calendar") { line("M4 6.5h16V19a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2z", 1.7f); line("M4 10.5h16M8.5 3.5v5M15.5 3.5v5", 1.7f); line("M8.5 14.5v.01M12 14.5v.01M15.5 14.5v.01", 2.4f) }
    val Gamepad = icon("Gamepad") { line("M7.5 7h9a5 5 0 0 1 4.9 4l.6 4.2a2.6 2.6 0 0 1-4.5 2.2L15.5 15.5h-7L6.500 17.400a2.6 2.6 0 0 1-4.5-2.2L2.600 11a5 5 0 0 1 4.900-4z", 1.7f); line("M8 9.800v3.400M6.300 11.500h3.400", 1.7f); line("M15.500 10.500v.01M17.500 12.500v.01", 2.4f) }
    // Kado berwarna untuk tombol give: pakai tint = Color.Unspecified supaya warnanya tidak tertimpa.
    val Give = icon("Give") { addPath(addPathNodes("M12 8C10.8 4.4 9 2.3 7 2.5 5.2 2.7 4.3 4.4 5 6 5.8 7.7 8.6 8 12 8zM11 7C8.8 6.9 7.2 6.5 6.8 5.6 6.5 4.9 6.9 4.3 7.5 4.3 8.8 4.2 10.1 5.4 11 7z"), pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color(0xFFFFB020))); addPath(addPathNodes("M12 8c1.2-3.6 3-5.7 5-5.5 1.8.2 2.7 1.9 2 3.5-.8 1.7-3.6 2-7 2zM13 7c2.2-.1 3.8-.5 4.2-1.4.3-.7-.1-1.3-.7-1.3-1.3-.1-2.6 1.1-3.5 2.7z"), pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color(0xFFFFB020))); addPath(addPathNodes("M4 11h16v8a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3z"), pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color(0xFFE5384F))); addPath(addPathNodes("M4 11h16v2H4z"), pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color(0xFFB9233A))); addPath(addPathNodes("M4 7.5h16a1.8 1.8 0 0 1 1.8 1.8v1.4a1.3 1.3 0 0 1-1.3 1.3h-17a1.3 1.3 0 0 1-1.3-1.3V9.3A1.8 1.8 0 0 1 4 7.5z"), pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color(0xFFFF5A6E))); addPath(addPathNodes("M10.2 7.5h3.6V22h-3.6z"), pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color(0xFFFFC940))); addPath(addPathNodes("M10.2 7.5h1.2V22h-1.2z"), pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color(0xFFFFE08A))) }
    val Gift = icon("Gift") { line("M4.5 8h15A1.5 1.5 0 0 1 21 9.5v1a1.5 1.5 0 0 1-1.5 1.5h-15A1.5 1.5 0 0 1 3 10.5v-1A1.5 1.5 0 0 1 4.5 8z", 1.8f); line("M5 12v6.5A2.5 2.5 0 0 0 7.5 21h9a2.5 2.5 0 0 0 2.5-2.5V12", 1.8f); line("M12 8v13", 1.8f); line("M12 8C11 4.8 9.4 3 7.8 3a2.5 2.5 0 0 0 0 5z", 1.8f); line("M12 8c1-3.2 2.6-5 4.2-5a2.5 2.5 0 0 1 0 5z", 1.8f) }
    val Reply = icon("Reply") { line("M9 14L4 9l5-5", 1.8f); line("M20 20v-7a4 4 0 0 0-4-4H4", 1.8f) }
    val Favorite = icon("Favorite") { line("M12 20.2C9.6 18.6 3.4 14.4 3.4 9.3C3.4 6.6 5.5 4.5 8.1 4.5C9.7 4.5 11.2 5.4 12 6.7C12.8 5.4 14.3 4.5 15.9 4.5C18.5 4.5 20.6 6.6 20.6 9.3C20.6 14.4 14.4 18.6 12 20.2z", 1.8f) }
    val FavoriteOn = icon("FavoriteOn") { both("M12 20.2C9.6 18.6 3.4 14.4 3.4 9.3C3.4 6.6 5.5 4.5 8.1 4.5C9.7 4.5 11.2 5.4 12 6.7C12.8 5.4 14.3 4.5 15.9 4.5C18.5 4.5 20.6 6.6 20.6 9.3C20.6 14.4 14.4 18.6 12 20.2z", 1.8f) }
    val Download = icon("Download") { line("M12 3.6v11.2", 1.9f); line("M7.6 10.6L12 15l4.4-4.4", 1.9f); line("M5 19.8h14", 1.9f) }
    val DownloadOn = icon("DownloadOn") { line("M12 3.4v11.6", 2.4f); line("M7.2 10.4L12 15.2l4.8-4.8", 2.4f); line("M4.8 19.8h14.4", 2.4f) }
    // Centang terkirim (satu) dan dibaca (dua, tumpang tindih) untuk daftar teman & chat pribadi.
    val Tick = icon("Tick") { line("M4.6 12.6L9.6 17.4L19.4 7", 2.2f) }
    val TickDouble = icon("TickDouble") { line("M18 6L7 17l-5-5", 2.1f); line("M22 10l-7.5 7.5L13 16", 2.1f) }
    val Pin = icon("Pin") { line("M12 17v5", 1.8f); line("M9 10.76a2 2 0 0 1-1.11 1.79l-1.78.9A2 2 0 0 0 5 15.24V16a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-.76a2 2 0 0 0-1.11-1.79l-1.78-.9A2 2 0 0 1 15 10.76V7a1 1 0 0 1 1-1 2 2 0 0 0 0-4H8a2 2 0 0 0 0 4 1 1 0 0 1 1 1z", 1.8f) }
    val BellOff = icon("BellOff") { line("M8.7 3A6 6 0 0 1 18 8a21.3 21.3 0 0 0 .6 5", 1.8f); line("M17 17H3s3-2 3-9a4.67 4.67 0 0 1 .3-1.7", 1.8f); line("M10.3 21a1.94 1.94 0 0 0 3.4 0", 1.8f); line("M2 2l20 20", 1.8f) }
    val Copy = icon("Copy") { line("M9.6 8.4h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2h-8a2 2 0 0 1-2-2v-8a2 2 0 0 1 2-2z", 1.8f); line("M16.4 8.4V6.4a2 2 0 0 0-2-2h-8a2 2 0 0 0-2 2v8a2 2 0 0 0 2 2h1.2", 1.8f) }
    val Flag = icon("Flag") { line("M5.6 21V4", 1.8f); line("M5.6 4.6h12l-2.4 4 2.4 4h-12", 1.8f) }
    val Task = icon("Task") { line("M9 4.6H7a2 2 0 0 0-2 2V19a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V6.6a2 2 0 0 0-2-2h-2", 1.7f); line("M10 3h4a1 1 0 0 1 1 1v1.4a1 1 0 0 1-1 1h-4a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z", 1.7f); line("M8.8 13.6l2.3 2.3 4.2-4.4", 1.8f) }
    val Block = icon("Block") { line("M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18z", 1.8f); line("M5.7 5.7L18.3 18.3", 1.8f) }
    val Check = icon("Check") { line("M5.2 12.8L10 17.4L18.8 7.6", 2.2f) }
    val Chart = icon("Chart") { line("M6.5 20V13", 2.8f); line("M12 20V4.5", 2.8f); line("M17.5 20V9.5", 2.8f) }
    val Globe = icon("Globe") { line("M12 2.8a9.2 9.2 0 1 0 0 18.4a9.2 9.2 0 0 0 0-18.4z", 1.7f); line("M2.9 12h18.2", 1.7f); line("M12 2.8c2.5 2.6 3.8 5.7 3.8 9.2s-1.3 6.6-3.8 9.2c-2.5-2.6-3.8-5.7-3.8-9.2S9.5 5.4 12 2.8z", 1.7f) }
    val Shop = icon("Shop") { line("M5.6 8.2h12.8l1 11a1.8 1.8 0 0 1-1.8 2H6.4a1.8 1.8 0 0 1-1.8-2z", 1.7f); line("M8.8 8.2V7a3.2 3.2 0 0 1 6.4 0v1.2", 1.7f) }
    val Trophy = icon("Trophy") { line("M8 3.8h8v5.4a4 4 0 0 1-8 0z", 1.7f); line("M8 5.4H5.4a.8.8 0 0 0-.8.8v.7c0 1.9 1.4 3.4 3.4 3.6", 1.7f); line("M16 5.4h2.6a.8.8 0 0 1 .8.8v.7c0 1.9-1.4 3.4-3.4 3.6", 1.7f); line("M12 13.2v3.6M8.2 20.2h7.6M9.4 16.8h5.2", 1.7f) }
    val TrophyOn = icon("TrophyOn") { both("M8 3.8h8v5.4a4 4 0 0 1-8 0z", 1.7f); line("M8 5.4H5.4a.8.8 0 0 0-.8.8v.7c0 1.9 1.4 3.4 3.4 3.6", 1.7f); line("M16 5.4h2.6a.8.8 0 0 1 .8.8v.7c0 1.9-1.4 3.4-3.4 3.6", 1.7f); line("M12 13.2v3.6M8.2 20.2h7.6M9.4 16.8h5.2", 1.7f) }
}
