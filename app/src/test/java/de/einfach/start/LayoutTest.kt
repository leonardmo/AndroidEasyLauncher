package de.einfach.start

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LayoutTest {
    private fun file(name: String) = JSONObject(File("../config/$name.json").readText())
    private fun layout(device: String, own: String = "{}") =
        parseLayout(mergeConfig(file("common"), file(device), JSONObject(own)))

    @Test fun shippedLayoutsAreValid() {
        val phone = layout("phone")
        val tablet = layout("tablet")
        assertTrue(phone.phone)
        assertFalse("hearing" in phone.bar)
        // Home and back sit in the bottom right corner, where Samsung has them.
        assertEquals(listOf("close", "start", "back"), phone.bar.takeLast(3))
        assertEquals(phone.bar.takeLast(3), tablet.bar.takeLast(3))
        assertTrue("hearing" in tablet.bar)
        assertEquals(listOf("hearing", "speaker"), tablet.bar.take(2))
        assertEquals(60, tablet.hearingAidOffMinutes)
        assertEquals(0, layout("tablet", """{"hearingAidOffMinutes": 0}""").hearingAidOffMinutes)
        // The button "Problem" needs somebody to send to.
        assertFalse("report" in tablet.bar)
        assertTrue("report" in layout("tablet", """{"helper": "Max Muster"}""").bar)
        assertEquals("Max Muster", layout("phone", """{"helper": "Max Muster"}""").helper)
        assertEquals(phone.voiceModel, tablet.voiceModel)
        assertTrue(phone.voiceModel.isNotEmpty())
        assertEquals("a/b", layout("tablet", """{"voiceModel": "a/b"}""").voiceModel)
        assertTrue(phone.speechModel.isNotEmpty() && phone.speechVoice.isNotEmpty())
        assertEquals("anna", layout("tablet", """{"speechVoice": "anna"}""").speechVoice)
        assertEquals(phone.stations, tablet.stations)
        assertTrue(phone.stations.isNotEmpty())
        assertEquals("WDR 5", tablet.alarmStation?.name)
        assertEquals(null, layout("tablet", """{"alarmStation": "-"}""").alarmStation)
        assertEquals(100, tablet.alarmVolume)
        assertEquals(60, layout("tablet", """{"alarmVolume": 60}""").alarmVolume)
        assertTrue(tablet.shows.first().newest)
        assertEquals(listOf("Fotos"), tablet.photoFolders)
        assertEquals(listOf("Bilder/Garten", "Fotos"), layout("phone", """{"photoFolders": ["/Bilder/Garten/", "Fotos", " "]}""").photoFolders)
        assertEquals(5, tablet.websites.size)
        assertTrue(phone.adBlocker && tablet.adBlocker)
        assertFalse(layout("tablet", """{"adBlocker": false}""").adBlocker)
        assertEquals("Traumschiff", tablet.shows.first { it.name == "Traumschiff" }.search)
        assertEquals(setOf(Tiles.WHATSAPP), phone.messageApps)
        assertEquals(phone.messageApps, tablet.messageApps)
        assertEquals(listOf(1, 2, 2, 2), tileRows(phone.tiles, phone.columns).map { it.size })
        assertEquals(listOf(3, 4, 3), tileRows(tablet.tiles, tablet.columns).map { it.size })
    }

    @Test fun forTheLeftHandStartAndBackAreOnTheLeft() {
        assertEquals(listOf("close", "start", "back"), layout("tablet").bar.takeLast(3))
        val l = layout("tablet", """{"controlsLeft": true, "helper": "Max Muster"}""")
        assertTrue(l.controlsLeft)
        assertEquals(listOf("back", "start", "close", "report", "quieter", "louder", "hearing", "speaker"), l.bar)
    }

    @Test fun ownFileWinsAndNullMeansDefault() {
        val l = layout("phone", """{"columns": 3, "bar": null, "tiles": ["@alarm"]}""")
        assertEquals(3, l.columns)
        assertEquals(5, l.bar.size)
        // "Alle Apps" leads to the settings, so it can never get lost.
        assertEquals(listOf(Tiles.ALARM, Tiles.ALL), l.tiles.map { it.id })
    }

    @Test fun peopleToCallComeFromTheConfig() {
        assertEquals(null, layout("phone").callPeople)
        assertTrue(layout("phone").telephone)
        assertFalse(layout("tablet", """{"telephone": false}""").telephone)
        assertFalse(layout("phone").landline)
        assertTrue(layout("tablet").landline)
        assertFalse(layout("tablet", """{"landline": false}""").landline)
        assertEquals(listOf("+4930123", "+4930123", "+4930123"), listOf("030 123", "0049 30/123", "+49 30 123").map(::internationalNumber))
        assertEquals(listOf("Max", "Erika Muster"), layout("tablet", """{"callPeople": ["Max", " Erika Muster"]}""").callPeople)
        val all = listOf("Erika Muster", "Erika Beispiel", "Max Muster", "Maximilian Test").mapIndexed { i, n -> Person(i.toLong(), n, null, null, null, null) }
        fun names(vararg wanted: String) = People.chosen(wanted.toList(), all).map { it.name }
        assertEquals(listOf("Max Muster", "Erika Muster"), names("max", "Erika Muster"))
        assertEquals(listOf("Erika Muster", "Erika Beispiel"), names("Erika"))
        assertEquals(emptyList<String>(), names("Otto"))
    }

    @Test fun channelsAreChosenByNameOrWrittenOut() {
        val usual = layout("tablet")
        assertEquals(listOf("Das Erste", "ZDF", "WDR"), usual.channels.map { it.name })
        assertEquals(listOf("daserste", Guide.ZDF, "wdr"), usual.channels.map { it.guide })
        assertTrue(usual.allChannels.all { it.guide.isNotEmpty() && it.stream.startsWith("https://") })
        assertEquals(usual.allChannels.size, usual.allChannels.map { it.name }.distinct().size)
        // Files from before there was a list have everything written out, but no "guide".
        val old = layout("tablet", """{"tvChannels": ["NDR", {"name": "ZDF", "stream": "https://x.example/1"}, {"name": "Eigener", "stream": "https://x.example/2"}]}""")
        assertEquals(listOf("ndr", Guide.ZDF, ""), old.channels.map { it.guide })
        assertEquals("https://x.example/1", old.channels[1].stream)
        assertEquals(usual.allChannels.size + 1, old.allChannels.size)
        assertTrue(runCatching { layout("tablet", """{"tvChannels": ["Das Zweite"]}""") }.isFailure)
    }

    @Test fun typosAreReported() {
        assertTrue(runCatching { layout("phone", """{"tiles": ["@alrm"]}""") }.isFailure)
        assertTrue(runCatching { layout("phone", """{"websites": [{"name": "Alt", "url": "http://example.org"}]}""") }.isFailure)
        assertTrue(runCatching { layout("phone", """{"bar": ["strat"]}""") }.isFailure)
        assertTrue(runCatching { layout("phone", """{"messages": "tile"}""") }.isFailure)
        assertTrue(runCatching { layout("phone", """{"tiles": [{"id": "@alarm", "color": "green"}]}""") }.isFailure)
    }

    @Test fun tilesSurviveSaving() {
        val t = TileSpec("@people", "Anrufen", 0xFF137545, true)
        val again = parseLayout(mergeConfig(file("phone"), JSONObject().put("tiles", listOf(t.toJson()).let { org.json.JSONArray(it) })))
        assertEquals(t, again.tiles[0])
    }
}
