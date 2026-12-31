package de.einfach.start

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.CallLog
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import org.linphone.core.Account
import org.linphone.core.AudioDevice
import org.linphone.core.Call
import org.linphone.core.Core
import org.linphone.core.CoreListenerStub
import org.linphone.core.Factory
import org.linphone.core.MediaEncryption
import org.linphone.core.Reason
import org.linphone.core.RegistrationState
import org.linphone.core.TransportType
import java.io.File
import java.util.concurrent.Executors

data class LandlineLogin(val number: String, val user: String, val password: String, val server: String = "tel.t-online.de")

/** The call page: [since] is set once somebody answered. With [problem] there is no call (any more), only that sentence. */
data class Talk(
    val name: String, val photo: ImageBitmap?, val text: String = "", val since: Long? = null, val problem: String? = null,
)

/** Somebody she has not called back or looked up yet, and how often they tried. */
data class Missed(val number: String, val time: Long, val times: Int)

/** What is equal however a number is written, with or without the country. */
fun sameNumber(number: String) = number.filter { it.isDigit() }.takeLast(9)

/** Of [calls] (number, kind, time; newest first) those still waiting: missed since [seen], and no later call with the same number. */
fun missedCalls(calls: List<Triple<String, Int, Long>>, seen: (String) -> Long): List<Missed> =
    calls.groupBy { (number) -> sameNumber(number) }.mapNotNull { (who, same) ->
        val since = seen(who)
        val open = same.takeWhile { (_, type, time) -> type == CallLog.Calls.MISSED_TYPE && time > since }
        open.firstOrNull()?.let { Missed(it.first, it.third, open.size) }
    }

/**
 * A device without a SIM card as one more telephone on the landline (SIP). The other telephones on the line must
 * never notice it, so nothing here ever refuses a call: a refusal could end the ringing everywhere.
 */
object Landline {
    private const val TAG = "Landline"
    private lateinit var app: Context
    private lateinit var file: File
    private var core: Core? = null
    private var call: Call? = null
    private var number = ""
    private var type = 0

    var login by mutableStateOf<LandlineLogin?>(null); private set
    var talk by mutableStateOf<Talk?>(null); private set

    /** For the helper, in words. */
    var state by mutableStateOf("Nicht angemeldet"); private set
    var online by mutableStateOf(false); private set

    val inCall get() = talk.let { it != null && it.problem == null }

    fun init(context: Context) {
        app = context.applicationContext
        // Not part of the layout file, which gets printed and copied around.
        file = File(app.noBackupFilesDir, "landline.json")
        login = runCatching {
            JSONObject(file.readText()).run { LandlineLogin(getString("number"), getString("user"), getString("password"), getString("server")) }
        }.getOrNull()
        findMissed()
        apply()
    }

    fun on() = Config.now.landline && login != null

    fun save(new: LandlineLogin?) {
        if (new == null) file.delete()
        else runCatching { file.writeText(JSONObject().put("number", new.number).put("user", new.user).put("password", new.password).put("server", new.server).toString()) }.onFailure { Diary.note("Festnetz", "ZUGANG NICHT GESPEICHERT", it) }
        stop()
        login = new
        apply()
    }

    /** Signs in or out, whichever the settings ask for. */
    fun apply() {
        if (!::app.isInitialized) return
        val service = Intent(app, LandlineService::class.java)
        val wanted = on() && !Phone.cellular(app)
        // The same service keeps the device reachable for video calls.
        if (wanted || stop() && Video.on()) runCatching { ContextCompat.startForegroundService(app, service) }.onFailure { Diary.note("Festnetz", "service", it) }
        else if (core == null) { Video.stop(); app.stopService(service) }
    }

    // ---------- The line ----------

    fun start() {
        val login = login ?: return
        if (core != null || !on() || Phone.cellular(app)) return
        // A broken library must not take the home screen with it.
        runCatching { connect(login) }.onFailure {
            Diary.note("Festnetz", "start", it)
            state = "Das Telefon startet nicht: ${it.message}"
        }
    }

