package de.einfach.start

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.GERMANY)
private val noteDay = DateTimeFormatter.ofPattern("EEE\nHH:mm", Locale.GERMANY)
private val phoneDate = DateTimeFormatter.ofPattern("EEEE,\nd. MMMM", Locale.GERMANY)
private val dateFormat = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMANY)

@Composable
fun HomeScreen() {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        val messages = Config.now.messages
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Header()
            NowRunning()
            if (messages != "list") {
                if (messages == "strip") MessageStrip()
                HomeTiles(Modifier.weight(1f))
            } else if (landscape) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    HomeTiles(Modifier.weight(1.75f))
                    MessageList(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                HomeTiles(Modifier.weight(1f))
                MessageList(Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Header() {
    val context = LocalContext.current
    val phone = narrow()
    val offline = @Composable { m: Modifier ->
        // Only appears when something needs doing, and says what.
        val calls = Signal.problem
        if (calls != null) BigButton(calls.text, m, color = Red, note = "Hier tippen") { Apps.start(context, Intent(calls.settings)) }
        // Without airplane mode the internet comes back too.
        if (!Device.online && calls != NoCalls.Airplane) BigButton("Kein Internet", m, color = Red, note = "Hier tippen") {
            Apps.start(context, Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(if (phone) 10.dp else 24.dp), Alignment.CenterVertically) {
            val size = if (phone) 48 else 64
            Text(timeFormat.format(Device.now), color = Ink, fontSize = size.sp, lineHeight = size.sp, fontWeight = FontWeight.Bold)
            if (phone) Bell()
            if (phone) Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                FitText(phoneDate.format(Device.now), 20, lines = 2, align = TextAlign.End)
                Row(Modifier.padding(top = 2.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    RemoteSign()
                    LandlineSign()
                    Battery()
                }
            } else {
                Box(Modifier.weight(1f)) { FitText(dateFormat.format(Device.now), 30, align = TextAlign.Start) }
                offline(Modifier)
                Bell()
                RemoteSign()
                LandlineSign()
                Battery()
            }
        }
        if (phone) offline(Modifier.fillMaxWidth())
    }
}

/** Says how it is, and a tap changes it. The bell, not the loudspeaker: it is about calls and messages, not about films. */
@Composable
private fun Bell() {
    val on = Sound.rings
    val text = if (on) "Laut" else "Lautlos"
    val icon = painterResource(if (on) R.drawable.ic_bell else R.drawable.ic_bell_off)
    // The same width for both words, so that nothing beside it moves.
    if (narrow()) PanelButton({ Sound.ring(!on) }, Modifier.size(78.dp, 72.dp).onlyMeant(), fill = if (on) Green else Red, ink = Color.White) {
        Column(Modifier.padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, Modifier.size(36.dp))
            FitText(text, 17)
        }
    } else PanelButton({ Sound.ring(!on) }, Modifier.size(196.dp, 72.dp).onlyMeant(), fill = if (on) Green else Red, ink = Color.White) {
        Row(Modifier.padding(horizontal = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(38.dp))
            FitText(text, 26)
        }
    }
}

/** A call, a ringing alarm or the radio: whatever is going on can be ended from the home screen. */
@Composable
private fun NowRunning() {
    val context = LocalContext.current
    if (Phone.inCall) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BigButton("Auflegen", Modifier.weight(1.1f), R.drawable.ic_hangup, Red) { Phone.hangUp(context) }
        BigButton("Zeigen", Modifier.weight(1f), R.drawable.ic_call, Green) { Phone.showCall(context) }
    }
    if (Listen.state != Listen.State.Off) BigButton("Zuhören aus", Modifier.fillMaxWidth(), R.drawable.ic_listen, Red) { Listen.stop() }
    when (val p = AlarmService.playing) {
        is Playing.Ringing -> Alarms.isTimer(p.alarm).let { timer ->
            BigButton(if (timer) "Timer aus" else "Wecker aus", Modifier.fillMaxWidth(), if (timer) R.drawable.ic_timer else R.drawable.ic_alarm, Red) { AlarmService.done() }
        }
        is Playing.Radio -> BigButton("Radio aus", Modifier.fillMaxWidth(), R.drawable.ic_radio, Red, note = p.station.name) { AlarmService.off() }
        null -> Unit
    }
    // Where the timer has no tile of its own.
    if (Config.now.tiles.none { it.id == Tiles.TIMER }) timerLeft()?.let {
        BigButton("Timer ${countdown(it)}", Modifier.fillMaxWidth(), R.drawable.ic_timer, Blue) { Nav.go(Screen.Timer) }
    }
}

@Composable
private fun MessageStrip() {
    val context = LocalContext.current
    val list = Notices.visible
    val allowed = remember(Device.visits) { Notices.allowed(context) }
    // Always there and always the same size, so nothing below it ever jumps.
    val new = list.isNotEmpty()
    PanelButton(
        { if (list.size == 1) openMessage(context, list[0]) else Nav.go(Screen.Messages) }, Modifier.fillMaxWidth().height(60.dp),
        fill = if (new) Red else Surface, ink = if (new) Color.White else Soft,
        enabled = new, align = Alignment.CenterStart,
    ) {
        Row(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_chat), null, Modifier.size(30.dp))
            Column {
                FitText(
                    if (!allowed) "Nachrichten sind nicht eingerichtet" else if (list.size > 1) "${list.size} neue Nachrichten"
                    else if (new) "1 neue Nachricht" else "Keine neuen Nachrichten",
                    if (new) 22 else 20, if (new) FontWeight.Bold else FontWeight.Normal, align = TextAlign.Start,
                )
                if (new) FitText(list.map { it.title.ifBlank { it.app } }.distinct().joinToString(", "), 16, FontWeight.Normal, align = TextAlign.Start)
            }
        }
    }
}

