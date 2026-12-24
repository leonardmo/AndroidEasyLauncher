package de.einfach.start

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Opening it switches it on. It stays on when she leaves; the home screen then has "Zuhören aus". */
@Composable
fun ListenScreen() {
    LaunchedEffect(Unit) { Listen.start() }
    val state = Listen.state
    var level by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(state) {
        while (state == Listen.State.On) {
            level = Listen.level
            delay(80)
        }
        level = 0f
    }
    val ring by animateFloatAsState(level, label = "level")
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
        Title("Zuhören")
        // The ring grows with the voice, so that she sees the tablet hears it.
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            val most = minOf(maxWidth, maxHeight, 420.dp)
            Box(Modifier.size(most * (0.6f + 0.4f * ring)).background(pale(if (state == Listen.State.On) Green else Slate), CircleShape))
            Box(Modifier.size(most * 0.55f).background(if (state == Listen.State.On) Green else Slate, CircleShape), Alignment.Center) {
                if (state == Listen.State.Searching) Circle(most * 0.4f, Color.White)
                Icon(painterResource(R.drawable.ic_listen), null, Modifier.size(most * if (state == Listen.State.Searching) 0.22f else 0.32f), tint = Color.White)
            }
        }
        Info(
            when (state) {
                Listen.State.On -> "Tablet zur Person stellen"
                Listen.State.Searching -> "Hörgerät wird gesucht"
                Listen.State.Off -> Listen.problem ?: "Aus"
            },
        )
        val m = Modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(min = 96.dp)
        if (state == Listen.State.Off) BigButton("An", m, R.drawable.ic_listen, Green, size = 34) { Listen.start() }
        else BigButton("Aus", m, R.drawable.ic_listen, Red, size = 34) { Listen.stop() }
    }
}
