package de.einfach.start

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One channel's day; [list] is null if it could not be fetched. */
private class DayOf(val channel: Channel, val number: Int, val list: List<Broadcast>?)

/**
 * The programme as in a printed magazine, the channels side by side (one at a time on the phone). The name of a channel
 * shows it live, what is over plays from the media library, what is still to come is only there to be read.
 */
@Composable
fun ProgrammeScreen(s: Screen.Programme) {
    val context = LocalContext.current
    val channels = Config.now.channels
    if (channels.isEmpty()) return Info("Keine Sender eingetragen.")
    val day = Guide.day(s.at)
    var attempt by remember { mutableIntStateOf(0) }
    var now by remember { mutableStateOf(Guide.now()) }
    LaunchedEffect(Unit) { while (true) { delay(20_000); now = Guide.now() } }
    val loaded by produceState<Pair<LocalDate, List<DayOf>>?>(null, day, channels, attempt) {
        value = null
        value = day to withContext(Dispatchers.IO) {
            coroutineScope {
                channels.mapIndexed { i, c -> async { DayOf(c, i, if (c.guide.isEmpty()) emptyList() else Guide.load(context, c.guide, day)) } }.awaitAll()
            }
        }
    }
    val all = loaded?.takeIf { it.first == day }?.second
    val phone = narrow()
    val one = s.channel.coerceIn(channels.indices)

    val beside = beside()
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(if (phone) 8.dp else 12.dp)) {
        val live = @Composable { i: Int, m: Modifier -> BigButton(channels[i].name, m, R.drawable.ic_tv, Green, note = "jetzt live", size = 28) { Nav.go(Screen.Live(i)) } }
        if (phone) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // The phone has room for one channel; its name does the same as on the tablet.
            if (channels.size > 1) BigButton("◀", Modifier.weight(0.4f), size = 28) { s.channel = (one + channels.size - 1) % channels.size }
            live(one, Modifier.weight(1f))
            if (channels.size > 1) BigButton("▶", Modifier.weight(0.4f), size = 28) { s.channel = (one + 1) % channels.size }
        }
        val names = @Composable { Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { channels.indices.forEach { live(it, Modifier.weight(1f)) } } }
        if (!phone && !beside) names()

        BoxWithConstraints(Modifier.weight(1f)) {
            // What the buttons below, or the names above, leave free. Larger letters need higher lines.
            val room = maxHeight - (if (phone) 172.dp else 88.dp)
            val lines = (room / (76.dp * LocalDensity.current.fontScale.coerceAtLeast(1f))).toInt().coerceIn(2, 8)
            val shown = all?.let { if (phone) listOf(it[one]) else it }
            val windows = remember(shown, lines) { Guide.windows(shown.orEmpty().map { it.list.orEmpty() }, lines) }
            val page = windows.indexOfLast { it.from <= s.at }.coerceAtLeast(0)
            val list = @Composable { m: Modifier ->
                Box(m.fillMaxWidth(), Alignment.Center) {
                    when {
                        shown == null -> Waiting("Wird geladen")
                        windows.isEmpty() && shown.any { it.list == null } -> ProgrammeFailed { attempt++ }
                        windows.isEmpty() -> Info("Für diesen Tag gibt es kein Programm.")
                        else -> Row(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp)) {
                            shown.forEach { c ->
                                val m = Modifier.weight(1f).fillMaxHeight()
                                if (c.list == null) ChannelFailed(m) { attempt++ } else Lines(c, windows[page], now, lines, m)
                            }
                        }
                    }
                }
            }
            val turning = @Composable { Turning(s, day, windows, page, now) }
            if (beside) Beside(turning) { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { names(); list(Modifier.weight(1f)) } }
            else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { list(Modifier.weight(1f)); turning() }
        }
    }
}

@Composable
private fun Lines(c: DayOf, w: Window, now: LocalDateTime, lines: Int, modifier: Modifier) {
    val list = Guide.within(c.list.orEmpty(), w)
    if (list.isEmpty()) return Box(modifier, Alignment.Center) { FitText("Kein Programm", 20, FontWeight.Normal) }
    Column(modifier, Arrangement.spacedBy(8.dp)) {
        for (i in 0 until lines) {
            val m = Modifier.weight(1f).fillMaxWidth()
            list.getOrNull(i)?.let { Line(it, c, now, m) } ?: Spacer(m)
        }
    }
}

private val clock = DateTimeFormatter.ofPattern("HH:mm")

@Composable
private fun Line(b: Broadcast, c: DayOf, now: LocalDateTime, modifier: Modifier) {
    val running = b.start <= now && b.end > now
    val content = @Composable {
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 4.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            FitText(b.start.format(clock), 21, modifier = Modifier.width(62.dp), align = TextAlign.Start)
            Column(Modifier.weight(1f), Arrangement.Center) {
                val short = b.title.length < 22
                FitText(b.title, 20, lines = if (short) 1 else 2, align = TextAlign.Start)
                // Only under a title of one line is there room for more. What is running is green anyway.
                val more = if (running) "jetzt live" else b.about
                if (short && more.isNotEmpty()) FitText(more, 16, FontWeight.Normal)
            }
        }
    }
    when {
        running -> PanelButton({ Nav.go(Screen.Live(c.number)) }, modifier, 20.dp, Green, Color.White, content = content)
        b.end <= now -> PanelButton({ Nav.go(Screen.Recording(b, c.channel)) }, modifier, 20.dp, pale(TvColor), Ink, content = content)
        // Nothing to tap yet, so it does not look like a button.
        else -> Box(modifier) { content() }
    }
}