/** Straight into the chat it came from. A missed call leads to the page of that person, where she can call back, a running one to itself. */
private fun openMessage(context: Context, n: Notice) {
    val caller = if (n.isCall) null else n.caller ?: if (n.phone && n.pkg.isNotEmpty()) whoCalled(Phone.recent(context), (listOf(n.title) + n.lines).joinToString(" ")) else null
    if (caller != null) {
        Notices.seen(n)
        return Nav.go(Screen.OnePerson(caller))
    }
    if (!n.phone) {
        if (!Notices.open(context, n)) Nav.go(Screen.Missing(n.pkg))
        return
    }
    if (n.isCall) return Phone.showCall(context)
    openTile(context, Tiles.RECENT)
}

@Composable
fun MessagesScreen() = MessageList(Modifier.fillMaxSize())

fun openTile(context: Context, id: String) {
    when (id) {
        Tiles.PEOPLE -> Nav.go(Screen.People())
        Tiles.DIAL -> Nav.go(Screen.Dial)
        Tiles.RECENT -> {
            Notices.dismissMissedCalls()
            Nav.go(Screen.People(CallTab.Recent))
        }
        Tiles.HOTSPOT -> Hotspot.toggle()
        Tiles.ALARM -> Nav.go(Screen.AlarmList)
        Tiles.RADIO -> Nav.go(Screen.Radio)
        Tiles.TIMER -> Nav.go(Screen.Timer)
        Tiles.ALL -> Nav.go(Screen.AllApps)
        Tiles.WEATHER -> Nav.go(Screen.Weather)
        Tiles.PHOTOS -> Nav.go(Screen.Photos())
        Tiles.TV -> Nav.go(Screen.Programme())
        Tiles.LISTEN -> Nav.go(Screen.Listen)
        Tiles.FAMILY -> Video.join(context)
        Tiles.SEARCH -> Nav.go(Screen.Search(Where.Everything))
        Tiles.INTERNET -> Nav.go(Screen.Internet())
        Tiles.ASSISTANT -> Nav.go(Screen.Assistant(Where.Everything))
        Tiles.WHATSAPP -> if (context.packageManager.getLaunchIntentForPackage(id) == null) Nav.go(Screen.Missing(id)) else Nav.go(Screen.People(CallTab.Recent, write = true))
        Tiles.CAMERA -> Apps.camera(context)
        else -> if (!Apps.launch(context, id)) Nav.go(Screen.Missing(id))
    }
}

@Composable
private fun HomeTiles(modifier: Modifier) {
    // The family's room only where it was set up.
    val tiles = Config.now.tiles.filter { it.id != Tiles.FAMILY || Video.hasRoom() }
    // A few tiles share the whole width instead of leaving a gap.
    val columns = Config.now.columns.coerceAtMost(tiles.sumOf { it.span(Config.now.columns) })
    val gap = if (narrow()) 10.dp else 14.dp
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        tileRows(tiles, columns).forEach { row ->
            BoxWithConstraints(Modifier.weight(1f)) {
                val one = (maxWidth - gap * (columns - 1)) / columns
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { t ->
                        val span = t.span(columns)
                        Tile(t, Modifier.width(one * span + gap * (span - 1)).fillMaxHeight())
                    }
                }
            }
        }
    }
}

