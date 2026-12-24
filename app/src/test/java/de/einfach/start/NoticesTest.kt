package de.einfach.start

import org.junit.Assert.assertEquals
import org.junit.Test

class NoticesTest {
    @Test fun namesTheSenderOnlyWhereTheTitleDoesNot() {
        assertEquals("Clara: Wie schön!", Notices.withSender("Familie", "Clara", "Wie schön!"))
        assertEquals("Hallo", Notices.withSender("Anna", "Anna", "Hallo"))
        assertEquals("Hallo", Notices.withSender("Anna (2 Nachrichten)", "Anna", "Hallo"))
        assertEquals("Hallo", Notices.withSender("Anna", null, "Hallo"))
    }
}
