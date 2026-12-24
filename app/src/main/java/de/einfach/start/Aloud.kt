package de.einfach.start

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlin.concurrent.thread

/**
 * The voice of the assistant: an open speech model at OpenRouter ("speechModel"), played while it still arrives.
 * If it cannot be reached, Android's own voice reads instead. Whole articles are read by that one too ([Voice]): they would cost too much.
 */
object Aloud {
    enum class State { Off, Loading, Speaking }

    var state by mutableStateOf(State.Off); private set

    private val main = Handler(Looper.getMainLooper())
    private var round: Round? = null
    private var voice: Voice? = null

    /** The last one is kept: "Vorlesen" once more costs nothing and begins at once. */
    private var kept: Kept? = null

    private class Kept(val text: String, val rate: Int, val sound: ByteArray)
    private class Round(val text: String, val audio: AudioManager) {
        @Volatile var over = false
        var focus: AudioFocusRequest? = null
    }

    fun say(context: Context, words: String) {
        stop()
        val text = spokenPart(words.trim())
        if (text.isEmpty() || Phone.inCall) return
        val c = context.applicationContext
        val audio = c.getSystemService(AudioManager::class.java)
        val r = Round(text, audio)
        r.focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(use)
            // A call, an alarm or television has begun: they come first.
            .setOnAudioFocusChangeListener({ if (it < 0 && it != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK && round === r) stop() }, main).build()
        if (audio.requestAudioFocus(r.focus!!) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        round = r
        state = State.Loading
        AlarmService.hush(true)
        thread(name = "aloud") {
            val problem = runCatching { play(r) }.exceptionOrNull()
            main.post {
                if (round !== r) return@post
                if (problem == null) return@post stop()
                Diary.note("Vorlesen", "STIMME FEHLT, Androids Stimme liest", problem)
                if (state == State.Loading) android(c, r) else stop()
            }
        }
    }

    fun stop() {
        val r = round ?: return
        round = null
        r.over = true
        voice?.close()
        voice = null
        state = State.Off
        AlarmService.hush(false)
        r.focus?.let { r.audio.abandonAudioFocusRequest(it) }
    }

    private val use get() = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()

    private fun play(r: Round) {
        kept?.takeIf { it.text == r.text }?.let { return sound(r, it.rate, it.sound.inputStream()) }
        val layout = Config.now
        check(Ai.ready && Device.online) { "offline" }
        Ai.speak(r.text, layout.speechModel, layout.speechVoice) { rate, stream -> sound(r, rate, stream) }
    }

    /** Plays until the end or until it is stopped. Blocking. */
    private fun sound(r: Round, rate: Int, from: InputStream) {
        val format = AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()
        val size = maxOf(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), rate)
        val track = AudioTrack.Builder().setAudioAttributes(use).setAudioFormat(format).setBufferSizeInBytes(size).build()
        val all = ByteArrayOutputStream()
        try {
            val part = ByteArray(4096)
            var frames = 0
            var odd = 0 // a sample can be torn apart between two packets
            while (!r.over) {
                val n = from.read(part, odd, part.size - odd)
                if (n < 0) break
                val whole = (odd + n) / 2 * 2
                if (whole > 0) {
                    if (frames == 0) {
                        track.play()
                        // A hearing aid needs a moment to wake up and would swallow the first word.
                        frames += track.write(ByteArray(rate / 3 * 2), 0, rate / 3 * 2) / 2
                        main.post { if (round === r) state = State.Speaking }
                    }
                    all.write(part, 0, whole)
                    frames += maxOf(0, track.write(part, 0, whole)) / 2
                }
                odd = odd + n - whole
                if (odd == 1) part[0] = part[whole]
            }
            check(r.over || all.size() > 0) { "no sound" }
            if (r.over) return
            kept = Kept(r.text, rate, all.toByteArray())
            track.stop() // plays what is left
            val end = System.currentTimeMillis() + size * 1000L / 2 / rate + 1500
            while (!r.over && track.playbackHeadPosition in 1 until frames && System.currentTimeMillis() < end) Thread.sleep(40)
        } finally {
            runCatching { track.pause(); track.flush() }
            track.release()
        }
    }

    private fun android(c: Context, r: Round) {
        state = State.Speaking
        // It asks for the sound itself, and would end us by that.
        r.focus?.let { r.audio.abandonAudioFocusRequest(it) }
        r.focus = null
        voice = Voice(c, {}, { failed ->
            if (failed) Diary.note("Vorlesen", "GEHT NICHT")
            if (round === r) stop()
        }).also { it.read(listOf(Sentence(r.text, 0))) }
    }
}

private const val LONGEST = 900 // characters: the model costs by length

/** Up to the end of a sentence. */
fun spokenPart(text: String): String {
    if (text.length <= LONGEST) return text
    val cut = text.take(LONGEST)
    return cut.take((cut.lastIndexOfAny(charArrayOf('.', '!', '?')) + 1).takeIf { it > LONGEST / 2 } ?: cut.lastIndexOf(' '))
}
