package de.einfach.start

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.livekit.android.AudioOptions
import io.livekit.android.AudioType
import io.livekit.android.ConnectOptions
import io.livekit.android.LiveKit
import io.livekit.android.LiveKitOverrides
import io.livekit.android.RoomOptions
import io.livekit.android.audio.NoAudioHandler
import io.livekit.android.e2ee.E2EEOptions
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.participant.AudioTrackPublishDefaults
import io.livekit.android.room.participant.VideoTrackPublishDefaults
import io.livekit.android.room.track.CameraPosition
import io.livekit.android.room.track.LocalAudioTrackOptions
import io.livekit.android.room.track.LocalVideoTrackOptions
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoEncoding
import io.livekit.android.room.track.VideoPreset169
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import livekit.org.webrtc.HardwareVideoEncoderFactory
import livekit.org.webrtc.RTCStats
import livekit.org.webrtc.audio.JavaAudioDeviceModule
import org.json.JSONObject

/**
 * One video call. Sound as in cpp/callsound.c, for the same reasons: it plays as music and records as for speech recognition,
 * the recording Samsung changes least; echo and noise are removed by WebRTC. Sound and picture are encrypted from device to device.
 */
class VideoCall(private val c: Context, private val key: String, private val arrived: () -> Unit, private val lost: (String) -> Unit) {
    companion object {
        private const val TAG = "VideoCall"
        val attributes: AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    }

    private val audio = c.getSystemService(AudioManager::class.java)
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var room: Room? = null
    private var device: JavaAudioDeviceModule? = null
    private var over = false

    /** Everybody else who is there, those who came first in front; without a picture as long as none has arrived. */
    var others by mutableStateOf(emptyList<Other>()); private set
    var own by mutableStateOf<VideoTrack?>(null); private set
    /** The line is lost for a moment, on this side or the other. */
    var interrupted by mutableStateOf(false); private set
    val alone get() = room?.remoteParticipants?.isEmpty() ?: true
    class Other(val id: String, val picture: VideoTrack?)

    suspend fun start(url: String, token: String) {
        LiveKit.init(c)
        val module = JavaAudioDeviceModule.builder(c)
            .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            .setUseHardwareAcousticEchoCanceler(false)
            .setUseHardwareNoiseSuppressor(false)
            .setAudioAttributes(attributes)
            .setInputSampleRate(48000)
            .setOutputSampleRate(48000)
            .createAudioDeviceModule()
        val microphones = audio.getDevices(AudioManager.GET_DEVICES_INPUTS).filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
        (microphones.firstOrNull { it.address == "bottom" } ?: microphones.firstOrNull())?.let(module::setPreferredInputDevice)
        device = module
        // H.264 is made by a chip of the device, which keeps it cool; where that is missing, VP8 is made by the processor.
        val codec = if (HardwareVideoEncoderFactory(null, true, false).supportedCodecs.any { it.name.equals("H264", true) }) "h264" else "vp8"
        val room = LiveKit.create(
            c,
            RoomOptions(
                adaptiveStream = false,
                dynacast = false,
                e2eeOptions = E2EEOptions(sharedKey = key),
                audioTrackCaptureDefaults = LocalAudioTrackOptions(noiseSuppression = true, echoCancellation = true, autoGainControl = true, highPassFilter = true),
                // The best Opus offers for one voice; silence is sent too, so that no word begins cut off.
                audioTrackPublishDefaults = AudioTrackPublishDefaults(audioBitrate = 96_000, dtx = false, red = true),
                videoTrackCaptureDefaults = LocalVideoTrackOptions(position = camera(), captureParams = VideoPreset169.H720.capture),
                videoTrackPublishDefaults = VideoTrackPublishDefaults(videoEncoding = VideoEncoding(2_500_000, 30), simulcast = false, videoCodec = codec),
            ),
            LiveKitOverrides(audioOptions = AudioOptions(
                audioOutputType = AudioType.CustomAudioType(AudioManager.MODE_NORMAL, attributes, AudioManager.STREAM_MUSIC),
                audioHandler = NoAudioHandler(),
                audioDeviceModule = module,
                disableCommunicationModeWorkaround = true,
            )),
        )
        this.room = room
        scope.launch { room.events.collect(::on) }
        // With one connection for both directions (the default of 2.32.0), an offer made while another track is added was
        // never sent: the picture did not arrive, and sometimes not even the sound. Two connections do not have that.
        room.connect(url, token, ConnectOptions(singlePeerConnection = false))
        route()
        runCatching { check(room.localParticipant.setMicrophoneEnabled(true)) { "not published" } }.onFailure { Diary.note("Videoanruf", "MIKROFON GEHT NICHT", it) }
        runCatching { check(room.localParticipant.setCameraEnabled(true)) { "not published" } }.onFailure { Diary.note("Videoanruf", "KAMERA GEHT NICHT", it) }
        if (over) return
        own = room.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack
        scope.launch { delay(8000); Diary.note("Videoanruf", facts()) }
    }