private const val BUSY = "…"

/** What a tile currently has to say; [BUSY] is shown as a circle. */
@Composable
private fun tileNote(id: String): String? = when (id) {
    Tiles.HOTSPOT -> if (Hotspot.busy) BUSY else if (Hotspot.on) "✓ an" else null
    Tiles.ALARM -> Alarms.next(Device.now)?.let { (_, at) ->
        // Within a day the time says it all.
        if (at.isBefore(Device.now.plusDays(1))) timeFormat.format(at) else noteDay.format(at)
    }
    Tiles.TIMER -> timerLeft()?.let(::countdown)
    Tiles.FAMILY -> when (Video.there) { 0 -> null; 1 -> "Jemand ist da"; else -> "${Video.there} sind da" }
    else -> null
}

/** Each function keeps one colour everywhere, as a second way to recognise it besides place and word. */
fun tileColor(id: String) = when (id) {
    Tiles.PEOPLE, Tiles.WHATSAPP, Tiles.ASSISTANT -> Green
    Tiles.DIAL, Tiles.ARD, Tiles.INTERNET -> Blue
    Tiles.RECENT, Tiles.TV -> Color(0xFF6750A4)
    Tiles.HOTSPOT, Tiles.RADIO, Tiles.LISTEN, Tiles.FAMILY -> Color(0xFF006A6A)
    Tiles.ALARM, Tiles.ZDF -> Color(0xFFA04400)
    Tiles.TIMER -> Color(0xFF5D6300)
    Tiles.PHOTOS -> Color(0xFF9C2F6B)
    Tiles.WEATHER -> Color(0xFF1B6C9E)
    Tiles.SEARCH -> Color(0xFF7A5900)
    else -> Slate
}

@Composable
private fun Tile(spec: TileSpec, modifier: Modifier) {
    val context = LocalContext.current
    val badge = Notices.visible.count { if (spec.id == Tiles.RECENT) it.phone && !it.isCall else it.pkg == spec.id }
    val on = when (spec.id) {
        Tiles.HOTSPOT -> Hotspot.on
        Tiles.LISTEN -> Listen.state != Listen.State.Off
        Tiles.TIMER -> Alarms.timer != null
        Tiles.FAMILY -> Video.there > 0
        Tiles.RADIO -> AlarmService.playing.let { it is Playing.Radio && !it.failed }
        else -> false
    }
    val solid = if (on) Green else spec.color?.let { Color(it) }
    val color = solid ?: tileColor(spec.id)
    val label = spec.label ?: Apps.label(context, spec.id)
    val note = tileNote(spec.id)
    PanelButton(
        { openTile(context, spec.id) }, modifier, radius = 32.dp, fill = solid ?: pale(color),
        ink = if (solid != null) Color.White else Ink, align = Alignment.TopStart,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(if (narrow() && spec.wide) 12.dp else 8.dp)) {
            val room = maxHeight
            val beside = if (note == null) maxWidth else maxWidth - 64.dp // a time needs this much
            val flat = room < 130.dp
            val words = note != null && note.length > 5 && '\n' !in note
            // Wide tiles: symbol beside the word. Others: symbol above it. A state stands beside the symbol on low tiles.
            if (flat && spec.wide && words) Row(Modifier.fillMaxSize().padding(horizontal = 6.dp), Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                // No room for words beside the name.
                Badged(badge) { TilePicture(spec.id, room.coerceAtMost(76.dp), plain = solid != null, color) }
                Column(Modifier.weight(1f, fill = false)) {
                    TileLabel(label, 30, 1, TextAlign.Start)
                    FitText(note.orEmpty(), 26, align = TextAlign.Start)
                }
            } else if (flat) {
                val state: (@Composable () -> Unit)? = if (note == BUSY) ({ Circle(23.dp, LocalContentColor.current) }) else if (note != null && !words) ({ Text(note, maxLines = if ('\n' in note) 2 else 1, softWrap = false, fontSize = if (spec.wide) 32.sp else 20.sp, lineHeight = if (spec.wide) 38.sp else 23.sp, fontWeight = FontWeight.Bold) }) else null
                if (spec.wide) Row(Modifier.fillMaxSize().padding(end = if (solid != null) 9.dp else 0.dp), Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                    Badged(badge) { TilePicture(spec.id, room.coerceAtMost(76.dp), plain = solid != null, color) }
                    Box(Modifier.weight(1f, fill = false)) { TileLabel(label, 38, 1, TextAlign.Start) }
                    state?.invoke()
                } else Column(Modifier.fillMaxSize(), Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Badged(badge) { TilePicture(spec.id, minOf(room - 33.dp, beside).coerceIn(24.dp, 76.dp), plain = solid != null, color) }
                        state?.invoke()
                    }
                    TileLabel(label, 24, 1, TextAlign.Center)
                }
            } else if (spec.wide && note != null && note != BUSY) Column(Modifier.fillMaxSize(), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                // Room for the state beside the symbol, large enough to be read from afar.
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Badged(badge) { TilePicture(spec.id, (room - 46.dp).coerceIn(24.dp, 84.dp), plain = solid != null, color) }
                    Text(note, maxLines = 1, softWrap = false, fontSize = if (note.length > 5) 32.sp else 46.sp, fontWeight = FontWeight.Bold)
                }
                TileLabel(label, 22, 1, TextAlign.Center)
            } else Column(Modifier.fillMaxSize(), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                // The words come first: with a second line below, the symbol makes room.
                val picture = (room - (if (note == null) 46.dp else if (room < 140.dp) 72.dp else 84.dp)).coerceIn(24.dp, 84.dp)
                Badged(badge) { TilePicture(spec.id, picture, plain = solid != null, color) }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TileLabel(label, 22, if (note == null) 2 else 1, TextAlign.Center)
                    if (note == BUSY) Circle(23.dp, LocalContentColor.current) else if (note != null) FitText(note.replace('\n', ' '), if (room < 140.dp) 19 else 28, if (room < 140.dp) FontWeight.Normal else FontWeight.Bold)
                }
            }
        }
    }
}

