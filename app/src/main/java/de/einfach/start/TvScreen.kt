package de.einfach.start

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.SurfaceView
import androidx.compose.foundation.background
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.format.DateTimeFormatter
import java.util.Locale

val TvColor = Color(0xFF6750A4)

// ---------- What is there to see ----------

/** Live channels on top with the printed programme, below them her series: one tap shows the latest episodes. */
@Composable
fun TvScreen() {
    val channels = Config.now.channels
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp)) {
        val live = @Composable { m: Modifier ->
            channels.forEachIndexed { i, c -> BigButton(c.name, m, if (narrow()) null else R.drawable.ic_tv, Green, note = "jetzt live", size = 28) { Nav.go(Screen.Live(i)) } }
        }
        val programme = @Composable { m: Modifier -> BigButton("Programm", m, R.drawable.ic_programme, TvColor, size = 28) { Nav.go(Screen.Programme()) } }
        if (narrow()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { live(Modifier.weight(1f)) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                programme(Modifier.weight(1f))
                SearchButton(Where.Films, Modifier.weight(1f))
            }
        } else if (channels.size > 3 || LocalConfiguration.current.screenWidthDp < 1000) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { live(Modifier.weight(1f)) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                programme(Modifier.weight(1f))
                SearchButton(Where.Films, Modifier.weight(1f))
            }
        } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            live(Modifier.weight(1f).height(100.dp))
            programme(Modifier.weight(1f).height(100.dp))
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
            films == null -> Waiting("Wird geladen")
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
    onPlayer: (ExoPlayer?) -> Unit, startAt: () -> Int = { 0 }, more: @Composable () -> Unit = {},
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
        if (state == TvState.Loading) {
            Diary.note("Fernsehen", "$name LÄDT NICHT")
            state = TvState.Failed
        }
    }
    Box(modifier.background(Color.Black), Alignment.Center) {
        if (visible && state != TvState.Failed) key(url, attempt) {
            var shape by remember { mutableFloatStateOf(16f / 9f) }
            AndroidView(
                factory = { c: Context ->
                    SurfaceView(c).apply {
                        keepScreenOn = true
                        val player = ExoPlayer.Builder(c)
                            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true).build()
                        tag = player
                        player.setVideoSurfaceView(this)
                        player.addListener(object : androidx.media3.common.Player.Listener {
                            override fun onPlaybackStateChanged(now: Int) {
                                if (now == androidx.media3.common.Player.STATE_READY && state == TvState.Loading) { state = TvState.Running; onPlayer(player) }
                                if (now == androidx.media3.common.Player.STATE_ENDED) onEnd()
                            }
                            override fun onVideoSizeChanged(v: VideoSize) { if (v.width > 0 && v.height > 0) shape = v.width * v.pixelWidthHeightRatio / v.height }
                            override fun onPlayerError(e: PlaybackException) {
                                // Live television goes on without us; we only have to catch up.
                                if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) { player.seekToDefaultPosition(); player.prepare(); return }
                                Diary.note("Fernsehen", "$name GEHT NICHT, ${e.errorCodeName}")
                                state = TvState.Failed
                            }
                        })
                        player.setMediaItem(MediaItem.fromUri(url), startAt().toLong().takeIf { it > 0 } ?: C.TIME_UNSET)
                        player.playWhenReady = true
                        player.prepare()
                    }
                },
                onRelease = { onPlayer(null); (it.tag as ExoPlayer).release() },
                modifier = Modifier.aspectRatio(shape),
            )
        }
        when (state) {
            TvState.Running -> Unit
            TvState.Loading -> Waiting("$name wird geladen", ink = Color.White)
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
 * The picture fills the screen, and its bar is always there: sound on the left, "Zurück" on the right as everywhere,
 * the buttons for this film or channel ([media]) in between. Where the room is beside the picture (phones), it stands there.
 */
@Composable
private fun Watching(media: List<@Composable (Modifier) -> Unit>, line: (@Composable () -> Unit)? = null, player: @Composable (Modifier) -> Unit) {
    val beside = LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp * 1.9f } // not exact, as it may leave out system bars
    val sound = Config.now.bar.filter { barGroup(it) == 1 }
    val volume = listOf("quieter", "louder")
    Row(Modifier.fillMaxSize(), Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f).fillMaxWidth(), Alignment.TopCenter) {
                player(Modifier.fillMaxSize())
                VolumeLevel(Modifier.padding(12.dp).widthIn(max = 560.dp).fillMaxWidth()) // never over the buttons
            }
            line?.invoke()
            if (!beside) Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                if (sound.isNotEmpty()) BarGroup(sound, Modifier.weight(2.5f))
                BarGroup(volume, Modifier.weight(1.3f))
                Row(Modifier.weight(3f), Arrangement.spacedBy(10.dp)) { media.forEach { it(Modifier.weight(1f)) } }
                BarGroup(listOf("back"), Modifier.weight(1.2f))
            }
        }
        if (beside) Column(Modifier.width(172.dp).fillMaxHeight(), Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
            media.chunked(2).forEach { two -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { two.forEach { it(Modifier.weight(1f)) } } }
            BarGroup(volume, Modifier.fillMaxWidth())
            BarGroup(listOf("back"), Modifier.fillMaxWidth())
        }
    }
}

