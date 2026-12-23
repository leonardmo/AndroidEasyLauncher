package de.einfach.start

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.withTimeoutOrNull
import java.time.format.DateTimeFormatter
import java.util.Locale

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.GERMANY)
private val phoneDate = DateTimeFormatter.ofPattern("EEEE,\nd. MMMM", Locale.GERMANY)
private val dateFormat = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMANY)

@Composable
fun HomeScreen() {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        val strip = Config.now.messageStrip
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Header()
            NowRunning()
            if (strip) {
                MessageStrip()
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
    val low = Device.battery <= 20 && !Device.charging
    val offline = @Composable { m: Modifier ->
        // Only appears when something needs doing, and says what.
        if (!Device.online) BigButton("Kein Internet", m, color = Red, note = "Hier tippen") {
            Apps.start(context, Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
        }
    }
    val battery = "Akku ${Device.battery} %" + if (Device.charging) ", lädt" else if (low) " – bitte laden!" else ""
    val warn = Modifier.background(if (low) Red else Color.Transparent, RoundedCornerShape(10.dp)).padding(horizontal = if (low) 10.dp else 0.dp, vertical = 2.dp)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(if (phone) 14.dp else 24.dp), Alignment.CenterVertically) {
            val size = if (phone) 54 else 64
            Text(timeFormat.format(Device.now), color = Ink, fontSize = size.sp, lineHeight = size.sp, fontWeight = FontWeight.Bold)
            if (phone) Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                FitText(phoneDate.format(Device.now), 20, lines = 2, align = TextAlign.End)
                FitText(battery, 16, if (low) FontWeight.Bold else FontWeight.Normal, modifier = warn, align = TextAlign.End, color = if (low) Color.White else Soft)
            } else {
                Box(Modifier.weight(1f)) { FitText(dateFormat.format(Device.now), 30, align = TextAlign.Start) }
                offline(Modifier)
                FitText(battery, 22, if (low) FontWeight.Bold else FontWeight.Normal, modifier = warn, color = if (low) Color.White else Soft)
            }
        }
        if (phone) offline(Modifier.fillMaxWidth())
    }
}

