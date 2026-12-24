package de.einfach.start

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class WeatherTest {
    private val start = LocalDate.of(2026, 3, 1)
    private fun <T> list(n: Int, f: (Int) -> T) = JSONArray(List(n, f))
    private val forecast = Weather.parse(
        JSONObject()
            .put("current", JSONObject().put("time", "2026-03-01T17:45").put("temperature_2m", 5.6).put("weather_code", 3).put("is_day", 1))
            .put(
                "hourly",
                JSONObject().put("time", list(144) { start.atStartOfDay().plusHours(it.toLong()).toString() })
                    .put("temperature_2m", list(144) { it / 10.0 }).put("weather_code", list(144) { 61 })
                    .put("is_day", list(144) { if (it % 24 in 7..18) 1 else 0 })
                    .put("precipitation_probability", list(144) { if (it == 20) JSONObject.NULL else it % 24 }),
            )
            .put(
                "daily",
                JSONObject().put("time", list(6) { start.plusDays(it.toLong()).toString() }).put("weather_code", list(6) { 0 })
                    .put("temperature_2m_max", list(6) { 9.0 }).put("temperature_2m_min", list(6) { 1.0 })
                    .put("precipitation_probability_max", list(6) { 0 }),
            ),
        Place("Musterstadt", 50.0, 8.0), 0,
    )

    @Test fun next24HoursStartWithTheNextFullHourAndCrossMidnight() {
        val hours = forecast.next24(LocalDateTime.parse("2026-03-01T17:45"))
        assertEquals(24, hours.size)
        assertEquals(LocalDateTime.parse("2026-03-01T18:00"), hours.first().time)
        assertEquals(LocalDateTime.parse("2026-03-02T17:00"), hours.last().time)
        assertTrue(hours[0].isDay)
        assertFalse(hours[6].isDay)
        assertEquals(0, hours[2].rain) // missing value
        assertEquals(6, forecast.temp)
    }

    @Test fun hoursThatHavePassedDisappearWithoutLoadingAgain() {
        assertEquals(20, forecast.next24(LocalDateTime.parse("2026-03-01T19:00")).first().time.hour)
    }
}
