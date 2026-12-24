package de.einfach.start

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** [rain]: how likely, in percent. */
data class HourForecast(val time: LocalDateTime, val temp: Double, val code: Int, val isDay: Boolean, val rain: Int)
data class DayForecast(
    val date: LocalDate, val code: Int, val max: Int, val min: Int, val rain: Int,
    /** The strongest of the day, in km/h. */
    val wind: Int, val sunrise: LocalTime, val sunset: LocalTime,
)
data class Forecast(
    val place: Place, val temp: Int, val feels: Int, val wind: Int, val code: Int, val isDay: Boolean,
    val hours: List<HourForecast>, val days: List<DayForecast>, val loadedAt: Long,
) {
    /** 24 hours from the one that is running at [start], with both ends. */
    fun day(start: LocalDateTime) = start.truncatedTo(ChronoUnit.HOURS).let { from -> hours.filter { !it.time.isBefore(from) }.take(25) }
}

/** Forecast from open-meteo.com: free, no account, no key. Only the chosen town is sent. */
object Weather {
    private val io = Executors.newSingleThreadExecutor()
    private val main by lazy { Handler(Looper.getMainLooper()) }

    var forecast by mutableStateOf<Forecast?>(null); private set
    var failed by mutableStateOf(false); private set

    fun init(@Suppress("UNUSED_PARAMETER") context: Context) = refresh()

    fun refresh(force: Boolean = false) {
        val place = Config.now.place ?: return
        val old = forecast
        val fresh = old != null && old.place == place &&
            SystemClock.elapsedRealtime() - old.loadedAt < 20 * 60_000
        if (fresh && !force) return
        io.execute {
            val result = runCatching { load(place) }
            main.post {
                failed = result.isFailure
                result.onSuccess { if (Config.now.place == place) forecast = it }
            }
        }
    }

    fun search(name: String, done: (List<Place>?) -> Unit) {
        io.execute {
            val result = runCatching {
                val q = URLEncoder.encode(name.trim(), "UTF-8")
                val json = get("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=6&language=de")
                val list = json.optJSONArray("results") ?: JSONArray()
                List(list.length()) { i ->
                    val o = list.getJSONObject(i)
                    val region = o.optString("admin1")
                    val label = o.getString("name") + if (region.isNotBlank()) " ($region)" else ""
                    Place(label, o.getDouble("latitude"), o.getDouble("longitude"))
                }
            }.getOrNull()
            main.post { done(result) }
        }
    }

    private fun get(url: String): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 10_000
        try {
            return JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        } finally {
            c.disconnect()
        }
    }

    private fun load(p: Place) = parse(
        get(
            "https://api.open-meteo.com/v1/forecast?latitude=${p.lat}&longitude=${p.lon}" +
                "&current=temperature_2m,apparent_temperature,wind_speed_10m,weather_code,is_day" +
                "&hourly=temperature_2m,weather_code,precipitation_probability,is_day" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,wind_speed_10m_max,sunrise,sunset" +
                "&timezone=auto&forecast_days=7",
        ),
        p, SystemClock.elapsedRealtime(),
    )

    fun parse(json: JSONObject, p: Place, loadedAt: Long): Forecast {
        val cur = json.getJSONObject("current")
        val today = LocalDateTime.parse(cur.getString("time")).toLocalDate()

        val h = json.getJSONObject("hourly")
        val times = h.getJSONArray("time")
        val hours = List(times.length()) { i ->
            HourForecast(
                LocalDateTime.parse(times.getString(i)),
                h.getJSONArray("temperature_2m").getDouble(i),
                h.getJSONArray("weather_code").getInt(i),
                h.getJSONArray("is_day").getInt(i) == 1,
                h.getJSONArray("precipitation_probability").optInt(i, 0),
            )
        }

        val d = json.getJSONObject("daily")
        val dates = d.getJSONArray("time")
        val days = List(dates.length()) { i ->
            DayForecast(
                LocalDate.parse(dates.getString(i)), d.getJSONArray("weather_code").getInt(i),
                d.getJSONArray("temperature_2m_max").getDouble(i).roundToInt(),
                d.getJSONArray("temperature_2m_min").getDouble(i).roundToInt(),
                d.getJSONArray("precipitation_probability_max").optInt(i, 0),
                d.getJSONArray("wind_speed_10m_max").optDouble(i, 0.0).roundToInt(),
                LocalDateTime.parse(d.getJSONArray("sunrise").getString(i)).toLocalTime(),
                LocalDateTime.parse(d.getJSONArray("sunset").getString(i)).toLocalTime(),
            )
        }.filter { !it.date.isBefore(today) }
        return Forecast(
            p, cur.getDouble("temperature_2m").roundToInt(), cur.getDouble("apparent_temperature").roundToInt(),
            cur.getDouble("wind_speed_10m").roundToInt(), cur.getInt("weather_code"),
            cur.getInt("is_day") == 1, hours, days, loadedAt,
        )
    }

    val fog = setOf(45, 48)

    fun symbol(code: Int, isDay: Boolean = true) = when (code) {
        0 -> if (isDay) "☀️" else "🌙"
        1, 2 -> if (isDay) "🌤️" else "🌙"
        3 -> "☁️"
        45, 48 -> "🌫️"
        in 71..77, 85, 86 -> "🌨️"
        in 95..99 -> "⛈️"
        else -> "🌧️"
    }

    fun words(code: Int) = when (code) {
        0 -> "Klar"
        1, 2 -> "Leicht bewölkt"
        3 -> "Bewölkt"
        45, 48 -> "Nebel"
        in 51..57 -> "Nieselregen"
        in 61..67 -> "Regen"
        in 71..77, 85, 86 -> "Schnee"
        in 80..82 -> "Regenschauer"
        in 95..99 -> "Gewitter"
        else -> "Wechselhaft"
    }

    fun windWords(kmh: Int) = when {
        kmh < 20 -> "wenig Wind"
        kmh < 39 -> "etwas Wind"
        kmh < 62 -> "viel Wind"
        else -> "Sturm"
    }

    /** What to think of on that day, if there is something. */
    fun advice(d: DayForecast): String? = when {
        d.code in 95..99 -> "Gewitter möglich"
        d.wind >= 62 -> "Sturm, lieber drinnen bleiben"
        d.code in 71..77 || d.code in 85..86 -> "Schnee, Vorsicht glatt!"
        d.min <= 0 -> "Frost, Vorsicht glatt!"
        d.rain >= 50 -> "Regenschirm mitnehmen"
        d.max >= 30 -> "Heiß, bitte viel trinken!"
        else -> null
    }
}
