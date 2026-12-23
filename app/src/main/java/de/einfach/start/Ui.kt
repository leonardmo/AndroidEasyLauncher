package de.einfach.start

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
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

/** Phone-sized: things stand below instead of beside each other. */
@Composable
fun narrow() = LocalConfiguration.current.screenWidthDp < 600

/** The one button look of the whole app: filled, icon plus word, never an icon alone. */
@Composable
fun BigButton(
    text: String,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    color: Color = Blue,
    enabled: Boolean = true,
    note: String? = null,
    size: Int = 24,
    strong: Boolean? = null,
    onClick: () -> Unit,
) {
    // Strong colour only for the main action, "on" and "end"; the rest is pale, so that the eye finds its way.
    val solid = strong ?: (color == Green || color == Red)
    PanelButton(
        onClick, modifier.heightIn(min = 76.dp), enabled = enabled,
        fill = if (!enabled) Color(0xFFEBE7DE) else if (solid) color else pale(color),
        edge = if (!enabled) Color(0xFFDDD8CC) else if (solid) deep(color) else edge(color),
        ink = if (!enabled) Color(0xFF6A6F7A) else if (solid) Color.White else deep(color),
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
                FitText(text, size)
                if (note != null) FitText(note, 17, FontWeight.Normal)
            }
        }
    }
}

/** One line that shrinks rather than being cut off. */
@Composable
fun FitText(
    text: String, max: Int, weight: FontWeight = FontWeight.Bold, lines: Int = 1, modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Center, color: Color = Color.Unspecified,
) {
    Text(
        text, modifier, maxLines = lines, fontWeight = weight, textAlign = align, color = color,
        overflow = TextOverflow.Ellipsis, fontSize = max.sp, lineHeight = (max * 1.2f).sp,
        autoSize = TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = max.sp, stepSize = 1.sp),
    )
}

@Composable
fun Title(text: String, modifier: Modifier = Modifier) {
    val size = if (narrow()) 28 else 36
    Text(text, modifier.padding(bottom = 10.dp), color = Ink, fontSize = size.sp, lineHeight = (size * 1.17f).sp, fontWeight = FontWeight.Bold)
}

@Composable
fun Info(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = Ink, fontSize = 26.sp, lineHeight = 36.sp)
}

/** Which bar buttons belong together: 0 moving around, 1 where the sound comes out, 2 how loud. */
fun barGroup(name: String) = when (name) {
    "start", "back" -> 0
    "hearing", "speaker" -> 1
    else -> 2
}

