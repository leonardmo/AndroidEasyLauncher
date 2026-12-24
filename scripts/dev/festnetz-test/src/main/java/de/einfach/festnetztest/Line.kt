package de.einfach.festnetztest

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.telephony.PhoneNumberUtils
import org.linphone.core.Account
import org.linphone.core.AudioDevice
import org.linphone.core.Call
import org.linphone.core.Core
import org.linphone.core.CoreListenerStub
import org.linphone.core.Factory
import org.linphone.core.MediaEncryption
import org.linphone.core.RegistrationState
import org.linphone.core.TransportType
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Login(val number: String, val user: String, val password: String, val server: String, val udp: Boolean) {
    companion object {
        private fun prefs(c: Context) = c.getSharedPreferences("login", Context.MODE_PRIVATE)
        fun load(c: Context) = prefs(c).run {
            Login(
                getString("number", "")!!, getString("user", "anonymous@t-online.de")!!, getString("password", "")!!,
                getString("server", "tel.t-online.de")!!, getBoolean("udp", false),
            )
        }
        fun delete(c: Context) = prefs(c).edit().clear().commit()
    }

    fun save(c: Context) = prefs(c).edit().putString("number", number).putString("user", user)
        .putString("password", password).putString("server", server).putBoolean("udp", udp).commit()
}

/**
 * The tablet as one more telephone on the landline. The other telephones on the line must not notice it:
 * nothing here ever refuses a call, because a refusal could end the ringing everywhere.
 */
object Line {
    private var core: Core? = null
    private lateinit var app: Context
    var registration = "Nicht angemeldet"; private set
    var call: Call? = null; private set
    var silenced = false; private set
    var hearingAidMic = false; private set
    var speaker = false; private set
    var changed: () -> Unit = {}
    var ringing: (Boolean) -> Unit = {}

    val running get() = core != null
    val isRinging get() = call?.state in incoming
    private val incoming = setOf(Call.State.IncomingReceived, Call.State.PushIncomingReceived, Call.State.IncomingEarlyMedia)
    private val over = setOf(Call.State.End, Call.State.Error, Call.State.Released)
    private val aids = setOf(AudioDevice.Type.HearingAid, AudioDevice.Type.Bluetooth)

    fun start(context: Context) {
        if (core != null) return
        app = context.applicationContext
        val login = Login.load(app)
        val factory = Factory.instance()
        // No config file: the password is only in the private settings of this app.
        val c = factory.createCore(null, null, app)
        c.setUserAgent("Festnetz-Test", "1.0")
        c.isVideoCaptureEnabled = false
        c.isVideoDisplayEnabled = false
        c.isPushNotificationEnabled = false
        c.mediaEncryption = MediaEncryption.None
        c.isKeepAliveEnabled = true
        c.isEchoCancellationEnabled = true
        // After this time the library would refuse the call by itself. The caller or the exchange gives up long before.
        c.incTimeout = 3600
        // Random ports, so that the router never confuses the tablet with the other telephone (5060).
        c.transports = factory.createTransports().apply {
            udpPort = if (login.udp) -1 else 0
            tcpPort = if (login.udp) 0 else -1
            tlsPort = 0
        }
        c.setAudioPortRange(40100, 40200)
        c.addListener(listener)
        val number = international(login.number)
        c.addAuthInfo(factory.createAuthInfo(number, login.user.ifBlank { null }, login.password, null, null, null))
        val params = c.createAccountParams().apply {
            identityAddress = factory.createAddress("sip:$number@${login.server.substringBefore(':')}")
            serverAddress = factory.createAddress("sip:${login.server}")?.apply {
                transport = if (login.udp) TransportType.Udp else TransportType.Tcp
            }
            isOutboundProxyEnabled = true
            isRegisterEnabled = true
            expires = 600
            pushNotificationAllowed = false
        }
        val account = c.createAccount(params)
        c.addAccount(account)
        c.defaultAccount = account
        core = c
        c.start()
        log("Gestartet, Server ${login.server}, ${if (login.udp) "UDP" else "TCP"}")
        changed()
    }

    /** Only without a call: stopping while it rings would refuse the call. */
    fun stop(): Boolean {
        val c = core ?: return true
        if (call != null) return false
        c.stop()
        c.removeListener(listener)
        core = null
        registration = "Nicht angemeldet"
        log("Abgemeldet")
        changed()
        return true
    }

    private val listener = object : CoreListenerStub() {
        override fun onAccountRegistrationStateChanged(core: Core, account: Account, state: RegistrationState, message: String) {
            val before = registration
            registration = when (state) {
                RegistrationState.Ok -> "Angemeldet"
                RegistrationState.Progress -> "Meldet sich an …"
                RegistrationState.Refreshing -> before
                RegistrationState.Failed -> "Anmeldung fehlgeschlagen: $message"
                else -> "Nicht angemeldet"
            }
            if (registration != before) log(registration)
            changed()
        }

        override fun onCallStateChanged(core: Core, which: Call, state: Call.State, message: String) {
            val current = call
            if (current != null && current != which) {
                // A second call: leave it ringing on the other telephones, never refuse it.
                if (state == Call.State.IncomingReceived) log("Zweiter Anruf kam während des Gesprächs, nicht angerührt")
                return
            }
            if (current == null && state in over) return
            log("Anruf: $state ($message)")
            when (state) {
                Call.State.OutgoingInit -> { call = which; speaker = false }
                Call.State.IncomingReceived -> {
                    call = which
                    speaker = false
                    silenced = false
                    log("Es klingelt: ${masked(which.remoteAddress.username)}")
                    ringing(true)
                }
                Call.State.Connected -> ringing(false)
                Call.State.StreamsRunning -> route()
                in over -> {
                    which.audioStats?.let {
                        log("Ende nach ${which.duration} s, Pakete empfangen ${it.rtpPacketRecv}, verloren ${it.rtpCumPacketLoss}, Grund ${which.reason}")
                    }
                    call = null
                    ringing(false)
                }
                else -> {}
            }
            changed()
        }

        override fun onAudioDevicesListUpdated(core: Core) {
            log("Tongeräte: " + devices().joinToString { "${it.type} ${it.deviceName}" })
            if (call?.state == Call.State.StreamsRunning) route()
            changed()
        }
    }