    private fun connect(login: LandlineLogin) {
        CallSound // has to be there before the library
        val factory = Factory.instance()
        val c = factory.createCore(null, null, app)
        c.setUserAgent("Einfach Start", "1.0")
        c.isVideoCaptureEnabled = false
        c.isVideoDisplayEnabled = false
        c.isPushNotificationEnabled = false
        c.mediaEncryption = MediaEncryption.None
        c.isKeepAliveEnabled = true
        c.isEchoCancellationEnabled = true
        c.echoCancellerFilterName = "MSWebRTCAEC" // the other one, which it takes by itself, leaves most of the echo
        // After this time the library would refuse the call by itself. Callers give up long before.
        c.incTimeout = 3600
        // Random ports, so that the router never confuses this device with the other telephone.
        c.transports = factory.createTransports().apply { udpPort = 0; tcpPort = -1; tlsPort = 0 }
        c.setAudioPortRange(40100, 40200)
        // HD first (G.722, 16 kHz), then what every telephone can do.
        val codecs = c.audioPayloadTypes.toList()
        Log.i(TAG, "codecs: " + codecs.joinToString { "${it.mimeType}/${it.clockRate}${if (it.enabled()) "" else " off"}" })
        val order = listOf("G722", "PCMA", "PCMU")
        codecs.filter { it.mimeType.uppercase() in order }.forEach { it.enable(true) }
        c.setAudioPayloadTypes(codecs.sortedBy { order.indexOf(it.mimeType.uppercase()).let { i -> if (i < 0) order.size else i } }.toTypedArray())
        c.addListener(listener)
        val own = internationalNumber(login.number)
        val host = login.server.substringBefore(':')
        c.addAuthInfo(factory.createAuthInfo(own, login.user.ifBlank { null }, login.password, null, null, null))
        val account = c.createAccount(c.createAccountParams().apply {
            identityAddress = factory.createAddress("sip:$own@$host")
            serverAddress = factory.createAddress("sip:${login.server}")?.apply { transport = TransportType.Tcp }
            isOutboundProxyEnabled = true
            isRegisterEnabled = true
            expires = 600
            pushNotificationAllowed = false
        })
        c.addAccount(account)
        c.defaultAccount = account
        core = c
        state = "Meldet sich an …"
        c.start()
    }

    /** Never while there is a call: that would end or refuse it. */
    private fun stop(): Boolean {
        val c = core ?: return true
        if (c.callsNb > 0) return false
        c.removeListener(listener)
        c.stop()
        core = null
        online = false
        state = "Nicht angemeldet"
        return true
    }

    private val listener = object : CoreListenerStub() {
        override fun onAccountRegistrationStateChanged(core: Core, account: Account, state: RegistrationState, message: String) {
            Diary.note("Festnetz", "registration $state $message")
            when (state) {
                RegistrationState.Ok -> { online = true; this@Landline.state = "✓  Angemeldet" }
                RegistrationState.Failed -> {
                    online = false
                    this@Landline.state = "✗  " + if (message.contains("nauthorized") || message.contains("orbidden")) "Benutzername oder Passwort stimmt nicht."
                    else "Keine Verbindung ($message). Wird von selbst wieder versucht."
                }
                RegistrationState.Refreshing -> {} // the old sign-in still holds
                else -> { online = false; this@Landline.state = "Meldet sich an …" }
            }
        }

        override fun onCallStateChanged(core: Core, which: Call, state: Call.State, message: String) {
            Diary.note("Festnetz", "call $state $message")
            val over = state == Call.State.End || state == Call.State.Error || state == Call.State.Released
            // Nor one that comes during a video call.
            if (call == null && !Video.busy && (state == Call.State.IncomingReceived || state == Call.State.OutgoingInit)) call = which
            // A second caller during a call, or one she declined: keeps ringing on the other telephones.
            if (which != call) return
            when {
                state == Call.State.IncomingReceived -> ring(which)
                state == Call.State.OutgoingRinging || state == Call.State.OutgoingEarlyMedia -> talk = talk?.copy(text = "Es klingelt")
                state == Call.State.Connected -> {
                    val (name, photo) = talk?.let { it.name to it.photo } ?: Phone.who(app, number)
                    talk = Talk(name, photo, since = SystemClock.elapsedRealtime())
                    Calls.phone(app, null)
                    showCall()
                    // Asked for again while our page is in front: only then the microphone stays on behind other apps.
                    apply()
                }
                state == Call.State.StreamsRunning -> {
                    val codec = which.currentParams.usedAudioPayloadType
                    // G.722 says 8000 for historical reasons but carries 16 kHz.
                    Diary.note("Festnetz", "quality: ${codec?.mimeType}/${codec?.clockRate}" + if (codec?.mimeType.equals("G722", ignoreCase = true)) " (HD)" else "")
                    route()
                }
                over -> finished(which)
            }
        }

        override fun onAudioDevicesListUpdated(core: Core) = route()
    }

