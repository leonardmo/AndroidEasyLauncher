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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.withTimeoutOrNull
import java.time.format.DateTimeFormatter
import java.util.Locale

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.GERMANY)
private val dateFormat = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMANY)

@Composable
fun HomeScreen() {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        Column {
            Header()
            Spacer(Modifier.height(10.dp))
            if (landscape) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    HomeTiles(Modifier.weight(1.75f))
                    MessageList(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                HomeTiles(Modifier.weight(1f))
                Spacer(Modifier.height(16.dp))
                MessageList(Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Header() {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
        Text(timeFormat.format(Device.now), color = Ink, fontSize = 60.sp, lineHeight = 64.sp, fontWeight = FontWeight.Bold)
        Box(Modifier.weight(1f)) { FitText(dateFormat.format(Device.now), 30, FontWeight.Medium, lines = 2) }
        // Only appears when something needs doing, and says what.
        if (!Device.online) {
            BigButton("Kein Internet", color = Red, note = "Hier tippen") {
                Apps.start(context, Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
            }
        }
        val low = Device.battery <= 20 && !Device.charging
        Text(
            when {
                Device.charging -> "Akku ${Device.battery} %\nlädt"
                low -> "Akku ${Device.battery} %\nBitte laden!"
                else -> "Akku ${Device.battery} %"
            },
            Modifier.background(if (low) Red else Color.Transparent, RoundedCornerShape(14.dp)).padding(10.dp),
            color = if (low) Color.White else Ink, fontSize = 22.sp, lineHeight = 27.sp, textAlign = TextAlign.Center,
        )
    }
}

fun openTile(context: Context, id: String) {
    when (id) {
        Tiles.PEOPLE -> Nav.go(Screen.People)
        Tiles.WEATHER -> Nav.go(Screen.Weather)
        Tiles.PHOTOS -> Nav.go(Screen.Photos)
        Tiles.TV -> Nav.go(Screen.Tv)
        Tiles.CAMERA -> Apps.camera(context)
        Tiles.CHATGPT -> if (!Apps.talk(context)) Nav.go(Screen.Missing(id))
        else -> if (!Apps.launch(context, id)) Nav.go(Screen.Missing(id))
    }
}

@Composable
private fun HomeTiles(modifier: Modifier) {
    val context = LocalContext.current
    val ids = Prefs.tiles + "@all"
    val columns = if (ids.size > 8) 5 else 4
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ids.chunked(columns).forEach { row ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEach { id ->
                    val m = Modifier.weight(1f).fillMaxHeight()
                    if (id == "@all") Tile("Alle Apps", 0, m, { TileIcon(R.drawable.ic_apps, Color(0xFF55607A)) }) {
                        Nav.go(Screen.AllApps)
                    } else Tile(
                        Apps.label(context, id), Notices.visible.count { it.pkg == id }, m, { TilePicture(id) },
                    ) { openTile(context, id) }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Tile(label: String, badge: Int, modifier: Modifier, picture: @Composable () -> Unit, onClick: () -> Unit) {
    Card(modifier, if (badge > 0) Red else null, onClick) {
        Column(
            Modifier.fillMaxSize().padding(8.dp), Arrangement.SpaceEvenly, Alignment.CenterHorizontally,
        ) {
            picture()
            TileLabel(label)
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

/** Up to two lines, as large as possible without ever breaking a word in the middle. */
@Composable
private fun TileLabel(label: String) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints {
        val size = (25 downTo 13).firstOrNull { sp ->
            val style = TextStyle(fontSize = sp.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.sp)
            label.split(" ").all { measurer.measure(it, style, softWrap = false).size.width <= constraints.maxWidth - 4 } &&
                measurer.measure(label, style, constraints = Constraints(maxWidth = constraints.maxWidth - 4)).lineCount <= 2
        } ?: 13
        Text(
            label, fontSize = size.sp, lineHeight = (size * 1.2f).sp, letterSpacing = 0.sp, maxLines = 2,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TileIcon(icon: Int, color: Color) {
    Box(Modifier.size(88.dp).glass(24.dp, color), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(60.dp), tint = Color.White)
    }
}

@Composable
fun TilePicture(id: String) {
    val context = LocalContext.current
    Device.visits // look again after returning, e.g. from installing the app
    when (id) {
        Tiles.PEOPLE -> TileIcon(R.drawable.ic_people, Color(0xFFC2491D))
        Tiles.PHOTOS -> TileIcon(R.drawable.ic_photo, Color(0xFF7A45C0))
        Tiles.TV -> TileIcon(R.drawable.ic_tv, Color(0xFFB3261E))
        Tiles.CAMERA -> TileIcon(R.drawable.ic_camera, Color(0xFF44536A))
        Tiles.WEATHER -> {
            val f = Weather.forecast
            Column(Modifier.height(88.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Text(if (f == null) "🌤️" else Weather.symbol(f.code, f.isDay), fontSize = if (f == null) 56.sp else 40.sp, lineHeight = 48.sp)
                if (f != null) Text("${f.temp} °C", fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
            }
        }
        else -> {
            val icon = Apps.icon(context, id)
            // The app's own official logo; a neutral stand-in only until it is installed.
            if (icon != null) Image(icon, null, Modifier.size(88.dp))
            else if (id == Tiles.WHATSAPP) TileIcon(R.drawable.ic_chat, Green)
            else if (id == Tiles.CHATGPT) TileIcon(R.drawable.ic_chat, Color(0xFF44536A))
            else Box(Modifier.size(88.dp).glass(24.dp, Blue), contentAlignment = Alignment.Center) {
                Text(Apps.label(context, id).take(3), color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold)
            }
        }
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
                list.drop(start).take(count).forEach { n -> MessageCard(n) { Nav.go(Screen.Message(n)) } }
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
    Card(Modifier.fillMaxWidth().height(116.dp), if (n.isCall) Green else null, onClick) {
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title("Alle Apps", Modifier.weight(1f))
            // A plain tap does nothing, so it cannot be opened by accident.
            Text(
                "Für Helfer: Einstellungen\n(2 Sekunden gedrückt halten)",
                Modifier.padding(bottom = 10.dp).glass(16.dp, raised = false).pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        if (withTimeoutOrNull(2000) { tryAwaitRelease() } == null) Nav.go(Screen.Settings)
                    })
                }.padding(horizontal = 16.dp, vertical = 8.dp),
                color = Soft, fontSize = 16.sp, lineHeight = 20.sp, textAlign = TextAlign.Center,
            )
        }
        PagedGrid(apps, 6, 3) { app, m ->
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
        BigButton("Im Play Store zeigen", Modifier.width(420.dp)) { Apps.store(context, id) }
    }
}