private val weekday = DateTimeFormatter.ofPattern("EEEE", Locale.GERMANY)
private val dayAndMonth = DateTimeFormatter.ofPattern("d. MMMM", Locale.GERMANY)

private fun name(day: LocalDate, today: LocalDate) = when (day) {
    today -> "Heute"
    today.minusDays(1) -> "Gestern"
    today.plusDays(1) -> "Morgen"
    else -> day.format(weekday)
}

/** Another day at the same time of day, or earlier and later; past the end of a day the next one follows. */
@Composable
private fun Turning(s: Screen.Programme, day: LocalDate, windows: List<Window>, page: Int, now: LocalDateTime) {
    val today = Guide.day(now)
    val first = today.minusDays(Guide.DAYS)
    val last = today.plusDays(Guide.DAYS)
    val days: @Composable RowScope.() -> Unit = {
        BigButton("◀ " + name(day.minusDays(1), today), Modifier.weight(1f), enabled = day > first, size = 20) { s.at = s.at.minusDays(1) }
        Column(Modifier.weight(0.9f), Arrangement.Center, Alignment.CenterHorizontally) {
            FitText(name(day, today), 22, color = Ink)
            FitText(day.format(dayAndMonth), 18, FontWeight.Normal, color = Ink)
        }
        BigButton(name(day.plusDays(1), today) + " ▶", Modifier.weight(1f), enabled = day < last, size = 20) { s.at = s.at.plusDays(1) }
    }
    val times: @Composable RowScope.() -> Unit = {
        val back = windows.getOrNull(page - 1)?.from ?: Guide.begin(day).minusMinutes(1)
        val on = windows.getOrNull(page + 1)?.from ?: Guide.begin(day.plusDays(1))
        if (beside()) {
            SideButton("◀", "Früher", Modifier.weight(1f), page > 0 || day > first) { s.at = back }
            SideButton("▶", "Später", Modifier.weight(1f), page < windows.lastIndex || day < last) { s.at = on }
        } else {
            BigButton("◀ Früher", Modifier.weight(1f), enabled = page > 0 || day > first, size = 20) { s.at = back }
            BigButton("Später ▶", Modifier.weight(1f), enabled = page < windows.lastIndex || day < last, size = 20) { s.at = on }
        }
    }
    val shows = @Composable { m: Modifier -> BigButton("Sendungen", m, if (narrow()) null else R.drawable.ic_star, TvColor, size = 20) { Nav.go(Screen.Tv) } }
    if (beside()) Column(Modifier.fillMaxSize(), Arrangement.SpaceBetween) {
        shows(Modifier.fillMaxWidth())
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            FitText(name(day, today), 30, color = Ink)
            FitText(day.format(dayAndMonth), 22, FontWeight.Normal, color = Ink, modifier = Modifier.padding(bottom = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SideButton("◀", name(day.minusDays(1), today), Modifier.weight(1f), day > first) { s.at = s.at.minusDays(1) }
                SideButton("▶", name(day.plusDays(1), today), Modifier.weight(1f), day < last) { s.at = s.at.plusDays(1) }
            }
        }
        // Turning pages is at the bottom of the column on every page.
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), content = times)
    } else if (narrow()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = days)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            times()
            shows(Modifier.weight(1f))
        }
    } else Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Row(Modifier.weight(1.4f), Arrangement.spacedBy(12.dp), Alignment.CenterVertically, days)
        Row(Modifier.weight(1f), Arrangement.spacedBy(12.dp), content = times)
        shows(Modifier.weight(0.6f))
    }
}

@Composable
private fun ProgrammeFailed(onRetry: () -> Unit) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
    Info(if (Device.online) "Das Programm ist gerade nicht erreichbar." else "Kein Internet. Ohne Internet gibt es kein Programm.")
    BigButton("Noch einmal versuchen", Modifier.widthIn(max = 420.dp).fillMaxWidth(), color = Green, onClick = onRetry)
}

/** One channel is missing, the others are there: said in its own column, never as if it had nothing on. */
@Composable
private fun ChannelFailed(modifier: Modifier, onRetry: () -> Unit) = Column(modifier, Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    FitText("Programm gerade nicht erreichbar", 22, FontWeight.Normal, lines = 2, color = Ink)
    BigButton("Noch einmal", Modifier.fillMaxWidth(), color = Green, onClick = onRetry)
}

/** On the way from the programme to the film. Only seen for a moment, unless there is no recording. */
@Composable
fun RecordingScreen(b: Broadcast, channel: Channel) {
    var attempt by remember { mutableIntStateOf(0) }
    val found by produceState<Result<Film?>?>(null, b, attempt) {
        value = null
        value = withContext(Dispatchers.IO) { runCatching { Mediathek.recording(b, channel) } }
    }
    val result = found
    val film = result?.getOrNull()
    LaunchedEffect(film) { if (film != null) Nav.replace(Screen.OneFilm(film)) }
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
        Title(b.title)
        when {
            result == null || film != null -> Waiting("Wird geladen")
            result.isFailure -> FilmsFailed { attempt++ }
            else -> {
                Info("Diese Sendung ist nicht in der Mediathek.")
                BigButton("Andere Folgen", Modifier.widthIn(max = 420.dp).fillMaxWidth(), R.drawable.ic_tv) {
                    Nav.replace(Screen.Films(Show(b.title, Guide.series(b), newest = false)))
                }
            }
        }
    }
}
