package de.einfach.start

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import java.time.format.TextStyle as NameStyle

private val DaySky = Color(0xFFE4F0FB)
private val NightSky = Color(0xFFCDD3EA)
private val Advice = Color(0xFFFFE9A8)
private val Warm = Color(0xFFB8420A)
private val Haze = Color(0xFF7C8598)
private val fullDate = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMANY)

/**
 * One day at a time: what it is like, how temperature and rain go on, and below the days to choose from.
 * "Jetzt" is the next 12 hours, every other day the whole of it. The same on phone and tablet; every place stays where it is when the day changes.
 */
@Composable
fun WeatherScreen() {
    LaunchedEffect(Config.now.place) { Weather.refresh() }
    val f = Weather.forecast ?: return NoWeather()
    val phone = narrow()
    val today = Device.now.toLocalDate()
    val days = f.days.filter { !it.date.isBefore(today) }.take(6)
    if (days.isEmpty()) return NoWeather()
    var chosen by rememberSaveable { mutableIntStateOf(0) }
    val at = chosen.coerceIn(days.indices)
    val d = days[at]
    val now = d.date == today
    val advice = @Composable { m: Modifier ->
        Box(m.height(if (phone) 38.dp else 48.dp), Alignment.Center) {
            Weather.advice(d)?.let {
                Box(Modifier.panel(24.dp, Advice).padding(horizontal = 18.dp, vertical = 5.dp)) { FitText(it, if (phone) 20 else 26) }
            }
        }
    }
    val beside = beside()
    val page = @Composable { Column(Modifier.fillMaxSize(), Arrangement.spacedBy(if (phone) 6.dp else 10.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_place), "Ort", Modifier.size(if (phone) 26.dp else 32.dp), tint = Red)
            FitText(f.place.name, if (phone) 24 else 30)
        }
        if (upright()) {
            Summary(f, d, now, Modifier.fillMaxWidth())
            Facts(f, d, now, Modifier.fillMaxWidth())
            advice(Modifier.fillMaxWidth())
        } else Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Summary(f, d, now, Modifier.weight(1f))
            Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                Facts(f, d, now, Modifier.fillMaxWidth())
                advice(Modifier.fillMaxWidth())
            }
        }
        Graph(if (now) f.hours(Device.now, 12) else f.hours(d.date.atStartOfDay(), 24), if (now) 12 else 24, Modifier.weight(1f).fillMaxWidth())
        if (!beside) Row(horizontalArrangement = Arrangement.spacedBy(if (phone) 5.dp else 10.dp)) {
            days.forEachIndexed { i, day -> DayButton(day, today, i == at, Modifier.weight(1f).height(if (phone) 118.dp else 168.dp)) { chosen = i } }
        }
    } }
    if (beside) Beside({
        Column(Modifier.fillMaxSize(), Arrangement.spacedBy(10.dp)) { days.forEachIndexed { i, day -> DayButton(day, today, i == at, Modifier.weight(1f).fillMaxWidth()) { chosen = i } } }
    }, content = page) else page()
}

@Composable
private fun NoWeather() = Column(Modifier.fillMaxSize()) {
    Title("Wetter")
    if (Config.now.place != null && !Weather.failed) Waiting("Wetter wird geladen")
    else Info(
        when {
            Config.now.place == null -> "Der Ort fehlt noch. Ein Helfer kann ihn in den Einstellungen eintragen."
            else -> "Das Wetter konnte nicht geladen werden. Bitte später noch einmal versuchen."
        },
    )
    if (Config.now.place != null && Weather.failed) {
        BigButton("Noch einmal versuchen", Modifier.align(Alignment.CenterHorizontally).padding(top = 20.dp).widthIn(max = 420.dp).fillMaxWidth()) { Weather.refresh(true) }
    }
}

/** Phone, or tablet held upright: no room beside each other. */
@Composable
private fun upright() = LocalConfiguration.current.screenWidthDp < 900

