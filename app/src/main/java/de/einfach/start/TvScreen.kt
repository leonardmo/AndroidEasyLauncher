package de.einfach.start

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TvColor = Color(0xFF6750A4)

// ---------- What is there to see ----------

/** Live channels on top, below them her programmes: one tap shows the latest episodes. */
@Composable
fun TvScreen() {
    val channels = Config.now.channels
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp)) {
        val live = @Composable { m: Modifier ->
            channels.forEachIndexed { i, c -> BigButton(c.name, m, if (narrow()) null else R.drawable.ic_tv, Green, note = "jetzt live", size = 28) { Nav.go(Screen.Live(i)) } }
        }
        if (narrow()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { live(Modifier.weight(1f)) }
            SearchButton(Where.Films, Modifier.fillMaxWidth())
        } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            live(Modifier.weight(1f).height(100.dp))
            SearchButton(Where.Films, Modifier.weight(1f).height(100.dp))
        }
        PagedGrid(Config.now.shows, 4, 3, 2, 3) { show, m ->
            PanelButton({ Nav.go(Screen.Films(show)) }, m, fill = pale(TvColor), ink = Ink) { Box(Modifier.padding(10.dp)) { TileLabel(show.name, if (narrow()) 22 else 28, 2, TextAlign.Center) } }
        }
    }
}

/** The latest episodes of one programme, or straight into the newest one where only that counts (the news). */
@Composable
fun FilmsScreen(show: Show) {
    var attempt by remember { mutableIntStateOf(0) }
    val films by produceState<Result<List<Film>>?>(null, show, attempt) {
        value = null
        value = withContext(Dispatchers.IO) { runCatching { checkNotNull(Mediathek.episodes(show.search)) } }
    }
    val list = films?.getOrNull()
    if (show.newest && !list.isNullOrEmpty()) {
        // The exact programme first: "tagesschau" must not become "tagesschau vor 20 Jahren".
        val latest = list.firstOrNull { it.show.equals(show.search, ignoreCase = true) } ?: list.first()
        LaunchedEffect(latest) { Nav.replace(Screen.OneFilm(latest)) }
        return
    }
    Column {
        Title(show.name)
        when {
            films == null -> Info("Wird geladen …")
            list == null -> FilmsFailed { attempt++ }
            list.isEmpty() -> Info("Zurzeit gibt es keine Folgen.")
            else -> PagedGrid(list, 4, 2, 1, 4) { f, m -> FilmCard(f, m, withShow = false) }
        }
    }
}

/** Tells apart whether the internet is missing or only the list of films. */
@Composable
fun FilmsFailed(onRetry: () -> Unit) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
    Info(if (Device.online) "Die Filme sind gerade nicht erreichbar. Bitte versuchen Sie es später noch einmal." else "Kein Internet. Ohne Internet gibt es keine Filme.")
    BigButton("Noch einmal versuchen", Modifier.widthIn(max = 420.dp).fillMaxWidth(), color = Green, onClick = onRetry)
}

/** Title, then programme, day and length. Everywhere the same, in lists and in the search. */
@Composable
fun FilmCard(f: Film, modifier: Modifier, withShow: Boolean = true) {
    val context = LocalContext.current
    val begun = remember(f, Device.visits) { Mediathek.position(context, f) > 0 }
    PanelButton({ Nav.go(Screen.OneFilm(f)) }, modifier, fill = pale(TvColor), ink = Ink) {
        Column(Modifier.fillMaxSize().padding(12.dp), Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            FitText(f.title, 24, lines = if (!narrow()) 3 else if (withShow) 1 else 2)
            val show = f.show.takeIf { withShow && !f.title.contains(it, ignoreCase = true) }
            // Low cards on the phone have room for one line only.
            if (show != null && narrow()) FitText("$show, ${f.day.format(dayFormat)}", 18, FontWeight.Normal)
            else {
                if (show != null) FitText(show, 19, FontWeight.Normal)
                FitText("${f.day.format(dayFormat)}, ${f.minutes} Min.", 19, FontWeight.Normal)
            }
            if (begun) FitText("▶ weiter", 19, color = deep(Green))
        }
    }
}

