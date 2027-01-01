package de.einfach.start

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Phone-sized: things stand below instead of beside each other. */
@Composable
fun narrow() = LocalConfiguration.current.screenWidthDp < 600

/** The one button look of the whole app: symbol first, then as few words as possible. */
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
    above: Boolean = false,
    onClick: () -> Unit,
) {
    // Strong colour only for the main action, "on" and "end"; the rest is pale, so that the eye finds its way.
    val solid = strong ?: (color == Green || color == Red)
    PanelButton(
        onClick, modifier.heightIn(min = 76.dp), enabled = enabled,
        fill = if (!enabled) OffFill else if (solid) color else pale(color),
        ink = if (!enabled) OffInk else if (solid) Color.White else deep(color),
    ) {
        val symbol = @Composable { if (icon != null) Icon(painterResource(icon), null, Modifier.size(if (narrow()) 44.dp else 38.dp)) }
        val words = @Composable {
            FitText(text, size)
            if (note != null) FitText(note, 17, FontWeight.Normal)
        }
        if (above) Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            symbol()
            words()
        } else Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            symbol()
            Column(Modifier.weight(1f, fill = false), horizontalAlignment = Alignment.CenterHorizontally) { words() }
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
fun Title(text: String, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Center) {
    val size = if (narrow()) 28 else 36
    Text(
        text, modifier.fillMaxWidth().padding(bottom = 10.dp), color = Ink, fontSize = size.sp, lineHeight = (size * 1.17f).sp,
        fontWeight = FontWeight.Bold, textAlign = align,
    )
}

@Composable
fun Info(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.fillMaxWidth(), color = Ink, fontSize = 26.sp, lineHeight = 36.sp, textAlign = TextAlign.Center)
}

/** Which bar buttons belong together: 0 moving around, 1 where the sound comes out, 2 how loud. */
fun barGroup(name: String) = when (name) {
    "start", "back", "close", "hangup", "report" -> 0
    "hearing", "speaker" -> 1
    else -> 2
}

/** The bar for the left hand: "Start" and "Zurück" at the left end. Sound and volume keep their order, as "louder" is always on the right. */
fun mirrored(bar: List<String>): List<String> {
    val groups = bar.fold(emptyList<List<String>>()) { done, name ->
        if (done.isNotEmpty() && barGroup(done.last()[0]) == barGroup(name)) done.dropLast(1).plusElement(done.last() + name)
        else done.plusElement(listOf(name))
    }
    return groups.reversed().flatMap { if (barGroup(it[0]) == 0) it.reversed() else it }
}

/** Whether the page shown needs this button of the bar. Whatever is left out leaves its place empty, so that the others stay where they are. */
fun barShows(name: String): Boolean = when {
    Phone.inCall || Nav.atHome -> true
    name == "close" -> false
    barGroup(name) == 0 -> true
    else -> !silent(Nav.current) || AlarmService.playing != null || Listen.state != Listen.State.Off || Aloud.state != Aloud.State.Off
}

/** Pages that never have to do with sound. On all others she may want to choose where it comes out before it begins. */
fun silent(page: Screen) = when (page) {
    Screen.AlarmList, is Screen.AlarmNew, is Screen.AlarmAsk, Screen.Timer, is Screen.TimerAsk,
    Screen.Weather, is Screen.Photos, is Screen.OnePhoto, is Screen.Missing, Screen.Settings -> true
    else -> false
}

/** How wide a button is: symbols alone need less room than words. */
fun barWeight(name: String, phone: Boolean) = when (name) {
    "quieter", "louder" -> if (phone) 0.85f else 0.55f
    "hearing", "speaker" -> 1.25f
    "report" -> if (phone) 0.85f else 0.55f
    else -> 1f
}

/** The two sound buttons side by side are one pill: whether [name] is joined to the button before and after it. */
fun joined(name: String, names: List<String> = Config.now.bar): Pair<Boolean, Boolean> {
    val i = names.indexOf(name)
    fun sound(at: Int) = names.getOrNull(at)?.let { barGroup(it) == 1 } == true
    return (sound(i) && sound(i - 1)) to (sound(i) && sound(i + 1))
}

