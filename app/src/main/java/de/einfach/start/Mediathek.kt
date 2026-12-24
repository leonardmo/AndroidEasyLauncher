package de.einfach.start

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class Film(val title: String, val show: String, val channel: String, val day: LocalDate, val minutes: Int, val url: String)

/**
 * What ARD, ZDF and the regional channels have in their media libraries, from the free public index
 * mediathekviewweb.de. The films themselves come straight from the broadcasters. Only the search words are sent.
 */
object Mediathek {
    /** Null if there is no connection. Blocking. */
    fun search(words: String, onlyShow: Boolean = false): List<Film>? = runCatching {
        val c = URL("https://mediathekviewweb.de/api/query").openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("Content-Type", "text/plain")
        try {
            c.outputStream.use { it.write(query(words, onlyShow).toString().toByteArray()) }
            parse(JSONObject(c.inputStream.bufferedReader().use { it.readText() }))
        } finally {
            c.disconnect()
        }
    }.getOrNull()

    private fun query(words: String, onlyShow: Boolean) = JSONObject()
        .put("queries", JSONArray().put(JSONObject().put("fields", JSONArray(if (onlyShow) listOf("topic") else listOf("title", "topic"))).put("query", words)))
        .put("sortBy", "timestamp").put("sortOrder", "desc").put("future", false).put("offset", 0).put("size", 80)
        .put("duration_min", 8 * 60) // no trailers and snippets

    fun parse(answer: JSONObject): List<Film> {
        val list = answer.getJSONObject("result").getJSONArray("results")
        return List(list.length()) { list.getJSONObject(it) }
            .filter { german(it.getString("channel")) && variants.none { v -> v in it.getString("title") + it.getString("topic") } }
            .map { o ->
                Film(
                    o.getString("title").replace(episode, "").trim(), o.getString("topic").trim(), o.getString("channel"),
                    Instant.ofEpochSecond(o.getLong("timestamp")).atZone(ZoneId.of("Europe/Berlin")).toLocalDate(),
                    o.optInt("duration") / 60, o.optString("url_video_hd").ifBlank { o.optString("url_video") },
                )
            }
            .filter { it.url.startsWith("https://") }
            .distinctBy { it.title.lowercase() } // the same film is often listed by several channels
    }

    /** Austrian and Swiss films mostly do not play in Germany, and Arte is listed once per language (ARTE.FR ...). */
    private fun german(channel: String) = channel != "ORF" && channel != "SRF" && (!channel.startsWith("ARTE.") || channel == "ARTE.DE")

    private val variants = listOf("Audiodeskription", "Gebärdensprache", "Hörfassung", "Originalversion", "(OV)", "Trailer")
    private val episode = Regex("""\s*\(S\d+/E\d+\)""")

    // ---------- Where she stopped watching ----------

    private fun store(c: Context) = c.getSharedPreferences("films", Context.MODE_PRIVATE)

    fun position(c: Context, f: Film): Int = store(c).getInt(f.url, 0)

    /** Forgotten near the beginning and at the end, so that a film seen to the end starts anew. */
    fun remember(c: Context, f: Film, at: Int, length: Int) {
        if (length <= 0) return
        val e = store(c).edit()
        if (at < 60_000 || at > length - 120_000) e.remove(f.url) else {
            if (store(c).all.size > 100) e.clear()
            e.putInt(f.url, at)
        }
        e.apply()
    }
}