private val dayFormat = DateTimeFormatter.ofPattern("d. MMMM", Locale.GERMANY)

// ---------- Watching ----------

private enum class TvState { Loading, Running, Failed }

/** The picture with its messages. Off when she leaves, on again when she returns. */
@Composable
private fun Player(
    name: String, url: String, attempt: Int, modifier: Modifier, onRetry: () -> Unit, onEnd: () -> Unit,
    onView: (VideoView?) -> Unit, startAt: () -> Int = { 0 }, more: @Composable () -> Unit = {},
) {
    var visible by remember { mutableStateOf(true) }
    var state by remember { mutableStateOf(TvState.Loading) }
    LifecycleStartEffect(Unit) {
        visible = true
        onStopOrDispose { visible = false }
    }
    LaunchedEffect(url, attempt, visible) {
        if (AlarmService.playing is Playing.Radio) AlarmService.off()
        state = TvState.Loading
        delay(20_000)
        if (state == TvState.Loading) state = TvState.Failed
    }
    Box(modifier.clip(RoundedCornerShape(if (Nav.full) 0.dp else 24.dp)).background(Color.Black), Alignment.Center) {
        if (visible && state != TvState.Failed) key(url, attempt) {
            AndroidView(
                factory = { c: Context ->
                    VideoView(c).apply {
                        keepScreenOn = true
                        setOnPreparedListener {
                            state = TvState.Running
                            startAt().let { if (it > 0) seekTo(it) }
                            start()
                            onView(this)
                        }
                        setOnErrorListener { _, _, _ -> state = TvState.Failed; true }
                        setOnCompletionListener { onEnd() }
                        setVideoURI(Uri.parse(url))
                    }
                },
                onRelease = { onView(null); it.stopPlayback() },
                modifier = Modifier.aspectRatio(16f / 9f),
            )
        }
        when (state) {
            TvState.Running -> Unit
            TvState.Loading -> Text("$name wird geladen …", Modifier.padding(24.dp), color = Color.White, fontSize = 30.sp, lineHeight = 38.sp, textAlign = TextAlign.Center)
            TvState.Failed -> Column(Modifier.padding(24.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
                Text(
                    if (Device.online) "$name kann gerade nicht gezeigt werden." else "Kein Internet.",
                    color = Color.White, fontSize = 30.sp, lineHeight = 38.sp, textAlign = TextAlign.Center,
                )
                BigButton("Noch einmal versuchen", Modifier.widthIn(max = 420.dp).fillMaxWidth(), color = Green, onClick = onRetry)
                more()
            }
        }
    }
}

/**
 * The picture with its name above and its buttons below. "Vergrößern" leaves only the picture and [large] with the volume;
 * these stand beside or below the picture, wherever it leaves room, and never disappear. [player] keeps its place
 * in both, otherwise the film would start anew.
 */
@Composable
private fun Watching(name: String, large: @Composable (Modifier, Boolean) -> Unit, player: @Composable (Modifier) -> Unit, small: @Composable () -> Unit) {
    val full = Nav.full
    val beside = LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp * 1.9f } // phones; not exact, as it may leave out system bars
    val buttons = @Composable { m: Modifier ->
        BigButton("Verkleinern", m, R.drawable.ic_smaller, size = 22, above = beside) { Nav.full = false }
        large(m, beside)
        BarButton("Leiser", R.drawable.ic_quieter, m, word = false) { Sound.quieter() }
        BarButton("Lauter", R.drawable.ic_louder, m, word = false) { Sound.louder() }
    }
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(if (full) 6.dp else 10.dp)) {
        if (!full) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            FitText(name, if (narrow()) 24 else 28, lines = 2, modifier = Modifier.weight(1f))
            BigButton("Vergrößern", Modifier.weight(if (narrow()) 0.9f else 0.35f), R.drawable.ic_larger, size = 22, above = narrow()) { Nav.full = true }
        }
        Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            player(Modifier.weight(1f).fillMaxHeight().clickable(remember { MutableInteractionSource() }, null) { Nav.full = !Nav.full })
            if (full && beside) Column(Modifier.width(132.dp), Arrangement.spacedBy(8.dp)) { buttons(Modifier.weight(1f).fillMaxWidth()) }
        }
        if (!full) small()
        else if (!beside) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { buttons(Modifier.weight(1f)) }
    }
}

