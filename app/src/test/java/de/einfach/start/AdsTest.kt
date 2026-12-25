package de.einfach.start

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AdsTest {
    private val rules = AdRules(
        listOf("werbung.example", "3 fremd.example", "zeitung.example/anzeigen/", "3 bilder.example/ad/"),
        listOf(".anzeige", "#banner", "zeitung.example,blatt.example##.promo", "google.*###tads", "blatt.example#@#.anzeige", "~blatt.example##.kasten", "karten.example#@#*", "karten.example##.eigen"),
    )

    @Test fun advertisingIsNotLoaded() {
        val page = "www.zeitung.example"
        listOf("https://werbung.example/a.js", "https://cdn.werbung.example:443/", "https://fremd.example?x=1", "https://www.zeitung.example/anzeigen/1.png", "https://bilder.example/ad/1.png")
            .forEach { assertTrue(it, rules.blocks(it, page)) }
        listOf("https://keinewerbung.example/a.js", "https://www.zeitung.example/bilder/1.png", "https://bilder.example/foto.png", "https://zeitung.example/?u=werbung.example", "data:image/png;base64,AA", "")
            .forEach { assertFalse(it, rules.blocks(it, page)) }
        // On its own website it is what she came for.
        assertFalse(rules.blocks("https://www.fremd.example/a.js", "fremd.example"))
        assertFalse(rules.blocks("https://www.werbung.example/a.js", "werbung.example"))
    }

    @Test fun advertisingPretendingToBeAPicture() {
        assertTrue(Ads.disguised("/image/a.jpg", "text/html,application/xhtml+xml,image/webp,*/*;q=0.8"))
        assertFalse(Ads.disguised("/image/a.jpg", "image/avif,image/webp,*/*;q=0.8"))
        assertFalse(Ads.disguised("/karte.html", "text/html,*/*"))
    }

    @Test fun placesForAdvertisingAreHidden() {
        assertEquals(listOf(".anzeige", "#banner", ".kasten"), rules.hidden("andere.example"))
        assertEquals(setOf(".anzeige", "#banner", ".kasten", ".promo"), rules.hidden("www.zeitung.example").toSet())
        assertEquals(setOf("#banner", ".promo"), rules.hidden("blatt.example").toSet())
        assertTrue("#tads" in rules.hidden("www.google.de") && "#tads" in rules.hidden("google.com"))
        assertEquals(listOf(".eigen"), rules.hidden("karten.example"))
    }

    @Test fun realListsWork() {
        fun lines(name: String) = File("src/main/assets/ads/$name").readLines()
        val real = AdRules(lines("block.txt"), lines("hide.txt"))
        assertTrue(real.blocks("https://securepubads.g.doubleclick.net/tag/js/gpt.js", "www.zeitung.example"))
        listOf("https://de.wikipedia.org/w/load.php", "https://www.tagesschau.de/a.js", "https://img.chefkoch-cdn.de/a.jpg", "https://upload.wikimedia.org/a.png", "https://www.gstatic.com/a.js")
            .forEach { assertFalse(it, real.blocks(it, "www.zeitung.example")) }
        assertTrue("#tads" in real.hidden("www.google.com"))
        assertTrue(real.hidden("www.tagesschau.de").size > 5000)
    }
}
