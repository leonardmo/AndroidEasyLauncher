package de.einfach.start

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** The page in the browser (server/public/keys.js) has to come to the same keys, or both sides hear nothing. */
class CallKeysTest {
    private val secret = "made-up-secret-for-the-test-0001"

    @Test fun sameAsInTheBrowser() {
        assertEquals("45x9gKbczuRrfrIxxujQfuGYcgwIseSWSRqh-P1bFPQ", CallKeys.auth(secret))
        assertEquals("o364wSvlyg2LqU01_l1-E-9-dh9ty1EB_uNzHMSCEvs", CallKeys.call(secret, "call-1"))
        assertEquals("1559c9e912502a377e3c96cb5a96d12c4035e297ac9f2272629ca09ac9d908f2", CallKeys.hash(CallKeys.auth(secret)))
    }

    @Test fun everyLinkIsNew() {
        assertEquals(32, CallKeys.new().length)
        assertNotEquals(CallKeys.new(), CallKeys.new())
    }
}
