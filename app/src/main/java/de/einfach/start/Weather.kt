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
import java.util.concurrent.Executors
import kotlin.math.roundToInt

data class DayPart(val name: String, val temp: Int, val code: Int, val rain: Int)
data class DayForecast(val date: LocalDate, val code: Int, val max: Int, val min: Int, val rain: Int)
data class Forecast(
    val place: Place, val temp: Int, val code: Int, val isDay: Boolean,
    val parts: List<DayPart>, val days: List<DayForecast>, val loadedAt: Long,
)

/** Forecast from open-meteo.com: free, no account, no key. Only the chosen town is sent. */
object Weather {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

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

    private fun load(p: Place): Forecast {
        val json = get(
            "https://api.open-meteo.com/v1/forecast?latitude=${p.lat}&longitude=${p.lon}" +
                "&current=temperature_2m,weather_code,is_day" +
                "&hourly=temperature_2m,weather_code,precipitation_probability" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&timezone=auto&forecast_days=6",
        )
        val cur = json.getJSONObject("current")
        val h = json.getJSONObject("hourly")
        val now = LocalDateTime.parse(cur.getString("time"))
        val today = now.toLocalDate()

        // The next four parts of the day that are not over yet.
        val parts = listOf(0L, 1L).flatMap { d ->
            listOf("Morgen" to 8, "Mittag" to 13, "Nachmittag" to 16, "Abend" to 20).map { (n, hour) ->
                Triple(d, n, hour)
            }
        }.filter { (d, _, hour) -> d > 0 || hour >= now.hour }.take(4).map { (d, n, hour) ->
            val i = (d * 24 + hour).toInt()
            val name = when {
                d == 0L && n == "Morgen" -> "Heute früh"
                d == 0L -> "Heute $n"
                n == "Morgen" -> "Morgen früh"
                else -> "Morgen $n"
            }
            DayPart(
                name, h.getJSONArray("temperature_2m").getDouble(i).roundToInt(),
                h.getJSONArray("weather_code").getInt(i),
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
            )
        }.filter { !it.date.isBefore(today) }
        return Forecast(
            p, cur.getDouble("temperature_2m").roundToInt(), cur.getInt("weather_code"),
            cur.getInt("is_day") == 1, parts, days, SystemClock.elapsedRealtime(),
        )
    }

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

    fun advice(f: Forecast): String? {
        val today = f.days.firstOrNull() ?: return null
        return when {
            today.code in 95..99 -> "Heute sind Gewitter möglich."
            today.code in 71..77 || today.code in 85..86 -> "Heute kann es schneien. Vorsicht, glatt!"
            today.min <= 0 -> "Heute gibt es Frost. Vorsicht, es kann glatt sein!"
            today.rain >= 50 -> "Heute bitte einen Regenschirm mitnehmen."
            today.max >= 30 -> "Heute wird es heiß. Bitte viel trinken!"
            else -> null
        }
    }
}
