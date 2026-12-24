package de.einfach.start

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlin.concurrent.thread
import kotlin.math.pow

/**
 * Hearing aid and loudspeaker at the same time, for somebody watching with her. Android plays on one of them only, so
 * the sound for the hearing aid is recorded inside the device and played a second time, on the loudspeaker.
 * Calls and "Zuhören" are never part of it: the microphone would hear them.
 */
@SuppressLint("StaticFieldLeak") // only ever holds the application context
object Both {
    private lateinit var app: Context

    /** Asked for by holding "Lautsprecher"; either of the two buttons ends it. */
    var wanted by mutableStateOf(false); private set
    var running = false

    private val possible get() = wanted && Sound.connected && !Phone.inCall

    fun init(c: Context) {
        app = c.applicationContext
        MainScope().launch { snapshotFlow { possible }.collect { if (it) open() else app.stopService(Intent(app, BothService::class.java)) } }
        // Android ends every recording when the device is locked.
        app.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { if (possible && !running) open() }
        }, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_USER_PRESENT) })
    }

    /** The hearing aid keeps its sound, the loudspeaker joins in. Without a hearing aid it has the sound anyway. */
    fun start() { wanted = Sound.connected }

    fun stop() { wanted = false }

    private fun open() { if (!Apps.start(app, Intent(app, BothActivity::class.java))) stop() }
}

/** Android gives the permission to record only to a page. Without `appops PROJECT_MEDIA allow` (scripts/setup.sh) it asks every time. */
class BothActivity : ComponentActivity() {
    private val ask = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        if (r.resultCode == Activity.RESULT_OK && data != null) startForegroundService(Intent(this, BothService::class.java).putExtra("permission", data))
        else Both.stop()
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        val manager = getSystemService(MediaProjectionManager::class.java)
        ask.launch(
            if (Build.VERSION.SDK_INT < 34) manager.createScreenCaptureIntent()
            else manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()),
        )
    }
}

class BothService : Service() {
    private companion object {
        const val TAG = "Both"
        const val RATE = 48_000
        const val BLOCK = RATE / 50 * 2 // 20 ms, two channels
        /** The hearing aid gets its sound later than the loudspeaker, so that one has to wait. No device says how long. */
        const val LATER = 150
    }

    private var projection: MediaProjection? = null
    @Volatile private var on = false
    @Volatile private var factor = 0f

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("both", "Hörgerät und Lautsprecher", NotificationManager.IMPORTANCE_LOW))
        startForeground(
            9, Notification.Builder(this, "both").setSmallIcon(R.drawable.ic_speaker).setContentTitle("Hörgerät und Lautsprecher").build(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
        )
        @Suppress("DEPRECATION") val permission = intent?.getParcelableExtra<Intent>("permission")
        val p = permission?.let { runCatching { getSystemService(MediaProjectionManager::class.java).getMediaProjection(Activity.RESULT_OK, it) }.getOrNull() }
        if (p == null || on) {
            if (!on) stopSelf()
            return START_NOT_STICKY
        }
        projection = p
        p.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                Diary.note("Beide zugleich", "ended by Android")
                stopSelf()
            }
        }, Handler(Looper.getMainLooper()))
        on = true
        Both.running = true
        thread(name = "both") {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            runCatching { copy(p) }.onFailure { Diary.note("Beide zugleich", "copy", it) }
            Handler(Looper.getMainLooper()).post { stopSelf() }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        on = false
        Both.running = false
        projection?.stop()
    }

    @SuppressLint("MissingPermission") // RECORD_AUDIO; without it this ends in the log above
    private fun copy(p: MediaProjection) {
        val audio = getSystemService(AudioManager::class.java)
        val speaker = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).first { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        fun format(mask: Int) = AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(mask).build()
        val record = AudioRecord.Builder().setAudioFormat(format(AudioFormat.CHANNEL_IN_STEREO)).setBufferSizeInBytes(BLOCK * 2 * 10)
            .setAudioPlaybackCaptureConfig(
                AudioPlaybackCaptureConfiguration.Builder(p).addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME).addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build(),
            ).build()
        val track = AudioTrack.Builder().setAudioFormat(format(AudioFormat.CHANNEL_OUT_STEREO)).setBufferSizeInBytes(RATE / 1000 * (LATER + 100) * 4)
            .setAudioAttributes(
                // Not recorded itself, or it would go round and round. And not as media: then Samsung takes the loudspeaker
                // for the place where media plays, and "Leiser" and "Lauter" no longer reach the hearing aid.
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY).setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_NONE).build(),
            ).build()
        try {
            track.preferredDevice = speaker
            record.startRecording()
            track.play()
            val silence = ShortArray(RATE / 1000 * LATER * 2)
            track.write(silence, 0, silence.size)
            val block = ShortArray(BLOCK)
            var gaps = track.underrunCount
            var count = 0
            var loudest = 0
            while (on) {
                val n = record.read(block, 0, BLOCK)
                if (n <= 0) break
                if (count % 25 == 0) factor = loudness(audio)
                for (i in 0 until n) {
                    if (block[i] > loudest) loudest = block[i].toInt()
                    block[i] = (block[i] * factor).toInt().coerceIn(-32768, 32767).toShort()
                }
                if (track.underrunCount > gaps) {
                    gaps = track.underrunCount
                    track.write(silence, 0, silence.size)
                }
                if (track.write(block, 0, n) < 0) break
                // Never twice in the hearing aid.
                if (++count == 25 && track.routedDevice?.type != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                    Diary.note("Beide zugleich", "not on the loudspeaker but ${track.routedDevice?.type}")
                    break
                }
                if (count % 250 == 0) {
                    Log.i(TAG, "loudest $loudest, factor $factor, gaps $gaps")
                    loudest = 0
                }
            }
        } finally {
            record.release()
            track.release()
        }
    }

    /**
     * "Leiser" and "Lauter" change the hearing aid; the loudspeaker keeps the level it had last. This makes up for the
     * difference, so that both follow the buttons.
     */
    private fun loudness(audio: AudioManager): Float {
        val stream = AudioManager.STREAM_MUSIC
        val now = audio.getStreamVolume(stream)
        if (now == 0) return 0f
        val own = Settings.System.getInt(contentResolver, "volume_music_speaker", now).coerceAtLeast(1)
        fun db(level: Int) = audio.getStreamVolumeDb(stream, level, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        return 10f.pow((db(now) - db(own)) / 20).takeIf { it.isFinite() }?.coerceAtMost(8f) ?: 1f
    }
}
