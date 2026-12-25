package de.einfach.start

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat

/** What is sounding right now. */
sealed interface Playing {
    /** [tone] is true while the alarm tone sounds, also as the stand-in for a radio station that failed. [before]: the radio a timer interrupted. */
    data class Ringing(val alarm: Alarm, val tone: Boolean, val before: Station? = null) : Playing
    data class Radio(val station: Station, val failed: Boolean = false, val loading: Boolean = false) : Playing
}

/** Rings the alarm and plays the radio; a foreground service, so Android keeps it alive. */
class AlarmService : Service() {
    companion object {
        private const val CHANNEL = "alarm"
        private const val TEST = "test"
        private const val RADIO = "radio"
        /** "Noch 5 Minuten" when a timer has ended. */
        const val MORE = 5
        private const val GIVE_UP = 30 * 60_000L

        var playing by mutableStateOf<Playing?>(null); private set
        private var instance: AlarmService? = null
        private var next: Any? = null

        fun test(c: Context, alarm: Alarm) = start(c, TEST, alarm)
        fun radio(c: Context, station: Station) = start(c, RADIO, station)
        fun off() { instance?.finish() }

        /** She has heard it. If a timer interrupted the radio, that goes on. */
        fun done() {
            val s = instance ?: return
            (playing as? Playing.Ringing)?.before?.let { radio(s, it) } ?: off()
        }

        /** Silent while she speaks, but it goes on. */
        fun hush(on: Boolean) { if (playing is Playing.Radio) runCatching { instance?.player?.setVolume(if (on) 0f else 1f, if (on) 0f else 1f) } }

        fun snooze() {
            later()
            done()
        }

        private fun later() {
            val a = (playing as? Playing.Ringing)?.alarm ?: return
            Alarms.postpone(a, if (Alarms.isTimer(a)) MORE else Config.now.snoozeMinutes)
        }

        /** Somebody is calling: the call comes first, the alarm tries again later. */
        fun pauseForCall() {
            later()
            off()
        }

        private fun start(c: Context, action: String, what: Any) {
            next = what
            ContextCompat.startForegroundService(c, Intent(c, AlarmService::class.java).setAction(action))
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val vibrator by lazy { getSystemService(VibratorManager::class.java).defaultVibrator }
    private val camera by lazy { getSystemService(CameraManager::class.java) }
    private val awake by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "einfach:wecker")
    }
    private var player: MediaPlayer? = null
    private var tone: AudioTrack? = null
    private var boost: LoudnessEnhancer? = null
    private var volumeBefore: Int? = null
    private var torch: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        instance = this
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Wecker und Radio", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null) // the service makes the noise itself
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        // Must follow every startForegroundService() at once, whatever happens next.
        startForeground(1, notification(if (intent?.action == RADIO) "Radio" else if (Alarms.isTimer(intent?.getIntExtra("id", -1) ?: -1)) "Timer" else "Wecker", intent?.action != RADIO))
        val what = next
        next = null
        when (intent?.action) {
            Alarms.RING -> {
                val alarm = Alarms.take(intent.getIntExtra("id", -1))
                when {
                    alarm == null -> if (playing == null) finish()
                    // Never blast into an ear that is on the phone.
                    audio.mode != AudioManager.MODE_NORMAL || Landline.inCall -> {
                        Alarms.postpone(alarm, 2)
                        if (playing == null) finish()
                    }
                    else -> ring(alarm)
                }
            }
            TEST -> (what as? Alarm)?.let(::ring) ?: finish()
            RADIO -> (what as? Station)?.let(::listen) ?: finish()
            else -> finish()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        silence()
        playing = null
        instance = null
        super.onDestroy()
    }

    private fun finish() {
        silence()
        playing = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // ---------- Alarm ----------

    private fun ring(alarm: Alarm) {
        val radio = (playing as? Playing.Radio)?.station.takeIf { Alarms.isTimer(alarm) }
        silence()
        awake.acquire(GIVE_UP + 60_000)
        playing = Playing.Ringing(alarm, tone = alarm.station == null, before = radio)
        volumeBefore = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        runCatching { audio.setStreamVolume(AudioManager.STREAM_ALARM, if (alarm.loud) max else max * 6 / 10, 0) }
        if (alarm.station == null) startTone() else {
            startRadio(alarm.station, AudioAttributes.USAGE_ALARM, alarm.loud) { startTone() }
            // Pleasant radio can be slept through, so the tone takes over if nobody reacts.
            main.postDelayed({ startTone() }, Config.now.radioMinutes * 60_000L)
        }
        if (alarm.loud) {
            runCatching {
                vibrator.vibrate(
                    VibrationEffect.createWaveform(longArrayOf(0, 700, 500), 0),
                    VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM),
                )
            }
            torch = runCatching {
                camera.cameraIdList.firstOrNull {
                    camera.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                }
            }.getOrNull()
            blink(true)
        }
        main.postDelayed({ finish() }, GIVE_UP)
        // The full-screen notification does this too, but only while the screen is off.
        Apps.start(this, Intent(this, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION))
    }

