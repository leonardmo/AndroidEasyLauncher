package de.einfach.start

import android.app.KeyguardManager
import android.content.Context
import android.provider.CallLog
import android.content.Intent
import android.media.RingtoneManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** A ringing call, either an ordinary one ([Phone]) or announced by WhatsApp, whose own buttons are used. */
data class Ringing(
    val key: String, val name: String, val app: String, val photo: ImageBitmap?,
    val answer: ((Context) -> Boolean)?, val decline: ((Context) -> Boolean)?, val practice: Boolean = false,
) {
    val whatsApp get() = "|${Tiles.WHATSAPP}|" in key
}

object Calls {
    private val main = Handler(Looper.getMainLooper())
    var ringing by mutableStateOf<Ringing?>(null); private set
    var screenShown = false
    var inFront = false
    var alarmInFront = false

    /** One of our own full-screen pages is showing, so neither bar nor Start button may cover it. */
    val fullScreen get() = inFront || alarmInFront
    /** A call whose sound and page are our own: it can move between hearing aid and loudspeaker without Bluetooth going off. */
    val ours get() = Landline.inCall || Video.inCall
    val answered get() = Landline.talk?.since != null || Video.talk?.since != null
    val phoneRinging get() = ringing?.key == "phone"

    /** An ordinary call: rings, or (null) is answered or over. It wins over anything a notification says. */
    fun phone(context: Context, now: Ringing?) {
        if (now != null) announce(context, now) else if (phoneRinging) ringing = null
    }

    /** Called with every notification change: shows, updates or closes the call screen. */
    fun update(context: Context, now: Ringing?) {
        if (phoneRinging) return
        if (now != null) announce(context, now) else if (ringing?.practice != true) ringing = null
    }

    private fun announce(context: Context, now: Ringing) {
        val before = ringing
        ringing = now
        if (before?.key == now.key) return
        Video.makeWay()
        if (now.whatsApp) WhatsAppCalls.add(context, now.name, CallLog.Calls.MISSED_TYPE)
        AlarmService.pauseForCall()
        show(context)
        // With the screen locked, the phone app opens its own page too; ours has to end up in front.
        listOf(1200L, 2500L, 4500L).forEach { wait ->
            main.postDelayed({ if (ringing?.key == now.key && !inFront) show(context) }, wait)
        }
    }

    fun practice(context: Context, seconds: Int) {
        val app = context.applicationContext
        main.postDelayed({
            ringing = Ringing("practice", "Probeanruf", "Übung", null, null, null, practice = true)
            show(app)
        }, seconds * 1000L)
    }

    fun clear() { ringing = null }

    fun show(context: Context) {
        Apps.start(context, Intent(context, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION))
    }
}

class CallActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        lightEdges()
        window.isNavigationBarContrastEnforced = false
        window.insetsController?.apply {
            systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsets.Type.navigationBars())
        }
        setContent {
            Look {
                BackHandler { } // Only the two buttons end this screen, never a stray touch.
                val call = Calls.ringing
                val talk = Landline.talk
                val video = Video.talk
                if (call != null) CallScreen(call, ::answer, ::decline)
                else if (talk != null) TalkScreen(talk)
                else if (video != null) VideoScreen(video)
                else LaunchedEffect(Unit) { finish() }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        Calls.screenShown = true
    }

    override fun onStop() {
        super.onStop()
        Calls.screenShown = false
    }

    override fun onResume() {
        super.onResume()
        Calls.inFront = true
        BarService.instance?.update() ?: HomeButton.refresh(this)
    }

    override fun onPause() {
        super.onPause()
        Calls.inFront = false
        BarService.instance?.update() ?: HomeButton.refresh(this)
    }

    private fun answer(call: Ringing): Boolean {
        if (call.practice) return true
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val sent = call.answer?.invoke(this) == true
        if (sent && call.whatsApp) WhatsAppCalls.rang(this, CallLog.Calls.INCOMING_TYPE)
        // Without a PIN this just opens the lock screen, so the call picture is visible.
        if (sent && locked) getSystemService(KeyguardManager::class.java).requestDismissKeyguard(this, null)
        return sent
    }

    private fun decline(call: Ringing): Boolean {
        val sent = call.practice || call.decline?.invoke(this) == true
        if (sent && call.whatsApp) WhatsAppCalls.rang(this, CallLog.Calls.REJECTED_TYPE)
        return sent
    }
}

