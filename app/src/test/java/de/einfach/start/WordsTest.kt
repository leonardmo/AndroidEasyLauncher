package de.einfach.start

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WordsTest {
    private val list = File("src/main/assets/words/de.txt").readLines().map { it.substringBefore('\t') to it.substringAfter('\t').toInt() }
    private fun words(said: Said = Said()) = Words(list.asSequence(), said)

    @Test fun finishesWords() {
        val w = words()
        fun has(before: String, word: String) = w.suggest(before).let { assertTrue("$before: $it", word in it) }
        has("Ich backe einen Apfelk", "Apfelkuchen")
        has("Dank", "Danke")
        has("Ich komme mor", "morgen")
        has("Ich gehe nach Haus", "Hause")
        has("Das ist fur", "für")
        has("bis übermor", "übermorgen")
        has("viele Gru", "Grüße")
        has("Was ist überh", "überhaupt")
        has("wann nimm", "nimmst")
        assertEquals("Dank", w.suggest("vielen dan").first())
        assertEquals("Haus", w.suggest("ein haus").first())
    }

    @Test fun mendsWords() {
        val w = words()
        fun has(before: String, word: String) = w.suggest(before).let { assertTrue("$before: $it", word in it) }
        has("wir sehen uns mrogen", "morgen")
        has("das war shcön", "schön")
        has("ich habe vergesen", "vergessen")
        has("viele Grüsse und Weinachten", "Weihnachten")
    }

    @Test fun knowsWhatComesNext() {
        val w = words()
        assertEquals(listOf("Ich", "Hallo", "Danke"), w.suggest(""))
        assertEquals("Ich", w.suggest("Bis morgen. ").first())
        assertEquals(listOf("Morgen", "Tag", "Abend"), w.suggest("Guten "))
        assertTrue(w.suggest("Ja,").isEmpty())
        assertEquals("Danke", w.suggest("Hallo. dank").first())
    }

    @Test fun thereIsEnoughToChooseFrom() {
        val w = words()
        listOf("", "Ich ", "Guten Morgen ", "Das Haus ", "Ich ko", "Wir geh").forEach { before ->
            val found = w.suggest(before, 8)
            assertEquals("$before: $found", 8, found.distinct().size)
        }
    }

    @Test fun learnsHerWords() {
        val said = Said()
        val w = words(said)
        repeat(2) { said.learn("liebe", "Ottilie") }
        assertEquals("Ottilie", w.suggest("Liebe ").first())
        assertEquals("Ottilie", w.suggest("Die Otti").first())
        said.setNames(setOf("Zwetschgenried"))
        assertEquals(listOf("Zwetschgenried"), w.suggest("Frau Zwetschgenr"))
    }

    @Test fun smallThings() {
        assertEquals("Grüße", typedWord("Viele Grüße"))
        assertEquals("", typedWord("Viele Grüße "))
        assertTrue(beginsSentence("Gut. "))
        assertFalse(beginsSentence("z.B"))
        assertEquals(1, distance("mrogen", "morgen", 2))
        assertEquals(2, distance("abc", "xyz", 1))
    }

    @Test fun isFastEnough() {
        val w = words()
        w.suggest("vergesen")
        val start = System.nanoTime()
        repeat(20) { w.suggest("vergesen") }
        assertTrue((System.nanoTime() - start) / 20 / 1_000_000 < 60)
    }

    @Test fun recordingIsAWaveFile() {
        val file = wav(byteArrayOf(1, 2, 3, 4), 16_000)
        assertEquals(48, file.size)
        assertEquals("RIFF", String(file, 0, 4))
        assertEquals("WAVE", String(file, 8, 4))
        assertEquals(4, file[40].toInt())
    }
}
