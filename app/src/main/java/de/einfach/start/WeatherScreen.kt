package de.einfach.start

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.format.TextStyle
import java.util.Locale

private val DaySky = Color(0xFFD3E6F8)
private val NightSky = Color(0xFFD3D5EC)
private val Advice = Color(0xFFFFE9A8)

/**
 * Now, the next 24 hours and the next days. The tablet has room for all of it at once; the phone shows
 * 12 hours, the 12 after them, or the days, chosen with three buttons that never move.
 */
@Composable
fun WeatherScreen() {
    LaunchedEffect(Config.now.place) { Weather.refresh() }
    val f = Weather.forecast
    if (f == null) return NoWeather()
    val phone = narrow()
    val hours = f.next24(Device.now)
    val days = f.days.filter { it.date.isAfter(Device.now.toLocalDate()) }.take(5)
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(if (phone) 8.dp else 12.dp)) {
        val advice = Weather.advice(f)
        if (phone) {
            Now(f, Modifier.fillMaxWidth())
            if (advice != null) AdviceBox(advice, Modifier.fillMaxWidth())
        } else Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
            Now(f, Modifier.weight(1.2f))
            if (advice != null) AdviceBox(advice, Modifier.weight(1f).fillMaxHeight())
        }
        if (phone) {
            var part by rememberSaveable { mutableIntStateOf(0) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Jetzt", "Später", "Tage").forEachIndexed { i, name ->
                    Choice(name, null, null, part == i, Modifier.weight(1f).height(64.dp)) { part = i }
                }
            }
            when (part) {
                0 -> Hours(hours.take(12), 3, Modifier.weight(1f))
                1 -> Hours(hours.drop(12), 3, Modifier.weight(1f))
                else -> Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) { days.forEach { DayLine(it, Modifier.weight(1f)) } }
            }
        } else BoxWithConstraints(Modifier.weight(1f)) {
            val wide = maxWidth > maxHeight
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Hours(hours, if (wide) 12 else 6, Modifier.weight(if (wide) 2.3f else 4f))
                Row(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) { days.forEach { DayCard(it, wide, Modifier.weight(1f)) } }
            }
        }
    }
}

@Composable
private fun NoWeather() = Column(Modifier.fillMaxSize()) {
    Title("Wetter")
    Info(
        when {
            Config.now.place == null -> "Der Ort fehlt noch. Ein Helfer kann ihn in den Einstellungen eintragen."
            Weather.failed -> "Das Wetter konnte nicht geladen werden. Bitte später noch einmal versuchen."
            else -> "Wetter wird geladen …"
        },
    )
    if (Config.now.place != null && Weather.failed) {
        BigButton("Noch einmal versuchen", Modifier.align(Alignment.CenterHorizontally).padding(top = 20.dp).widthIn(max = 420.dp).fillMaxWidth()) { Weather.refresh(true) }
    }
}

/** What to think of today; only there when there is something. */
@Composable
private fun AdviceBox(text: String, modifier: Modifier) = Box(
    modifier.panel(if (narrow()) 20.dp else 28.dp, Advice).padding(horizontal = 16.dp, vertical = 8.dp), Alignment.Center,
) { if (narrow()) FitText(text, 20) else FitText(text, 28, lines = 2) }

@Composable
private fun Now(f: Forecast, modifier: Modifier) {
    val phone = narrow()
    val big = if (phone) 48 else 68
    Row(
        modifier.panel(28.dp, sky(f.isDay)).padding(horizontal = 16.dp, vertical = if (phone) 4.dp else 8.dp),
        Arrangement.spacedBy(if (phone) 12.dp else 24.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        Symbol(f.code, f.isDay, big)
        Text("${f.temp}°", color = Ink, fontSize = big.sp, lineHeight = (big * 1.1f).sp, fontWeight = FontWeight.Bold)
        Column(Modifier.weight(1f, fill = false)) {
            FitText(Weather.words(f.code), if (phone) 24 else 32, align = TextAlign.Start)
            FitText(f.place.name, if (phone) 19 else 24, FontWeight.Normal, align = TextAlign.Start)
        }
    }
}

@Composable
private fun Hours(hours: List<HourForecast>, columns: Int, modifier: Modifier) {
    val gap = Arrangement.spacedBy(if (narrow()) 6.dp else 8.dp)
    Column(modifier, gap) {
        hours.chunked(columns).forEach { line ->
            Row(Modifier.weight(1f), gap) {
                line.forEach { HourCell(it, Modifier.weight(1f)) }
                repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Light blue by day, darker by night, so that the day can be seen at a glance. */
@Composable
private fun HourCell(h: HourForecast, modifier: Modifier) = Column(
    modifier.fillMaxHeight().panel(18.dp, sky(h.isDay)).padding(horizontal = 4.dp, vertical = 2.dp),
    Arrangement.SpaceEvenly, Alignment.CenterHorizontally,
) {
    FitText("${h.time.hour} Uhr", if (narrow()) 18 else 19, FontWeight.Normal)
    if (narrow()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Symbol(h.code, h.isDay, 26)
        FitText("${h.temp}°", 25)
    } else {
        Symbol(h.code, h.isDay, 32)
        FitText("${h.temp}°", 27)
    }
    Rain(h.rain)
}

@Composable
private fun DayCard(d: DayForecast, wide: Boolean, modifier: Modifier) = Column(
    modifier.fillMaxHeight().panel(24.dp, DaySky).padding(horizontal = 8.dp, vertical = 4.dp), Arrangement.SpaceEvenly, Alignment.CenterHorizontally,
) {
    FitText(dayName(d), 23)
    if (wide) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Symbol(d.code, true, 34)
        FitText("${d.min}° bis ${d.max}°", 25)
    } else {
        Symbol(d.code, true, 34)
        FitText("${d.min}° bis ${d.max}°", 25)
    }
    Rain(d.rain)
}

@Composable
private fun DayLine(d: DayForecast, modifier: Modifier) = Row(
    modifier.fillMaxWidth().panel(20.dp, DaySky).padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    FitText(dayName(d), 22, modifier = Modifier.weight(1.3f), align = TextAlign.Start)
    Symbol(d.code, true, 30)
    Column(Modifier.weight(1.2f), horizontalAlignment = Alignment.CenterHorizontally) {
        FitText("${d.min}° bis ${d.max}°", 22)
        Rain(d.rain)
    }
}

/** How likely rain is; bold once an umbrella makes sense. */
@Composable
private fun Rain(percent: Int) =
    FitText("💧 $percent %", 18, if (percent >= 50) FontWeight.Bold else FontWeight.Normal, color = if (percent >= 50) deep(Blue) else Ink)

@Composable
private fun Symbol(code: Int, isDay: Boolean, size: Int) =
    Text(Weather.symbol(code, isDay), fontSize = size.sp, lineHeight = (size * 1.17f).sp)

private fun sky(isDay: Boolean) = if (isDay) DaySky else NightSky

private fun dayName(d: DayForecast) =
    if (d.date == Device.now.toLocalDate().plusDays(1)) "Morgen" else d.date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.GERMANY)
