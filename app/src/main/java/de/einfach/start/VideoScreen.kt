package de.einfach.start

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.track.VideoTrack
import livekit.org.webrtc.RendererCommon

/** A video call of our own, from calling to hanging up; or, in words, why there is none. */
@Composable
fun VideoScreen(talk: VideoTalk) {
    val window = LocalActivity.current?.window
    LaunchedEffect(talk.problem != null) {
        val stay = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (talk.problem != null) window?.clearFlags(stay) else window?.addFlags(stay)
    }
    val call = Video.call
    val end = @Composable { m: Modifier -> BigButton("Auflegen", m, R.drawable.ic_hangup, Red, size = if (narrow()) 40 else 30) { Video.hangUp() } }
    // Not the keyboard: it may still be open from WhatsApp, where the link was sent.
    Box(Modifier.fillMaxSize().backdrop().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))) {
        Column(Modifier.fillMaxSize()) {
            if (talk.since == null || call == null) Waiting(talk, Modifier.weight(1f).fillMaxWidth())
            else if (narrow()) {
                Box(Modifier.weight(1f).fillMaxWidth().padding(8.dp)) {
                    Others(talk, call, Modifier.fillMaxSize())
                    call.own?.let { Picture(call, it, true, Modifier.align(Alignment.TopEnd).padding(8.dp).width(110.dp).aspectRatio(0.75f)) }
                }
                end(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 96.dp))
            } else Row(Modifier.weight(1f).fillMaxWidth().padding(12.dp), Arrangement.spacedBy(12.dp)) {
                Others(talk, call, Modifier.weight(1f).fillMaxHeight())
                Column(Modifier.width(230.dp).fillMaxHeight()) {
                    call.own?.let { Picture(call, it, true, Modifier.fillMaxWidth().aspectRatio(4 / 3f)) }
                    Spacer(Modifier.weight(1f))
                    end(Modifier.fillMaxWidth().height(150.dp))
                }
            }
            if (talk.problem == null) BottomBar(Config.now.bar.filter { barGroup(it) != 0 }) { true }
        }
        VolumeLevel(Modifier.align(Alignment.TopCenter).padding(16.dp).widthIn(max = 560.dp).fillMaxWidth())
    }
}

/** Nobody is there yet, or not any more. */
@Composable
private fun Waiting(talk: VideoTalk, modifier: Modifier) {
    val context = LocalContext.current
    Column(modifier.padding(if (narrow()) 16.dp else 24.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f), Arrangement.Center, Alignment.CenterHorizontally) { CallerFace(talk.name, talk.photo) }
        FitText(talk.name, if (narrow()) 48 else 76, lines = 2)
        if (!talk.room) FitText("Videoanruf", 24, FontWeight.Normal, color = Soft)
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (talk.problem == null) Circle(34.dp)
            Text(talk.problem ?: talk.text, color = if (talk.problem != null) Ink else Soft, fontSize = 30.sp, lineHeight = 38.sp, textAlign = TextAlign.Center)
        }
        Row(Modifier.widthIn(max = 1000.dp).fillMaxWidth(), Arrangement.spacedBy(if (narrow()) 14.dp else 28.dp)) {
            val m = Modifier.weight(1f).heightIn(min = 116.dp)
            if (talk.invited != null) BigButton("Mit WhatsApp", m, R.drawable.ic_video, if (talk.problem != null) Green else Blue, size = 34) { Video.overWhatsApp(context) }
            if (talk.untold && talk.problem == null) BigButton("Nochmal", m, R.drawable.ic_send, size = 34) { Video.tellAgain() }
            if (talk.problem != null) BigButton("Fertig", m, color = if (talk.invited == null) Green else Blue, size = 40) { Video.read() }
            else BigButton("Auflegen", m, R.drawable.ic_hangup, Red, size = 40) { Video.hangUp() }
        }
    }
}

@Composable
private fun Others(talk: VideoTalk, call: VideoCall, modifier: Modifier) = Box(modifier.clip(RoundedCornerShape(28.dp)).background(Color.Black), Alignment.Center) {
    val all = call.others
    val columns = if (all.size < 2) 1 else if (narrow()) (if (all.size < 4) 1 else 2) else if (all.size < 5) 2 else 3
    if (all.isEmpty()) CallerFace(talk.name, talk.photo)
    else Column(Modifier.fillMaxSize(), Arrangement.spacedBy(6.dp)) {
        all.chunked(columns).forEach { row ->
            Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                row.forEach { one ->
                    Box(Modifier.weight(1f).fillMaxHeight(), Alignment.Center) {
                        if (one.picture != null) Picture(call, one.picture, false, Modifier.fillMaxSize()) else CallerFace(talk.name, talk.photo)
                    }
                }
            }
        }
    }
    if (call.interrupted) Row(
        Modifier.align(Alignment.BottomCenter).padding(20.dp).clip(RoundedCornerShape(28.dp)).background(Paper).padding(horizontal = 24.dp, vertical = 14.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) { Circle(30.dp); Text("Einen Moment", color = Ink, fontSize = 26.sp, lineHeight = 32.sp) }
}

@Composable
private fun Picture(call: VideoCall, track: VideoTrack, own: Boolean, modifier: Modifier) = key(track) {
    AndroidView({ context ->
        TextureViewRenderer(context).also {
            call.show(track, it)
            it.setMirror(own) // as in a mirror, or she would move the wrong way
            it.setScalingType(if (own) RendererCommon.ScalingType.SCALE_ASPECT_FILL else RendererCommon.ScalingType.SCALE_ASPECT_FIT)
        }
    }, if (own) modifier.clip(RoundedCornerShape(20.dp)) else modifier, onRelease = { runCatching { track.removeRenderer(it) }; runCatching { it.release() } })
}