    private fun on(e: RoomEvent) {
        if (over) return
        look()
        when (e) {
            is RoomEvent.TrackSubscribed -> { interrupted = false; arrived() }
            is RoomEvent.TrackSubscriptionFailed -> Diary.note("Videoanruf", "KOMMT NICHT AN: ${e.exception.javaClass.simpleName}")
            is RoomEvent.ParticipantConnected, is RoomEvent.Reconnected -> interrupted = false
            is RoomEvent.Reconnecting -> { interrupted = true; Diary.note("Videoanruf", "VERBINDUNG UNTERBROCHEN") }
            // Hanging up comes over the doorbell. Without that the other one only lost the connection for a moment.
            is RoomEvent.ParticipantDisconnected -> if (alone) { interrupted = true; scope.launch { delay(15_000); if (alone) lost(GONE) } }
            is RoomEvent.Disconnected -> lost(GONE)
            else -> {}
        }
    }

    private fun look() {
        val now = room?.remoteParticipants?.values.orEmpty().sortedBy { it.joinedAt ?: Long.MAX_VALUE }
            .map { Other(it.identity?.value.orEmpty(), it.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack) }
        // Only what changed is drawn again.
        if (now.map { it.id to it.picture } != others.map { it.id to it.picture }) others = now
    }

    /** The front one, or whatever there is. */
    private fun camera(): CameraPosition = runCatching {
        val cameras = c.getSystemService(CameraManager::class.java)
        cameras.cameraIdList.any { cameras.getCameraCharacteristics(it)[CameraCharacteristics.LENS_FACING] == CameraCharacteristics.LENS_FACING_FRONT }
    }.getOrDefault(true).let { if (it) CameraPosition.FRONT else CameraPosition.BACK }

    fun show(track: VideoTrack, on: TextureViewRenderer) { runCatching { room?.initVideoRenderer(on); track.addRenderer(on) }.onFailure { Diary.note("Videoanruf", "BILD GEHT NICHT", it) } }

    fun stop() {
        if (over) return
        over = true
        others = emptyList()
        own = null
        val r = room
        room = null
        scope.cancel()
        // The page still needs a moment to let go of the pictures.
        CoroutineScope(Dispatchers.Main + NonCancellable).launch {
            runCatching { r?.disconnect() }
            delay(500)
            runCatching { r?.release() }.onFailure { Diary.note("Videoanruf", "AUFRÄUMEN", it) }
        }
    }

    // ---------- Where it plays ----------

    /** The library keeps its sound to itself, but only that sound knows where it really comes out. */
    private val sound: AudioTrack? get() = runCatching {
        val out = JavaAudioDeviceModule::class.java.getField("audioOutput").get(device)
        out.javaClass.getDeclaredField("audioTrack").apply { isAccessible = true }.get(out) as AudioTrack?
    }.getOrNull()

    private var had = false
    private var losses = 0 // of the hearing aid since the call began
    private var wrong = 0
    private var checking = false

    fun route() {
        val outputs = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val aid = if (Sound.callAloud) null else outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
        val wanted = aid ?: outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        sound?.let { if (it.preferredDevice?.id != wanted?.id) it.preferredDevice = wanted }
        if (!checking) { checking = true; scope.launch { while (true) { delay(200); compare() } } }
    }

    /** As in Landline: the buttons show where the voice really is. The library may open its sound anew, so it is told again each time. */
    private fun compare() {
        val now = sound?.takeIf { it.playState == AudioTrack.PLAYSTATE_PLAYING } ?: return
        route()
        val inAid = now.routedDevice?.type in Sound.bluetoothOutputs
        if (had && !Sound.connected) losses++
        had = Sound.connected
        val wanted = Sound.connected && !Sound.callAloud
        wrong = if (inAid == wanted) 0 else wrong + 1
        Sound.callPlays(inAid, wrong in 1..80)
        if (wrong == 80) Diary.note("Videoanruf", "TON NICHT GEWECHSELT, gewünscht: " + if (wanted) "Hörgerät" else "Lautsprecher")
    }

    // ---------- For the diary ----------