/** One button of an old video recorder. */
@Composable
private fun Media(text: String, icon: Int, modifier: Modifier, color: Color = Blue, enabled: Boolean = true, onClick: () -> Unit) =
    BigButton(text, modifier.heightIn(max = 76.dp), icon, color, enabled, size = 20, above = true, onClick = onClick)

/** Live television inside the launcher, so that hearing aid and volume stay in reach. */
@Composable
fun LiveScreen(selected: Int) {
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    // The broadcasters' own public streams (free, viewable in Germany); if one moves, change it in the config.
    val channels = Config.now.channels
    val channel = channels.getOrNull(selected) ?: return Info("Keine Sender eingetragen.")
    Watching(channels.mapIndexed { i, c -> { m -> Media(c.name, R.drawable.ic_tv, m, if (i == selected) Green else Blue) { Nav.replace(Screen.Live(i)) } } }) { m ->
        Player(channel.name, channel.stream, attempt, m, { attempt++ }, { attempt++ }, {}) {
            BigButton("In der App ansehen", Modifier.widthIn(max = 420.dp).fillMaxWidth()) {
                val link = Intent(Intent.ACTION_VIEW, Uri.parse(channel.page)).setPackage(channel.app)
                if (!Apps.start(context, link)) Nav.go(Screen.Missing(channel.app))
            }
        }
    }
}

/** One film with the buttons of an old video recorder. It goes on where she stopped last time. */
@Composable
fun FilmScreen(f: Film) {
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    var playing by remember { mutableStateOf(true) }
    var at by remember { mutableIntStateOf(0) }
    var length by remember { mutableIntStateOf(0) }
    LaunchedEffect(player) {
        val v = player ?: return@LaunchedEffect
        playing = true
        length = v.duration.coerceAtLeast(0).toInt()
        while (true) {
            delay(500)
            at = v.currentPosition.toInt()
            playing = v.playWhenReady
            Mediathek.remember(context, f, at, length)
        }
    }
    fun jump(seconds: Int) {
        val v = player ?: return
        at = (at + seconds * 1000).coerceIn(0, (length - 1000).coerceAtLeast(0))
        v.seekTo(at.toLong())
    }
    val ready = player != null
    Watching(
        listOf(
            { m -> Media("Rückwärts", R.drawable.ic_rewind, m, enabled = ready) { jump(-30) } },
            { m ->
                Media(if (playing) "Pause" else "Weiter", if (playing) R.drawable.ic_pause else R.drawable.ic_play, m, Green, ready) {
                    player?.let { if (it.playWhenReady) it.pause() else it.play() }
                    playing = player?.playWhenReady == true
                }
            },
            { m -> Media("Vorwärts", R.drawable.ic_forward, m, enabled = ready) { jump(30) } },
        ),
        line = {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(10.dp).panel(5.dp, Color(0xFF4A4D57))) {
                    Box(Modifier.fillMaxWidth(if (length > 0) at.toFloat() / length else 0f).fillMaxHeight().background(Color(0xFFD0BCFF)))
                }
                Text(if (length > 0) "noch ${(length - at) / 60_000 + 1} Min." else "", color = Color.White, fontSize = 18.sp)
            }
        },
    ) { m ->
        Player(f.title, f.url, attempt, m, { attempt++ }, { Nav.back() }, { player = it }, startAt = { Mediathek.position(context, f) })
    }
}
