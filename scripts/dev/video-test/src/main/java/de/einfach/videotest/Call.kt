package de.einfach.videotest

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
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
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import livekit.org.webrtc.HardwareVideoEncoderFactory
import livekit.org.webrtc.audio.JavaAudioDeviceModule
import kotlin.math.PI
import kotlin.math.sin

/** Where the sound plays and records. The three ways are what the test is there to compare. */
enum class Way(val label: String) {
    /** Caller in the hearing aid over its music channel, microphone of the device. As in cpp/callsound.c: no call mode, plain microphone. */
    HEARING_AID("Hörgerät"),

    /** Like any telephone app: call mode, loudspeaker, echo removed by the device. */
    CALL("Lautsprecher"),

    /** Loudspeaker as for music, ordinary recording, echo removed by WebRTC. */
    MUSIC("Lautsprecher 2"),

    /** The same with the recording Samsung changes least: 10 to 20 dB more of the high pitches (Microphones.kt). */
    CLEAR("Lautsprecher 3"),
}

object Sound {
    fun hearingAid(c: Context) = c.audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
    val Context.audio get() = getSystemService(AudioManager::class.java)!!
}

class Call(private val c: Context, private val way: Way, private val tone: Boolean, private val camera: Boolean) {
    private val audio = c.getSystemService(AudioManager::class.java)
    private val scope = CoroutineScope(Dispatchers.Main)
    private val own = way == Way.CALL // the device's own echo and noise removal
    private val attributes = AudioAttributes.Builder()
        .setUsage(if (own) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private var room: Room? = null
    private var encryption = "?"
    private val before = HashMap<String, Pair<Double, Double>>()

    suspend fun start(url: String, token: String, key: String, large: TextureViewRenderer, small: TextureViewRenderer) {
        audio.mode = if (own) AudioManager.MODE_IN_COMMUNICATION else AudioManager.MODE_NORMAL
        if (own) audio.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let(audio::setCommunicationDevice)
        LiveKit.init(c)
        val module = JavaAudioDeviceModule.builder(c)
            .setAudioSource(when (way) {
                Way.CALL -> MediaRecorder.AudioSource.VOICE_COMMUNICATION
                Way.CLEAR -> MediaRecorder.AudioSource.VOICE_RECOGNITION
                else -> MediaRecorder.AudioSource.MIC
            })
            .setUseHardwareAcousticEchoCanceler(own)
            .setUseHardwareNoiseSuppressor(own)
            .setAudioAttributes(attributes)
            .setInputSampleRate(48000)
            .setOutputSampleRate(48000)
        if (tone) module.setAudioBufferCallback(Tone())
        val device = module.createAudioDeviceModule()
        val microphones = audio.getDevices(AudioManager.GET_DEVICES_INPUTS).filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
        (microphones.firstOrNull { it.address == "bottom" } ?: microphones.firstOrNull())?.let(device::setPreferredInputDevice)

        // H.264 is made by a chip of the device, which keeps it cool; where that is missing, VP8 is made by the processor.
        val codec = if (HardwareVideoEncoderFactory(null, true, false).supportedCodecs.any { it.name.equals("H264", true) }) "h264" else "vp8"
        Log.i(TAG, "way $way, picture sent as $codec")
        val room = LiveKit.create(
            c,
            RoomOptions(
                adaptiveStream = false,
                dynacast = false,
                e2eeOptions = E2EEOptions(sharedKey = key),
                audioTrackCaptureDefaults = LocalAudioTrackOptions(noiseSuppression = true, echoCancellation = way != Way.HEARING_AID, autoGainControl = true, highPassFilter = true),
                // The best Opus offers for one voice; silence is sent too, so that no word begins cut off.
                audioTrackPublishDefaults = AudioTrackPublishDefaults(audioBitrate = 96_000, dtx = false, red = true),
                videoTrackCaptureDefaults = LocalVideoTrackOptions(position = camera(), captureParams = VideoPreset169.H720.capture),
                videoTrackPublishDefaults = VideoTrackPublishDefaults(videoEncoding = VideoEncoding(2_500_000, 30), simulcast = false, videoCodec = codec),
            ),
            LiveKitOverrides(audioOptions = AudioOptions(
                audioOutputType = AudioType.CustomAudioType(audio.mode, attributes, if (own) AudioManager.STREAM_VOICE_CALL else AudioManager.STREAM_MUSIC),
                audioHandler = NoAudioHandler(),
                audioDeviceModule = device,
                disableCommunicationModeWorkaround = true,
            )),
        )
        this.room = room
        room.initVideoRenderer(large)
        room.initVideoRenderer(small)
        small.setMirror(true)
        scope.launch {
            room.events.collect { e ->
                when (e) {
                    is RoomEvent.TrackSubscribed -> (e.track as? VideoTrack)?.addRenderer(large)
                    is RoomEvent.TrackUnsubscribed -> if (e.track is VideoTrack) large.clearImage()
                    is RoomEvent.TrackE2EEStateEvent -> encryption = "${e.state}"
                    is RoomEvent.TrackSubscriptionFailed -> Log.e(TAG, "track", e.exception)
                    is RoomEvent.Disconnected -> Log.w(TAG, "disconnected: ${e.reason}")
                    is RoomEvent.Reconnecting -> Log.w(TAG, "reconnecting")
                    else -> {}
                }
            }
        }
        // With one connection for both directions (the default of 2.32.0), an offer made while another track is added was
        // never sent: the picture did not arrive, and sometimes not even the sound. Two connections do not have that.
        room.connect(url, token, ConnectOptions(singlePeerConnection = false))
        room.localParticipant.setMicrophoneEnabled(true)
        if (camera) runCatching { check(room.localParticipant.setCameraEnabled(true)) { "not published" } }.onFailure { Log.e(TAG, "camera", it) }
        (room.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack)?.addRenderer(small)
    }

    /** The front one, or whatever there is (emulators only have one at the back). */
    private fun camera(): CameraPosition {
        val cameras = c.getSystemService(CameraManager::class.java)
        val front = cameras.cameraIdList.any { cameras.getCameraCharacteristics(it)[CameraCharacteristics.LENS_FACING] == CameraCharacteristics.LENS_FACING_FRONT }
        return if (front) CameraPosition.FRONT else CameraPosition.BACK
    }

    fun stop() {
        scope.cancel()
        room?.let { it.disconnect(); it.release() }
        room = null
        if (own) audio.clearCommunicationDevice()
        audio.mode = AudioManager.MODE_NORMAL
    }

    val alone get() = room?.remoteParticipants?.isEmpty() ?: true

    /** What really happens, measured, not what was asked for. */
    suspend fun facts(): String {
        val room = room ?: return ""
        val other = room.remoteParticipants.values.firstOrNull()
        val me = room.localParticipant
        val hear = other?.getTrackPublication(Track.Source.MICROPHONE)?.track.numbers("inbound-rtp")
        val see = other?.getTrackPublication(Track.Source.CAMERA)?.track.numbers("inbound-rtp")
        val speak = me.getTrackPublication(Track.Source.MICROPHONE)?.track.numbers("outbound-rtp")
        val film = me.getTrackPublication(Track.Source.CAMERA)?.track.numbers("outbound-rtp")
        val microphone = audio.activeRecordingConfigurations.joinToString { "${it.audioDevice?.let(::name)} ${it.format.sampleRate / 1000} kHz" }
        val plays = if (Build.VERSION.SDK_INT >= 33) audio.getAudioDevicesForAttributes(attributes).joinToString { name(it) } else "?"
        return """
            ${room.state}, ${if (other == null) "wartet auf die andere Seite" else "verbunden mit ${other.identity?.value}"}
            Mikrofon: $microphone, Ton kommt aus: $plays
            Ton hin ${rate("a>", speak, "bytesSent")}, her ${rate("a<", hear, "bytesReceived")}, Lautstärke ${"%.3f".format(hear.d("audioLevel"))}
            Verzögerung im Puffer ${average("j", hear, "jitterBufferDelay", "jitterBufferEmittedCount")} ms, ersetzt ${hear.d("concealedSamples").toLong()}, verloren ${hear.d("packetsLost").toLong()}
            Bild hin ${film.size()} ${rate("v>", film, "bytesSent")} (${film["encoderImplementation"]}, ${film["qualityLimitationReason"]})
            Bild her ${see.size()} ${rate("v<", see, "bytesReceived")} (${see["decoderImplementation"]})
            Verschlüsselung: $encryption
        """.trimIndent()
    }

    private fun name(d: AudioDeviceInfo) = when (d.type) {
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Gerät (${d.address})"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Lautsprecher"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Hörgerät, Musikkanal"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Hörgerät, Telefonkanal"
        else -> "Art ${d.type}"
    }

    private suspend fun Track?.numbers(kind: String): Map<String, Any?> =
        this?.getRTCStats()?.statsMap?.values?.firstOrNull { it.type == kind }?.let { it.members + ("time" to it.timestampUs) } ?: emptyMap()

    private fun Map<String, Any?>.d(k: String) = (this[k] as? Number)?.toDouble() ?: 0.0
    private fun Map<String, Any?>.size() = "${d("frameWidth").toInt()}x${d("frameHeight").toInt()} ${d("framesPerSecond").toInt()}/s"

    private fun change(id: String, a: Double, b: Double): Pair<Double, Double> {
        val last = before.put(id, a to b) ?: return 0.0 to 0.0
        return a - last.first to b - last.second
    }

    private fun rate(id: String, m: Map<String, Any?>, bytes: String): String {
        val (sent, micros) = change(id, m.d(bytes), m.d("time"))
        return "${if (micros > 0) (sent * 8000 / micros).toInt() else 0} kbit/s"
    }

    private fun average(id: String, m: Map<String, Any?>, sum: String, count: String): Int {
        val (s, n) = change(id, m.d(sum), m.d(count))
        return if (n > 0) (s / n * 1000).toInt() else 0
    }
}

/** Instead of the microphone: a tone that swells like syllables, so that the way of the sound can be checked without a voice. */
private class Tone : JavaAudioDeviceModule.AudioBufferCallback {
    private var n = 0L
    override fun onBuffer(buffer: java.nio.ByteBuffer, format: Int, channels: Int, rate: Int, bytes: Int, time: Long): Long {
        val out = buffer.duplicate().order(java.nio.ByteOrder.nativeOrder())
        for (i in 0 until bytes / 2 / channels) {
            val t = n++ / rate.toDouble()
            val v = (sin(2 * PI * 440 * t) * 9000 * (0.5 + 0.5 * sin(2 * PI * 4 * t))).toInt().toShort()
            for (k in 0 until channels) out.putShort((i * channels + k) * 2, v)
        }
        return time
    }
}
