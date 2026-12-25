package de.einfach.start

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.database.ContentObserver
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import kotlin.math.roundToInt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** One tap on "Leiser" or "Lauter" is always exactly one of these: 12, or fewer where Android itself has fewer. */
fun levelsFor(max: Int) = max.coerceIn(1, 12)
fun levelOf(volume: Int, max: Int) = (volume * levelsFor(max) / max.coerceAtLeast(1).toFloat()).roundToInt().coerceIn(0, levelsFor(max))
fun volumeOf(level: Int, max: Int) = (level * max / levelsFor(max).toFloat()).roundToInt()

/** Where the sound comes out: hearing aid (Bluetooth on) or tablet speaker (Bluetooth off). */
object Sound {
    val bluetoothOutputs = setOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_HEARING_AID, AudioDeviceInfo.TYPE_BLE_HEADSET,
    )

    private lateinit var app: Context
    private lateinit var audio: AudioManager
    private var adapter: BluetoothAdapter? = null

    /** What was asked for last; follows the real Bluetooth state once that changes. */
    var hearingAidOn by mutableStateOf(false); private set
    var connected by mutableStateOf(false); private set
    /** "Lautsprecher" during a landline call: only the call moves there, the hearing aid stays connected for the way back. */
    var callAloud by mutableStateOf(false); private set
    /** Where the voice of a call of ours really comes out, asked of the opened sound again and again; null = no such call. */
    private var callInAid by mutableStateOf<Boolean?>(null)
    /** What was asked for and what is heard still differ: the button turns its circle until they agree, or the app gives up. */
    private var moving by mutableStateOf(false)
    val onHearingAid get() = callInAid ?: (connected && !callAloud)
    /** For the button "Hörgerät". */
    val waiting get() = searching || (moving && !callAloud)

    fun callPlays(inAid: Boolean?, moving: Boolean = false) { callInAid = inAid; this.moving = moving }

    /** A headphone shows its telephone channel first and its music channel half a second later, or never. */
    private var firstWithoutMusic = 0L
    val telephoneOnly get() = firstWithoutMusic != 0L && SystemClock.elapsedRealtime() - firstWithoutMusic > 2500
    /** Without a hearing aid Android plays on the loudspeaker, whatever was asked for. */
    val onSpeaker get() = !onHearingAid || Both.wanted
    /** Bluetooth is on and the hearing aid may still turn up. */
    var searching by mutableStateOf(false); private set
    private val main = Handler(Looper.getMainLooper())
    private val giveUp = Runnable { searching = false }

    private fun search() {
        searching = true
        main.removeCallbacks(giveUp)
        main.postDelayed(giveUp, 25_000)
    }
    var level by mutableIntStateOf(0); private set
    var levels by mutableIntStateOf(12); private set

    fun init(context: Context) {
        app = context.applicationContext
        audio = app.getSystemService(AudioManager::class.java)
        adapter = app.getSystemService(BluetoothManager::class.java)?.adapter
        hearingAidOn = adapter?.isEnabled == true
        refresh()
        app.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = refresh()
        }, IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION))

        app.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                    BluetoothAdapter.STATE_TURNING_ON -> hearingAidOn = true
                    BluetoothAdapter.STATE_ON -> {
                        hearingAidOn = true
                        BarService.instance?.let(HearingAid::connect)
                    }
                    BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> {
                        hearingAidOn = false
                        Both.stop()
                    }
                }
                refresh()
            }
        }, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))

        audio.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(d: Array<out AudioDeviceInfo>) = changed()
            override fun onAudioDevicesRemoved(d: Array<out AudioDeviceInfo>) = changed()
            private fun changed() { refresh(); Landline.route(); Video.route() }
        }, main)
        app.contentResolver.registerContentObserver(
            Settings.System.CONTENT_URI, true,
            object : ContentObserver(main) {
                override fun onChange(selfChange: Boolean) = refresh()
            },
        )
    }

    private var wasOn = false

    fun refresh() {
        val outputs = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val hearing = outputs.firstOrNull { it.type in bluetoothOutputs }
        if (hearing == null || outputs.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }) firstWithoutMusic = 0
        else if (firstWithoutMusic == 0L) firstWithoutMusic = SystemClock.elapsedRealtime()
        if (hearing != null && !connected) store(app).edit().putString("last", hearing.productName.toString()).apply()
        // Just switched on, or just lost: it may come back by itself.
        if (hearing == null && hearingAidOn && (connected || !wasOn)) search()
        wasOn = hearingAidOn
        connected = hearing != null
        if (connected || !hearingAidOn) searching = false
        rings = audio.ringerMode == AudioManager.RINGER_MODE_NORMAL
        levels = levelsFor(audio.getStreamMaxVolume(stream))
        level = levelOf(audio.getStreamVolume(stream), audio.getStreamMaxVolume(stream))
    }

    private fun store(c: Context) = c.getSharedPreferences("sound", Context.MODE_PRIVATE)

    /** What was connected last: there may be more than one thing paired. */
    fun lastName(c: Context) = store(c).getString("last", null)

    /** The volume buttons follow what she is hearing: the voice during a call, everything else otherwise. */
    private val stream get() = if (CallSound.music) AudioManager.STREAM_MUSIC else when (audio.mode) {
        AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION -> AudioManager.STREAM_VOICE_CALL
        else -> AudioManager.STREAM_MUSIC
    }

    /** Whether calls and messages may be heard. Android's third way, only trembling, counts as silent. */
    var rings by mutableStateOf(true); private set

    /** The bell on the home screen. It stays as it was put, here or in Android: whoever silenced the device by accident sees it there. */
    fun ring(on: Boolean) {
        Diary.note("Klingel", if (on) "laut gewünscht" else "lautlos gewünscht")
        runCatching { audio.ringerMode = if (on) AudioManager.RINGER_MODE_NORMAL else AudioManager.RINGER_MODE_SILENT }
            // Without the access to notifications Android allows no silence, but trembling.
            .recoverCatching { if (!on) audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE else throw it }
            .onFailure { Diary.note("Klingel", "GEHT NICHT", it) }
        rings = audio.ringerMode == AudioManager.RINGER_MODE_NORMAL
        if (rings) loudRinger()
    }

    /** If it rings, then as loud as it can ("ringerAlwaysLoud" in the config). */
    fun loudRinger() {
        if (!Config.now.ringerAlwaysLoud || audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        runCatching {
            audio.setStreamVolume(AudioManager.STREAM_RING, audio.getStreamMaxVolume(AudioManager.STREAM_RING), 0)
        }
    }

    /** Switches Bluetooth directly; if the system refuses, opens its Bluetooth page instead. */
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun useHearingAid(on: Boolean) {
        val a = adapter ?: return
        Diary.note("Ton", if (on) "Hörgerät gewünscht" else "nur Lautsprecher")
        Both.stop()
        if (!on) {
            HearingAid.stop()
            Listen.stop()
        }
        // The sound of a landline or video call is our own, so it can move without Bluetooth going off and on.
        if (Calls.ours && connected) {
            callAloud = !on
            Landline.route()
            Video.route()
            return
        }
        callAloud = false
        if (a.isEnabled == on) {
            hearingAidOn = on
            refresh()
            if (on && !connected) search()
            // Tapped again because the hearing aid was not found.
            if (on && !connected) BarService.instance?.let(HearingAid::connect) ?: Apps.start(app, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            return
        }
        val ok = runCatching { if (on) a.enable() else a.disable() }.getOrDefault(false)
        if (ok) {
            hearingAidOn = on
            refresh()
        } else Apps.start(app, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    }

    /** The sound of other apps cannot be moved: for them, "Lautsprecher" still means Bluetooth off. */
    fun callOver() { if (callAloud) useHearingAid(false) }

    /** Back on the home screen: a film left open must not go on talking. Music and radio may. */
    fun stopVideos() {
        val sessions = runCatching {
            app.getSystemService(MediaSessionManager::class.java)
                .getActiveSessions(ComponentName(app, NoticeService::class.java))
        }.getOrDefault(emptyList())
        sessions.filter { it.playbackState?.state == PlaybackState.STATE_PLAYING && isVideoApp(it.packageName) }
            .forEach { it.transportControls.pause() }
    }

    private fun isVideoApp(pkg: String) = pkg == Tiles.ZDF || pkg == Tiles.ARD || runCatching {
        app.packageManager.getApplicationInfo(pkg, 0).category == ApplicationInfo.CATEGORY_VIDEO
    }.getOrDefault(false)

    /** Counts taps on "Leiser"/"Lauter", so the level is shown even when it is already at the end. */
    var presses by mutableIntStateOf(0); private set

    fun louder() = change(1)
    fun quieter() = change(-1)

    private fun change(by: Int) {
        refresh()
        val s = stream
        val wanted = volumeOf((level + by).coerceIn(0, levels), audio.getStreamMaxVolume(s)).coerceAtLeast(audio.getStreamMinVolume(s))
        runCatching { audio.setStreamVolume(s, wanted, 0) }
        // Above a certain level Android first wants the hearing warning for headphones confirmed; this shows it.
        if (by > 0 && audio.getStreamVolume(s) < wanted) runCatching { audio.setStreamVolume(s, wanted, AudioManager.FLAG_SHOW_UI) }
        refresh()
        presses++
    }
}
