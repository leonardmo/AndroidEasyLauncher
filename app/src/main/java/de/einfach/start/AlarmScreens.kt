package de.einfach.start

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDateTime

@Composable
fun AlarmListScreen() {
    // One that has just rung for the only time is kept for a moment, but does not count any more.
    val alarms = Alarms.all.filter { nextRing(it, Device.now) != null }
    Column(Modifier.fillMaxSize()) {
        Title("Wecker")
        Box(Modifier.weight(1f)) {
            if (alarms.isEmpty()) Info("Kein Wecker")
            else PagedGrid(alarms, 2, 2, 1, 3) { a, m -> AlarmCard(a, m) }
        }
        Row(Modifier.padding(top = APART), Arrangement.spacedBy(14.dp)) {
            val m = Modifier.weight(1f).heightIn(min = 100.dp)
            BigButton("Neuer Wecker", m, R.drawable.ic_alarm, Green, size = 28, above = narrow()) { Nav.go(Screen.AlarmNew(Alarm(Alarms.newId()))) }
            Config.now.alarmStation?.let { radio ->
                BigButton("Neuer Radiowecker", m, R.drawable.ic_radio, Green, size = 28, above = narrow()) { Nav.go(Screen.AlarmNew(Alarm(Alarms.newId(), station = radio))) }
            }
        }
    }
}

@Composable
private fun AlarmCard(a: Alarm, modifier: Modifier) = Row(modifier.panel(28.dp).padding(18.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Icon(painterResource(if (a.station == null) R.drawable.ic_alarm else R.drawable.ic_radio), if (a.station == null) "Klingelton" else "Radio", Modifier.size(if (narrow()) 40.dp else 52.dp), tint = tileColor(Tiles.ALARM))
    Column(Modifier.weight(1f)) {
        Text(a.time, color = Ink, fontSize = 44.sp, lineHeight = 50.sp, fontWeight = FontWeight.Bold)
        val at = nextRing(a, Device.now)
        FitText(if (a.repeat == Repeat.Once && at != null) ringDay(at, Device.now).substringBefore(" um ").replaceFirstChar(Char::uppercase) else a.repeat.label, 22, FontWeight.Normal, align = TextAlign.Start)
    }
    BigButton("Löschen", Modifier.heightIn(min = 88.dp).width(if (narrow()) 120.dp else 150.dp), color = Red, strong = false, size = 22) { Alarms.remove(a.id); Nav.settle() }
}

/** The whole alarm on one page: the time, and with the answer how often it is set. */
@Composable
fun AlarmNewScreen(a: Alarm) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val beside = maxWidth > maxHeight
    val time = @Composable { m: Modifier ->
        Row(m, Arrangement.spacedBy(20.dp)) {
            fun change(new: Alarm) = Nav.replace(Screen.AlarmNew(new))
            Wheel("Stunde", "%d".format(a.hour), Modifier.weight(1f)) { change(a.copy(hour = Math.floorMod(a.hour + it, 24))) }
            // Quarters of an hour, so that two taps are always enough.
            Wheel("Minuten", "%02d".format(a.minute), Modifier.weight(1f)) { change(a.copy(minute = Math.floorMod(a.minute + it * 15, 60))) }
        }
    }
    val answers = @Composable { m: Modifier ->
        listOf(Repeat.Once to "Einmal", Repeat.Daily to "Jeden Tag").forEach { (repeat, word) ->
            BigButton(word, m, color = Green, size = 32) {
                Alarms.save(armed(a.copy(repeat = repeat), LocalDateTime.now()))
                Nav.back()
            }
        }
    }
    Column {
        Title(if (a.station == null) "Neuer Wecker" else "Neuer Radiowecker")
        if (beside) Row(Modifier.weight(1f).padding(top = 8.dp)) {
            time(Modifier.weight(1.6f).fillMaxHeight())
            Column(Modifier.weight(1f).fillMaxHeight().padding(start = APART * 2), Arrangement.spacedBy(20.dp, Alignment.CenterVertically)) { answers(Modifier.fillMaxWidth().height(130.dp)) }
        } else {
            time(Modifier.weight(1f).fillMaxWidth())
            Row(Modifier.padding(top = APART * 2), Arrangement.spacedBy(14.dp)) { answers(Modifier.weight(1f).height(120.dp)) }
        }
    }
}

/** The number between the two buttons that change it, as on an alarm clock. */
@Composable
private fun Wheel(name: String, value: String, modifier: Modifier, change: (Int) -> Unit) = Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    val m = Modifier.fillMaxWidth().weight(1f).heightIn(max = 150.dp)
    BigButton("+", m, size = 52) { change(1) }
    Text(value, Modifier.semantics { contentDescription = "$name $value" }, color = Ink, fontSize = 84.sp, lineHeight = 96.sp, fontWeight = FontWeight.Bold)
    BigButton("–", m, size = 52) { change(-1) }
    Text(name, Modifier.padding(top = 4.dp), color = Soft, fontSize = 22.sp, lineHeight = 28.sp)
}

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
        BigButton("Radio aus", Modifier.padding(top = APART).fillMaxWidth().heightIn(min = 88.dp), R.drawable.ic_radio, Red, enabled = radio != null, size = 28) {
            AlarmService.off()
        }
    }
}
