package de.einfach.start

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PeopleTest {
    private fun person(name: String, family: String? = null, number: String? = null) =
        Person(name.hashCode().toLong(), name, null, null, null, null, number, last = lastName(name, family))

    @Test fun lettersAreFirstAndLastName() {
        fun letters(name: String, family: String? = null) = person(name, family).letters
        assertEquals(setOf('E', 'M'), letters("Erika Muster"))
        assertEquals(setOf('M', 'O'), letters("Max Öttinger"))
        assertEquals(setOf('T'), letters("Taxi"))
        assertEquals(setOf('E', 'M'), letters("Muster, Erika"))
        assertEquals(setOf('E', 'M'), letters("Erika Muster (Arbeit) 2"))
        assertEquals(setOf('E', 'M'), letters("Erika Muster Schmidt", "Muster Schmidt"))
        assertEquals(setOf('#'), letters("+49 30 123456"))
    }

    @Test fun particlesDoNotCount() {
        assertEquals("Beispiel", lastName("Anna von der Beispiel", "von der Beispiel"))
        assertEquals("Von", lastName("Anna Von", "Von"))
    }

    @Test fun dialledNumbersAreRecognised() {
        val p = person("Erika Muster", number = "+49 30 123456").copy(numbers = listOf("+49 30 123456", "0170 0000001"))
        listOf("030", "030123456", "+4930123", "004930123", "123456").forEach { assertEquals(it, "+49 30 123456", p.dialled(it)) }
        assertEquals("0170 0000001", p.dialled("0170"))
        listOf("", "03", "031", "3456", "0301234567").forEach { assertEquals(it, null, p.dialled(it)) }
    }

    @Test fun favouritesAreAddedAndRemoved() {
        val all = listOf(person("Erika Muster"), person("Max Beispiel"))
        assertEquals(listOf("Erika Muster", "Max Beispiel"), People.toggled(listOf("Erika"), all, "Max Beispiel"))
        assertEquals(listOf("Gerade weg"), People.toggled(listOf("Erika", "Gerade weg"), all, "Erika Muster"))
        assertEquals(emptyList<String>(), People.toggled(listOf("Erika Muster"), all, "Erika Muster"))
    }

    @Test fun landlineNumbersHaveNoWhatsApp() {
        assertFalse(People.hasWhatsApp(person("A", number = "030 123456")))
        assertTrue(People.hasWhatsApp(person("A", number = "0170 0000000")))
        assertTrue(People.hasWhatsApp(person("A", number = "+43 660 000000")))
    }

    @Test fun recentShowsEverybodyOnce() {
        val calls = listOf(
            RecentCall(person("Erika Muster", number = "030 1"), 1, 10), RecentCall(person("Max Beispiel"), 3, 20),
            RecentCall(person("Erika Muster"), 2, 30), RecentCall(person("Erika Muster", number = "0170 2"), 1, 5),
        )
        assertEquals(listOf("Erika Muster" to 2, "Max Beispiel" to 3), oncePerPerson(calls).map { it.person.name to it.type })
    }
}