    // ---------- One call ----------

    private fun ring(which: Call) {
        number = which.remoteAddress.username.orEmpty().takeUnless { it.equals("anonymous", ignoreCase = true) }.orEmpty()
        type = CallLog.Calls.MISSED_TYPE
        Sound.loudRinger()
        val (name, photo) = Phone.who(app, number)
        Calls.phone(app, Ringing("phone", name, "Telefon", photo, { accept() }, { silence() }))
    }

    private fun accept(): Boolean {
        type = CallLog.Calls.INCOMING_TYPE
        CallSound.begin(audio)
        return call?.accept() == 0
    }

    /** Silent here, still ringing on the other telephones. */
    private fun silence(): Boolean {
        core?.stopRinging()
        type = CallLog.Calls.REJECTED_TYPE
        remember()
        call = null
        return true
    }

    private fun finished(which: Call) {
        val before = talk
        // Somebody in the house took it at another telephone: not missed.
        if (type == CallLog.Calls.MISSED_TYPE && which.callLog.status == Call.Status.AcceptedElsewhere) type = CallLog.Calls.INCOMING_TYPE
        remember()
        call = null
        main.removeCallbacks(settle)
        main.removeCallbacks(measure)
        if (loudest > SILENCE) Diary.note("Festnetz", "microphone: loudest %.0f dB".format(loudest * 2))
        loudest = SILENCE
        wrong = 0
        Sound.callPlays(null)
        CallSound.end()
        audio.mode = AudioManager.MODE_NORMAL
        talk = if (before != null && before.since == null && before.problem == null) before.copy(problem = why(which.reason)) else null
        Calls.phone(app, null)
        Sound.callOver()
    }

    /** Always true: if it does not work, the call page says why. */
    fun dial(to: String): Boolean {
        number = to.filter { it.isDigit() || it == '+' }
        val (name, photo) = Phone.who(app, number)
        val c = core
        type = CallLog.Calls.OUTGOING_TYPE
        when {
            call != null -> Unit // tapped twice
            c == null || !online -> talk = Talk(name, photo, problem = NO_LINE)
            else -> {
                talk = Talk(name, photo, "Wird angerufen")
                CallSound.begin(audio)
                val address = c.interpretUrl("sip:$number@${login?.server?.substringBefore(':')}", false)
                if (address == null || c.inviteAddress(address) == null) {
                    call = null
                    talk = Talk(name, photo, problem = NO_LINE)
                }
            }
        }
        showCall()
        return true
    }

    fun emergency(which: String): Boolean {
        talk = Talk("Notruf $which", null, problem = "Bitte am Telefon $which wählen.")
        showCall()
        return true
    }

    fun hangUp(): Boolean {
        val c = call ?: return false.also { talk = null }
        talk = null // her own wish needs no explanation
        return c.terminate() == 0
    }

    fun press(key: Char) { call?.sendDtmf(key) }

    /** The sentence about a failed call has been read. */
    fun read() { if (talk?.problem != null) talk = null }

    fun showCall() = Calls.show(app)

    /** The clear recording ([CallSound]) is not made louder by Android, as one for a call is. The library doubles it: 15 dB. */
    private const val GAIN = 7.5f
    private const val SILENCE = -120f

    private const val NO_LINE = "Das geht gerade nicht. Bitte das andere Telefon nehmen."

