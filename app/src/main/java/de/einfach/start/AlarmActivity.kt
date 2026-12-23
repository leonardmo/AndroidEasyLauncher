package de.einfach.start

import android.app.KeyguardManager
import android.os.Bundle
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalTime

/** The ringing alarm, also over the lock screen. Must work before the first unlock: no Config-only data here. */
class AlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply { screenBrightness = 1f }
        enableEdgeToEdge()
        window.isNavigationBarContrastEnforced = false
        window.insetsController?.apply {
            systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsets.Type.navigationBars())
        }
        setContent {
            MaterialTheme(lightColorScheme(primary = Blue, onSurface = Ink)) {
                BackHandler { } // only the buttons end this
                val ringing = AlarmService.playing as? Playing.Ringing
                if (ringing == null) LaunchedEffect(Unit) { finish() } else Page(ringing)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        front(true)
    }

    override fun onPause() {
        super.onPause()
        front(false)
    }

    private fun front(now: Boolean) {
        Calls.alarmInFront = now
        BarService.instance?.update() ?: HomeButton.refresh(this)
    }

    @Composable
    private fun Page(ringing: Playing.Ringing) {
        var now by remember { mutableStateOf(LocalTime.now()) }
        LaunchedEffect(Unit) { while (true) { delay(1000); now = LocalTime.now() } }
        val station = ringing.alarm.station
        Column(
            Modifier.fillMaxSize().backdrop().safeDrawingPadding().padding(24.dp),
            Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(0.3f))
            FitText("%d:%02d".format(now.hour, now.minute), 110)
            Text(
                when {
                    station == null || ringing.tone -> "Der Wecker klingelt"
                    else -> "Guten Morgen mit ${station.name}".takeIf { now.hour < 11 } ?: "Es läuft ${station.name}"
                },
                color = Ink, fontSize = 28.sp, lineHeight = 36.sp, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.weight(0.3f))
            val m = Modifier.widthIn(max = 700.dp).fillMaxWidth()
            BigButton("Ausschalten", m.weight(1f), R.drawable.ic_alarm, Green, size = 40) { AlarmService.off() }
            BigButton("Noch ${Config.now.snoozeMinutes} Minuten schlafen", m.weight(0.6f), color = Blue, size = 28) { AlarmService.snooze() }
            if (station != null) BigButton("Radio weiterhören", m.weight(0.6f), R.drawable.ic_radio, Blue, size = 28) {
                AlarmService.radio(this@AlarmActivity, station)
                val lock = getSystemService(KeyguardManager::class.java)
                if (lock.isKeyguardLocked) lock.requestDismissKeyguard(this@AlarmActivity, null)
                goHome(this@AlarmActivity)
            }
        }
    }
}