/** The red number at the corner of a symbol, as on every phone. The symbol itself stays where it is. */
@Composable
private fun Badged(count: Int, picture: @Composable () -> Unit) = Box {
    picture()
    if (count > 0) Box(
        Modifier.align(Alignment.TopEnd).offset(17.dp, (-5).dp).size(34.dp).background(Red, CircleShape)
            .semantics { contentDescription = "$count neu" },
        contentAlignment = Alignment.Center,
    ) { Text(if (count > 9) "9+" else "$count", Modifier.clearAndSetSemantics {}, color = Color.White, fontSize = 21.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold) }
}

/** As large as possible without ever breaking a word in the middle. */
@Composable
fun TileLabel(label: String, max: Int, lines: Int, align: TextAlign) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints {
        val size = (max downTo 13).firstOrNull { sp ->
            val style = TextStyle(fontSize = sp.sp, fontWeight = FontWeight.Bold, fontFamily = Legible, letterSpacing = 0.sp)
            label.split(" ").all { measurer.measure(it, style, softWrap = false).size.width <= constraints.maxWidth - 4 } &&
                measurer.measure(label, style, constraints = Constraints(maxWidth = constraints.maxWidth - 4)).lineCount <= lines
        } ?: 13
        Text(
            label, fontSize = size.sp, lineHeight = (size * 1.2f).sp, maxLines = lines,
            fontWeight = FontWeight.Bold, textAlign = align, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The bare symbol, as large as it can be: the tile itself is the coloured surface. */
@Composable
private fun TileIcon(icon: Int, color: Color, size: Dp, plain: Boolean) =
    Icon(painterResource(icon), null, Modifier.size(size), tint = if (plain) Color.White else color)

@Composable
fun TilePicture(id: String, size: Dp, plain: Boolean, color: Color) {
    val context = LocalContext.current
    Device.visits // look again after returning, e.g. from installing the app
    val own = when (id) {
        Tiles.PEOPLE -> if (Phone.possible(context)) R.drawable.ic_call else R.drawable.ic_people
        Tiles.DIAL -> R.drawable.ic_dial
        Tiles.RECENT -> R.drawable.ic_recent
        Tiles.HOTSPOT -> R.drawable.ic_hotspot
        Tiles.ALARM -> R.drawable.ic_alarm
        Tiles.RADIO -> R.drawable.ic_radio
        Tiles.TIMER -> R.drawable.ic_timer
        Tiles.PHOTOS -> R.drawable.ic_photo
        Tiles.TV -> R.drawable.ic_tv
        Tiles.LISTEN -> R.drawable.ic_listen
        Tiles.FAMILY -> R.drawable.ic_video
        Tiles.CAMERA -> R.drawable.ic_camera
        Tiles.ALL -> R.drawable.ic_apps
        Tiles.SEARCH -> R.drawable.ic_search
        Tiles.ASSISTANT -> R.drawable.ic_mic
        Tiles.INTERNET -> R.drawable.ic_globe
        else -> null
    }
    if (own != null) return TileIcon(own, color, size, plain)
    if (id == Tiles.WEATHER) {
        val f = Weather.forecast
        val part = size.value / 88
        Column(Modifier.height(size), Arrangement.Center, Alignment.CenterHorizontally) {
            Text(
                if (f == null) "🌤️" else Weather.symbol(f.code, f.isDay),
                fontSize = ((if (f == null) 56 else 40) * part).sp, lineHeight = (48 * part).sp,
            )
            if (f != null) Text("${f.temp} °C", fontSize = (28 * part).sp, lineHeight = (34 * part).sp, fontWeight = FontWeight.Bold)
        }
        return
    }
    val icon = Apps.icon(context, id)
    // The app's own official logo; a neutral stand-in only until it is installed.
    if (icon != null) Image(icon, null, Modifier.size(size))
    else if (id == Tiles.WHATSAPP) TileIcon(R.drawable.ic_chat, color, size, plain)
    else Box(Modifier.size(size).background(color, RoundedCornerShape(size * 0.27f)), contentAlignment = Alignment.Center) {
        Text(Apps.label(context, id).take(3), color = Color.White, fontSize = (size.value * 0.36f).sp, fontWeight = FontWeight.Bold)
    }
}

/** New messages, permanently visible: nothing to pull down. */
@Composable
private fun MessageList(modifier: Modifier) {
    val context = LocalContext.current
    val list = Notices.visible
    var first by remember { mutableIntStateOf(0) }
    // One surface with its label, as high as the tiles beside it; the messages on it are lighter.
    Column(modifier.panel(28.dp, Frame).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)) {
        Text(
            if (list.isEmpty()) "Nachrichten" else "Nachrichten (${list.size} neu)",
            color = Ink, fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        )
        if (list.isEmpty()) {
            val allowed = remember(Device.visits) { Notices.allowed(context) }
            Box(Modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.Center) {
                Text(
                    if (allowed) "Keine neuen Nachrichten" else "Nachrichten sind noch nicht eingerichtet.\nBitte einen Helfer fragen.",
                    color = Soft, fontSize = 25.sp, lineHeight = 33.sp, textAlign = TextAlign.Center,
                )
            }
            return@Column
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            // As many as fit above the two buttons share the height; the size stays when the buttons are not needed.
            val room = maxHeight - 78.dp
            val beside = (room / 108.dp).toInt().coerceAtLeast(1)
            val height = (room / beside - 10.dp).coerceIn(98.dp, 120.dp)
            val fitsAll = ((maxHeight + 10.dp) / (height + 10.dp)).toInt().coerceAtLeast(1)
            val paged = list.size > fitsAll
            val count = if (paged) beside else fitsAll
            val start = first.coerceIn(0, ((list.size - 1) / count) * count)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                list.drop(start).take(count).forEach { n -> MessageCard(n, height) { openMessage(context, n) } }
                if (paged) {
                    Spacer(Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BigButton("▲ Neuere", Modifier.weight(1f), enabled = start > 0) { first = start - count }
                        BigButton("▼ Ältere", Modifier.weight(1f), enabled = start + count < list.size) { first = start + count }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageCard(n: Notice, height: Dp, onClick: () -> Unit) {
    val context = LocalContext.current
    PanelButton(onClick, Modifier.fillMaxWidth().height(height), fill = if (n.isCall) pale(Green) else Paper) {
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            // The face first; the small logo says which app it came with.
            Box(Modifier.size(68.dp)) {
                val logo = Apps.icon(context, n.pkg)
                if (n.from != null) {
                    Portrait(n.from, Modifier.size(64.dp), 32)
                    logo?.let { Image(it, null, Modifier.size(28.dp).align(Alignment.BottomEnd)) }
                } else logo?.let { Image(it, null, Modifier.size(56.dp).align(Alignment.Center)) }
                    ?: if (n.phone) Icon(painterResource(R.drawable.ic_missed), null, Modifier.size(48.dp).align(Alignment.Center), tint = Red)
                    else Box(Modifier.size(56.dp).align(Alignment.Center).background(Blue, CircleShape))
            }
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        n.title.ifBlank { n.app }, Modifier.weight(1f), fontSize = 24.sp, lineHeight = 29.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(arrived(n.time), color = if (n.isCall) Color.Unspecified else Soft, fontSize = 18.sp, lineHeight = 24.sp, maxLines = 1)
                }
                Text(n.lines.lastOrNull().orEmpty(), fontSize = 20.sp, lineHeight = 25.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The time of day; for older messages the day. */
@Composable
private fun arrived(time: Long): String {
    Device.now // re-evaluated every minute
    val at = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
    return when (ChronoUnit.DAYS.between(at.toLocalDate(), LocalDate.now())) {
        0L -> at.format(DateTimeFormatter.ofPattern("HH:mm"))
        1L -> "gestern"
        else -> at.format(DateTimeFormatter.ofPattern("d. MMM", Locale.GERMANY))
    }
}

@Composable
fun AllAppsScreen() {
    val context = LocalContext.current
    val tiles = Config.now.tiles
    // Our own pages without a tile on the home screen come first. The camera is among the apps anyway, and the hotspot is no page.
    val apps = remember(Device.visits, tiles) {
        val there = tiles.map { it.id }
        val calls = if (Tiles.PEOPLE in there) listOf(Tiles.DIAL, Tiles.RECENT) else emptyList() // both are on that page
        (Apps.pages(context) - there - calls - Tiles.CAMERA - Tiles.HOTSPOT).map { AppInfo(it, Apps.label(context, it)) } + Apps.all(context)
    }
    val beside = beside()
    val page = @Composable { Column {
        val phone = narrow()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title("Alle Apps", Modifier.weight(1f), TextAlign.Start)
            // A plain tap does nothing, so it cannot be opened by accident.
            Text(
                if (phone) "Für Helfer\n(${HOLD / 1000} Sekunden halten)" else "Für Helfer: Einstellungen\n(${HOLD / 1000} Sekunden gedrückt halten)",
                Modifier.padding(bottom = 10.dp).holding(true, Slate.copy(alpha = 0.25f)) { Nav.go(Screen.Settings) }.panel(20.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                color = Soft, fontSize = 16.sp, lineHeight = 20.sp, textAlign = TextAlign.Center,
            )
        }
        if (!beside) SearchButton(Where.Apps, Modifier.padding(bottom = 12.dp).fillMaxWidth())
        PagedGrid(apps, 6, if (beside) 4 else 3, 2, 4) { app, m ->
            val own = app.pkg.startsWith("@")
            PanelButton({ if (own) openTile(context, app.pkg) else if (!Apps.launch(context, app.pkg)) Nav.go(Screen.Missing(app.pkg)) }, m, fill = if (own) pale(tileColor(app.pkg)) else Surface) {
                Column(Modifier.fillMaxSize().padding(6.dp), Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                    // The name gets its room first, the picture takes what is left.
                    if (own) BoxWithConstraints(Modifier.weight(1f, fill = false)) { TilePicture(app.pkg, minOf(maxHeight, 72.dp), plain = false, tileColor(app.pkg)) }
                    else Apps.icon(context, app.pkg)?.let { Image(it, null, Modifier.weight(1f, fill = false).sizeIn(maxWidth = 72.dp, maxHeight = 72.dp).aspectRatio(1f)) }
                    FitText(app.label, 20)
                }
            }
        }
    } }
    if (beside) Sided(listOf { m -> SearchButton(Where.Apps, m) }, content = page) else page()
}

@Composable
fun MissingScreen(id: String) {
    val context = LocalContext.current
    val name = Apps.label(context, id)
    Centred(listOf { m -> BigButton("Im Play Store zeigen", m) { Apps.store(context, id) } }) {
        Title("$name ist noch nicht installiert.")
        Info("Ein Helfer kann die App aus dem Play Store holen.")
    }
}
