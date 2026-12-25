package de.einfach.start

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/** One line of the printed programme. [about] is the episode or what kind of film it is, [id] its number in ARD's media library. */
data class Broadcast(val start: LocalDateTime, val end: LocalDateTime, val title: String, val about: String = "", val id: String? = null) {
    val minutes get() = java.time.Duration.between(start, end).toMinutes().toInt()
}

/** A part of the day that fits on the screen, [to] not included. */
data class Window(val from: LocalDateTime, val to: LocalDateTime)

/**
 * What is on television, day by day: ARD's public programme service (all its channels, and arte, 3sat, phoenix ...), and for
 * ZDF itself its press pages. Both are free and need no key. Only the channel and the day are sent.
 */
object Guide {
    /** The "guide" of ZDF in the config; every other one is a channel of ARD's service. */
    const val ZDF = "zdf"
    private val berlin = ZoneId.of("Europe/Berlin")

    /** How many days back and ahead can be looked at. Most recordings stay for a week at least. */
    const val DAYS = 7L

    fun now(): LocalDateTime = LocalDateTime.now(berlin)

    /** The day of television begins early in the morning: a film at 1 o'clock still belongs to the evening before. */
    fun day(t: LocalDateTime): LocalDate = t.minusHours(5).minusMinutes(30).toLocalDate()
    fun begin(day: LocalDate): LocalDateTime = day.atTime(5, 30)

    private class Loaded(val list: List<Broadcast>, val at: Long)
    private val loaded = ConcurrentHashMap<String, Loaded>()

    /** Null if it cannot be reached, empty if there is no programme for this day. Blocking. */
    fun load(c: Context, guide: String, day: LocalDate): List<Broadcast>? {
        val key = "$guide $day"
        loaded[key]?.takeIf { System.currentTimeMillis() - it.at < 20 * 60_000 }?.let { return it.list }
        return runCatching { if (guide == ZDF) zdf(c, day) else ard(JSONObject(get("https://programm-api.ard.de/program/api/program?day=$day&channelIds=$guide"))) }
            .onFailure { Diary.note("Fernsehen", "Programm von $guide NICHT ERREICHBAR, ${it.javaClass.simpleName}") }
            // The weather of one minute only takes a line away.
            .getOrNull()?.filter { it.minutes >= 3 }?.also { if (it.isNotEmpty()) loaded[key] = Loaded(it, System.currentTimeMillis()) }
    }

    fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        try {
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    // ---------- ARD ----------

    fun ard(answer: JSONObject): List<Broadcast> {
        val channel = answer.getJSONArray("channels").optJSONObject(0) ?: return emptyList()
        val slots = channel.getJSONArray("timeSlots")
        return List(slots.length()) { slots.getJSONArray(it) }.flatMap { s -> List(s.length()) { s.getJSONObject(it) } }.map { o ->
            fun time(name: String) = OffsetDateTime.parse(o.getString(name)).atZoneSameInstant(berlin).toLocalDateTime()
            Broadcast(
                time("broadcastedOn"), time("broadcastEnd"), o.optString("coreTitle").ifBlank { o.getString("title") }.trim(), o.optString("coreSubline").trim(),
                o.optJSONObject("links")?.optJSONObject("target")?.optString("urlId")?.ifBlank { null },
            )
        }.distinctBy { it.start }.sortedBy { it.start }
    }

    // ---------- ZDF ----------

    private const val PRESS = "https://presseportal.zdf.de"
    private val dotted = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    /**
     * The address of each day carries a check sum, so it has to come from the page of the current week, which lists the
     * days ahead. Addresses and days are kept on the device: ZDF does not want these pages read by machines on their own
     * account, so one is only fetched when she opens that day, and never twice in a row.
     */
    @Synchronized
    private fun zdf(c: Context, day: LocalDate): List<Broadcast> {
        val folder = File(c.cacheDir, "guide").apply { mkdirs() }
        val index = File(folder, "addresses.json")
        val file = File(folder, "zdf-$day.json")
        val past = day < day(now())
        fun kept() = runCatching { read(JSONArray(file.readText())) }.getOrNull()
        // What is over does not change any more, if it was fetched after the day had begun.
        if (past && file.exists() && file.lastModified() > begin(day).atZone(berlin).toInstant().toEpochMilli()) kept()?.let { return it }
        return runCatching {
            var known = runCatching { JSONObject(index.readText()) }.getOrElse { JSONObject() }
            if (!known.has("$day")) {
                val fresh = addresses(get("$PRESS/programmwochen"))
                check(fresh.isNotEmpty()) { "other page" }
                known = JSONObject().apply { fresh.forEach { (d, path) -> put("$d", path) } }
                index.writeText(known.toString())
            }
            val list = zdf(get(PRESS + known.getString("$day")), day)
            // The address is no longer good: next time they are fetched anew.
            if (list.isEmpty()) { index.delete(); error("other day") }
            file.writeText(write(list).toString())
            folder.listFiles()?.filter { it.name.startsWith("zdf-") && it.name < "zdf-${day(now()).minusDays(DAYS + 1)}" }?.forEach { it.delete() }
            list
        }.getOrElse { e ->
            Diary.note("Fernsehen", "Programmseite des ZDF GEHT NICHT, ${e.javaClass.simpleName}")
            kept() ?: if (day > day(now())) throw e else shown(checkNotNull(Mediathek.latest("ZDF")), day)
        }
    }

    private val pieces = Regex("live|update|highlight|bundesliga|^(politik|panorama|wirtschaft|sport|nachrichten|ratgeber|wissen|filme)$", RegexOption.IGNORE_CASE)

    /**
     * Without the press pages: what was on [day] according to the index of the media libraries. Repeats and what is still to
     * come are missing there, single pieces of the news are too many (they do not begin at a full five minutes, or have such a [pieces] name).
     */
    fun shown(films: List<Film>, day: LocalDate): List<Broadcast> {
        val out = mutableListOf<Broadcast>()
        films.filter { it.channel == "ZDF" && it.at != null && day(it.at) == day && it.at.minute % 5 == 0 && !pieces.containsMatchIn(it.show) }
            .sortedWith(compareBy<Film> { it.at }.thenByDescending { it.minutes })
            .forEach { f -> if (out.isEmpty() || out.last().end <= f.at!!.plusMinutes(5)) out += Broadcast(f.at!!, f.at.plusMinutes(f.minutes.toLong()), f.show, f.title) }
        return out
    }

    fun addresses(page: String): Map<LocalDate, String> =
        Regex("""title="(\d\d\.\d\d\.\d{4})"[^>]*href="([^"]*station%5D=01[^"]*)"""").findAll(page)
            .associate { LocalDate.parse(it.groupValues[1], dotted) to text(it.groupValues[2]) }

    /** Empty if the page is about another day: that is what comes when an address is not accepted. */
    fun zdf(page: String, day: LocalDate): List<Broadcast> {
        val heading = Regex("""day_separator">([^<]*)<""").find(page)?.groupValues?.get(1).orEmpty()
        if (heading.substringAfter(", ").trim() != day.format(DateTimeFormatter.ofPattern("d. MMMM yyyy", java.util.Locale.GERMANY))) return emptyList()
        fun part(s: String, pattern: String) = Regex(pattern, RegexOption.DOT_MATCHES_ALL).find(s)?.groupValues?.get(1)?.let(::text).orEmpty()
        var date = day
        var before = LocalTime.MIN
        val begun = page.split("pp-list-item--pd\">").drop(1).mapNotNull { s ->
            val time = runCatching { LocalTime.parse(part(s, """class="pd_time">(.*?)</span>""")) }.getOrNull() ?: return@mapNotNull null
            if (time < before) date = day.plusDays(1)
            before = time
            Triple(date.atTime(time), part(s, """pp-list-item__title--pd">\s*<span[^>]*>.*?</span>(.*?)</div>"""), part(s, "<h4>(.*?)</h4>"))
        }.filter { it.second.isNotEmpty() }.distinctBy { it.first }
        // Only the beginnings are given.
        return begun.mapIndexed { i, (start, title, about) ->
            val end = begun.getOrNull(i + 1)?.first ?: maxOf(begin(day.plusDays(1)), start.plusMinutes(15))
            Broadcast(start, end, title, about)
        }
    }

    private val entities = mapOf("quot" to "\"", "apos" to "'", "lt" to "<", "gt" to ">", "nbsp" to " ", "amp" to "&")

    /** What somebody would read there: no tags, no entities. */
    private fun text(html: String) = html.replace(Regex("<[^>]*>"), " ")
        .replace(Regex("&(#?)(\\w+);")) { m ->
            val (number, name) = m.destructured
            if (number.isEmpty()) entities[name] ?: m.value
            else (if (name.startsWith("x")) name.drop(1).toIntOrNull(16) else name.toIntOrNull())?.let { String(Character.toChars(it)) } ?: m.value
        }.replace(Regex("\\s+"), " ").trim()

    private fun write(list: List<Broadcast>) = JSONArray(list.map { JSONObject().put("start", "${it.start}").put("end", "${it.end}").put("title", it.title).put("about", it.about) })
    private fun read(a: JSONArray) = List(a.length()) { a.getJSONObject(it) }
        .map { Broadcast(LocalDateTime.parse(it.getString("start")), LocalDateTime.parse(it.getString("end")), it.getString("title"), it.getString("about")) }

    // ---------- What fits on the screen ----------

    /**
     * Divides a day so that no channel has more than [lines] programmes at a time. What is still running when a part begins
     * stands there again, so that no channel looks as if it had nothing on.
     */
    fun windows(channels: List<List<Broadcast>>, lines: Int): List<Window> {
        val from = channels.mapNotNull { it.firstOrNull()?.start }.minOrNull() ?: return emptyList()
        val end = channels.mapNotNull { c -> c.maxOfOrNull { it.end } }.max()
        return generateSequence(cut(channels, lines, from, end)) { w -> if (w.to < end) cut(channels, lines, w.to, end) else null }.toList()
    }

    private fun cut(channels: List<List<Broadcast>>, lines: Int, from: LocalDateTime, end: LocalDateTime): Window {
        val full = channels.mapNotNull { c -> c.filter { it.end > from }.getOrNull(lines)?.start }.filter { it > from }.minOrNull()
        return Window(from, minOf(full ?: end, end))
    }

    fun within(list: List<Broadcast>, w: Window) = list.filter { it.end > w.from && it.start < w.to }

    // ---------- From the programme to the recording ----------

    private fun words(s: String) = Search.plain(s).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.toSet()
    private fun key(s: String) = Search.plain(s).filter { it.isLetterOrDigit() }
    private val articles = setOf("der", "die", "das")

    /** "Bares für Rares" for "Bares für Rares - Lieblingsstücke": how the index calls the series. */
    fun series(b: Broadcast) = b.title.substringBefore(" - ")

    /** What to look for in the index if [b] was not shown for the first time: the episode is rarer than the series. */
    fun question(b: Broadcast) = b.about.ifEmpty { b.title }.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.joinToString(" ")

    /**
     * The recording of [b] among [films], or null: better none than the wrong one, so another episode never counts.
     * Shown for the first time, it has the same time in the index; a repeat is known by the names of series and episode, or of the film.
     */
    fun recording(b: Broadcast, films: List<Film>): Film? {
        val title = words(b.title) - articles
        val series = words(series(b)) - articles
        val about = words(b.about) - articles
        fun there(f: Film) = words("${f.show} ${f.title}")
        // The index also has single pieces of a programme, under the same time.
        val whole = films.filter { it.minutes >= b.minutes * 0.5 && it.minutes <= b.minutes * 1.3 + 5 }
        val sameTime = whole.filter { f -> f.at != null && abs(java.time.Duration.between(f.at, b.start).toMinutes()) <= 6 && there(f).any { it in title || it in about } }
        return sameTime.maxWithOrNull(compareBy<Film> { f -> there(f).count { it in title || it in about } }.thenByDescending { abs(it.minutes - b.minutes) })
            ?: whole.firstOrNull { f -> about.isNotEmpty() && series.isNotEmpty() && there(f).containsAll(about + series) }
            ?: whole.firstOrNull { f -> key(f.show + f.title) == key(b.title) || key(f.title) == key(b.title) && key(f.show) != key(b.title) }
    }
}
