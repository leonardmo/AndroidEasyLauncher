package de.einfach.start

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread
import kotlin.math.sqrt

/**
 * Speaking instead of typing, the same everywhere: one tap begins, one tap ends, and only then is it turned into text.
 * In between she may think for as long as she likes. The recording goes to the transcription model at OpenRouter
 * ("voiceModel") and is not kept. Without a key or internet Android's own recognition listens instead; it stops by
 * itself after every pause and is started again, so it is only second best.
 */
object Dictation {
    enum class State { Off, Listening, Working }

    private const val RATE = 16_000
    private const val LONGEST = 5 * 60 // seconds; what is said by then is kept
    var state by mutableStateOf(State.Off); private set

    /** How loud it is, 0 to 1: she sees that she is heard. */
    var level by mutableFloatStateOf(0f); private set

    /** What went wrong, for her. [canRetry]: the recording is still there, she need not say it again. */
    var problem by mutableStateOf<String?>(null); private set
    var canRetry by mutableStateOf(false); private set

    private val main = Handler(Looper.getMainLooper())
    // States, because the pages ask through them whether it is their turn.
    private var turn by mutableStateOf<Turn?>(null)
    private var kept by mutableStateOf<Turn?>(null)

    private class Turn(val context: Context, val owner: Any, val onText: (String) -> Unit) {
        @Volatile var ended = false
        val sound = ByteArrayOutputStream()
        var live: Live? = null
        var focus: AudioFocusRequest? = null
    }

    /** Whether [owner] is the one it is running for; the page and the keyboard can both be on the screen. */
    fun of(owner: Any) = turn?.owner === owner
    fun troubled(owner: Any) = problem != null && kept?.owner === owner

    fun start(c: Context, owner: Any, onText: (String) -> Unit) {
        if (turn != null) return
        Aloud.stop()
        val t = Turn(c.applicationContext, owner, onText)
        problem = null
        canRetry = false
        kept = t
        if (Phone.inCall) return tell("Erst nach dem Gespräch.")
        if (!microphoneAllowed(c)) return tell("Das Mikrofon ist nicht erlaubt.")
        turn = t
        state = State.Listening
        quiet(t)
        if (Ai.ready && Device.online) thread(name = "dictation") { record(t) }
        else Live(t).let { t.live = it; it.begin() }
    }

    /** "Fertig". */
    fun finish() {
        val t = turn ?: return
        if (state != State.Listening) return
        state = State.Working
        level = 0f
        t.ended = true
        t.live?.end()
    }

    /** She has left, or thought better of it: nothing is sent anywhere. */
    fun cancel(owner: Any? = null) {
        val t = turn
        if (owner == null || kept?.owner === owner) { kept = null; problem = null; canRetry = false }
        if (t == null || owner != null && t.owner !== owner) return
        turn = null
        t.ended = true
        t.live?.drop()
        over(t)
    }

    /** The same recording once more. */
    fun retry() {
        val t = kept ?: return
        if (turn != null || t.sound.size() == 0) return
        turn = t
        problem = null
        canRetry = false
        state = State.Working
        thread(name = "dictation") { understand(t) }
    }

    private fun over(t: Turn) {
        state = State.Off
        level = 0f
        t.focus?.let { t.context.getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
        t.focus = null
        AlarmService.hush(false)
    }

    private fun tell(why: String, again: Boolean = false) {
        Diary.note("Sprechen", "PROBLEM $why")
        problem = why
        canRetry = again
    }

    /** Radio and television would be written down too. */
    private fun quiet(t: Turn) {
        AlarmService.hush(true)
        val use = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        t.focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE).setAudioAttributes(use).build()
            .also { t.context.getSystemService(AudioManager::class.java).requestAudioFocus(it) }
    }

    /** From any thread: the end of it, with text or with a reason. */
    private fun done(t: Turn, text: String?, why: String? = null, again: Boolean = false) = main.post {
        if (turn !== t) return@post
        turn = null
        over(t)
        if (!text.isNullOrBlank()) {
            Diary.note("Sprechen", "verstanden, ${text.trim().split(Regex("\\s+")).size} Wörter")
            kept = null
            t.onText(text.trim())
        } else tell(why ?: "Ich habe nichts gehört.", again)
    }