private const val CONNECTING = "Wird verbunden"

@Composable
private fun CallScreen(call: Ringing, answer: (Ringing) -> Boolean, decline: (Ringing) -> Boolean) {
    val context = LocalContext.current
    var message by remember(call.key) { mutableStateOf<String?>(null) }
    var pressed by remember(call.key) { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        // Normally the call app reports back at once and closes this screen; never leave her stuck here.
        delay(if (call.practice) 2500 else 4000)
        // Still ringing: it was not declined after all, and without this page she could not answer it either.
        if (Calls.phoneRinging && Phone.rings(context)) { pressed = false; message = null } else Calls.clear()
    }
    if (call.practice) PracticeRingtone(!pressed)
    Column(
        Modifier.fillMaxSize().backdrop().safeDrawingPadding().padding(if (narrow()) 16.dp else 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Android's own small call banner covers the top edge for a moment, so nothing important goes there.
        Spacer(Modifier.weight(if (narrow()) 0.6f else 0.25f))
        CallerFace(call.name, call.photo)
        Spacer(Modifier.height(18.dp))
        FitText(call.name, if (narrow()) 48 else 76, lines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (message == CONNECTING) Circle(32.dp)
            Text(message ?: if (call.app == "Telefon") "ruft an" else call.app, color = Soft, fontSize = 28.sp, lineHeight = 36.sp, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth().weight(0.75f), Arrangement.spacedBy(if (narrow()) 18.dp else 48.dp)) {
            CallButton("Ablehnen", Red, call.practice || call.decline != null, pressed, Modifier.weight(1f)) {
                pressed = true
                message = if (decline(call)) "Anruf abgelehnt" else "Das hat nicht geklappt."
            }
            CallButton("Annehmen", Green, call.practice || call.answer != null, pressed, Modifier.weight(1f)) {
                pressed = true
                message = if (answer(call)) CONNECTING else "Bitte oben auf dem Bildschirm annehmen."
            }
        }
    }
}

/** Small, because most people have no picture; the name says who it is. */
@Composable
fun CallerFace(name: String, photo: ImageBitmap?) {
    val size = if (narrow()) 110.dp else 140.dp
    Box(Modifier.size(size).clip(CircleShape).background(personColor(name)), contentAlignment = Alignment.Center) {
        if (photo != null) Image(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(name.take(1).uppercase(), color = Color.White, fontSize = 56.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun CallButton(text: String, color: Color, possible: Boolean, pressed: Boolean, modifier: Modifier, onClick: () -> Unit) {
    if (!possible) return
    PanelButton(onClick, modifier.fillMaxSize(), radius = 48.dp, fill = color, ink = Color.White, enabled = !pressed) {
        val icon = @Composable {
            Icon(
                painterResource(if (color == Red) R.drawable.ic_hangup else R.drawable.ic_call), null,
                Modifier.height(if (narrow()) 84.dp else 72.dp).aspectRatio(1f),
            )
        }
        if (narrow()) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            icon()
            FitText(text, 25, modifier = Modifier.padding(horizontal = 12.dp))
        } else Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
            icon()
            FitText(text, 44)
        }
    }
}

@Composable
private fun PracticeRingtone(on: Boolean) {
    val context = LocalContext.current
    DisposableEffect(on) {
        val tone = if (on) runCatching {
            RingtoneManager.getRingtone(context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
        }.getOrNull() else null
        tone?.play()
        onDispose { tone?.stop() }
    }
}
