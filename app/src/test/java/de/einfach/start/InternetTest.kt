package de.einfach.start

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.time.LocalDateTime

class InternetTest {
    @Test fun mapsOnly() {
        listOf("https://www.google.com/maps/dir//Beispielweg+1/", "https://maps.google.de/?q=Berlin", "https://maps.app.goo.gl/abc", "https://www.google.de/maps?q=a")
            .forEach { assertEquals(it, it, Internet.map(it)) }
        assertEquals("https://www.google.com/maps/dir//a", Internet.map("intent://www.google.com/maps/dir//a#Intent;scheme=https;package=com.google.android.apps.maps;end"))
        listOf(
            "https://www.google.com/search?q=maps", "https://www.google.com/mapsfoo", "https://example.org/https://www.google.com/maps/", "intent://a#Intent;scheme=https;package=org.example;end",
            "intent://example.org/x#Intent;scheme=https;package=com.google.android.apps.maps;end", "intent://a", "tel:030123456",
        ).forEach { assertNull(it, Internet.map(it)) }
    }

    @Test fun addressesAreOpenedAndEverythingElseIsLookedUp() {
        mapOf(
            "ard.de" to "https://ard.de", " www.Chefkoch.de " to "https://www.Chefkoch.de", "http://example.org/a?b=1" to "https://example.org/a?b=1",
            "müller.de/rezepte" to "https://müller.de/rezepte", "chefkoch punkt de" to "https://chefkoch.de",
        ).forEach { (typed, url) -> assertEquals(typed, url, Internet.website(typed)) }
        listOf("Rhododendron", "Wann blüht der Rhododendron?", "z.B. Rosen", "z.B.", "3.5", "javascript:alert(1)", "ard.de Programm", "file:///sdcard/a.html")
            .forEach { assertNull(it, Internet.website(it)) }
        assertEquals("https://www.google.com/search?hl=de&gl=de&q=B%C3%A4ume+%26+Str%C3%A4ucher", Internet.find(" Bäume & Sträucher "))
    }

    @Test fun namesForFavourites() {
        assertEquals("Rosen schneiden", Internet.shortName("Rosen schneiden | Garten", "https://example.org/x"))
        assertEquals("Hals-Nasen-Ohren-Arzt", Internet.shortName("Hals-Nasen-Ohren-Arzt – Wikipedia", "https://example.org/x"))
    }

    @Test fun spoken() {
        fun file(name: String) = JSONObject(File("../config/$name.json").readText())
        val rules = Rules(listOf("Anna Muster"), parseLayout(mergeConfig(file("common"), file("tablet"))), LocalDateTime.of(2026, 3, 4, 9, 0))
        mapOf(
            "Google Rosen schneiden" to Wish.Web("Rosen schneiden"), "Suche im Internet nach einem Wecker" to Wish.Web("einem Wecker"),
            "Kannst du im Internet nach Rosen suchen?" to Wish.Web("Rosen"), "Öffne chefkoch.de" to Wish.Web("chefkoch.de"),
            "Öffne das Internet" to Wish.Open(Tiles.INTERNET), "Ruf Anna an" to Wish.Call("Anna"), "Suche Traumschiff" to Wish.Episodes(Show("Traumschiff", "traumschiff", false)),
        ).forEach { (said, wish) -> if (wish is Wish.Episodes) assertEquals(said, "Traumschiff", (rules.understand(said) as Wish.Episodes).show.name) else assertEquals(said, wish, rules.understand(said)) }
    }
}