    @SuppressLint("MissingPermission") // asked in start()
    private fun record(t: Turn) {
        val size = maxOf(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), RATE)
        val mic = runCatching {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size).also {
                check(it.state == AudioRecord.STATE_INITIALIZED)
                // Never the hearing aid: that would switch it to its telephone channel.
                val own = t.context.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_INPUTS).filter { d -> d.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
                (own.firstOrNull { d -> d.address == "bottom" } ?: own.firstOrNull())?.let(it::setPreferredDevice)
                it.startRecording()
                check(it.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            }
        }.getOrElse { Diary.note("Sprechen", "MIKROFON GEHT NICHT AUF", it); done(t, null, "Das Mikrofon geht gerade nicht."); return }
        var loudest = 0
        try {
            val part = ShortArray(RATE / 20)
            val bytes = ByteBuffer.allocate(part.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            // A moment longer than her tap: the end of the last word is often still under way.
            var after = 0
            while (after < 6) {
                if (t.ended) { if (turn !== t) return; after++ }
                val n = mic.read(part, 0, part.size)
                if (n <= 0) break
                bytes.clear()
                var sum = 0.0
                for (i in 0 until n) { bytes.putShort(part[i]); sum += part[i].toDouble() * part[i]; loudest = maxOf(loudest, kotlin.math.abs(part[i].toInt())) }
                t.sound.write(bytes.array(), 0, n * 2)
                val now = (sqrt(sum / n) / 2500).toFloat().coerceIn(0f, 1f)
                main.post { if (turn === t && state == State.Listening) level = maxOf(now, level * 0.8f) }
                if (!t.ended && t.sound.size() > LONGEST * RATE * 2) main.post { if (turn === t) finish() }
            }
        } finally {
            runCatching { mic.stop() }
            mic.release()
        }
        if (loudest == 0 && !Ai.testing) { Diary.note("Sprechen", "NUR STILLE vom Mikrofon"); done(t, null, "Das Mikrofon geht gerade nicht."); return }
        understand(t)
    }

    private fun understand(t: Turn) {
        val said = runCatching { Ai.transcribe(wav(t.sound.toByteArray(), RATE), Config.now.voiceModel) }
        said.exceptionOrNull()?.let { Diary.note("Sprechen", "ABSCHRIFT FEHLT", it) }
        if (said.isSuccess) done(t, said.getOrNull()) else done(t, null, if (Device.online) "Das hat nicht geklappt." else "Kein Internet.", again = true)
    }

    /** Android's own recognition. Everything on the main thread, as it demands. */
    private class Live(private val t: Turn) : RecognitionListener {
        private val said = StringBuilder()
        private var ear: SpeechRecognizer? = null
        private var ending = false
        private var failures = 0

        fun begin() {
            if (!SpeechRecognizer.isRecognitionAvailable(t.context)) { done(t, null, "Sprechen geht gerade nicht."); return }
            ear = SpeechRecognizer.createSpeechRecognizer(t.context).also { it.setRecognitionListener(this) }
            listen()
        }

        private fun listen() = ear?.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE"),
        )

        fun end() {
            ending = true
            ear?.stopListening()
            main.postDelayed({ finished() }, 4000) // some never answer
        }

        fun drop() { ear?.destroy(); ear = null }

        private fun finished(why: String? = null) {
            if (ear == null) return
            drop()
            done(t, said.toString(), why)
        }

        private fun next() { if (ending) finished() else main.postDelayed({ if (!ending) listen() }, 100) }

        override fun onResults(r: Bundle?) {
            failures = 0
            r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { said.append(if (said.isEmpty()) "" else " ").append(it) }
            next()
        }

        override fun onError(code: Int) {
            // A pause is no error here.
            if (code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) return next()
            Diary.note("Sprechen", "ANDROIDS ERKENNUNG, Fehler $code")
            if (++failures < 3) next() else finished(if (Device.online) "Sprechen geht gerade nicht." else "Kein Internet.")
        }

        override fun onRmsChanged(db: Float) { if (turn === t && state == State.Listening) level = (db / 10).coerceIn(0f, 1f) }
        override fun onReadyForSpeech(b: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onBufferReceived(b: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onPartialResults(b: Bundle?) = Unit
        override fun onEvent(type: Int, b: Bundle?) = Unit
    }
}

/** The recording as a file every service can read. */
fun wav(sound: ByteArray, rate: Int): ByteArray = ByteBuffer.allocate(44 + sound.size).order(ByteOrder.LITTLE_ENDIAN).apply {
    put("RIFF".toByteArray()); putInt(36 + sound.size); put("WAVEfmt ".toByteArray()); putInt(16)
    putShort(1); putShort(1); putInt(rate); putInt(rate * 2); putShort(2); putShort(16)
    put("data".toByteArray()); putInt(sound.size); put(sound)
}.array()
