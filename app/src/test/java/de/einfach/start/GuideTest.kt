package de.einfach.start

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class GuideTest {
    private val day = LocalDate.of(2026, 3, 2)
    private fun at(time: String, next: Boolean = false): LocalDateTime = LocalDateTime.parse("${if (next) day.plusDays(1) else day}T$time")
    private fun on(from: String, to: String, title: String, about: String = "") = Broadcast(at(from), at(to), title, about)
    private fun film(show: String, title: String, at: String, minutes: Int) =
        Film(title, show, "ZDF", day, minutes, "https://x.example/${title.hashCode()}", at = LocalDateTime.parse(at))

    @Test fun theDayOfTelevisionBeginsInTheMorning() {
        assertEquals(day, Guide.day(at("05:30")))
        assertEquals(day, Guide.day(at("01:00", next = true)))
        assertEquals(day.minusDays(1), Guide.day(at("05:00")))
    }

    @Test fun readsTheServiceOfArd() {
        fun entry(from: String, to: String, title: String, id: String?) = JSONObject().put("broadcastedOn", from).put("broadcastEnd", to).put("title", title)
            .put("coreTitle", title).put("coreSubline", " Folge 1 ").put("links", JSONObject().apply { id?.let { put("target", JSONObject().put("urlId", it)) } })
        val slots = JSONArray().put(JSONArray().put(entry("2026-03-02T20:15:00+01:00", "2026-03-02T21:45:00+01:00", "Krimi", "abc")))
            .put(JSONArray().put(entry("2026-03-02T19:45:00Z", "2026-03-02T20:15:00Z", "Spät", null)))
        val list = Guide.ard(JSONObject().put("channels", JSONArray().put(JSONObject().put("timeSlots", slots))))
        assertEquals(listOf("Krimi", "Spät"), list.map { it.title })
        assertEquals(at("20:45"), list[1].start) // always the time in Germany
        assertEquals("abc", list[0].id)
        assertNull(list[1].id)
        assertEquals("Folge 1", list[0].about)
        assertTrue(Guide.ard(JSONObject().put("channels", JSONArray())).isEmpty())
    }

    private fun press(vararg items: Triple<String, String, String>) = """<div class="day_separator">Montag, 2. März 2026</div>""" + items.joinToString("") { (time, title, about) ->
        """<div class="pd_list_item pp-list-item pp-list-item--pd"><div class="pp-list-item__title pp-list-item__title--pd"><span class="pd_time">$time</span>
           $title
           </div><h4>$about</h4></div>"""
    }

    @Test fun readsThePressPagesOfZdf() {
        val page = press(Triple("05:40", "Der &quot;Test&quot;<br>am Morgen", ""), Triple("23:20", "Krimi &amp; Co", "Die Folge"), Triple("00:50", "Nachtfilm", ""))
        val list = Guide.zdf(page, day)
        assertEquals(listOf("Der \"Test\" am Morgen", "Krimi & Co", "Nachtfilm"), list.map { it.title })
        assertEquals("Die Folge", list[1].about)
        assertEquals(at("00:50", next = true), list[1].end)
        assertEquals(at("05:30", next = true), list[2].end)
        // An address that is not accepted leads to the page of today.
        assertTrue(Guide.zdf(page, day.plusDays(1)).isEmpty())
        val links = """<a title="02.03.2026" target="_self" href="/programmwochen?a=1&amp;x%5Bstation%5D=01&amp;cHash=ab">2</a>"""
        assertEquals(mapOf(day to "/programmwochen?a=1&x%5Bstation%5D=01&cHash=ab"), Guide.addresses(links))
    }

    @Test fun theIndexStandsInForThePressPages() {
        val films = listOf(
            film("heute 19:00 Uhr", "heute", "2026-03-02T19:00", 20), film("ZDFheute live", "Streit", "2026-03-02T19:00", 25),
            film("Politik", "Ein Beitrag", "2026-03-02T21:55", 18), film("Trödel", "Ausschnitt", "2026-03-02T15:05", 8),
            film("Trödel", "Die ganze Folge", "2026-03-02T15:05", 50), film("Nachtfilm", "Spät", "2026-03-03T00:10", 90),
            film("Trödel", "Am nächsten Tag", "2026-03-03T15:05", 50),
        )
        assertEquals(listOf("Die ganze Folge", "heute", "Spät"), Guide.shown(films, day).map { it.about })
        assertEquals(at("15:55"), Guide.shown(films, day)[0].end)
    }

    @Test fun noChannelHasMoreThanFits() {
        val news = List(10) { Broadcast(at("08:00").plusMinutes(it * 30L), at("08:30").plusMinutes(it * 30L), "Nachrichten $it") }
        val long = listOf(on("08:00", "11:00", "Langer Film"), on("11:00", "13:00", "Noch ein Film"))
        val windows = Guide.windows(listOf(news, long, emptyList()), 4)
        assertEquals(listOf("08:00", "10:00", "12:00").map(::at), windows.map { it.from })
        assertEquals(at("13:00"), windows.last().to)
        windows.forEach { w -> assertTrue(Guide.within(news, w).size in 1..4) }
        // Still running, so it is there again.
        assertEquals(listOf("Langer Film", "Noch ein Film"), Guide.within(long, windows[1]).map { it.title })
        assertTrue(Guide.windows(listOf(emptyList()), 4).isEmpty())
    }

    @Test fun findsTheRecordingAndNeverAnotherEpisode() {
        val films = listOf(
            film("heute 19:00 Uhr", "ZDF heute Sendung vom 2. März 2026", "2026-03-02T19:00", 19),
            film("heute 19:00 Uhr", "Ein Beitrag aus der Sendung", "2026-03-02T19:00", 3),
            film("Die Rosenheim-Cops", "Der Tote im Test", "2015-01-01T19:25", 43),
            film("SOKO Stuttgart", "Hinter der Tür", "2020-01-01T18:00", 43),
            film("Spielfilme", "Ein Film", "2026-02-01T20:15", 114),
            film("Trödel", "Lieblingsstücke vom 1. März", "2026-03-01T15:05", 50),
        )
        fun found(b: Broadcast) = Guide.recording(b, films)?.title
        assertEquals("ZDF heute Sendung vom 2. März 2026", found(on("19:00", "19:20", "heute")))
        assertEquals("Der Tote im Test", found(on("16:10", "17:00", "Die Rosenheim-Cops", "Der Tote im Test")))
        assertNull(found(on("16:10", "17:00", "Die Rosenheim-Cops", "Eine andere Folge")))
        assertNull(found(on("11:15", "12:00", "SOKO Wismar", "Hinter der Tür")))
        assertEquals("Ein Film", found(on("20:15", "22:05", "Ein Film")))
        assertNull(found(on("15:05", "16:00", "Trödel")))
        assertNull(found(on("17:00", "17:10", "heute")))
    }

    @Test fun takesTheNormalVersionOfARecording() {
        fun media(url: String, width: Int, audio: String = "standard", type: String = "video/mp4") = JSONObject().put("url", "https://x.example/$url").put("mimeType", type)
            .put("maxHResolutionPx", width).put("audios", JSONArray().put(JSONObject().put("kind", audio).put("languageCode", "deu")))
        fun page(kind: String, vararg media: JSONObject) = JSONObject().put("widgets", JSONArray().put(JSONObject().put("mediaCollection", JSONObject().put("embedded",
            JSONObject().put("streams", JSONArray().put(JSONObject().put("kind", kind).put("media", JSONArray(media.toList()))))))))
        val b = on("20:15", "21:45", "Krimi")
        fun url(p: JSONObject) = Mediathek.item(p, b, "WDR")?.url?.substringAfterLast('/')
        assertEquals("hd", url(page("main", media("auto", 1920, type = "application/vnd.apple.mpegurl"), media("sd", 960), media("hd", 1280), media("blind", 1920, "audio-description"))))
        assertEquals("auto", url(page("main", media("auto", 1920, type = "application/vnd.apple.mpegurl"))))
        assertNull(url(page("sign-language", media("hd", 1280))))
        assertNull(url(JSONObject().put("widgets", JSONArray())))
    }
}
