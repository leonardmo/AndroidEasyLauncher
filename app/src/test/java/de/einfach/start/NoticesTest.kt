package de.einfach.start

import android.provider.CallLog
import org.junit.Assert.assertEquals
import org.junit.Test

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
        assertEquals(listOf(Missed("0301111111", 90, 2), Missed("", 50, 1)), missedCalls(calls, seen = 20))
    }
}
