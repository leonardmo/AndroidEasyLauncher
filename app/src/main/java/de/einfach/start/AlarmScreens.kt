package de.einfach.start

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDateTime

/** One question per page. Tapping an answer leads on; "Zurück" goes to the question before. */
enum class AlarmStep { Time, Days, Sound, Volume, Done }

private fun Alarm.sound() = (station?.name ?: "Klingelton") + if (loud) ", sehr laut" else ""

@Composable
fun AlarmListScreen() {
    Column(Modifier.fillMaxSize()) {
        Title("Wecker")
        Box(Modifier.weight(1f)) {
            if (Alarms.all.isEmpty()) Info("Kein Wecker")
            else PagedGrid(Alarms.all, 2, 2, 1, 3) { a, m -> AlarmCard(a, m) }
        }
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp)) {
            BigButton("Neuer Wecker", Modifier.weight(1.5f).heightIn(min = 92.dp), R.drawable.ic_alarm, Green, size = 28) {
                Nav.go(Screen.AlarmEdit(Alarm(Alarms.newId()), AlarmStep.Time))
            }
            BigButton("Timer", Modifier.weight(1f).heightIn(min = 92.dp), R.drawable.ic_timer, note = timerLeft()?.let(::countdown), size = 28) { Nav.go(Screen.Timer) }
        }
    }
}

@Composable
private fun AlarmCard(a: Alarm, modifier: Modifier) {
    Column(modifier.panel(28.dp).padding(14.dp), Arrangement.SpaceEvenly) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Text(a.time, color = if (a.on) Ink else Soft, fontSize = 44.sp, lineHeight = 48.sp, fontWeight = FontWeight.Bold)
            val at = nextRing(a, Device.now)
            Text(
                "${if (a.repeat == Repeat.Once && at != null) ringDay(at, Device.now).substringBefore(" um ") else a.repeat.label}\n${a.sound()}",
                Modifier.weight(1f), color = Ink, fontSize = 19.sp, lineHeight = 25.sp,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton(if (a.on) "✓ ist an" else "ist aus", Modifier.weight(1f), color = if (a.on) Green else Slate, size = 22) {
                Alarms.save(if (a.on) a.copy(on = false) else armed(a, LocalDateTime.now()))
            }
            BigButton("Ändern", Modifier.weight(1f), size = 22) { Nav.go(Screen.AlarmEdit(a, AlarmStep.Time)) }
        }
    }
}

@Composable
fun AlarmEditScreen(a: Alarm, step: AlarmStep) {
    fun change(new: Alarm) = Nav.replace(Screen.AlarmEdit(new, step))
    fun next(new: Alarm) {
        change(new)
        Nav.go(Screen.AlarmEdit(new, AlarmStep.entries[step.ordinal + 1]))
    }
    when (step) {
        AlarmStep.Time -> TimeStep(a, ::change, ::next)
        AlarmStep.Days -> Question("Welche Tage?") { m ->
            Repeat.entries.forEach { r -> Answer(r.label, a.repeat == r, m) { next(a.copy(repeat = r)) } }
        }
        AlarmStep.Sound -> SoundStep(a, ::next)
        AlarmStep.Volume -> Question("Wie laut?") { m ->
            fun save(loud: Boolean) {
                val done = armed(a.copy(loud = loud), LocalDateTime.now())
                Alarms.save(done)
                next(done)
            }
            Answer("Sehr laut", a.loud, m, "auch ohne Hörgerät") { save(true) }
            Answer("Normal", !a.loud, m) { save(false) }
        }
        AlarmStep.Done -> DoneStep(a)
    }
}

@Composable
private fun TimeStep(a: Alarm, change: (Alarm) -> Unit, next: (Alarm) -> Unit) {
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Title("Wann?", Modifier.fillMaxWidth())
        FitText("${a.time} Uhr", if (narrow()) 58 else 72)
        val m = Modifier.widthIn(max = 800.dp).weight(1f).fillMaxWidth()
        Stepper("Stunde", 1, m) { change(a.copy(hour = Math.floorMod(a.hour + it, 24))) }
        // Whole steps of five, so that a few taps are always enough.
        Stepper("Minuten", 5, m) { change(a.copy(minute = Math.floorMod(Math.floorDiv(a.minute, 5) * 5 + it, 60))) }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            if (Alarms.all.any { it.id == a.id }) BigButton("Löschen", Modifier.weight(1f).heightIn(min = 88.dp), color = Red) {
                Alarms.remove(a.id)
                Nav.back()
            }
            BigButton("Weiter", Modifier.weight(1.5f).heightIn(min = 88.dp), color = Green, size = 30) { next(a) }
        }
    }
}