/** Same bar, same places, on every screen. Which buttons it has comes from "bar" in the config. */
@Composable
fun BottomBar(names: List<String> = Config.now.bar, shows: (String) -> Boolean = ::barShows) {
    val phone = narrow()
    val groups = names.fold(emptyList<List<String>>()) { done, name ->
        if (done.isNotEmpty() && barGroup(done.last()[0]) == barGroup(name)) done.dropLast(1).plusElement(done.last() + name)
        else done.plusElement(listOf(name))
    }
    if (groups.isEmpty()) return
    Box(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp).fillMaxWidth().panel(36.dp)) {
        BoxWithConstraints(Modifier.padding(horizontal = if (phone) 8.dp else 12.dp, vertical = if (phone) 8.dp else 10.dp)) {
            // On a tablet held upright the two sound buttons get a row of their own.
            val sound = groups.filter { barGroup(it[0]) == 1 }
            val lines = if (sound.isEmpty() || (maxWidth > 1000.dp && !phone)) listOf(groups)
            else listOf(sound, groups - sound.toSet()).filter { line -> line.any { g -> g.any(shows) } }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                lines.forEach { line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(if (phone) 8.dp else if (line.size > 2 && names.size < 8) 28.dp else 18.dp)) {
                        line.forEach { g -> BarGroup(g, Modifier.weight(g.map { barWeight(it, phone) }.sum()), shows) }
                    }
                }
            }
        }
    }
}

@Composable
fun BarGroup(names: List<String>, modifier: Modifier, shows: (String) -> Boolean = { true }) {
    val context = LocalContext.current
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(if (barGroup(names[0]) == 1) 0.dp else if (narrow()) 8.dp else 10.dp)) {
            names.forEach { name ->
                val m = Modifier.weight(barWeight(name, narrow())).then(if (barGroup(name) == 2) Modifier else Modifier.onlyMeant())
                if (!shows(name)) Spacer(m) else when (name) {
                    "start" -> BarButton("Start", R.drawable.ic_home, m, strong = true) { Nav.home() }
                    "back" -> BarButton("Zurück", R.drawable.ic_back, m, !Nav.atHome) { Nav.back() }
                    "hearing", "speaker" -> SoundButton(name == "hearing", joined(name, names), m)
                    // During a call the same place ends the call.
                    "close" -> if (Phone.inCall) BarButton("Auflegen", R.drawable.ic_hangup, m, strong = true, color = Red) { Phone.hangUp(context) }
                    else BarButton("Alles zu", R.drawable.ic_close_all, m, BarService.instance != null, color = Red) {
                        BarService.instance?.closeApps()
                    }
                    "report" -> BarButton("Problem", R.drawable.ic_report, m, BarService.instance != null, word = false) { BarService.instance?.report() }
                    "quieter" -> BarButton("Leiser", R.drawable.ic_quieter, m, word = false) { Sound.quieter() }
                    "louder" -> BarButton("Lauter", R.drawable.ic_louder, m, word = false) { Sound.louder() }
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
        modifier.panel(28.dp, Ink).padding(horizontal = 20.dp, vertical = 14.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_speaker), "Lautstärke", Modifier.size(34.dp), tint = Color.White)
        Row(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
            repeat(Sound.levels) { i ->
                Box(Modifier.weight(1f).height(26.dp).clip(RoundedCornerShape(6.dp)).background(if (i < Sound.level) Color(0xFF7FDB95) else Color(0xFF4A4D57)))
            }
        }
    }
}

