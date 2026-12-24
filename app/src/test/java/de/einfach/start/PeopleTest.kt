package de.einfach.start

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PeopleTest {
    private fun person(name: String, family: String? = null, number: String? = null) =
        Person(name.hashCode().toLong(), name, null, null, null, null, number, last = lastName(name, family))

    @Test fun lettersGoByTheLastName() {
        assertEquals('M', person("Erika Muster").letter)
        assertEquals('O', person("Max Öttinger").letter)
        assertEquals('T', person("Taxi").letter)
        assertEquals('M', person("Muster, Erika").letter)
        assertEquals('M', person("Erika Muster (Arbeit) 2").letter)
        assertEquals('#', person("+49 30 123456").letter)
    }

    @Test fun contactsKnowTheFamilyNameBest() {
        assertEquals('M', person("Erika Muster Schmidt", "Muster Schmidt").letter)
        assertEquals("Beispiel", lastName("Anna von der Beispiel", "von der Beispiel"))
        assertEquals("Von", lastName("Anna Von", "Von"))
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
}