    private fun why(reason: Reason?) = when (reason) {
        Reason.Busy -> "Es ist besetzt."
        Reason.NotFound, Reason.AddressIncomplete, Reason.Gone, Reason.NoMatch -> "Diese Nummer gibt es nicht."
        Reason.Declined, Reason.NotAnswered, Reason.TemporarilyUnavailable, Reason.DoNotDisturb, Reason.None -> "Gerade nicht erreichbar."
        else -> NO_LINE
    }

    private val audio get() = app.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val settle = Runnable { check() }

    /** For the diary: whether the other side could hear her. The library counts half of what everybody else does. */
    private var loudest = SILENCE
    private val measure = object : Runnable {
        override fun run() {
            loudest = maxOf(loudest, call?.recordVolume ?: return)
            main.postDelayed(this, 200)
            compare() // last: opening the sound anew also starts this anew
        }
    }

    /** How often in a row the voice was not where it should be. */
    private var wrong = 0

    /** The buttons show where the voice really is. If it does not get where it should be, the sound is opened anew, three times. */
    private fun compare() {
        val inAid = CallSound.heardInAid(audio)
        val wanted = Sound.connected && !Sound.callAloud
        wrong = if (inAid == wanted) 0 else wrong + 1
        Sound.callPlays(inAid, wrong in 1..80)
        if (wrong == 0 || wrong % 20 != 0 || wrong > 80) return
        Diary.note("Festnetz", if (wrong == 80) "TON NICHT GEWECHSELT, aufgegeben" else "TON NOCH AM FALSCHEN ORT, gewünscht: " + if (wanted) "Hörgerät" else "Lautsprecher")
        if (wrong < 80) route(again = true)
    }

    private fun device(can: AudioDevice.Capabilities, vararg types: AudioDevice.Type): AudioDevice? {
        val all = core?.extendedAudioDevices.orEmpty()
        return types.firstNotNullOfOrNull { t -> all.firstOrNull { it.type == t && it.hasCapability(can) } }
    }

    /**
     * Hearing aid if there is one and she did not ask for the loudspeaker ([Sound.callAloud]), otherwise the loudspeaker; always the microphone of the tablet ([CallSound]).
     * The telephone channel of a Bluetooth device ("Bluetooth") is the last resort: 8 kHz, and Samsung then records from it.
     */
    fun route(again: Boolean = false) {
        val now = call?.takeIf { it.state == Call.State.StreamsRunning } ?: return
        val play = AudioDevice.Capabilities.CapabilityPlay
        val record = AudioDevice.Capabilities.CapabilityRecord
        val before = CallSound.output
        CallSound.begin(audio)
        audio.mode = if (CallSound.music) AudioManager.MODE_NORMAL else AudioManager.MODE_IN_COMMUNICATION
        // The library opens the sound again only for another device, so by way of any other one.
        if (again || before != CallSound.output) {
            device(play, AudioDevice.Type.Unknown)?.let { now.outputAudioDevice = it }
            device(record, AudioDevice.Type.Unknown)?.let { now.inputAudioDevice = it }
        }
        // Played as music is the loudspeaker to the library, wherever it goes.
        val out = if (CallSound.music || Sound.callAloud) device(play, AudioDevice.Type.Speaker)
        else device(play, AudioDevice.Type.HearingAid, AudioDevice.Type.Bluetooth, AudioDevice.Type.Speaker)
        if (out != null && out.id != now.outputAudioDevice?.id) now.outputAudioDevice = out
        val mic = device(record, AudioDevice.Type.Microphone)
        if (mic != null && mic.id != now.inputAudioDevice?.id) now.inputAudioDevice = mic
        core?.micGainDb = if (CallSound.music) GAIN else 0f
        Sound.refresh()
        main.removeCallbacks(measure)
        main.post(measure)
        main.removeCallbacks(settle)
        main.postDelayed(settle, 1500)
    }