/** The answer to "how is the weather", without any box around it. */
@Composable
private fun Summary(f: Forecast, d: DayForecast, now: Boolean, modifier: Modifier) {
    val phone = narrow()
    val big = if (phone) 56 else 80
    Row(modifier.height(if (phone) 92.dp else 122.dp), Arrangement.spacedBy(if (phone) 10.dp else 20.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        Symbol(if (now) f.code else d.code, !now || f.isDay, big)
        if (now) Text("${f.temp}°", fontSize = big.sp, lineHeight = (big * 1.1f).sp, fontWeight = FontWeight.Bold)
        Column(Modifier.weight(1f, fill = false)) {
            FitText(if (now) Weather.words(f.code) else "${d.min}° bis ${d.max}°", if (phone) 28 else 38, align = TextAlign.Start)
            if (!now) FitText(Weather.words(d.code), if (phone) 20 else 26, align = TextAlign.Start)
            FitText(fullDate.format(d.date), if (phone) 18 else 22, FontWeight.Normal, align = TextAlign.Start, color = Soft)
        }
    }
}

@Composable
private fun Facts(f: Forecast, d: DayForecast, now: Boolean, modifier: Modifier) = Row(modifier, Arrangement.spacedBy(6.dp)) {
    val wind = if (now) f.wind else d.wind
    // The phone has one line for each, the tablet two.
    @Composable fun fact(symbol: String, value: String, what: String) = Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        if (narrow()) FitText("$symbol $what $value", 19)
        else {
            FitText("$symbol $value", 24)
            FitText(what, 18, FontWeight.Normal, color = Soft)
        }
    }
    if (now) fact("🌡️", "${f.feels}°", "gefühlt") else fact("☔", "${d.rain} %", "Regen")
    fact("💨", "$wind km/h", if (narrow()) "Wind" else Weather.windWords(wind))
}

/** Green is the day shown above. */
@Composable
private fun DayButton(d: DayForecast, today: LocalDate, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val phone = narrow()
    val name = when (d.date) {
        today -> "Jetzt"
        today.plusDays(1).takeIf { !phone } -> "Morgen"
        else -> d.date.dayOfWeek.getDisplayName(if (phone) NameStyle.SHORT_STANDALONE else NameStyle.FULL, Locale.GERMANY).removeSuffix(".")
    }
    PanelButton(
        onClick, modifier.semantics { selected = active }, radius = 24.dp,
        fill = if (active) Green else Surface, ink = if (active) Color.White else Ink,
    ) {
        val warmest = @Composable { FitText("${d.max}°", if (phone) 22 else 28) }
        val coldest = @Composable { FitText("${d.min}°", if (phone) 18 else 24, FontWeight.Normal, color = LocalContentColor.current) }
        Column(Modifier.padding(horizontal = 3.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            FitText(name, if (phone) 18 else 22)
            if (!beside()) {
                Symbol(d.code, true, if (phone) 24 else 34)
                warmest()
                coldest()
            } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Symbol(d.code, true, 38)
                warmest()
                coldest()
            }
        }
    }
}

