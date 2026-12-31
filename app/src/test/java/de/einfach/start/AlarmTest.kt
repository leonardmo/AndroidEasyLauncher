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

    @Test fun saysWhenInWords() {
        val at = LocalDateTime.of(2026, 12, 24, 7, 5)
        assertEquals("morgen um 7:05 Uhr", ringDay(at, wednesday))
        assertEquals("am Montag um 7:00 Uhr", ringDay(LocalDateTime.of(2026, 12, 28, 7, 0), wednesday))
    }

    @Test fun toneIs520Hz() {
        val s = AlarmTone.samples()
        val halfSecond = AlarmTone.RATE / 2
        val rises = (1 until halfSecond).count { s[it - 1] < 0 && s[it] > 0 }
        assertEquals(260.0, rises.toDouble(), 1.0)
        assertEquals(0, s[halfSecond + 10].toInt())
    }

    @Test fun timerShowsWhatIsLeft() {
        assertEquals("10:00", countdown(600_000))
        assertEquals("10:00", countdown(599_001))
        assertEquals("9:59", countdown(599_000))
        assertEquals("0:01", countdown(1))
        assertEquals("0:00", countdown(-5))
        assertEquals("1:00:00", countdown(3_600_000))
        assertEquals("1 Minute", span(1))
        assertEquals("45 Minuten", span(45))
        assertEquals("1 Stunde", span(60))
        assertEquals("2 Stunden 1 Minute", span(121))
    }

    @Test fun theMinutesOfTheTimerGoOneByOneUpToTen() {
        assertEquals(listOf(1, 10, 15, 20, 0), listOf(0, 9, 10, 15, 55).map { otherMinutes(it, 1) })
        assertEquals(listOf(55, 0, 9, 10), listOf(0, 1, 10, 15).map { otherMinutes(it, -1) })
    }
}
