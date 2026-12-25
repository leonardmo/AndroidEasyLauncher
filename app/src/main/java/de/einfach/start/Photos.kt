package de.einfach.start

import android.content.ContentUris
import android.content.Context
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.MediaStore
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Collections
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlin.math.ceil

/** [folder] is where it lies in the shared storage, for example "Fotos/2016-12". [taken]: milliseconds, if Android knows it. */
data class Photo(val id: Long, val folder: String, val name: String, val taken: Long? = null)

/** A folder as she sees it: other folders, photos, or both. */
data class Album(val title: String, val note: String, val albums: List<Album>, val photos: List<Photo>, val date: String = "") {
    val count: Int get() = photos.size + albums.sumOf { it.count }
    val cover: Photo? get() = photos.firstOrNull() ?: albums.firstNotNullOfOrNull { it.cover }
}

/** What the name of a folder says: "2016-12" is December 2016, "2021-08_Garten" is "Garten", August 2021. */
data class FolderName(val title: String, val date: String = "", val day: String = "")

/** The folders of "photoFolders" in the config, whatever lies in them. Nothing here knows a certain folder. */
object Photos {
    /** So many folders fit on one page. Only if there are more, those of one year are put together. */
    const val PAGE = 10

    private val dated = Regex("(\\d{4})(?:[-_. ](\\d{2}))?(?:[-_. ](\\d{2}))?(?:[-_. ]+(.*))?")

    fun folderName(name: String): FolderName {
        val plain = FolderName(name.replace('_', ' ').trim().ifEmpty { name })
        val (year, month, day, rest) = dated.matchEntire(name.trim())?.destructured ?: return plain
        if (year.toInt() !in 1800..2199) return plain
        val date = runCatching { LocalDate.of(year.toInt(), month.ifEmpty { "1" }.toInt(), day.ifEmpty { "1" }.toInt()) }.getOrNull() ?: return plain
        val pattern = if (day.isNotEmpty()) "d. MMMM yyyy" else if (month.isNotEmpty()) "MMMM yyyy" else "yyyy"
        val words = DateTimeFormatter.ofPattern(pattern, Locale.GERMANY).format(date)
        val own = rest.replace('_', ' ').trim()
        return FolderName(own.ifEmpty { words }, listOf(year, month, day).filter { it.isNotEmpty() }.joinToString("-"), if (own.isEmpty()) "" else words)
    }

    /** The first page: the chosen folders, or the only one at once. None of them there: all photos, the newest first. */
    fun first(all: List<Photo>, folders: List<String>): Album {
        val found = folders.mapNotNull { f -> album(all, f) }
        return found.singleOrNull() ?: if (found.isEmpty()) Album("Fotos", "", emptyList(), all.sortedByDescending { it.id }) else Album("Fotos", "", found, emptyList())
    }

    /** Null if there is no photo in it. */
    fun album(all: List<Photo>, folder: String): Album? {
        val inside = all.filter { within(it.folder, folder) }
        if (inside.isEmpty()) return null
        val (here, deeper) = inside.partition { it.folder.equals(folder, ignoreCase = true) }
        val below = deeper.groupBy { it.folder.drop(folder.length + 1).substringBefore('/') }
            .mapNotNull { (name, photos) -> album(photos, photos[0].folder.take(folder.length + 1) + name) }
        val name = folderName(folder.substringAfterLast('/'))
        return Album(name.title, name.day, years(sorted(below)), here.sortedWith(compareBy({ time(it) }, { it.name.lowercase() })), name.date)
    }

    private fun within(folder: String, parent: String) = folder.equals(parent, ignoreCase = true) || folder.startsWith("$parent/", ignoreCase = true)

    /** The newest first, then those without a date by name. */
    private fun sorted(albums: List<Album>) = albums.sortedWith(compareByDescending<Album> { it.date }.thenBy { it.title.lowercase() })

