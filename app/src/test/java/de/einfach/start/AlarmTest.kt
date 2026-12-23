package de.einfach.start

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class AlarmTest {
    private val wednesday = LocalDateTime.of(2026, 12, 23, 6, 30)
    private fun alarm(repeat: Repeat) = Alarm(1, 7, 0, repeat)

    @Test fun dailyRingsTodayThenTomorrow() {
        assertEquals(LocalDateTime.of(2026, 12, 23, 7, 0), nextRing(alarm(Repeat.Daily), wednesday))
        // At the very minute it rings, the next one is tomorrow: no endless ringing.
        assertEquals(LocalDateTime.of(2026, 12, 24, 7, 0), nextRing(alarm(Repeat.Daily), wednesday.withHour(7).withMinute(0)))
    }

    @Test fun workdaysSkipTheWeekend() {
        val friday = LocalDateTime.of(2026, 12, 25, 8, 0)
        assertEquals(LocalDateTime.of(2026, 12, 28, 7, 0), nextRing(alarm(Repeat.Workdays), friday))
    }

    @Test fun onceRingsOneTimeOnly() {
        val a = armed(alarm(Repeat.Once), wednesday)
        assertEquals(LocalDateTime.of(2026, 12, 23, 7, 0), nextRing(a, wednesday))
        assertNull(nextRing(a, wednesday.plusHours(1)))
        assertEquals(24, armed(a, wednesday.plusHours(1)).date!!.dayOfMonth)
    }

    @Test fun offNeverRings() = assertNull(nextRing(alarm(Repeat.Daily).copy(on = false), wednesday))

    @Test fun saysWhenInWords() {
        val at = LocalDateTime.of(2026, 12, 24, 7, 5)
        assertEquals("morgen um 7:05 Uhr", ringDay(at, wednesday))
        assertEquals("am Montag um 7:00 Uhr", ringDay(LocalDateTime.of(2026, 12, 28, 7, 0), wednesday))
        assertEquals("in 1 Stunde und 1 Minute", ringIn(wednesday.plusMinutes(61).minusSeconds(30), wednesday))
    }

    @Test fun toneIs520Hz() {
        val s = AlarmTone.samples()
        val halfSecond = AlarmTone.RATE / 2
        val rises = (1 until halfSecond).count { s[it - 1] < 0 && s[it] > 0 }
        assertEquals(260.0, rises.toDouble(), 1.0)
        assertEquals(0, s[halfSecond + 10].toInt())
    }
}
