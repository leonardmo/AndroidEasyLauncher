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
private val dateFormat = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMANY)
private val shortDate = DateTimeFormatter.ofPattern("EEEE,\nd. MMM", Locale.GERMANY)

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
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(if (phone) 12.dp else 20.dp), Alignment.CenterVertically) {
            val size = if (phone) 46 else 60
            Text(timeFormat.format(Device.now), color = Ink, fontSize = size.sp, lineHeight = (size + 4).sp, fontWeight = FontWeight.Bold)
            Box(Modifier.weight(1f)) { FitText((if (phone) shortDate else dateFormat).format(Device.now), if (phone) 20 else 30, FontWeight.Medium, lines = 2) }
            if (!phone) offline(Modifier)
            Text(
                when {
                    Device.charging -> "Akku ${Device.battery} %\nlädt"
                    low -> "Akku ${Device.battery} %\nBitte laden!"
                    phone -> "Akku\n${Device.battery} %"
                    else -> "Akku ${Device.battery} %"
                },
                Modifier.background(if (low) Red else Color.Transparent, RoundedCornerShape(14.dp)).padding(if (phone) 6.dp else 10.dp),
                color = if (low) Color.White else Ink, fontSize = if (phone) 17.sp else 22.sp,
                lineHeight = if (phone) 21.sp else 27.sp, textAlign = TextAlign.Center,
            )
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
    if (list.isEmpty()) return Text(
        if (allowed) "Keine neuen Nachrichten" else "Nachrichten sind noch nicht eingerichtet",
        Modifier.fillMaxWidth(), color = Soft, fontSize = 18.sp, textAlign = TextAlign.Center,
    )
    BigButton(
        if (list.size == 1) "1 neue Nachricht" else "${list.size} neue Nachrichten", Modifier.fillMaxWidth(),
        R.drawable.ic_chat, Red, note = list.map { it.title.ifBlank { it.app } }.distinct().joinToString(", "),
    ) { if (list.size == 1) openMessage(context, list[0]) else Nav.go(Screen.Messages) }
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

/** What a tile currently has to say, below its name. */
@Composable
private fun tileNote(id: String): String? = when (id) {
    Tiles.HOTSPOT -> if (Hotspot.busy) "einen Moment …" else if (Hotspot.on) "✓ ist an" else "ist aus"
    Tiles.ALARM -> Alarms.next(Device.now)?.let { (_, at) -> ringDay(at, Device.now).replace("um ", "").removeSuffix(" Uhr") } ?: "ist aus"
    else -> null
}

@Composable
private fun Tile(spec: TileSpec, modifier: Modifier) {
    val context = LocalContext.current
    val badge = Notices.visible.count { it.pkg == spec.id }
    val tint = if (spec.id == Tiles.HOTSPOT && Hotspot.on) Green else spec.color?.let { Color(it) }
    val label = spec.label ?: Apps.label(context, spec.id)
    val note = tileNote(spec.id)
    Card(modifier, if (badge > 0) Red else null, tint, { openTile(context, spec.id) }) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.Center) {
            val small = maxHeight < 130.dp
            val size = if (small) (maxHeight * (if (spec.wide) 0.8f else if (note != null) 0.42f else 0.52f)).coerceAtMost(56.dp) else 88.dp
            val words = @Composable {
                TileLabel(label, if (small && !spec.wide) 21 else 25, if (small) 1 else 2)
                if (note != null) FitText(note, if (small) 17 else 19, FontWeight.Medium)
            }
            val flat = small && (spec.wide || (note != null && maxHeight < 66.dp))
            if (flat) Row(horizontalArrangement = Arrangement.spacedBy(if (spec.wide) 16.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TilePicture(spec.id, size, plain = tint != null)
                Column(Modifier.weight(1f, fill = false), horizontalAlignment = Alignment.CenterHorizontally) { words() }
            } else Column(Modifier.fillMaxSize(), if (small) Arrangement.Center else Arrangement.SpaceEvenly, Alignment.CenterHorizontally) {
                TilePicture(spec.id, size, plain = tint != null)
                Column(horizontalAlignment = Alignment.CenterHorizontally) { words() }
            }
        }
        if (badge > 0) {
            Box(Modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.TopEnd) {
                Text(
                    "$badge neu", Modifier.background(Red, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 3.dp),
                    color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/** As large as possible without ever breaking a word in the middle. */
@Composable
private fun TileLabel(label: String, max: Int, lines: Int) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints {
        val size = (max downTo 13).firstOrNull { sp ->
            val style = TextStyle(fontSize = sp.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.sp)
            label.split(" ").all { measurer.measure(it, style, softWrap = false).size.width <= constraints.maxWidth - 4 } &&
                measurer.measure(label, style, constraints = Constraints(maxWidth = constraints.maxWidth - 4)).lineCount <= lines
        } ?: 13
        Text(
            label, fontSize = size.sp, lineHeight = (size * 1.2f).sp, letterSpacing = 0.sp, maxLines = lines,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** [plain] is for coloured tiles: the bare symbol, because the tile itself is the coloured surface. */
@Composable
private fun TileIcon(icon: Int, color: Color, size: Dp, plain: Boolean) {
    if (plain) return Icon(painterResource(icon), null, Modifier.size(size), tint = Color.White)
    Box(Modifier.size(size).glass(size * 0.27f, color, raised = size > 60.dp), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(size * 0.68f), tint = Color.White)
    }
}

@Composable
fun TilePicture(id: String, size: Dp = 88.dp, plain: Boolean = false) {
    val context = LocalContext.current
    Device.visits // look again after returning, e.g. from installing the app
    val gray = Color(0xFF44536A)
    val own = when (id) {
        Tiles.PEOPLE -> (if (Phone.possible(context)) R.drawable.ic_call else R.drawable.ic_people) to Color(0xFFC2491D)
        Tiles.DIAL -> R.drawable.ic_dial to Blue
        Tiles.RECENT -> R.drawable.ic_recent to Color(0xFF7A45C0)
        Tiles.HOTSPOT -> R.drawable.ic_hotspot to gray
        Tiles.ALARM -> R.drawable.ic_alarm to Color(0xFFC2491D)
        Tiles.RADIO -> R.drawable.ic_radio to Color(0xFF0F6E78)
        Tiles.PHOTOS -> R.drawable.ic_photo to Color(0xFF7A45C0)
        Tiles.TV -> R.drawable.ic_tv to Red
        Tiles.CAMERA -> R.drawable.ic_camera to gray
        Tiles.ALL -> R.drawable.ic_apps to Color(0xFF55607A)
        else -> null
    }
    if (own != null) return TileIcon(own.first, own.second, size, plain)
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
    else if (id == Tiles.WHATSAPP) TileIcon(R.drawable.ic_chat, Green, size, plain)
    else if (id == Tiles.CHATGPT) TileIcon(R.drawable.ic_chat, gray, size, plain)
    else Box(Modifier.size(size).glass(24.dp, Blue), contentAlignment = Alignment.Center) {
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
                Modifier.fillMaxSize().glass(28.dp, raised = false).padding(20.dp),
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
                Modifier.padding(bottom = 10.dp).glass(16.dp, raised = false).pointerInput(Unit) {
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