    /** Too many for one page: a year becomes a folder of its own, from January to December like a calendar. */
    private fun years(albums: List<Album>): List<Album> {
        if (albums.size <= PAGE) return albums
        val years = albums.filter { it.date.isNotEmpty() }.groupBy { it.date.take(4) }.filterValues { it.size > 1 }
        return sorted(albums.filter { it.date.take(4) !in years } + years.map { (year, own) -> Album(year, "", own.sortedBy { it.date }, emptyList(), year) })
    }

    private val inName = Regex("(?<!\\d)((?:19|20)\\d{2}[01]\\d[0-3]\\d)(?:[-_](\\d{6}))?(?!\\d)")
    private val stamp = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")

    /** Android knows the time of few photos, but many cameras write it into the name. Without one: "", the name decides. */
    private fun time(p: Photo): String = inName.find(p.name)?.let { it.groupValues[1] + it.groupValues[2].ifEmpty { "000000" } }
        ?: p.taken?.let { stamp.format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())) }.orEmpty()

    // ---------- The device ----------

    /** Null if they cannot be read. */
    fun load(context: Context): List<Photo>? = runCatching {
        val m = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        context.contentResolver.query(
            m, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATE_TAKEN), null, null, null,
        )!!.use { c ->
            buildList {
                while (c.moveToNext()) add(Photo(c.getLong(0), c.getString(1).orEmpty().trim('/'), c.getString(2).orEmpty(), if (c.isNull(3)) null else c.getLong(3)))
            }
        }
    }.onFailure { Diary.note("Fotos", "LISTE NICHT LESBAR: ${it.javaClass.simpleName}") }.getOrNull()

    /** Every folder with photos in it or below it, for the helper to choose from. */
    fun folders(all: List<Photo>): List<String> = all.map { it.folder }.distinct().flatMap { f ->
        val parts = f.split('/')
        parts.indices.map { parts.take(it + 1).joinToString("/") }
    }.filter { it.isNotEmpty() && it != "Android" && !it.startsWith("Android/media") || it.endsWith("WhatsApp Images") }.distinct().sortedBy { it.lowercase() }

    private fun uri(p: Photo): Uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, p.id)

    private val small = object : LruCache<Long, ImageBitmap>(80 shl 20) {
        override fun sizeOf(key: Long, value: ImageBitmap) = value.width * value.height * 4
    }

    /** Several at once, but not a whole page: each photo is large while it is read. */
    val reading = Dispatchers.IO.limitedParallelism(4)

    /** Photos smaller than their tile: these cannot become any sharper. */
    private val tiny = Collections.synchronizedSet(HashSet<Long>())

    fun ready(p: Photo, width: Int, height: Int): ImageBitmap? = small[p.id]?.takeIf { p.id in tiny || it.width >= width && it.height >= height }

    /** For a tile of this size, which it fills. From the photo itself: the small pictures Android keeps are too coarse for that. */
    fun thumbnail(context: Context, p: Photo, width: Int, height: Int): ImageBitmap? = ready(p, width, height) ?: read(context, p) { w, h ->
        maxOf(width.toFloat() / w, height.toFloat() / h).also { if (it >= 1) tiny += p.id }
    }?.also { small.put(p.id, it) }

    /** For the whole screen, the right way up. Null if it is damaged. */
    fun large(context: Context, p: Photo, side: Int): ImageBitmap? = read(context, p) { w, h -> side.toFloat() / maxOf(w, h) }

    /** Never larger than the photo is. */
    private fun read(context: Context, p: Photo, scale: (Int, Int) -> Float): ImageBitmap? = runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri(p))) { d, info, _ ->
            val (w, h) = info.size.width to info.size.height
            val by = scale(w, h)
            if (by < 1) d.setTargetSize(ceil(w * by).toInt(), ceil(h * by).toInt())
        }.asImageBitmap()
    }.onFailure { Diary.note("Fotos", "FOTO NICHT LESBAR: ${it.javaClass.simpleName}") }.getOrNull()
}
