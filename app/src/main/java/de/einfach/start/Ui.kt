package de.einfach.start

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val Ink = Color(0xFF141A24)
val Soft = Color(0xFF454D5C)
val Blue = Color(0xFF1558A0)
val Green = Color(0xFF137545)
val Red = Color(0xFFB3261E)

/** The one button look of the whole app: filled, icon plus word, never an icon alone. */
@Composable
fun BigButton(
    text: String,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    color: Color = Blue,
    enabled: Boolean = true,
    note: String? = null,
    onClick: () -> Unit,
) {
    GlassButton(
        onClick, modifier.heightIn(min = 76.dp), tint = if (enabled) color else null, enabled = enabled,
        contentColor = if (enabled) Color.White else Color(0xFF7C8290),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(painterResource(icon), null, Modifier.size(34.dp))
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f, fill = false), horizontalAlignment = Alignment.CenterHorizontally) {
                FitText(text, 24)
                if (note != null) FitText(note, 17, FontWeight.Normal)
            }
        }
    }
}

/** One line that shrinks rather than being cut off. */
@Composable
fun FitText(text: String, max: Int, weight: FontWeight = FontWeight.Bold, lines: Int = 1, modifier: Modifier = Modifier) {
    Text(
        text, modifier, maxLines = lines, fontWeight = weight, textAlign = TextAlign.Center,
        overflow = TextOverflow.Ellipsis, fontSize = max.sp, lineHeight = (max * 1.2f).sp,
        autoSize = TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = max.sp, stepSize = 1.sp),
    )
}

@Composable
fun Title(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(bottom = 10.dp), color = Ink, fontSize = 36.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun Info(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = Ink, fontSize = 26.sp, lineHeight = 36.sp)
}

/** Same bar, same places, on every screen. */
@Composable
fun BottomBar() {
    Box(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp).fillMaxWidth().glass(34.dp)) {
        BoxWithConstraints(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            if (maxWidth > 1000.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    NavButtons(Modifier.weight(0.9f))
                    SoundButtons(Modifier.weight(1.25f))
                    VolumeButtons(Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoundButtons(Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        NavButtons(Modifier.weight(1f))
                        VolumeButtons(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun NavButtons(modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BigButton("Start", Modifier.weight(1f), R.drawable.ic_home) { Nav.home() }
        BigButton("Zurück", Modifier.weight(1f), R.drawable.ic_back, enabled = !Nav.atHome) { Nav.back() }
    }
}

/** Two buttons instead of one switch: each always does the same thing, the green one is active. */
@Composable
private fun SoundButtons(modifier: Modifier) {
    val on = Sound.hearingAidOn
    val connected = Sound.connected
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(on, connected) {
        waited = false
        delay(25_000)
        waited = true
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Choice(
            "Hörgerät",
            when {
                !on -> "ist aus"
                connected -> "✓ verbunden"
                waited -> "nicht gefunden"
                else -> "wird gesucht …"
            },
            R.drawable.ic_hearing, on, Modifier.weight(1f),
        ) { Sound.useHearingAid(true) }
        Choice(
            "Lautsprecher", if (on && connected) "ist aus" else "✓ Ton kommt hier", R.drawable.ic_speaker, !on, Modifier.weight(1f),
        ) { Sound.useHearingAid(false) }
    }
}

@Composable
private fun Choice(text: String, note: String, icon: Int, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    GlassButton(
        onClick, modifier.heightIn(min = 76.dp).semantics { selected = active }, tint = if (active) Green else null,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(icon), null, Modifier.size(34.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f, fill = false), horizontalAlignment = Alignment.CenterHorizontally) {
                FitText(text, 24)
                FitText(note, 17, FontWeight.Normal)
            }
        }
    }
}

@Composable
private fun VolumeButtons(modifier: Modifier) {
    val level = if (Sound.maxVolume > 0) Sound.volume.toFloat() / Sound.maxVolume else 0f
    Column(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("– Leiser", Modifier.weight(1f).heightIn(max = 76.dp)) { Sound.quieter() }
            BigButton("+ Lauter", Modifier.weight(1f).heightIn(max = 76.dp)) { Sound.louder() }
        }
        LinearProgressIndicator(
            progress = { level }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(8.dp),
            color = Green, trackColor = Color(0x33203A55), drawStopIndicator = {},
        )
    }
}

/** A grid that never scrolls: more entries mean more pages, turned with two labelled buttons. */
@Composable
fun <T> PagedGrid(items: List<T>, wide: Int, rows: Int, cell: @Composable (T, Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        val columns = if (landscape) wide else (wide - 1).coerceAtLeast(2)
        val lines = if (landscape) rows else rows + 1
        val size = columns * lines
        val pages = ((items.size + size - 1) / size).coerceAtLeast(1)
        var page by rememberSaveable { mutableIntStateOf(0) }
        val shown = page.coerceIn(0, pages - 1)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val content = items.drop(shown * size).take(size)
            for (r in 0 until lines) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (c in 0 until columns) {
                        val m = Modifier.weight(1f).fillMaxHeight()
                        val item = content.getOrNull(r * columns + c)
                        if (item != null) cell(item, m) else Spacer(m)
                    }
                }
            }
            if (pages > 1) {
                PageButtons("Vorherige Seite", "Nächste Seite", "Seite ${shown + 1} von $pages",
                    shown > 0, shown < pages - 1, { page = shown - 1 }, { page = shown + 1 })
            }
        }
    }
}

@Composable
fun PageButtons(
    back: String, next: String, middle: String, canBack: Boolean, canNext: Boolean,
    onBack: () -> Unit, onNext: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        BigButton("◀  $back", Modifier.weight(1f), enabled = canBack, onClick = onBack)
        Text(middle, Modifier.weight(0.7f), color = Ink, fontSize = 22.sp, textAlign = TextAlign.Center)
        BigButton("$next  ▶", Modifier.weight(1f), enabled = canNext, onClick = onNext)
    }
}

/** Long content: can be dragged, but "Weiter unten"/"Weiter oben" buttons appear so nobody has to. */
@Composable
fun ScrollArea(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val state = rememberScrollState()
    val scope = rememberCoroutineScope()
    Column(modifier) {
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(state), content = content)
        if (state.maxValue in 1 until Int.MAX_VALUE) {
            val step = (state.viewportSize * 0.8f).toInt()
            Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(12.dp)) {
                BigButton("▲  Weiter oben", Modifier.weight(1f), enabled = state.canScrollBackward) {
                    scope.launch { state.animateScrollTo(state.value - step) }
                }
                BigButton("▼  Weiter unten", Modifier.weight(1f), enabled = state.canScrollForward) {
                    scope.launch { state.animateScrollTo(state.value + step) }
                }
            }
        }
    }
}

/** White card used for everything that can be tapped and is not a plain button. */
@Composable
fun Card(modifier: Modifier = Modifier, rim: Color? = null, onClick: () -> Unit, content: @Composable () -> Unit) {
    GlassButton(onClick, modifier, radius = 28.dp, rim = rim, content = content)
}
