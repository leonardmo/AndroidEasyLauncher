package de.einfach.start

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import kotlinx.coroutines.delay

private enum class TvState { Loading, Running, Failed }

/** Live television inside the launcher, so the bottom bar with hearing aid and volume stays in reach. */
@Composable
fun TvScreen() {
    val context = LocalContext.current
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var attempt by remember { mutableIntStateOf(0) }
    var visible by remember { mutableStateOf(true) }
    var state by remember { mutableStateOf(TvState.Loading) }
    // The broadcasters' own public streams (free, viewable in Germany); if one moves, change it in the config.
    val channels = Config.now.channels
    val channel = channels.getOrNull(selected) ?: channels.firstOrNull() ?: return Info("Keine Sender eingetragen.")

    // Off when she leaves, fresh and live again when she returns.
    LifecycleStartEffect(Unit) {
        visible = true
        onStopOrDispose { visible = false }
    }
    LaunchedEffect(selected, attempt, visible) {
        state = TvState.Loading
        delay(20_000)
        if (state == TvState.Loading) state = TvState.Failed
    }

    val buttons = @Composable { m: Modifier ->
        channels.forEachIndexed { i, c ->
            BigButton(
                c.name, m, color = if (c == channel) Green else Blue, note = if (c == channel) "✓ läuft" else "einschalten",
            ) {
                selected = i
                attempt++
            }
        }
    }
    val picture = @Composable { m: Modifier ->
        Box(
            m.clip(RoundedCornerShape(24.dp)).background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            if (visible && state != TvState.Failed) key(selected, attempt) {
                AndroidView(
                    factory = { c: Context ->
                        VideoView(c).apply {
                            keepScreenOn = true
                            setOnPreparedListener { state = TvState.Running; start() }
                            setOnErrorListener { _, _, _ -> state = TvState.Failed; true }
                            setOnCompletionListener { attempt++ }
                            setVideoURI(Uri.parse(channel.stream))
                        }
                    },
                    onRelease = { it.stopPlayback() },
                    modifier = Modifier.aspectRatio(16f / 9f),
                )
            }
            when (state) {
                TvState.Running -> Unit
                TvState.Loading -> Text("${channel.name} wird geladen …", color = Color.White, fontSize = 30.sp, lineHeight = 38.sp, textAlign = TextAlign.Center)
                TvState.Failed -> Column(
                    Modifier.padding(24.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally,
                ) {
                    Text(
                        if (Device.online) "${channel.name} kann gerade nicht gezeigt werden." else "Kein Internet.",
                        color = Color.White, fontSize = 30.sp, lineHeight = 38.sp, textAlign = TextAlign.Center,
                    )
                    BigButton("Noch einmal versuchen", Modifier.widthIn(max = 420.dp).fillMaxWidth(), color = Green) { attempt++ }
                    BigButton("In der App ansehen", Modifier.widthIn(max = 420.dp).fillMaxWidth()) {
                        val link = Intent(Intent.ACTION_VIEW, Uri.parse(channel.page)).setPackage(channel.app)
                        if (!Apps.start(context, link)) Nav.go(Screen.Missing(channel.app))
                    }
                }
            }
        }
    }
    if (narrow()) Column(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp)) {
        picture(Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(min = 260.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { buttons(Modifier.weight(1f)) }
    } else Row(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp)) {
        Column(Modifier.width(210.dp), Arrangement.spacedBy(14.dp)) { buttons(Modifier.fillMaxWidth().weight(1f, fill = false)) }
        picture(Modifier.weight(1f).fillMaxSize())
    }
}
