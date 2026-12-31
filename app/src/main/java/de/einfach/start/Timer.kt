package de.einfach.start

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.delay

/** The longest a timer runs; for more there is the alarm clock. */
const val LONGEST_TIMER = 24 * 60

/** One by one up to ten, then in steps of five, so that a few taps are enough. Any other time can be said. */
private val steps = (0..10) + (15..55 step 5)
fun otherMinutes(now: Int, by: Int) = steps[Math.floorMod(steps.indexOfLast { it <= now } + by, steps.size)]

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

/** Set as the alarm clock is. While it runs the same page shows what is left, and the one thing to do is to end it. */
@Composable
fun TimerScreen() {
    val left = timerLeft()
    if (left == null) {
        var hours by rememberSaveable { mutableIntStateOf(0) }
        var minutes by rememberSaveable { mutableIntStateOf(10) }
        val all = hours * 60 + minutes
        Sided(listOf { m -> BigButton("Timer an", m, R.drawable.ic_timer, Green, enabled = all > 0, size = 30) { Alarms.startTimer(all); Nav.settle() } }) {
            Column {
                Title("Timer")
                Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(20.dp)) {
                    Wheel("Stunden", "$hours", Modifier.weight(1f)) { hours = Math.floorMod(hours + it, 24) }
                    Wheel("Minuten", "%02d".format(minutes), Modifier.weight(1f)) { minutes = otherMinutes(minutes, it) }
                }
            }
        }
    } else Centred(listOf { m -> BigButton("Timer aus", m, R.drawable.ic_timer, Red, size = 30) { Alarms.stopTimer(); Nav.settle() } }) {
        Title("Timer läuft")
        FitText(countdown(left), if (narrow()) 84 else 110)
        Alarms.timer?.let { FitText("Klingelt um %1\$tH:%1\$tM Uhr".format(LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault())), 28, color = Soft) }
    }
}

/** What she said, before it counts. */
@Composable
fun TimerAskScreen(minutes: Int) = Centred(listOf { m ->
    BigButton("Ja", m, R.drawable.ic_timer, Green, size = 34) { Alarms.startTimer(minutes); Nav.replace(Screen.Timer); Nav.settle() }
}) {
    Title("Timer stellen?")
    FitText(span(minutes), 44, lines = 2)
    timerLeft()?.let { Info("Der Timer, der noch ${countdown(it)} läuft, endet dann.") }
}
