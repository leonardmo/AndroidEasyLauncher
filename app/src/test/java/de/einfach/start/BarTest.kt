package de.einfach.start

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BarTest {
    @Test fun soundIsThereBeforeACallOrAFilmBegins() {
        for (page in listOf(Screen.People(), Screen.Dial, Screen.Tv, Screen.Radio, Screen.Listen, Screen.AllApps, Screen.Internet(), Screen.Web("https://example.org")))
            assertFalse("$page", silent(page))
    }

    @Test fun pagesWithoutSoundLeaveItOut() {
        for (page in listOf(Screen.Timer, Screen.TimerAsk(5), Screen.AlarmList, Screen.Weather, Screen.Photos(), Screen.Settings))
            assertTrue("$page", silent(page))
    }
}