/** On the phone house, arrow and loudspeaker stand alone, as large as possible: everybody knows them. */
@Composable
fun BarButton(
    text: String, icon: Int, modifier: Modifier, enabled: Boolean = true, strong: Boolean = false,
    color: Color = Blue, word: Boolean = true, onClick: () -> Unit,
) {
    val phone = narrow()
    if (!phone && word) return BigButton(text, modifier.heightIn(max = 76.dp), icon, color, enabled, strong = strong, onClick = onClick)
    PanelButton(
        onClick, modifier.height(if (phone) 72.dp else 76.dp), radius = 28.dp, enabled = enabled,
        fill = if (!enabled) Color.Transparent else if (strong) color else pale(color),
        ink = if (!enabled) Color(0xFF6A6F7A) else if (strong) Color.White else deep(color),
    ) {
        Icon(painterResource(icon), text, Modifier.size(44.dp))
    }
}

/** Two buttons instead of one switch: each always does the same thing. Green is where the sound comes out, red where it does not. */
@Composable
private fun SoundButton(hearing: Boolean, joined: Pair<Boolean, Boolean>, modifier: Modifier) {
    val (before, after) = joined
    val left = if (before) 0.dp else 28.dp
    val right = if (after) 0.dp else 28.dp
    val shape = if (before || after) RoundedCornerShape(left, right, right, left) else null
    val connected = Sound.connected
    if (hearing) Choice(
        "Hörgerät", if (connected) "✓ verbunden" else if (Sound.searching) "wird gesucht" else if (Sound.hearingAidOn) "nicht gefunden" else "nicht verbunden",
        R.drawable.ic_hearing, Sound.onHearingAid, modifier, off = Red, waiting = Sound.waiting, shape = shape,
    ) { Sound.useHearingAid(true) }
    else Choice(
        "Lautsprecher", null, R.drawable.ic_speaker, Sound.onSpeaker, modifier.holding(Sound.onHearingAid && !Both.wanted) { Both.start() }, off = Red, shape = shape,
    ) { Sound.useHearingAid(false) }
}

/** [off]: a strong colour while it is not [active]. */
@Composable
fun Choice(text: String, note: String?, icon: Int?, active: Boolean, modifier: Modifier, off: Color? = null, waiting: Boolean = false, shape: Shape? = null, onClick: () -> Unit) {
    PanelButton(
        onClick, modifier.heightIn(min = 76.dp).semantics { selected = active },
        fill = if (active) Green else off ?: pale(Slate), ink = if (active || off != null) Color.White else Ink, shape = shape,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                if (waiting) Circle(34.dp, LocalContentColor.current) else Icon(painterResource(icon), null, Modifier.size(34.dp))
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f, fill = false), horizontalAlignment = Alignment.CenterHorizontally) {
                FitText(text, 24)
                if (note != null) FitText(note, 17, FontWeight.Normal)
            }
        }
    }
}

@Composable
fun Circle(size: Dp, color: Color = Blue) = CircularProgressIndicator(Modifier.size(size), color, size / 9, Color.Transparent)

/** Something is being fetched or done: the circle turns for as long as it takes. Nothing appears for what is there at once. */
@Composable
fun Waiting(text: String? = null, modifier: Modifier = Modifier, ink: Color = Ink) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(250); shown = true }
    if (shown) Column(modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
        Circle(72.dp, if (ink == Ink) Blue else ink)
        if (text != null) Text(text, color = ink, fontSize = 26.sp, lineHeight = 36.sp, textAlign = TextAlign.Center)
    }
}

/** Whether there is room for the buttons of a page beside it. On the phone and on a tablet held upright they stand below it. */
@Composable
fun beside() = LocalConfiguration.current.run { screenWidthDp >= 900 && screenWidthDp > screenHeightDp }

private val SIDE = 264.dp
private val TURN = 124.dp

/** The two buttons that turn pages; on a page with a column for its buttons they always stand at the bottom of it. */
private class Turn(
    val back: String, val next: String, val middle: String?, val canBack: Boolean, val canNext: Boolean, val up: Boolean = false,
    val onBack: () -> Unit, val onNext: () -> Unit,
)

private class Side { var turn by mutableStateOf<Turn?>(null) }
private val LocalSide = compositionLocalOf<Side?> { null }