/** Same bar, same places, on every screen. Which buttons it has comes from "bar" in the config. */
@Composable
fun BottomBar() {
    val phone = narrow()
    val groups = Config.now.bar.fold(emptyList<List<String>>()) { done, name ->
        if (done.isNotEmpty() && barGroup(done.last()[0]) == barGroup(name)) done.dropLast(1).plusElement(done.last() + name)
        else done.plusElement(listOf(name))
    }
    if (groups.isEmpty()) return
    Box(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp).fillMaxWidth().panel(if (phone) 26.dp else 30.dp)) {
        BoxWithConstraints(Modifier.padding(horizontal = if (phone) 8.dp else 12.dp, vertical = if (phone) 8.dp else 10.dp)) {
            // On a tablet held upright the two sound buttons get a row of their own.
            val sound = groups.filter { barGroup(it[0]) == 1 }
            val lines = if (sound.isEmpty() || (maxWidth > 1000.dp && !phone)) listOf(groups)
            else listOf(sound, groups - sound.toSet()).filter { it.isNotEmpty() }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                lines.forEach { line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(if (phone) 8.dp else if (line.size > 2) 28.dp else 20.dp)) {
                        line.forEach { g -> BarGroup(g, Modifier.weight(g.size * if (barGroup(g[0]) == 1) 1.25f else 1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun BarGroup(names: List<String>, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(if (narrow()) 8.dp else 10.dp)) {
            names.forEach { name ->
                val m = Modifier.weight(1f)
                when (name) {
                    "start" -> BarButton("Start", R.drawable.ic_home, null, m, strong = true) { Nav.home() }
                    "back" -> BarButton("Zurück", R.drawable.ic_back, null, m, !Nav.atHome) { Nav.back() }
                    "hearing", "speaker" -> SoundButton(name == "hearing", m)
                    "quieter" -> BarButton("Leiser", null, "–", m) { Sound.quieter() }
                    "louder" -> BarButton("Lauter", null, "+", m) { Sound.louder() }
                }
            }
        }
}

/** Large and only for a moment after "Leiser" or "Lauter": how loud it is now. */
@Composable
fun VolumeLevel(modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf(false) }
    val before = remember { Sound.presses }
    LaunchedEffect(Sound.presses) {
        if (Sound.presses == before) return@LaunchedEffect
        shown = true
        delay(2500)
        shown = false
    }
    if (!shown) return
    Row(
        modifier.panel(24.dp).padding(horizontal = 20.dp, vertical = 14.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_speaker), "Lautstärke", Modifier.size(34.dp), tint = Green)
        val steps = 10
        val lit = if (Sound.volume == 0) 0 else (Sound.volume * steps / Sound.maxVolume.coerceAtLeast(1)).coerceAtLeast(1)
        Row(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
            repeat(steps) { i ->
                Box(Modifier.weight(1f).height(26.dp).clip(RoundedCornerShape(6.dp)).background(if (i < lit) Green else Color(0xFFDDD8CC)))
            }
        }
    }
}

@Composable
private fun BarButton(text: String, icon: Int?, sign: String?, modifier: Modifier, enabled: Boolean = true, strong: Boolean = false, onClick: () -> Unit) {
    if (!narrow()) return BigButton(listOfNotNull(sign, text).joinToString(" "), modifier.heightIn(max = 76.dp), icon, enabled = enabled, strong = strong, onClick = onClick)
    PanelButton(
        onClick, modifier.height(72.dp), radius = 18.dp, enabled = enabled,
        fill = if (!enabled) Color(0xFFF4F1EA) else if (strong) Blue else pale(Blue),
        edge = if (!enabled) Color(0xFFE4DFD4) else if (strong) deep(Blue) else edge(Blue),
        ink = if (!enabled) Color(0xFF6A6F7A) else if (strong) Color.White else deep(Blue),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (icon != null) Icon(painterResource(icon), null, Modifier.size(32.dp))
            else Box(Modifier.height(32.dp).wrapContentHeight(unbounded = true)) {
                Text(sign.orEmpty(), fontSize = 34.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
            }
            FitText(text, 18, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }
}

/** Two buttons instead of one switch: each always does the same thing, the green one is active. */
@Composable
private fun SoundButton(hearing: Boolean, modifier: Modifier) {
    val on = Sound.hearingAidOn
    val connected = Sound.connected
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(on, connected) {
        waited = false
        delay(25_000)
        waited = true
    }
    if (hearing) Choice(
        "Hörgerät",
        when {
            !on -> "ist aus"
            connected -> "✓ verbunden"
            waited -> "nicht gefunden"
            else -> "wird gesucht …"
        },
        R.drawable.ic_hearing, on, modifier,
    ) { Sound.useHearingAid(true) }
    else Choice(
        "Lautsprecher", if (on && connected) "ist aus" else "✓ Ton kommt hier", R.drawable.ic_speaker, !on, modifier,
    ) { Sound.useHearingAid(false) }
}

@Composable
private fun Choice(text: String, note: String, icon: Int, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    PanelButton(
        onClick, modifier.heightIn(min = 76.dp).semantics { selected = active },
        fill = if (active) Green else pale(Slate), edge = if (active) deep(Green) else edge(Slate), ink = if (active) Color.White else Ink,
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

/** A grid that never scrolls: more entries mean more pages, turned with two labelled buttons. */
@Composable
fun <T> PagedGrid(items: List<T>, wide: Int, rows: Int, phoneColumns: Int = 2, phoneRows: Int = 3, cell: @Composable (T, Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        val phone = narrow()
        val columns = if (phone) phoneColumns else if (landscape) wide else (wide - 1).coerceAtLeast(2)
        val lines = if (phone) phoneRows else if (landscape) rows else rows + 1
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
                        val i = r * columns + c
                        if (i < content.size) cell(content[i], m) else Spacer(m)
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
    if (narrow()) Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(middle, Modifier.padding(bottom = 6.dp), color = Ink, fontSize = 20.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigButton("◀ $back", Modifier.weight(1f), enabled = canBack, size = 19, onClick = onBack)
            BigButton("$next ▶", Modifier.weight(1f), enabled = canNext, size = 19, onClick = onNext)
        }
    } else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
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
                BigButton("▲  Weiter oben", Modifier.weight(1f), size = 20, enabled = state.canScrollBackward) {
                    scope.launch { state.animateScrollTo(state.value - step) }
                }
                BigButton("▼  Weiter unten", Modifier.weight(1f), size = 20, enabled = state.canScrollForward) {
                    scope.launch { state.animateScrollTo(state.value + step) }
                }
            }
        }
    }
}

/** White card used for everything that can be tapped and is not a plain button. */
@Composable
fun Card(modifier: Modifier = Modifier, rim: Color? = null, onClick: () -> Unit, content: @Composable () -> Unit) {
    PanelButton(onClick, modifier, radius = 24.dp, edge = rim ?: Color(0xFFDDD8CC), line = if (rim == null) 1.5.dp else 3.dp, content = content)
}