    /** What really happens, measured, not what was asked for. */
    private suspend fun facts(): String {
        val r = room ?: return "vorbei"
        val o = r.remoteParticipants.values.firstOrNull()
        val hear = o?.getTrackPublication(Track.Source.MICROPHONE)?.track.numbers("inbound-rtp")
        val see = o?.getTrackPublication(Track.Source.CAMERA)?.track.numbers("inbound-rtp")
        val film = r.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track.numbers("outbound-rtp")
        val speak = r.localParticipant.getTrackPublication(Track.Source.MICROPHONE)?.track.numbers("outbound-rtp")
        fun Map<String, Any?>.size() = "${n("frameWidth")}x${n("frameHeight")} ${n("framesPerSecond")}/s"
        return "Bild hin ${film.size()}, her ${see.size()}, Ton hin ${speak.n("bytesSent") / 1000} kB, her ${hear.n("bytesReceived") / 1000} kB, verloren ${hear.n("packetsLost")}, " +
            "spielt auf ${sound?.routedDevice?.type}, Mikrofon ${audio.activeRecordingConfigurations.map { it.audioDevice?.address }}"
    }

    private var before = emptyMap<String, Long>()
    private var beforeAt = 0L

    /** For the button "Info" of the others: see [VideoInfo]. Speeds are those since it was asked the last time. */
    suspend fun info(): JSONObject {
        val r = room ?: return JSONObject()
        val film = r.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track.all()
        val speak = r.localParticipant.getTrackPublication(Track.Source.MICROPHONE)?.track.all()
        val hear = r.remoteParticipants.values.mapNotNull { it.getTrackPublication(Track.Source.MICROPHONE)?.track.all().of("inbound-rtp").ifEmpty { null } }
        val see = r.remoteParticipants.values.mapNotNull { it.getTrackPublication(Track.Source.CAMERA)?.track.all().of("inbound-rtp").ifEmpty { null } }
        val out = film.of("outbound-rtp")
        val sums = mapOf(
            "videoUp" to out.n("bytesSent"), "audioUp" to speak.of("outbound-rtp").n("bytesSent"),
            "videoDown" to see.sumOf { it.n("bytesReceived") }, "audioDown" to hear.sumOf { it.n("bytesReceived") },
            "samples" to hear.sumOf { it.n("totalSamplesReceived") }, "gaps" to hear.sumOf { it.n("concealedSamples") },
        )
        val now = SystemClock.elapsedRealtime()
        // Somebody came or went, or it was not asked for a while: then there is nothing to compare with.
        val seconds = (now - beforeAt) / 1000.0
        val since = sums.mapValues { (k, v) -> v - (before[k] ?: v) }.takeIf { seconds in 0.5..20.0 && it.values.all { d -> d >= 0 } }
        before = sums
        beforeAt = now
        return JSONObject().apply {
            put("others", r.remoteParticipants.size)
            put("inAid", sound?.routedDevice?.type?.let { it in Sound.bluetoothOutputs })
            put("wantsAid", !Sound.callAloud)
            put("losses", losses)
            put("stutter", sound?.underrunCount)
            put("size", "${out.n("frameWidth")}x${out.n("frameHeight")}")
            put("fps", out.n("framesPerSecond"))
            put("limit", out["qualityLimitationReason"]?.toString())
            (film.of("candidate-pair", "nominated")["currentRoundTripTime"] as? Number)?.let { put("rtt", (it.toDouble() * 1000).toInt()) }
            (speak.of("remote-inbound-rtp")["fractionLost"] as? Number)?.let { put("lossUp", (it.toDouble() * 1000).toInt() / 10.0) }
            (speak.of("media-source")["audioLevel"] as? Number)?.let { put("level", (it.toDouble() * 1000).toInt() / 1000.0) }
            if (since != null) {
                listOf("videoUp", "audioUp", "videoDown", "audioDown").forEach { put(it, (since.getValue(it) * 8 / 1000 / seconds).toInt()) }
                if (since.getValue("samples") > 0) put("gaps", since.getValue("gaps") * 1000 / since.getValue("samples") / 10.0)
            }
        }
    }

    private suspend fun Track?.all() = runCatching { this?.getRTCStats()?.statsMap?.values?.toList() }.getOrNull().orEmpty()
    private fun List<RTCStats>.of(kind: String, yes: String? = null): Map<String, Any?> = firstOrNull { it.type == kind && (yes == null || it.members[yes] == true) }?.members ?: emptyMap()

    private fun Map<String, Any?>.n(k: String) = (this[k] as? Number)?.toLong() ?: 0
    private suspend fun Track?.numbers(kind: String): Map<String, Any?> =
        runCatching { this?.getRTCStats()?.statsMap?.values?.firstOrNull { it.type == kind }?.members }.onFailure { Log.w(TAG, "$it") }.getOrNull() ?: emptyMap()
}

private const val GONE = "Die Verbindung ist abgebrochen."
