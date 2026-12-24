package de.einfach.start

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlin.concurrent.thread

/**
 * "Zuhören": the tablet lies near whoever speaks, its microphone is cleaned of noise and played in the hearing aid.
 * Over the music channel, in full quality; the hearing aid's own microphone channel stays unused. The sound itself
 * is in cpp/listen.c. Never played on the loudspeaker: it would hear itself and howl.
 */
@SuppressLint("StaticFieldLeak") // only ever holds the application context
object Listen {
    enum class State { Off, Searching, On }

    private val works by lazy { runCatching { System.loadLibrary("listen") }.isSuccess }
    private val main = Handler(Looper.getMainLooper())
    private lateinit var app: Context
    private var last: Thread? = null
    @Volatile private var current: Thread? = null // null: she wants it off

    var state by mutableStateOf(State.Off); private set
    var problem by mutableStateOf<String?>(null); private set

    /** 0 to 1, for the picture that shows that something is heard. */
    val level get() = if (state == State.On) loudness() else 0f

    fun init(c: Context) {
        app = c.applicationContext
        // A call needs microphone and hearing aid for itself.
        MainScope().launch { snapshotFlow { Phone.inCall }.collect { if (it) stop() } }
    }

    fun start() {
        if (current != null) return
        problem = when {
            !works -> "Das geht auf diesem Gerät nicht."
            !microphoneAllowed(app) -> "Das Mikrofon ist nicht erlaubt. Bitte einen Helfer fragen."
            Phone.inCall -> "Bitte erst auflegen."
            else -> null
        }
        if (problem != null) return
        state = State.Searching
        if (!Sound.connected) Sound.useHearingAid(true)
        app.startForegroundService(Intent(app, ListenService::class.java))
        val before = last
        last = thread(start = false, name = "listen") {
            before?.join() // never two at once, however fast she taps
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            work(Thread.currentThread())
        }
        current = last
        last?.start()
    }

    fun stop(because: String? = null) {
        if (current == null) return
        current = null
        halt()
        main.post {
            state = State.Off
            problem = because
            app.stopService(Intent(app, ListenService::class.java))
        }
    }

    private fun work(me: Thread) {
        val audio = app.getSystemService(AudioManager::class.java)
        var since = SystemClock.elapsedRealtime()
        while (current === me) {
            val channel = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
            if (channel == null) {
                show(State.Searching)
                if (SystemClock.elapsedRealtime() - since > 45_000) return stop("Das Hörgerät wurde nicht gefunden.")
                Thread.sleep(300)
                continue
            }
            val own = audio.getDevices(AudioManager.GET_DEVICES_INPUTS).filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
            show(State.On)
            val begun = SystemClock.elapsedRealtime()
            ready()
            if (current !== me) return
            run((own.firstOrNull { it.address == "bottom" } ?: own.firstOrNull())?.id ?: 0, channel.id)
            // Lost for a moment: it goes on by itself as soon as the hearing aid is back.
            if (SystemClock.elapsedRealtime() - begun > 5000) since = SystemClock.elapsedRealtime()
            if (current === me) Thread.sleep(300)
        }
    }

    private fun show(now: State) { main.post { if (current != null) state = now } }

    private external fun ready()
    private external fun halt()
    private external fun run(microphone: Int, channel: Int): Int
    private external fun loudness(): Float
}

/** Keeps the microphone on behind other apps and with the screen off. */
class ListenService : Service() {
    private var wake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?) = null

    @SuppressLint("WakelockTimeout")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("listen", "Zuhören", NotificationManager.IMPORTANCE_LOW))
        startForeground(
            8, Notification.Builder(this, "listen").setSmallIcon(R.drawable.ic_listen).setContentTitle("Zuhören ist an")
                .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build(),
        )
        if (wake == null) wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "einfach:zuhoeren").apply { acquire() }
        return START_NOT_STICKY
    }

    override fun onDestroy() { wake?.release() }
}