/** What is to be seen, and the buttons in a column at the side of the hand: always as wide, always in the same place. */
@Composable
fun Beside(buttons: @Composable () -> Unit, modifier: Modifier = Modifier.fillMaxSize(), content: @Composable () -> Unit) = Row(modifier, Arrangement.spacedBy(APART)) {
    val column = @Composable { Box(Modifier.width(SIDE).fillMaxHeight()) { buttons() } }
    if (Config.now.controlsLeft) column()
    Box(Modifier.weight(1f).fillMaxHeight()) { content() }
    if (!Config.now.controlsLeft) column()
}

/** Every page with buttons of its own: they stand at the side in the middle, or where there is no room for that, below. */
@Composable
fun Sided(buttons: List<@Composable (Modifier) -> Unit>, modifier: Modifier = Modifier.fillMaxSize(), content: @Composable () -> Unit) {
    if (!beside()) return Column(modifier) {
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        if (buttons.isNotEmpty()) Row(Modifier.padding(top = APART), Arrangement.spacedBy(12.dp)) { buttons.forEach { it(Modifier.weight(1f).heightIn(min = 100.dp)) } }
    }
    val side = remember { Side() }
    Beside({
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Room for turning pages is always kept free, except above a keyboard, where no page is turned.
            val turning = if (maxHeight > 450.dp) TURN + 14.dp else 0.dp
            val each = ((maxHeight - turning * 2 + 14.dp) / buttons.size.coerceAtLeast(1) - 14.dp).coerceIn(56.dp, 100.dp)
            Column(Modifier.align(Alignment.Center), Arrangement.spacedBy(14.dp)) { buttons.forEach { it(Modifier.fillMaxWidth().height(each)) } }
            side.turn?.let { TurnButtons(it, Modifier.align(Alignment.BottomCenter)) }
        }
    }, modifier) { CompositionLocalProvider(LocalSide provides side) { content() } }
}

/** A page with little on it: that in the middle, and its one or two buttons. */
@Composable
fun Centred(buttons: List<@Composable (Modifier) -> Unit>, content: @Composable ColumnScope.() -> Unit) {
    if (beside()) Sided(buttons) { Column(Modifier.fillMaxSize(), Arrangement.spacedBy(24.dp, Alignment.CenterVertically), Alignment.CenterHorizontally, content) }
    else Column(Modifier.fillMaxSize(), Arrangement.spacedBy(24.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        content()
        buttons.forEach { it(Modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(min = 100.dp)) }
    }
}

@Composable
private fun TurnButtons(t: Turn, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
    if (t.middle != null) FitText(t.middle, 20, FontWeight.Normal, color = Ink)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SideButton(if (t.up) "▲" else "◀", t.back, Modifier.weight(1f), t.canBack, t.onBack)
        SideButton(if (t.up) "▼" else "▶", t.next, Modifier.weight(1f), t.canNext, t.onNext)
    }
}

/** An arrow above its word, two of them beside each other in the column. */
@Composable
fun SideButton(arrow: String, word: String, modifier: Modifier, enabled: Boolean, onClick: () -> Unit) =
    PanelButton(onClick, modifier.height(92.dp), enabled = enabled, fill = if (enabled) pale(Blue) else OffFill, ink = if (enabled) deep(Blue) else OffInk) {
        Column(Modifier.padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            FitText(arrow, 28)
            FitText(word, 20)
        }
    }

/** Gives [turn] to the column of the page. */
@Composable
private fun Side.Shows(turn: Turn?) {
    SideEffect { this.turn = turn }
    DisposableEffect(this) { onDispose { this@Shows.turn = null } }
}

/**
 * A grid that never scrolls: more entries mean more pages, turned with two labelled buttons.
 * [at]: an entry on the page that is shown, for whoever has to find the same page again.
 */