    /**
     * For the log. "microphone" is only what Android believes; what Samsung does is in its own lines:
     * adb logcat | grep set_route_for_capture ("mic" and "speaker-mic" are right, "bt-sco-headset-in" is the hearing aid).
     */
    private fun check() {
        val mics = audio.activeRecordingConfigurations.map { it.audioDevice?.type }
        Diary.note("Festnetz", "in use: hearing aid ${CallSound.heardInAid(audio)} (wanted ${CallSound.onHearingAid}), as music ${CallSound.music}, loudspeaker wanted ${Sound.callAloud}, mode ${audio.mode}, output ${call?.outputAudioDevice?.type}, microphones $mics")
    }

    // ---------- "Zuletzt" ----------

    private val store get() = app.getSharedPreferences("landline", Context.MODE_PRIVATE)
    private fun saved() = runCatching { JSONArray(store.getString("calls", "[]")) }.getOrDefault(JSONArray())

    private fun remember() {
        val old = saved()
        val new = JSONArray().put(JSONObject().put("number", number).put("type", type).put("time", System.currentTimeMillis()))
        for (i in 0 until minOf(old.length(), 59)) new.put(old.get(i))
        store.edit().putString("calls", new.toString()).apply()
        findMissed()
    }

    private fun every(): List<Triple<String, Int, Long>> = saved().let { all ->
        List(all.length()) { all.getJSONObject(it).run { Triple(getString("number"), getInt("type"), getLong("time")) } }
    }

    /** Number, kind and time, newest first. Without those who hid their number: nobody can call them back. */
    fun recent() = every().filter { it.first.isNotEmpty() }

    /** Missed calls as messages, until she has looked at the recent calls. */
    var missed by mutableStateOf(emptyList<Notice>()); private set
    private val finder = Executors.newSingleThreadExecutor()

    private fun findMissed() = finder.execute {
        missed = missedCalls(every()) { maxOf(store.getLong("seen", 0), store.getLong("seen:$it", 0)) }.map { m ->
            val (name, photo) = Phone.who(app, m.number)
            Notice(
                Notices.LANDLINE + m.number, "", "Telefon", name, listOf(if (m.times == 1) "Verpasster Anruf" else "${m.times} verpasste Anrufe"),
                m.time, isCall = false, phone = true, open = null,
                from = photo?.let { Person(0, name, null, null, null, null, picture = it) },
                // Whoever hid the number cannot be called back.
                caller = if (m.number.isEmpty()) null else Person(-1, name, null, null, null, null, m.number, picture = photo),
            )
        }
    }

    fun missedSeen() {
        if (missed.isEmpty()) return
        store.edit().apply { store.all.keys.filter { it.startsWith("seen:") }.forEach(::remove) }.putLong("seen", System.currentTimeMillis()).apply()
        missed = emptyList()
    }

    /** She has looked at this one caller, the others go on waiting. */
    fun missedSeen(number: String) {
        store.edit().putLong("seen:" + sameNumber(number), System.currentTimeMillis()).apply()
        missed = missed.filter { it.key != Notices.LANDLINE + number }
    }
}

/** "030 123" as Telekom wants to see its own number: +4930123. */
fun internationalNumber(typed: String): String {
    val n = typed.filter { it.isDigit() || it == '+' }
    return when {
        n.startsWith("+") -> n
        n.startsWith("00") -> "+" + n.drop(2)
        n.startsWith("0") -> "+49" + n.drop(1)
        else -> n
    }
}

/** Keeps the device reachable while its screen is off, for landline and video calls. */
class LandlineService : Service() {
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("landline", "Erreichbar", NotificationManager.IMPORTANCE_MIN))
    }

    @Suppress("DEPRECATION", "WakelockTimeout")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(
            7, Notification.Builder(this, "landline").setSmallIcon(R.drawable.ic_call).setContentTitle("Für Anrufe erreichbar")
                .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, CallActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build(),
        )
        if (wake == null) wake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "einfach:festnetz").apply { acquire() }
        if (wifi == null) wifi = getSystemService(WifiManager::class.java)
            .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "einfach:festnetz").apply { acquire() }
        Landline.start()
        Video.start()
        return START_STICKY
    }

    override fun onDestroy() {
        wake?.release()
        wifi?.release()
    }
}

fun microphoneAllowed(c: Context) = c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
