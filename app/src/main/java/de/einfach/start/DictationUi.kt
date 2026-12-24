package de.einfach.start

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect

/** Speaking on one of our pages: [toggle] is the one button for it, "Sprechen" and then "Fertig". */
class Speaking(private val start: () -> Unit, private val owner: Any) {
    val state get() = if (Dictation.of(owner)) Dictation.state else Dictation.State.Off
    val busy get() = state != Dictation.State.Off
    val problem get() = if (Dictation.troubled(owner)) Dictation.problem else null
    val canRetry get() = problem != null && Dictation.canRetry
    fun toggle() = if (state == Dictation.State.Off) start() else Dictation.finish()
}

/** Leaving the page or the app ends it without sending anything. [awake]: the screen stays on for other reasons too. */
@Composable
fun rememberSpeaking(awake: Boolean = false, onText: (String) -> Unit): Speaking {
    val context = LocalContext.current
    val view = LocalView.current
    val text by rememberUpdatedState(onText)
    val owner = remember { Any() }
    val speaking = remember { Speaking({ Dictation.start(context, owner) { text(it) } }, owner) }
    LifecycleStartEffect(Unit) { onStopOrDispose { Dictation.cancel(owner) } }
    // She may think for longer than the screen stays on.
    val busy = speaking.busy || awake
    DisposableEffect(busy) {
        view.keepScreenOn = busy
        onDispose { view.keepScreenOn = false }
    }
    return speaking
}

/** The same place and size for "Sprechen" and "Fertig", so that the finger need not look for it. */
@Composable
fun SpeakingButton(s: Speaking, modifier: Modifier, word: String = "Sprechen", strong: Boolean = true, above: Boolean = false) = when (s.state) {
    Dictation.State.Off -> BigButton(word, modifier, R.drawable.ic_mic, if (strong) Green else Blue, size = 34, above = above, onClick = s::toggle)
    Dictation.State.Listening -> BigButton("Fertig", modifier, R.drawable.ic_done, Green, size = 34, above = above, onClick = s::toggle)
    Dictation.State.Working -> Box(modifier, Alignment.Center) { Circle(56.dp) }
}

/** What is going on, above the button; nothing while nothing is. */
@Composable
fun SpeakingSign(s: Speaking, modifier: Modifier = Modifier) {
    when {
        s.state == Dictation.State.Listening -> Column(modifier, Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
            Title("Ich höre zu")
            Loudness()
        }
        s.state == Dictation.State.Working -> Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) { Title("Einen Moment bitte") }
        s.problem != null -> Column(modifier, Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
            Info(s.problem.orEmpty())
            if (s.canRetry) BigButton("Noch einmal versuchen", Modifier.heightIn(min = 84.dp), color = Blue, size = 28) { Dictation.retry() }
        }
    }
}

/** Nine bars that rise with her voice. */
@Composable
private fun Loudness() = Row(Modifier.height(120.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    val shape = listOf(0.35f, 0.55f, 0.75f, 0.9f, 1f, 0.9f, 0.75f, 0.55f, 0.35f)
    shape.forEach { h ->
        Box(Modifier.width(16.dp).height((16 + 104 * h * Dictation.level).dp).clip(RoundedCornerShape(8.dp)).background(if (Dictation.level > 0.03f) Green else Color(0xFF8A909C)))
    }
}