    /** One flash per second: well below the rates that are risky for photosensitive people. */
    private fun blink(on: Boolean) {
        val id = torch ?: return
        runCatching { camera.setTorchMode(id, on) }
        main.postDelayed({ blink(!on) }, 500)
    }

    private fun startTone() {
        if (tone != null) return
        stopPlayer()
        (playing as? Playing.Ringing)?.let { playing = it.copy(tone = true) }
        val samples = AlarmTone.samples()
        tone = AudioTrack.Builder()
            .setAudioAttributes(attributes(AudioAttributes.USAGE_ALARM))
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(AlarmTone.RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
            )
            .setBufferSizeInBytes(samples.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build().apply {
                write(samples, 0, samples.size)
                setLoopPoints(0, samples.size, -1)
                play()
            }
    }

    // ---------- Radio ----------

    private fun listen(station: Station) {
        silence()
        awake.acquire(4 * 60 * 60_000L)
        playing = Playing.Radio(station, loading = true)
        startRadio(station, AudioAttributes.USAGE_MEDIA, false) {
            stopPlayer()
            playing = Playing.Radio(station, failed = true)
        }
    }

    private fun startRadio(station: Station, usage: Int, loud: Boolean, failed: () -> Unit) {
        val p = MediaPlayer()
        player = p
        fun giveUp(why: String) {
            if (player !== p) return
            Diary.note("Wecker", "${station.name}: $why")
            failed()
        }
        runCatching {
            p.setAudioAttributes(attributes(usage))
            p.setOnPreparedListener {
                it.start()
                (playing as? Playing.Radio)?.let { r -> playing = r.copy(loading = false) }
            }
            p.setOnErrorListener { _, what, extra -> giveUp("error $what/$extra"); true }
            p.setOnCompletionListener { giveUp("stream ended") }
            p.setDataSource(this, Uri.parse(station.stream))
            if (loud) boost = runCatching {
                LoudnessEnhancer(p.audioSessionId).apply { setTargetGain(1500); enabled = true }
            }.getOrNull()
            p.prepareAsync()
        }.onFailure { giveUp(it.toString()) }
        watch(p, -1, 0, ::giveUp)
    }

    /** A dead connection often reports nothing at all, so check that the playback really moves on. */
    private fun watch(p: MediaPlayer, before: Int, stuck: Int, giveUp: (String) -> Unit) {
        main.postDelayed({
            if (player !== p) return@postDelayed
            val at = runCatching { if (p.isPlaying) p.currentPosition else -1 }.getOrDefault(-1)
            val count = if (at > before && at > 0) 0 else stuck + 1
            if (count >= 4) giveUp("no sound for 12 seconds") else watch(p, at, count, giveUp)
        }, 3000)
    }

    // ---------- Shared ----------

    private fun attributes(usage: Int) = AudioAttributes.Builder().setUsage(usage)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()

    private fun stopPlayer() {
        val old = player
        player = null
        runCatching { boost?.release() }
        boost = null
        runCatching { old?.release() }
    }

    private fun silence() {
        main.removeCallbacksAndMessages(null)
        stopPlayer()
        runCatching { tone?.release() }
        tone = null
        runCatching { vibrator.cancel() }
        torch?.let { runCatching { camera.setTorchMode(it, false) } }
        torch = null
        volumeBefore?.let { runCatching { audio.setStreamVolume(AudioManager.STREAM_ALARM, it, 0) } }
        volumeBefore = null
        if (awake.isHeld) awake.release()
    }

    private fun notification(title: String, alarm: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this, if (alarm) 3 else 4,
            Intent(this, if (alarm) AlarmActivity::class.java else MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL).setSmallIcon(if (alarm) R.drawable.ic_alarm else R.drawable.ic_radio)
            .setContentTitle(title).setContentIntent(open).setOngoing(true)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .apply { if (alarm) setCategory(Notification.CATEGORY_ALARM).setFullScreenIntent(open, true) }.build()
    }
}

/**
 * 520 Hz square wave. In a study with hard-of-hearing sleepers it woke 92 % at 75 dBA, the usual high beep
 * only 56 % (Bruck & Thomas): hearing loss mostly takes the high notes first.
 */
object AlarmTone {
    const val RATE = 44_100
    private const val HZ = 520

    /** Three half-second beeps and a pause: 4 seconds, repeated for ever. */
    fun samples(): ShortArray = ShortArray(RATE * 4) { i ->
        val beep = i / (RATE / 2)
        if (beep >= 6 || beep % 2 == 1) 0
        else if ((i.toLong() * HZ * 2 / RATE) % 2 == 0L) Short.MAX_VALUE else (-Short.MAX_VALUE).toShort()
    }
}
