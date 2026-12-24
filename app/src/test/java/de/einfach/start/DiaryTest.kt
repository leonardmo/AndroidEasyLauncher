package de.einfach.start

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiaryTest {
    @Test fun noNumbersOrAddresses() {
        assertEquals("call from …", discreet("call from +49 30 123456"))
        assertEquals("call from …", discreet("call from 030/123456"))
        assertEquals("registration Ok <sip:…>", discreet("registration Ok <sip:030123456@tel.t-online.de>"))
        assertEquals("example.org/… failed", discreet("https://example.org/a?q=krank failed"))
        // Times, versions and error numbers are what the diary is for.
        listOf("war beendet um 2026-12-24T21:32:39", "Fehler 1/-1004", "Android 17, Stand 2026-12-24T21:32", "Akku 70 %").forEach { assertEquals(it, discreet(it)) }
    }

    @Test fun theNewestLinesFitBelowThePicture() {
        val words = caption("Internet da · Akku 70 %", List(100) { "12:00:00  Seite: Nummer $it" })
        assertTrue(words.length <= 930)
        assertTrue("Internet da" in words)
        assertTrue(words.endsWith("Nummer 99"))
        assertFalse("Nummer 1\n" in words)
    }
}
