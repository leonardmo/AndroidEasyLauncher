package de.einfach.start

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class AssistantTest {
    private fun file(name: String) = JSONObject(File("../config/$name.json").readText())
    private val layout = parseLayout(mergeConfig(file("common"), file("tablet")))
    private val now = LocalDateTime.of(2026, 3, 4, 9, 0) // a Wednesday
    private val rules = Rules(listOf("Anna Muster", "Bernd Muster", "Familie", "Anna-Lena Test"), layout, now)
    private fun said(s: String) = rules.understand(s)
    private fun ring(h: Int, m: Int, r: Repeat = Repeat.Once, day: LocalDate? = null) = Wish.Ring(LocalTime.of(h, m), r, day)

    @Test fun calls() {
        listOf("Ruf Anna an", "Rufe bitte Anna an.", "Anna anrufen", "Kannst du bitte Anna anrufen?", "Ich möchte mit Anna telefonieren", "Ruf mal die Anna an")
            .forEach { assertEquals(it, Wish.Call("Anna"), said(it)) }
        assertEquals(Wish.Call("Anna Muster"), said("ruf Anna Muster an"))
        assertNull(said("Kannst du mich morgen anrufen"))
    }

    @Test fun messages() {
        assertEquals(Wish.Message("Anna", "Ich komme später"), said("Schreib Anna ich komme später"))
        assertEquals(Wish.Message("Anna Muster", "Danke für das Bild"), said("Schreibe an Anna Muster: danke für das Bild"))
        assertEquals(Wish.Message("Bernd", "Hallo"), said("Schick eine Nachricht an Bernd hallo"))
        assertEquals(Wish.Message("Bernd", ""), said("Nachricht an Bernd"))
        assertEquals(Wish.Message("Bernd", "Gute Nacht"), said("Sag dem Bernd gute Nacht"))
        // Turning the sentence round is not for rules, so she is asked for the text instead.
        assertEquals(Wish.Message("Anna", ""), said("Sag Anna, dass ich später komme"))
        assertNull(said("Schreib Otto hallo"))
    }

    @Test fun alarms() {
        val tomorrow = now.toLocalDate().plusDays(1)
        assertEquals(ring(7, 0), said("Weck mich um 7 Uhr"))
        assertEquals(ring(7, 30), said("Stell den Wecker auf halb acht"))
        assertEquals(ring(7, 30, day = tomorrow), said("Wecke mich morgen um 7:30 Uhr"))
        assertEquals(ring(6, 45), said("Wecker auf viertel vor sieben"))
        assertEquals(ring(18, 15), said("Wecker um viertel nach 6 abends"))
        assertEquals(ring(8, 5, Repeat.Daily), said("Weck mich jeden Morgen um 8 Uhr 5"))
        assertEquals(ring(7, 0, Repeat.Workdays), said("Wecker Montag bis Freitag um 7"))
        assertEquals(ring(7, 0, day = LocalDate.of(2026, 3, 9)), said("Weck mich am Montag um sieben Uhr"))
        assertEquals(ring(9, 20), said("Weck mich in 20 Minuten"))
        assertEquals(ring(12, 30), said("Wecker auf halb eins"))
        assertEquals(Wish.Open(Tiles.ALARM), said("Mach den Wecker aus"))
        assertEquals(Wish.Open(Tiles.ALARM), said("Wecker"))
    }

    @Test fun televisionRadioAndTheRest() {
        assertEquals(Wish.Live(1), said("Schalte ZDF ein"))
        assertEquals(Wish.Live(0), said("Mach die ARD an"))
        assertEquals(Wish.Live(0), said("Das Erste"))
        assertEquals("Tagesschau", (said("Zeig mir die Tagesschau") as Wish.Episodes).show.name)
        assertEquals("Rosenheim-Cops", (said("Ich möchte Rosenheim Cops sehen") as Wish.Episodes).show.name)
        assertEquals(Wish.Open(Tiles.TV), said("Fernsehen"))
        assertEquals("WDR 4", (said("Mach WDR 4 Radio an") as Wish.Radio).station?.name)
        assertEquals(Wish.Radio(null), said("Radio"))
        assertEquals(Wish.RadioOff, said("Radio aus"))
        assertEquals(Wish.Louder, said("Mach lauter"))
        assertEquals(Wish.Open(Tiles.WEATHER), said("Wie wird das Wetter morgen?"))
        assertEquals(Wish.Emergency("112"), said("Ruf einen Krankenwagen"))
        assertNull(said("Sturm der Liebe"))
    }

    private fun answer(action: String, vararg more: Pair<String, String>) = JSONObject().put("choices", JSONArray().put(JSONObject().put("message", JSONObject().put(
        "content", JSONObject(mapOf("action" to action, "name" to "", "text" to "", "time" to "", "date" to "", "repeat" to "") + more).toString(),
    ))))

    @Test fun theModelCanOnlyPickFromTheList() {
        assertEquals(Wish.Message("Anna", "Ich komme später."), Ai.wish(answer("message", "name" to "Anna", "text" to "Ich komme später."), layout))
        assertEquals(ring(7, 30, day = LocalDate.of(2026, 3, 5)), Ai.wish(answer("alarm", "time" to "07:30", "date" to "2026-03-05"), layout))
        assertEquals(Wish.Open(Tiles.ALARM), Ai.wish(answer("alarm", "time" to "bald"), layout))
        assertEquals(Wish.Live(1), Ai.wish(answer("live_tv", "name" to "zdf"), layout))
        assertEquals(Wish.Answer("Rom ist die Hauptstadt."), Ai.wish(answer("question", "text" to "Rom ist die Hauptstadt."), layout))
        assertNull(Ai.wish(answer("question"), layout))
        assertNull(Ai.wish(answer("delete_everything"), layout))
        assertNull(Ai.wish(answer("call"), layout))
        val asked = Ai.question("Hallo", layout, now).toString()
        assertTrue("claude-haiku-5.5" in asked && "deny" in asked)
        assertFalse("Muster" in asked)
    }

    @Test fun pressesOnlyInTheRightChat() {
        val anna = Person(1, "Anna Muster", null, null, null, null, "0155 5000 1234")
        assertTrue(WhatsApp.isFor(anna, "Anna Muster"))
        assertTrue(WhatsApp.isFor(anna, "+49 155 50001234"))
        assertFalse(WhatsApp.isFor(anna, "Bernd Muster"))
        assertFalse(WhatsApp.isFor(anna, "Anna"))
        assertFalse(WhatsApp.isFor(anna, "+49 155 50009999"))
    }

    @Test fun theUsualPersonWinsIfTwoShareAName() {
        val all = listOf("Anna Muster", "Anna Beispiel", "Bernd").mapIndexed { i, n -> Person(i.toLong(), n, null, null, null, null) }
        assertEquals(listOf("Anna Beispiel"), People.named("Anna", listOf("Anna Beispiel"), all).map { it.name })
        assertEquals(2, People.named("Anna", emptyList(), all).size)
        assertEquals(listOf("Bernd"), People.named("Bernt", emptyList(), all).map { it.name })
    }
}
