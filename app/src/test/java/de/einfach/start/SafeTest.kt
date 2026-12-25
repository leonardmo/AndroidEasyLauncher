package de.einfach.start

import android.telephony.ServiceState
import android.telephony.TelephonyManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeTest {
    private val now = 100_000_000L
    private fun broke(vararg secondsAgo: Int) = secondsAgo.map { End(now - it * 1000L, true) }

    @Test fun `only breaking again and again opens the emergency page`() {
        assertFalse(keepsBreaking(broke(1, 2), now))
        assertTrue(keepsBreaking(broke(1, 2, 3), now))
        assertFalse("long ago", keepsBreaking(broke(1, 2, 3600), now))
        assertFalse("ended for other reasons", keepsBreaking(List(5) { End(now - it, false) }, now))
    }

    @Test fun `trying again counts from the beginning`() {
        val again = End(now - 5000, broke = false, again = true)
        assertFalse(keepsBreaking(broke(1, 2, 10, 11, 12) + again, now))
        assertTrue(keepsBreaking(broke(1, 2, 3, 10) + again, now))
    }

    @Test fun `says why nobody can be called`() {
        val ready = TelephonyManager.SIM_STATE_READY
        val none = TelephonyManager.SIM_STATE_ABSENT
        val works = ServiceState.STATE_IN_SERVICE
        val out = ServiceState.STATE_OUT_OF_SERVICE
        assertEquals(null, noCalls(false, listOf(ready, none), works, false))
        assertEquals(null, noCalls(false, listOf(ready), null, false))
        assertEquals(NoCalls.NoNetwork, noCalls(false, listOf(ready), out, false))
        assertEquals(NoCalls.NoNetwork, noCalls(false, listOf(ready), ServiceState.STATE_EMERGENCY_ONLY, false))
        assertEquals("calls over Wi-Fi", null, noCalls(false, listOf(ready), out, true))
        assertEquals(NoCalls.Airplane, noCalls(true, listOf(ready), ServiceState.STATE_POWER_OFF, false))
        assertEquals(NoCalls.Locked, noCalls(false, listOf(TelephonyManager.SIM_STATE_PIN_REQUIRED, none), ServiceState.STATE_EMERGENCY_ONLY, false))
        assertEquals(NoCalls.NoSim, noCalls(false, listOf(none, none), out, false))
        assertEquals("still starting", null, noCalls(false, listOf(TelephonyManager.SIM_STATE_UNKNOWN), out, false))
    }
}