    /** null if it was started, otherwise what is wrong. */
    fun dial(typed: String): String? {
        val c = core ?: return "Bitte zuerst anmelden."
        if (call != null) return "Es läuft schon ein Anruf."
        val number = typed.filter { it.isDigit() || it == '+' }
        if (number.isEmpty()) return "Bitte eine Nummer eingeben."
        if (emergency(number)) return "Notrufe bitte mit dem Telefon."
        val address = c.interpretUrl("sip:$number@${Login.load(app).server.substringBefore(':')}") ?: return "Diese Nummer geht nicht."
        log("Wähle ${masked(number)}")
        return if (c.inviteAddress(address) == null) "Der Anruf ging nicht." else null
    }

    fun accept() { call?.accept() }

    /** Silent here, still ringing on the other telephones. */
    fun silence() {
        core?.stopRinging()
        silenced = true
        log("Nur am Tablet stumm geschaltet")
        changed()
    }

    fun hangUp() { if (!isRinging) call?.terminate() }

    fun useSpeaker(on: Boolean) { speaker = on; route() }
    fun useHearingAidMic(on: Boolean) { hearingAidMic = on; route() }

    private fun devices() = core?.extendedAudioDevices.orEmpty().toList()
    fun hearingAid() = devices().firstOrNull { it.type in aids && it.hasCapability(AudioDevice.Capabilities.CapabilityPlay) }

    private fun route() {
        val now = call ?: return
        val all = devices()
        val out = (if (speaker) null else hearingAid())
            ?: all.firstOrNull { it.type == AudioDevice.Type.Speaker }
        val mic = all.firstOrNull {
            it.hasCapability(AudioDevice.Capabilities.CapabilityRecord) &&
                if (hearingAidMic) it.type in aids else it.type == AudioDevice.Type.Microphone
        }
        if (out != null) now.outputAudioDevice = out
        if (mic != null) now.inputAudioDevice = mic
        log("Gewünscht: Ton ${out?.type} ${out?.deviceName}, Mikrofon ${mic?.type} ${mic?.deviceName}")
        changed()
    }

    /** What Android really uses, which can differ from what was asked for. */
    fun reality(c: Context): String {
        val audio = c.getSystemService(AudioManager::class.java)
        val mic = audio.activeRecordingConfigurations.firstOrNull()?.audioDevice
        return "Ton: ${name(audio.communicationDevice)}\nMikrofon: ${name(mic)}"
    }

    private fun name(d: AudioDeviceInfo?) = if (d == null) "–" else when (d.type) {
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Tablet"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Lautsprecher des Tablets"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Hörmuschel"
        AudioDeviceInfo.TYPE_HEARING_AID -> "${d.productName} (Hörgerät, ASHA)"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "${d.productName} (Bluetooth-Headset)"
        AudioDeviceInfo.TYPE_BLE_HEADSET -> "${d.productName} (LE Audio)"
        else -> "${d.productName} (Typ ${d.type})"
    }

    fun quality() = call?.takeIf { it.state == Call.State.StreamsRunning }?.let {
        "${it.duration} s · Qualität %.1f von 5 · verlorene Pakete ${it.audioStats?.rtpCumPacketLoss ?: 0}".format(Locale.GERMANY, it.currentQuality)
    }.orEmpty()

    private fun emergency(number: String) =
        number.removePrefix("+49").trimStart('0') in setOf("110", "112") || PhoneNumberUtils.isEmergencyNumber(number)

    private fun international(typed: String): String {
        val n = typed.filter { it.isDigit() || it == '+' }
        return when {
            n.startsWith("+") -> n
            n.startsWith("00") -> "+" + n.drop(2)
            n.startsWith("0") -> "+49" + n.drop(1)
            else -> n
        }
    }

    private fun masked(number: String?) = if (number.isNullOrBlank()) "unbekannt" else "…" + number.takeLast(3)

    // The log survives restarts, so that a night on the line can be read the next day.
    private fun file(c: Context) = File(c.filesDir, "log.txt")
    fun log(text: String) {
        android.util.Log.i("FestnetzTest", text)
        val time = SimpleDateFormat("dd.MM. HH:mm:ss", Locale.GERMANY).format(Date())
        runCatching { file(app).appendText("$time  $text\n") }
    }
    fun history(c: Context) = runCatching { file(c).readLines().takeLast(200).reversed().joinToString("\n") }.getOrDefault("")
}