/** A call, a ringing alarm or the radio: whatever is going on can be ended from the home screen. */
@Composable
private fun NowRunning() {
    val context = LocalContext.current
    if (Phone.inCall) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BigButton("Auflegen", Modifier.weight(1f), color = Red) { Phone.hangUp(context) }
        BigButton("Zum Gespräch", Modifier.weight(1f), color = Green) { Phone.showCall(context) }
    }
    when (val p = AlarmService.playing) {
        is Playing.Ringing -> BigButton("Wecker ausschalten", Modifier.fillMaxWidth(), R.drawable.ic_alarm, Red) { AlarmService.off() }
        is Playing.Radio -> BigButton("Radio ausschalten", Modifier.fillMaxWidth(), R.drawable.ic_radio, Red, note = p.station.name) { AlarmService.off() }
        null -> Unit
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
        fill = if (new) Red else Color.White, edge = if (new) deep(Red) else Color(0xFFDDD8CC), ink = if (new) Color.White else Soft,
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

/** A missed call leads to the page where she can call back; a running one straight to it. */
private fun openMessage(context: Context, n: Notice) {
    if (!Phone.handles(context, n.pkg)) return Nav.go(Screen.Message(n))
    if (n.isCall) return Phone.showCall(context)
    Notices.all.filter { it.pkg == n.pkg }.forEach(Notices::dismiss)
    Nav.go(Screen.Recent)
}

@Composable
fun MessagesScreen() = MessageList(Modifier.fillMaxSize())

fun openTile(context: Context, id: String) {
    when (id) {
        Tiles.PEOPLE -> Nav.go(Screen.People)
        Tiles.DIAL -> Nav.go(Screen.Dial)
        Tiles.RECENT -> Nav.go(Screen.Recent)
        Tiles.HOTSPOT -> Hotspot.toggle()
        Tiles.ALARM -> Nav.go(Screen.AlarmList)
        Tiles.RADIO -> Nav.go(Screen.Radio)
        Tiles.ALL -> Nav.go(Screen.AllApps)
        Tiles.WEATHER -> Nav.go(Screen.Weather)
        Tiles.PHOTOS -> Nav.go(Screen.Photos)
        Tiles.TV -> {
            if (AlarmService.playing is Playing.Radio) AlarmService.off()
            Nav.go(Screen.Tv)
        }
        Tiles.CAMERA -> Apps.camera(context)
        Tiles.CHATGPT -> if (!Apps.talk(context)) Nav.go(Screen.Missing(id))
        else -> if (!Apps.launch(context, id)) Nav.go(Screen.Missing(id))
    }
}

@Composable
private fun HomeTiles(modifier: Modifier) {
    // A few tiles share the whole width instead of leaving a gap.
    val columns = Config.now.columns.coerceAtMost(Config.now.tiles.sumOf { it.span(Config.now.columns) })
    val gap = if (narrow()) 10.dp else 14.dp
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        tileRows(Config.now.tiles, columns).forEach { row ->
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

/** What a tile currently has to say. */
@Composable
private fun tileNote(id: String): String? = when (id) {
    Tiles.HOTSPOT -> if (Hotspot.busy) "Einen Moment …" else if (Hotspot.on) "✓ ist an" else "ist aus"
    Tiles.ALARM -> Alarms.next(Device.now)?.let { (_, at) -> ringDay(at, Device.now).replace("um ", "").removeSuffix(" Uhr") } ?: "ist aus"
    else -> null
}

/** Each function keeps one colour everywhere, as a second way to recognise it besides place and word. */
private fun tileColor(id: String) = when (id) {
    Tiles.PEOPLE, Tiles.WHATSAPP -> Green
    Tiles.DIAL, Tiles.ARD -> Blue
    Tiles.RECENT, Tiles.TV -> Color(0xFF6A3FA0)
    Tiles.HOTSPOT, Tiles.RADIO -> Color(0xFF0B6B74)
    Tiles.ALARM, Tiles.ZDF -> Color(0xFFA8480C)
    Tiles.PHOTOS -> Color(0xFF9C2F6B)
    Tiles.WEATHER -> Color(0xFF1B6C9E)
    else -> Slate
}

@Composable
private fun Tile(spec: TileSpec, modifier: Modifier) {
    val context = LocalContext.current
    val badge = Notices.visible.count { it.pkg == spec.id }
    val solid = if (spec.id == Tiles.HOTSPOT && Hotspot.on) Green else spec.color?.let { Color(it) }
    val color = solid ?: tileColor(spec.id)
    val label = spec.label ?: Apps.label(context, spec.id)
    val note = tileNote(spec.id)
    PanelButton(
        { openTile(context, spec.id) }, modifier, radius = 22.dp, fill = solid ?: pale(color),
        edge = if (badge > 0) Red else if (solid != null) deep(color) else edge(color), line = if (badge > 0) 3.dp else 1.5.dp,
        ink = if (solid != null) Color.White else Ink, align = Alignment.TopStart,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(if (narrow()) 11.dp else 8.dp)) {
            val room = maxHeight
            val flat = room < 130.dp
            // Three arrangements, the same for every tile of that shape, so symbols and words line up.
            if (flat && spec.wide) Row(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                TilePicture(spec.id, room.coerceAtMost(58.dp), plain = solid != null, color)
                // While a call or the radio takes some of the height, the state moves beside the name.
                val beside = room < 44.dp
                val small = room < 56.dp
                Column(Modifier.weight(1f)) {
                    TileLabel(label, if (solid != null && note == null) 30 else if (small) 21 else 24, 1, TextAlign.Start)
                    if (note != null && !beside) FitText(note, if (small) 16 else 18, FontWeight.Normal, align = TextAlign.Start)
                }
                if (note != null && beside) Text(note, fontSize = 16.sp, maxLines = 1, softWrap = false)
            } else if (flat) {
                TilePicture(spec.id, (room - 29.dp).coerceIn(20.dp, 44.dp), plain = solid != null, color)
                if (note != null) Text(
                    note.replaceFirst(" ", "\n").takeIf { note[0] != 'i' && room > 60.dp } ?: note,
                    Modifier.align(Alignment.TopEnd), fontSize = 17.sp, lineHeight = 20.sp, textAlign = TextAlign.End,
                )
                Box(Modifier.align(Alignment.BottomStart)) { TileLabel(label, 18, 1, TextAlign.Start) }
            } else Column(Modifier.fillMaxSize(), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                TilePicture(spec.id, 84.dp, plain = solid != null, color)
                Column(Modifier.heightIn(min = 58.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    TileLabel(label, 22, if (note == null) 2 else 1, TextAlign.Center)
                    if (note != null) FitText(note, 19, FontWeight.Normal)
                }
            }
            if (badge > 0) Text(
                "$badge neu", Modifier.align(Alignment.TopEnd).background(Red, RoundedCornerShape(10.dp)).padding(horizontal = 9.dp, vertical = 3.dp),
                color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** As large as possible without ever breaking a word in the middle. */
@Composable
private fun TileLabel(label: String, max: Int, lines: Int, align: TextAlign) {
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

/** [plain] is for strongly coloured tiles: the bare symbol, because the tile itself is the coloured surface. */
@Composable
private fun TileIcon(icon: Int, color: Color, size: Dp, plain: Boolean) {
    if (plain) return Icon(painterResource(icon), null, Modifier.size(size), tint = Color.White)
    Box(Modifier.size(size).background(color, RoundedCornerShape(size * 0.27f)), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(size * 0.66f), tint = Color.White)
    }
}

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
        Tiles.PHOTOS -> R.drawable.ic_photo
        Tiles.TV -> R.drawable.ic_tv
        Tiles.CAMERA -> R.drawable.ic_camera
        Tiles.ALL -> R.drawable.ic_apps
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
    else if (id == Tiles.CHATGPT) TileIcon(R.drawable.ic_chat, color, size, plain)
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
    Column(modifier) {
        Text(
            if (list.isEmpty()) "Nachrichten" else "Nachrichten (${list.size} neu)",
            color = Ink, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp),
        )
        if (list.isEmpty()) {
            val allowed = remember(Device.visits) { Notices.allowed(context) }
            Box(
                Modifier.fillMaxSize().panel(24.dp, raised = false).padding(20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (allowed) "Keine neuen Nachrichten" else "Nachrichten sind noch nicht eingerichtet.\nBitte einen Helfer fragen.",
                    color = Soft, fontSize = 25.sp, lineHeight = 33.sp, textAlign = TextAlign.Center,
                )
            }
            return@Column
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            val fitsAll = (maxHeight / 126.dp).toInt().coerceAtLeast(1)
            val paged = list.size > fitsAll
            val count = if (paged) ((maxHeight - 88.dp) / 126.dp).toInt().coerceAtLeast(1) else fitsAll
            val start = first.coerceIn(0, ((list.size - 1) / count) * count)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                list.drop(start).take(count).forEach { n -> MessageCard(n) { openMessage(context, n) } }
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
private fun MessageCard(n: Notice, onClick: () -> Unit) {
    val context = LocalContext.current
    Card(Modifier.fillMaxWidth().height(116.dp), if (n.isCall) Green else null, onClick = onClick) {
        Row(Modifier.fillMaxSize().padding(12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Apps.icon(context, n.pkg)?.let { Image(it, null, Modifier.size(52.dp)) }
                ?: Box(Modifier.size(52.dp).background(Blue, CircleShape))
            Column(Modifier.weight(1f)) {
                Text(n.title.ifBlank { n.app }, fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(n.lines.lastOrNull().orEmpty(), fontSize = 20.sp, lineHeight = 25.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${n.app}, ${ago(n.time)}", color = Soft, fontSize = 17.sp, lineHeight = 22.sp, maxLines = 1)
            }
        }
    }
}

@Composable
fun ago(time: Long): String {
    Device.now // re-evaluated every minute
    val now = System.currentTimeMillis()
    if (now - time < 60_000) return "gerade eben"
    return DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS).toString()
}

@Composable
fun AllAppsScreen() {
    val context = LocalContext.current
    val apps = remember(Device.visits) { Apps.all(context) }
    Column {
        val phone = narrow()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title("Alle Apps", Modifier.weight(1f))
            // A plain tap does nothing, so it cannot be opened by accident.
            Text(
                if (phone) "Für Helfer\n(2 Sekunden halten)" else "Für Helfer: Einstellungen\n(2 Sekunden gedrückt halten)",
                Modifier.padding(bottom = 10.dp).panel(16.dp, raised = false).pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        if (withTimeoutOrNull(2000) { tryAwaitRelease() } == null) Nav.go(Screen.Settings)
                    })
                }.padding(horizontal = 16.dp, vertical = 8.dp),
                color = Soft, fontSize = 16.sp, lineHeight = 20.sp, textAlign = TextAlign.Center,
            )
        }
        PagedGrid(apps, 6, 3, 3, 4) { app, m ->
            Card(m, onClick = { if (!Apps.launch(context, app.pkg)) Nav.go(Screen.Missing(app.pkg)) }) {
                Column(Modifier.fillMaxSize().padding(6.dp), Arrangement.SpaceEvenly, Alignment.CenterHorizontally) {
                    Apps.icon(context, app.pkg)?.let { Image(it, null, Modifier.size(60.dp)) }
                    FitText(app.label, 20)
                }
            }
        }
    }
}

@Composable
fun MissingScreen(id: String) {
    val context = LocalContext.current
    val name = if (id == Tiles.CHATGPT) "ChatGPT" else Apps.label(context, id)
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Title("$name ist noch nicht installiert.")
        Info("Ein Helfer kann die App aus dem Play Store holen.")
        BigButton("Im Play Store zeigen", Modifier.widthIn(max = 420.dp).fillMaxWidth()) { Apps.store(context, id) }
    }
}
