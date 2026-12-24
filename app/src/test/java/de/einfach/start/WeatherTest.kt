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
            .put("current", JSONObject().put("time", "2026-03-01T17:45").put("temperature_2m", 5.6).put("apparent_temperature", 2.4).put("wind_speed_10m", 21.7).put("weather_code", 3).put("is_day", 1))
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
                    .put("precipitation_probability_max", list(6) { if (it == 1) 80 else 0 })
                    .put("wind_speed_10m_max", list(6) { if (it == 2) 70.0 else 10.0 })
                    .put("sunrise", list(6) { "${start.plusDays(it.toLong())}T07:02" }).put("sunset", list(6) { "${start.plusDays(it.toLong())}T18:05" }),
            ),
        Place("Musterstadt", 50.0, 8.0), 0,
    )

    @Test fun nowBeginsWithTheRunningHourAndCrossesMidnight() {
        val hours = forecast.day(LocalDateTime.parse("2026-03-01T17:45"))
        assertEquals(25, hours.size)
        assertEquals(LocalDateTime.parse("2026-03-01T17:00"), hours.first().time)
        assertEquals(LocalDateTime.parse("2026-03-02T17:00"), hours.last().time)
        assertTrue(hours[1].isDay)
        assertFalse(hours[7].isDay)
        assertEquals(0, hours[3].rain) // missing value
        assertEquals(listOf(6, 2, 22), listOf(forecast.temp, forecast.feels, forecast.wind))
    }

    @Test fun anotherDayGoesFromMidnightToMidnight() {
        val hours = forecast.day(start.plusDays(1).atStartOfDay())
        assertEquals(listOf(0, 0), listOf(hours.first().time.hour, hours.last().time.hour))
        assertEquals(24, forecast.day(start.plusDays(5).atStartOfDay()).size) // the last one has no next midnight
        assertEquals("18:05", forecast.days[1].sunset.toString())
    }

    @Test fun adviceFitsTheDay() {
        assertEquals(null, Weather.advice(forecast.days[0]))
        assertEquals("Regenschirm mitnehmen", Weather.advice(forecast.days[1]))
        assertEquals("Sturm, lieber drinnen bleiben", Weather.advice(forecast.days[2]))
    }
}