@Composable
fun <T> PagedGrid(items: List<T>, wide: Int, rows: Int, phoneColumns: Int = 2, phoneRows: Int = 3, at: MutableIntState = rememberSaveable { mutableIntStateOf(0) }, cell: @Composable (T, Modifier) -> Unit) {
    if (beside()) {
        val side = LocalSide.current
        val size = wide * rows
        val pages = ((items.size + size - 1) / size).coerceAtLeast(1)
        val shown = (at.intValue / size).coerceIn(0, pages - 1)
        val turn = if (pages == 1) null else Turn("Vorige", "Nächste", "Seite ${shown + 1} von $pages", shown > 0, shown < pages - 1, onBack = { at.intValue = (shown - 1) * size }, onNext = { at.intValue = (shown + 1) * size })
        val cells = @Composable { Cells(items.drop(shown * size).take(size), wide, rows, Modifier.fillMaxSize(), cell) }
        side?.Shows(turn)
        return if (side != null || turn == null) cells() else Beside({ Box(Modifier.fillMaxSize()) { TurnButtons(turn, Modifier.align(Alignment.BottomCenter)) } }, content = cells)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        val phone = narrow()
        val columns = if (phone) phoneColumns else if (landscape || wide == 1) wide else (wide - 1).coerceAtLeast(2)
        val lines = if (phone) phoneRows else if (landscape || wide == 1) rows else rows + 1
        val size = columns * lines
        val pages = ((items.size + size - 1) / size).coerceAtLeast(1)
        val shown = (at.intValue / size).coerceIn(0, pages - 1)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Cells(items.drop(shown * size).take(size), columns, lines, Modifier.weight(1f), cell)
            if (pages > 1) {
                PageButtons(if (phone) "Vorige" else "Vorherige Seite", if (phone) "Nächste" else "Nächste Seite", (if (phone) "" else "Seite ") + "${shown + 1} von $pages",
                    shown > 0, shown < pages - 1, { at.intValue = (shown - 1) * size }, { at.intValue = (shown + 1) * size })
            }
        }
    }
}

@Composable
private fun <T> Cells(content: List<T>, columns: Int, lines: Int, modifier: Modifier, cell: @Composable (T, Modifier) -> Unit) = Column(modifier, Arrangement.spacedBy(12.dp)) {
    for (r in 0 until lines) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (c in 0 until columns) {
                val m = Modifier.weight(1f).fillMaxHeight()
                val i = r * columns + c
                if (i < content.size) cell(content[i], m) else Spacer(m)
            }
        }
    }
}

@Composable
fun PageButtons(
    back: String, next: String, middle: String, canBack: Boolean, canNext: Boolean,
    onBack: () -> Unit, onNext: () -> Unit,
) {
    if (narrow()) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        BigButton("◀ $back", Modifier.weight(1f), enabled = canBack, size = 20, onClick = onBack)
        FitText(middle, 20, FontWeight.Normal, modifier = Modifier.weight(0.6f), color = Ink)
        BigButton("$next ▶", Modifier.weight(1f), enabled = canNext, size = 20, onClick = onNext)
    } else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        BigButton("◀  $back", Modifier.weight(1f), enabled = canBack, onClick = onBack)
        Text(middle, Modifier.weight(0.7f), color = Ink, fontSize = 22.sp, textAlign = TextAlign.Center)
        BigButton("$next  ▶", Modifier.weight(1f), enabled = canNext, onClick = onNext)
    }
}

