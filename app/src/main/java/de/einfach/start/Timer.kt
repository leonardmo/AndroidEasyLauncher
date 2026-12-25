package de.einfach.start

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** The longest a timer runs; for more there is the alarm clock. */
const val LONGEST_TIMER = 24 * 60

private val choices = listOf(1, 3, 5, 10, 15, 20, 30, 45, 60)

/** "9:41", from an hour on "1:09:41". Begins with the full time and ends with 0:01, as on every kitchen timer. */
fun countdown(millis: Long): String {
    val s = (millis.coerceAtLeast(0) + 999) / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/** "1 Minute", "20 Minuten", "2 Stunden", "1 Stunde 30 Minuten" */
fun span(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return listOfNotNull(
        if (h == 0) null else if (h == 1) "1 Stunde" else "$h Stunden",
        if (m == 0 && h > 0) null else if (m == 1) "1 Minute" else "$m Minuten",
    ).joinToString(" ")
}

/** What is left of the running timer in milliseconds, every second anew; null if none is running. */
@Composable
fun timerLeft(): Long? {
    val end = Alarms.timer ?: return null
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(end) {
        while (true) {
            now = System.currentTimeMillis()
            // Until the shown second is over, so that none is skipped.
            delay((end - now).let { if (it > 0) (it - 1) % 1000 + 1 else 1000 })
        }
    }
    return (end - now).coerceAtLeast(0)
}

/** One tap starts it. While it runs the same page shows what is left. */
@Composable
fun TimerScreen() {
    val left = timerLeft()
    if (left == null) Column(Modifier.fillMaxSize(), Arrangement.spacedBy(14.dp)) {
        Title("Timer: Wie viele Minuten?")
        choices.chunked(3).forEach { row ->
            Row(Modifier.weight(1f), Arrangement.spacedBy(14.dp)) {
                row.forEach { n -> BigButton("$n", Modifier.weight(1f).fillMaxHeight(), size = 52) { Alarms.startTimer(n); Nav.settle() } }
            }
        }
    } else Column(Modifier.fillMaxSize(), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        Title("Timer läuft")
        Spacer(Modifier.weight(0.3f))
        FitText(countdown(left), if (narrow()) 84 else 110)
        Alarms.timer?.let { FitText("Klingelt um %1\$tH:%1\$tM Uhr".format(LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault())), 28, color = Soft) }
        Spacer(Modifier.weight(0.3f))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            listOf(-5, -1, 1, 5).forEach { n ->
                BigButton(
                    if (n < 0) "– ${-n}" else "+ $n", Modifier.weight(1f).heightIn(min = 110.dp), enabled = n > 0 || left > -n * 60_000L,
                    note = if (narrow()) "Min." else if (n == 1 || n == -1) "Minute" else "Minuten", size = 38,
                ) { Alarms.moveTimer(n) }
            }
        }
        BigButton("Timer aus", Modifier.fillMaxWidth().heightIn(min = 92.dp), R.drawable.ic_timer, Red, size = 30) { Alarms.stopTimer(); Nav.settle() }
    }
}

/** What she said, before it counts. */
@Composable
fun TimerAskScreen(minutes: Int) = Column(Modifier.fillMaxSize(), Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    Title("Timer stellen?")
    FitText(span(minutes), 44, lines = 2)
    timerLeft()?.let { Info("Der Timer, der noch ${countdown(it)} läuft, endet dann.") }
    val m = Modifier.widthIn(max = 500.dp).fillMaxWidth().heightIn(min = 100.dp)
    BigButton("Ja", m, R.drawable.ic_timer, Green, size = 34) { Alarms.startTimer(minutes); Nav.replace(Screen.Timer); Nav.settle() }
    BigButton("Ändern", m, size = 28) { Nav.replace(Screen.Timer) }
}
