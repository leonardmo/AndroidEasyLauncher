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
        assertEquals(phone.stations, tablet.stations)
        assertTrue(phone.stations.isNotEmpty())
        assertTrue(tablet.shows.first().newest)
        assertEquals("Tatort", tablet.shows.first { it.name == "Tatort" }.search)
        assertEquals(setOf(Tiles.WHATSAPP), phone.messageApps)
        assertEquals(phone.messageApps, tablet.messageApps)
        assertEquals(listOf(1, 2, 2, 2), tileRows(phone.tiles, phone.columns).map { it.size })
        assertEquals(listOf(5, 5), tileRows(tablet.tiles, tablet.columns).map { it.size })
    }

    @Test fun ownFileWinsAndNullMeansDefault() {
        val l = layout("phone", """{"columns": 3, "bar": null, "tiles": ["@alarm"]}""")
        assertEquals(3, l.columns)
        assertEquals(5, l.bar.size)
        // "Alle Apps" leads to the settings, so it can never get lost.
        assertEquals(listOf(Tiles.ALARM, Tiles.ALL), l.tiles.map { it.id })
    }

    @Test fun typosAreReported() {
        assertTrue(runCatching { layout("phone", """{"tiles": ["@alrm"]}""") }.isFailure)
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