/** Long content: can be dragged, but "Weiter unten"/"Weiter oben" buttons appear so nobody has to. [main]: these stand in the column of the page. */
@Composable
fun ScrollArea(modifier: Modifier = Modifier, main: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val state = rememberScrollState()
    val scope = rememberCoroutineScope()
    val side = if (main) LocalSide.current else null
    val long = state.maxValue in 1 until Int.MAX_VALUE
    val step = (state.viewportSize * 0.8f).toInt()
    side?.Shows(if (!long) null else Turn("Oben", "Unten", null, state.canScrollBackward, state.canScrollForward, up = true,
        onBack = { scope.launch { state.animateScrollTo(state.value - step) } }, onNext = { scope.launch { state.animateScrollTo(state.value + step) } }))
    Column(modifier) {
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(state), content = content)
        if (long && side == null) {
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
fun Card(modifier: Modifier = Modifier, tone: Color? = null, onClick: () -> Unit, content: @Composable () -> Unit) {
    PanelButton(onClick, modifier, fill = tone?.let(::pale) ?: Surface, content = content)
}

/** Small beside the battery: whether the landline can be reached. */
@Composable
fun LandlineSign() {
    if (Phone.landline(LocalContext.current)) Sign(R.drawable.ic_call, Landline.online, "Telefon verbunden", "Kein Telefon")
}

/** The same for the helper: whether TeamViewer would let them in. */
@Composable
fun RemoteSign() {
    val context = LocalContext.current
    if (remember(Device.visits) { RemoteHelp.installed(context) }) Sign(R.drawable.ic_remote, RemoteHelp.ready && Device.online, "Fernhilfe bereit", "Keine Fernhilfe")
}

/** Green while it works, otherwise red and in words. */
@Composable
private fun Sign(icon: Int, works: Boolean, good: String, bad: String) {
    var lost by remember { mutableStateOf(false) }
    LaunchedEffect(works) {
        if (!works) delay(15_000) // connecting again takes a moment and is no news
        lost = !works
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        // Without internet the header already says so. The phone has no room for words beside the battery.
        if (lost && Device.online && !narrow()) FitText(bad, 18, color = Red)
        Icon(painterResource(icon), if (lost) bad else good, Modifier.size(if (narrow()) 24.dp else 30.dp), tint = if (lost) Red else Green)
    }
}

/** The battery symbol every phone has: fuller is better, red means charge it, a flash means it is charging. Beside it how full it is. */
@Composable
fun Battery(modifier: Modifier = Modifier) {
    val level = Device.battery
    val low = level <= 20 && !Device.charging
    val phone = narrow()
    Row(modifier, Arrangement.spacedBy(if (phone) 6.dp else 8.dp), Alignment.CenterVertically) {
        if (low) FitText("Bitte laden", if (phone) 16 else 18, color = Red)
        // The phone has no room for more than these words.
        if (low && phone) return@Row
        FitText("$level %", if (phone) 16 else 24, color = if (low) Red else Ink)
        Canvas((if (phone) Modifier.size(41.dp, 20.dp) else Modifier.size(58.dp, 28.dp)).semantics { contentDescription = "Akku $level %" + if (Device.charging) ", lädt" else "" }) {
            val line = 2.5.dp.toPx()
            val body = size.width - 5.dp.toPx()
            val color = if (low) Red else Ink
            drawRoundRect(color, Offset(line / 2, line / 2), Size(body - line, size.height - line), CornerRadius(6.dp.toPx()), Stroke(line))
            drawRoundRect(color, Offset(body + 1.dp.toPx(), size.height * 0.3f), Size(4.dp.toPx(), size.height * 0.4f), CornerRadius(2.dp.toPx()))
            val inner = line + 2.dp.toPx()
            drawRoundRect(
                if (low) Red else Green, Offset(inner, inner),
                Size((body - 2 * inner) * level.coerceIn(6, 100) / 100f, size.height - 2 * inner), CornerRadius(3.dp.toPx()),
            )
            if (Device.charging) {
                val h = size.height
                val x = body / 2
                val flash = Path().apply {
                    moveTo(x + h * 0.12f, h * 0.12f); lineTo(x - h * 0.3f, h * 0.56f); lineTo(x - h * 0.02f, h * 0.56f)
                    lineTo(x - h * 0.12f, h * 0.88f); lineTo(x + h * 0.3f, h * 0.44f); lineTo(x + h * 0.02f, h * 0.44f); close()
                }
                drawPath(flash, Ink, style = Stroke(3.dp.toPx()))
                drawPath(flash, Color.White)
            }
        }
    }
}
