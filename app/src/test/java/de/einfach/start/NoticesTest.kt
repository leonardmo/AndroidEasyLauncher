package de.einfach.start

import android.provider.CallLog
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class NoticesTest {
    @Test fun namesTheSenderOnlyWhereTheTitleDoesNot() {
        assertEquals("Clara: Wie schön!", Notices.withSender("Familie", "Clara", "Wie schön!"))
        assertEquals("Hallo", Notices.withSender("Anna", "Anna", "Hallo"))
        assertEquals("Hallo", Notices.withSender("Anna (2 Nachrichten)", "Anna", "Hallo"))
        assertEquals("Hallo", Notices.withSender("Anna", null, "Hallo"))
    }

    @Test fun missedCallsWaitUntilSeenOrFollowedByAnotherCall() {
        val missed = CallLog.Calls.MISSED_TYPE
        val calls = listOf(
            Triple("0301111111", missed, 90L), Triple("+49301111111", missed, 80L), // the same person twice
            Triple("030222222", CallLog.Calls.OUTGOING_TYPE, 70L), Triple("030222222", missed, 60L), // called back
            Triple("", missed, 50L), Triple("030333333", missed, 10L), // number hidden; already seen
        )
        assertEquals(listOf(Missed("0301111111", 90, 2), Missed("", 50, 1)), missedCalls(calls) { 20 })
        assertEquals("one of them looked at", listOf(Missed("", 50, 1)), missedCalls(calls) { if (it == sameNumber("0301111111")) 95 else 20 })
    }

    @Test fun aMissedCallSaysWhoItWas() {
        assertEquals("Anna", Notices.missedCaller("Anna", "Verpasster Sprachanruf"))
        assertEquals("Anna", Notices.missedCaller("Anna", "2 verpasste Anrufe"))
        assertEquals("Anna", Notices.missedCaller("Verpasster Videoanruf", "von Anna"))
        assertEquals("several people", null, Notices.missedCaller("2 verpasste Anrufe", "Anna, Bernd"))
        assertEquals("a message", null, Notices.missedCaller("Anna", "Ich habe einen verpassten Anruf"))
    }

    @Test fun thePhoneAppsMessageLeadsToThePerson() {
        fun call(name: String, number: String, type: Int) = RecentCall(Person(-1, name, null, null, null, null, number, last = name), type, 0)
        val anna = call("Anna", "030 123456", CallLog.Calls.MISSED_TYPE)
        val bernd = call("Bernd", "030 654321", CallLog.Calls.MISSED_TYPE)
        val clara = call("Clara", "030 111111", CallLog.Calls.INCOMING_TYPE)
        assertEquals(anna.person, whoCalled(listOf(bernd, anna, clara), "Verpasster Anruf Anna"))
        assertEquals(bernd.person, whoCalled(listOf(anna, bernd), "Verpasster Anruf +49 30 654321"))
        assertEquals(anna.person, whoCalled(listOf(anna, clara), "Verpasster Anruf"))
        assertEquals(null, whoCalled(listOf(anna, bernd), "2 verpasste Anrufe"))
    }

    @Test fun theListSaysWhenACallWas() {
        val utc = ZoneId.of("UTC")
        val now = LocalDateTime.of(2026, 1, 15, 12, 0)
        fun at(days: Long) = called(now.minusDays(days).toInstant(ZoneOffset.UTC).toEpochMilli(), now, utc)
        assertEquals(listOf("heute 12:00", "gestern 12:00", "Dienstag 12:00", "8. Januar"), listOf(0L, 1, 2, 7).map(::at))
    }
}
