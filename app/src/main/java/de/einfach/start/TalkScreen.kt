package de.einfach.start

import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** A call over the landline, from dialling to hanging up; or, in words, why there is none. */
@Composable
fun TalkScreen(talk: Talk) {
    var keys by remember { mutableStateOf(false) }
    val seconds by produceState(0L, talk.since) {
        while (talk.since != null) {
            value = (SystemClock.elapsedRealtime() - talk.since) / 1000
            delay(500)
        }
    }
    // It waits for her, but the screen may go dark meanwhile.
    val window = LocalActivity.current?.window
    LaunchedEffect(talk.problem != null) {
        val stay = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (talk.problem != null) window?.clearFlags(stay) else window?.addFlags(stay)
    }
    val pad = keys && talk.since != null
    Box(Modifier.fillMaxSize().backdrop().safeDrawingPadding()) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(if (narrow()) 16.dp else 24.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally,
            ) {
                if (pad) Keys(Modifier.weight(1f)) else Column(Modifier.weight(1f), Arrangement.Center, Alignment.CenterHorizontally) {
                    CallerFace(talk.name, talk.photo)
                }
                FitText(talk.name, if (pad) 38 else if (narrow()) 48 else 76, lines = if (pad) 1 else 2)
                FitText("Festnetz", 24, FontWeight.Normal, color = Soft)
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (talk.problem == null && talk.since == null) Circle(34.dp)
                    Text(
                    talk.problem ?: if (talk.since != null) "%d:%02d".format(seconds / 60, seconds % 60) else talk.text,
                    color = if (talk.problem != null) Ink else Soft, fontSize = 30.sp, lineHeight = 38.sp, textAlign = TextAlign.Center,
                    )
                }
                Row(Modifier.widthIn(max = 1000.dp).fillMaxWidth(), Arrangement.spacedBy(if (narrow()) 14.dp else 28.dp)) {
                    val m = Modifier.weight(1f).heightIn(min = 116.dp)
                    if (talk.problem != null) BigButton("Fertig", m, color = Green, size = 40) { Landline.read() }
                    else {
                        // For "press 1 for …". Always there, so that nothing jumps when somebody answers.
                        BigButton(if (pad) "Bild" else "Tasten", m, if (pad) R.drawable.ic_people else R.drawable.ic_dial, enabled = talk.since != null, size = 34) { keys = !keys }
                        BigButton("Auflegen", m, R.drawable.ic_hangup, Red, size = 40) { Landline.hangUp() }
                    }
                }
            }
            if (talk.problem == null) BottomBar(Config.now.bar.filter { barGroup(it) != 0 }) { true }
        }
        VolumeLevel(Modifier.align(Alignment.TopCenter).padding(16.dp).widthIn(max = 560.dp).fillMaxWidth())
    }
}

@Composable
private fun Keys(modifier: Modifier) = Column(modifier.widthIn(max = 700.dp), Arrangement.spacedBy(8.dp)) {
    listOf("123", "456", "789", "*0#").forEach { row ->
        Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
            row.forEach { key -> Card(Modifier.weight(1f).fillMaxHeight(), onClick = { Landline.press(key) }) { FitText("$key", 40) } }
        }
    }
}