/** Live television inside the launcher, so the bottom bar with hearing aid and volume stays in reach. */
@Composable
fun LiveScreen(selected: Int) {
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    // The broadcasters' own public streams (free, viewable in Germany); if one moves, change it in the config.
    val channels = Config.now.channels
    val channel = channels.getOrNull(selected) ?: return Info("Keine Sender eingetragen.")
    Watching(channel.name, { _, _ -> }, { m ->
        Player(channel.name, channel.stream, attempt, m, { attempt++ }, { attempt++ }, {}) {
            BigButton("In der App ansehen", Modifier.widthIn(max = 420.dp).fillMaxWidth()) {
                val link = Intent(Intent.ACTION_VIEW, Uri.parse(channel.page)).setPackage(channel.app)
                if (!Apps.start(context, link)) Nav.go(Screen.Missing(channel.app))
            }
        }
    }) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            channels.forEachIndexed { i, c -> Choice(c.name, null, R.drawable.ic_tv, i == selected, Modifier.weight(1f)) { Nav.replace(Screen.Live(i)) } }
        }
    }
}

/** One film with the buttons of an old video recorder. It goes on where she stopped last time. */
@Composable
fun FilmScreen(f: Film) {
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    var view by remember { mutableStateOf<VideoView?>(null) }
    var playing by remember { mutableStateOf(true) }
    var at by remember { mutableIntStateOf(0) }
    var length by remember { mutableIntStateOf(0) }
    LaunchedEffect(view) {
        val v = view ?: return@LaunchedEffect
        playing = true
        length = v.duration
        while (true) {
            delay(500)
            // Zero while it is still jumping to the place where she stopped.
            if (v.currentPosition > 0) at = v.currentPosition
            playing = v.isPlaying
            Mediathek.remember(context, f, at, length)
        }
    }
    fun jump(seconds: Int) {
        val v = view ?: return
        at = (at + seconds * 1000).coerceIn(0, (length - 1000).coerceAtLeast(0))
        v.seekTo(at)
    }
    val pause = @Composable { m: Modifier, above: Boolean ->
        BigButton(if (playing) "Pause" else "Weiter", m, if (playing) R.drawable.ic_pause else R.drawable.ic_play, Green, view != null, size = 24, above = above) {
            view?.let { if (it.isPlaying) it.pause() else it.start() }
            playing = view?.isPlaying == true
        }
    }
    Watching(f.title, pause, { m ->
        Player(
            f.title, f.url, attempt, m, { attempt++ }, { Nav.full = false; Nav.back() }, { view = it },
            startAt = { Mediathek.position(context, f) },
        )
    }) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(14.dp).panel(7.dp)) {
                Box(Modifier.fillMaxWidth(if (length > 0) at.toFloat() / length else 0f).fillMaxHeight().background(TvColor))
            }
            Text(if (length > 0) "noch ${(length - at) / 60_000 + 1} Min." else "", color = Ink, fontSize = 20.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val m = Modifier.weight(1f).heightIn(max = 84.dp)
            val ready = view != null
            BigButton("Rückwärts", m, R.drawable.ic_rewind, enabled = ready, size = 22, above = narrow()) { jump(-30) }
            pause(m, narrow())
            BigButton("Vorwärts", m, R.drawable.ic_forward, enabled = ready, size = 22, above = narrow()) { jump(30) }
        }
    }
}
