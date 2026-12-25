package de.einfach.start

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

    @Test fun timers() {
        mapOf(
            "Timer 10 Minuten" to 10, "Stell bitte einen Timer auf zehn Minuten" to 10, "Stelle den Timer auf 25 Minuten." to 25,
            "Timer eine halbe Stunde" to 30, "Timer Viertelstunde" to 15, "Timer auf dreiviertelstunde" to 45, "Timer anderthalb Stunden" to 90,
            "Eieruhr fünf Minuten" to 5, "Timer für eine Minute" to 1, "Timer 1 Stunde 20 Minuten" to 80, "Timer 100 Minuten" to 100, "Timer zwei Stunden" to 120,
        ).forEach { (s, m) -> assertEquals(s, Wish.Timer(m), said(s)) }
        listOf("Timer", "Mach den Timer aus", "Timer 30 Sekunden", "Timer fünfzehn Minuten", "Timer 2,5 Stunden").forEach { assertEquals(it, Wish.Open(Tiles.TIMER), said(it)) }
        assertEquals(Wish.Message("Anna", "Der Timer läuft"), said("Schreib Anna der Timer läuft"))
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

    private fun quick(s: String, where: Where = Where.Everything, ready: Boolean = true, online: Boolean = true, first: Boolean = true) =
        quick(s, where, listOf("Anna Muster"), layout, now, ready, online, first) { it == "Anna" }

    @Test fun easyWishesNeedNoModel() {
        assertEquals(Wish.Louder, quick("Lauter"))
        assertEquals(Wish.Call("Anna"), quick("Ruf Anna an"))
        assertEquals(Wish.Open(Tiles.WEATHER), quick("Wetter"))
        assertEquals("Tagesschau", (quick("Tagesschau") as Wish.Episodes).show.name)
        // Not in Contacts: the number may be on the internet. A real question about the weather deserves an answer.
        assertNull(quick("Ruf die Stadtbücherei an"))
        assertNull(quick("Brauche ich morgen einen Regenschirm?"))
        assertNull(quick("etwas Lustiges"))
        // The answer to a question of the assistant.
        assertNull(quick("Tagesschau", first = false))
        assertEquals(Wish.Emergency("112"), quick("Ich brauche einen Krankenwagen", first = false))
    }

    @Test fun withoutAModelItIsASearch() {
        assertEquals(Wish.Find("etwas Lustiges für heute Abend"), quick("etwas Lustiges für heute Abend", ready = false))
        assertEquals(Wish.Call("Otto"), quick("Ruf Otto an", ready = false))
        assertEquals(Wish.Find("Otto"), quick("Otto", online = false))
        assertNull(quick("Wie hoch ist der Kölner Dom", online = false))
        assertEquals(Wish.Find("Otto"), quick("Otto", Where.People))
        assertEquals(Wish.Web("Wetter in Rom"), quick("Wetter in Rom", Where.Internet))
    }

    @Test fun onlyHarmlessNumbersAreOffered() {
        listOf("0221 123456", "+49 221 123456", "0155 50001234", "116117", "0800 1234567").forEach { assertNull(it, callable(it)) }
        listOf("0900 1234567", "0137 123456", "0180 5123456", "11833", "+43 1 23456", "0044 20 123456", "110", "123456", "0221").forEach { assertNotNull(it, callable(it)) }
    }

    @Test fun aNumberMustStandOnThePage() {
        assertTrue(has("Tel.: 0221 / 12 34-56", "+49 221 123456"))
        assertTrue(has("<a href='x'><b>+49</b> (0)221 <b>123</b>456</a>", "0221123456"))
        assertFalse(has("Tel.: 0221 / 12 34-57", "0221 123456"))
    }

    @Test fun rulesNameNobody() {
        val rules = assistantRules(layout, now, false, Where.Everything)
        assertTrue("Mittwoch" in rules && "2026-03-04" in rules)
        assertFalse("Muster" in rules)
    }

    @Test fun readsUpToTheEndOfASentence() {
        assertEquals("Kurz.", spokenPart("Kurz."))
        assertTrue(spokenPart("Das ist ein Satz. ".repeat(100)).let { it.length <= 900 && it.endsWith("Satz.") })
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