@Composable
private fun Stepper(name: String, step: Int, modifier: Modifier, change: (Int) -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(name, color = Ink, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.weight(1f).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigButton("– $step", Modifier.weight(1f).fillMaxHeight(), size = 40) { change(-step) }
            BigButton("+ $step", Modifier.weight(1f).fillMaxHeight(), size = 40) { change(step) }
        }
    }
}

@Composable
private fun SoundStep(a: Alarm, next: (Alarm) -> Unit) {
    val sounds = listOf<Station?>(null) + Config.now.stations
    Column(Modifier.fillMaxSize()) {
        Title("Welcher Ton?")
        PagedGrid(sounds, 4, 2, 2, 4) { s, m ->
            Answer(s?.name ?: "Klingelton", a.station?.name == s?.name, m, icon = if (s == null) R.drawable.ic_alarm else R.drawable.ic_radio) { next(a.copy(station = s)) }
        }
    }
}

@Composable
private fun DoneStep(a: Alarm) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(18.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        val at = nextRing(a, Device.now)
        FitText("✓ Wecker ist an", 28, color = Green)
        if (at != null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            FitText(ringDay(at, Device.now), 34)
        }
        Text(a.sound(), color = Soft, fontSize = 24.sp, lineHeight = 30.sp, textAlign = TextAlign.Center)
        val m = Modifier.widthIn(max = 500.dp).fillMaxWidth().heightIn(min = 96.dp)
        BigButton("Fertig", m, color = Green, size = 32) { Nav.home() }
        BigButton("Probe", m, R.drawable.ic_speaker) { AlarmService.test(context, a) }
    }
}

@Composable
private fun Question(title: String, answers: @Composable (Modifier) -> Unit) {
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
        Title(title, Modifier.fillMaxWidth())
        answers(Modifier.widthIn(max = 800.dp).fillMaxWidth().weight(1f, fill = false).heightIn(min = 110.dp, max = 170.dp).fillMaxHeight())
    }
}

/** The answer chosen last time is green, so it can simply be tapped again. */
@Composable
private fun Answer(text: String, chosen: Boolean, modifier: Modifier, note: String? = null, icon: Int? = null, onClick: () -> Unit) =
    BigButton(if (chosen) "✓ $text" else text, modifier, icon, if (chosen) Green else Blue, note = note, size = 28, above = icon != null, onClick = onClick)

@Composable
fun RadioScreen() {
    val context = LocalContext.current
    val radio = AlarmService.playing as? Playing.Radio
    Column(Modifier.fillMaxSize()) {
        Title(
            when {
                radio == null -> "Radio"
                radio.failed -> if (Device.online) "${radio.station.name} ist gerade nicht zu hören." else "Kein Internet."
                radio.loading -> "${radio.station.name} wird geladen"
                else -> "${radio.station.name} läuft"
            },
        )
        Box(Modifier.weight(1f)) {
            PagedGrid(Config.now.stations, 3, 2) { s, m ->
                val active = radio?.station == s && !radio.failed
                val loading = active && radio.loading
                Box(m) {
                    BigButton(s.name, Modifier.fillMaxSize(), color = if (active) Green else Blue, note = if (loading) "wird geladen" else if (active) "✓ läuft" else null, size = 28) {
                        AlarmService.radio(context, s)
                    }
                    if (loading) Box(Modifier.align(Alignment.BottomCenter).padding(12.dp)) { Circle(24.dp, Color.White) }
                }
            }
        }
        BigButton("Radio aus", Modifier.padding(top = 12.dp).fillMaxWidth().heightIn(min = 88.dp), R.drawable.ic_radio, Red, enabled = radio != null, size = 28) {
            AlarmService.off()
        }
    }
}