/** [count] hours in twelve columns, or six where twelve would be too small to read: the time on top, below it the weather and how likely rain is, then the temperature as one line. */
@Composable
private fun Graph(hours: List<HourForecast>, count: Int, modifier: Modifier) {
    val phone = narrow()
    val measure = rememberTextMeasurer(64)
    val columns = if (upright()) 6 else 12
    val each = count / columns
    if (hours.size < 2) return Box(modifier)
    val coldest = hours.minOf { it.temp }
    val warmest = hours.maxOf { it.temp }
    val said = "Temperatur ${coldest.roundToInt()}° bis ${warmest.roundToInt()}°, Regen bis ${hours.maxOf { it.rain }} %"
    Canvas(modifier.panel(28.dp, DaySky).semantics { contentDescription = said }) {
        val step = size.width / count
        // The first hour of each column stands in its middle.
        fun x(i: Int) = step * (i + each / 2f)
        hours.forEachIndexed { i, h ->
            val left = if (i == 0) 0f else x(i) - step / 2
            if (!h.isDay) drawRect(NightSky, Offset(left, 0f), Size(x(i) + step / 2 + 1f - left, size.height))
        }

        val symbol = if (phone) 28 else 42
        val clockTop = (if (phone) 8 else 14).dp.toPx()
        val symbolTop = clockTop + (if (phone) 28 else 42).dp.toPx()
        val rainTop = symbolTop + (symbol * 1.3f).sp.toPx()
        val textHeight = (if (phone) 30 else 44).dp.toPx()
        val bottom = size.height - (if (phone) 14 else 26).dp.toPx()
        val top = minOf(rainTop + textHeight * 1.9f, bottom)

        // Never less than 6 degrees from top to bottom: a calm day has to look calm.
        val middle = (coldest + warmest) / 2
        val span = maxOf(warmest - coldest, 6.0)
        fun y(i: Int) = (bottom - (hours[i.coerceIn(hours.indices)].temp - (middle - span / 2)) / span * (bottom - top)).toFloat()

        val line = Path().apply {
            moveTo(0f, y(0) - (y(1) - y(0)) * each / 2)
            lineTo(x(0), y(0))
            for (i in 0 until hours.lastIndex) {
                val slope = (y(i + 1) - y(i - 1)) / 6
                val next = (y(i + 2) - y(i)) / 6
                cubicTo(x(i) + step / 3, y(i) + slope, x(i + 1) - step / 3, y(i + 1) - next, x(i + 1), y(i + 1))
            }
        }
        drawPath(line, Warm, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

        repeat(columns) { column ->
            val i = column * each
            val h = hours.getOrNull(i) ?: return@repeat
            // A column stands for all its hours, so rain in one of them must not be lost.
            val wettest = hours.drop(i).take(each).maxBy { it.rain }
            val sky = if (wettest.rain >= 50) wettest else h
            write(measure, if (phone) "${h.time.hour}:00" else "${h.time.hour} Uhr", x(i), clockTop, if (phone) 19 else 23, if (phone) FontWeight.Normal else FontWeight.Bold)
            if (sky.code in Weather.fog) fog(Offset(x(i), symbolTop + symbol.sp.toPx() * 0.6f), symbol.sp.toPx())
            else write(measure, Weather.symbol(sky.code, h.isDay), x(i), symbolTop, symbol)
            write(measure, "${wettest.rain} %", x(i), rainTop, if (phone) 19 else 23, if (wettest.rain >= 50) FontWeight.Bold else FontWeight.Normal, deep(Blue))
            drawCircle(if (h.isDay) DaySky else NightSky, 9.dp.toPx(), Offset(x(i), y(i)))
            drawCircle(Warm, 6.dp.toPx(), Offset(x(i), y(i)))
            // Above whatever the line does beside it.
            write(measure, "${h.temp.roundToInt()}°", x(i), minOf(y(i - 1), y(i), y(i + 1)) - textHeight - 6.dp.toPx(), if (phone) 24 else 29, FontWeight.Bold)
        }
    }
}

/** Centred on [x], with its upper edge at [top]. */
private fun DrawScope.write(measure: TextMeasurer, text: String, x: Float, top: Float, size: Int, weight: FontWeight = FontWeight.Normal, color: Color = Ink) {
    val t = measure.measure(text, TextStyle(color, size.sp, weight, fontFamily = Legible), softWrap = false, maxLines = 1)
    drawText(t, topLeft = Offset(x - t.size.width / 2f, top))
}

@Composable
private fun Symbol(code: Int, isDay: Boolean, size: Int) =
    if (code in Weather.fog) Canvas(Modifier.size((size * 1.17f).dp)) { fog(center, size.sp.toPx()) }
    else Text(Weather.symbol(code, isDay), fontSize = size.sp, lineHeight = (size * 1.17f).sp)

/** Drawn, because the sign for it in the font is a photo-like square. */
private fun DrawScope.fog(middle: Offset, wide: Float) = listOf(-0.3f to 0.32f, -0.1f to 0.45f, 0.1f to 0.38f, 0.3f to 0.25f).forEach { (down, half) ->
    drawLine(Haze, middle + Offset(-half * wide, down * wide), middle + Offset(half * wide, down * wide), wide * 0.11f, StrokeCap.Round)
}
