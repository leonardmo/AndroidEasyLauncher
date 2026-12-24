package de.einfach.start

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTest {
    @Test fun findsHalfTypedMisspeltAndSpokenNames() {
        assertTrue(Search.matches("mull", "Erika Müller"))
        assertTrue(Search.matches("müller erika", "Erika Müller"))
        assertTrue(Search.matches("Erike", "Erika Müller"))
        assertTrue(Search.matches("Mler", "Müler"))
        assertTrue(Search.matches("Bitte rufe Erika an", "Erika Müller"))
        assertTrue(Search.matches("Öffne WhatsApp", "WhatsApp"))
        assertFalse(Search.matches("Max", "Erika Müller"))
        assertFalse(Search.matches("Erika Schmidt", "Erika Müller"))
        assertFalse(Search.matches("", "Erika Müller"))
    }

    @Test fun keepsFilmTitlesButDropsChatter() {
        assertEquals("Die Rosenheim-Cops", Search.essence("Ich möchte Die Rosenheim-Cops sehen"))
        assertEquals("anrufen", Search.essence("anrufen"))
    }

    private fun entry(title: String, channel: String = "ZDF", hd: String = "https://x.example/hd.mp4") =
        JSONObject().put("title", title).put("topic", "Krimi").put("channel", channel).put("timestamp", 1798063860L)
            .put("duration", 5280).put("url_video", "https://x.example/sd.mp4").put("url_video_hd", hd)

    @Test fun filmsAreListedOnceAndOnlyInTheirNormalVersion() {
        val films = Mediathek.parse(
            JSONObject().put("result", JSONObject().put("results", JSONArray(listOf(
                entry("Der Fall (S01/E02)"), entry("Der Fall (S01/E02) (Audiodeskription)"), entry("Der Fall", "WDR"),
                entry("Aus Wien", "ORF"), entry("Le film", "ARTE.FR"), entry("Ohne HD", hd = ""),
            )))),
        )
        assertEquals(listOf("Der Fall", "Ohne HD"), films.map { it.title })
        assertEquals(listOf("https://x.example/hd.mp4", "https://x.example/sd.mp4"), films.map { it.url })
        assertEquals(88, films[0].minutes)
    }
}
