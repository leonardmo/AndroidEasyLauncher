package de.einfach.videotest

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder.AudioSource
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.util.Log
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.PI
import kotlin.math.sin

/**
 * How muffled is each way of recording? Plays a buzzing with all pitches on the loudspeaker and writes how loud each range
 * arrives (dB). Nothing is kept. `adb shell am start -n de.einfach.videotest/.MainActivity --ez measure true`
 */
object Microphones {
    private const val RATE = 48000
    private val ranges = listOf(200 to 1000, 1000 to 2000, 2000 to 4000, 4000 to 7000, 7000 to 10000, 10000 to 14000)

    @SuppressLint("MissingPermission")
    fun measure(c: Context) {
        val audio = c.getSystemService(AudioManager::class.java)
        val own = audio.getDevices(AudioManager.GET_DEVICES_INPUTS).filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
        Log.i(TAG, "microphones: ${own.map { it.address }}, unprocessed: ${audio.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED)}")
        val player = buzz()
        for (mic in own) for ((name, source, effects) in listOf(
            Triple("call, removal", AudioSource.VOICE_COMMUNICATION, true), Triple("call", AudioSource.VOICE_COMMUNICATION, false),
            Triple("plain", AudioSource.MIC, false), Triple("recognition", AudioSource.VOICE_RECOGNITION, false),
            Triple("camcorder", AudioSource.CAMCORDER, false), Triple("unprocessed", AudioSource.UNPROCESSED, false),
        )) runCatching {
            audio.mode = if (source == AudioSource.VOICE_COMMUNICATION) AudioManager.MODE_IN_COMMUNICATION else AudioManager.MODE_NORMAL
            val size = RATE * 2
            val r = AudioRecord(source, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
            r.preferredDevice = mic
            val on = if (effects) listOf(AcousticEchoCanceler.create(r.audioSessionId), NoiseSuppressor.create(r.audioSessionId)).onEach { it?.enabled = true } else emptyList()
            r.startRecording()
            val sound = ShortArray(RATE * 5 / 2)
            var n = 0
            while (n < sound.size) n += r.read(sound, n, sound.size - n).coerceAtLeast(0)
            r.stop(); on.forEach { it?.release() }; r.release()
            Log.i(TAG, "%-7s %-14s %s".format(mic.address, name, spectrum(sound.copyOfRange(RATE / 2, sound.size)).joinToString("  ") { "%4.0f".format(it) }))
        }.onFailure { Log.w(TAG, "${mic.address} $name: $it") }
        player.stop(); player.release()
        audio.mode = AudioManager.MODE_NORMAL
        Log.i(TAG, "measured")
    }

    /** Like a voice: a deep tone with its overtones, in syllables. */
    private fun buzz(): AudioTrack {
        val sound = ShortArray(RATE * 2)
        val random = java.util.Random(1)
        var phase = 0.0
        for (i in sound.indices) {
            val t = i / RATE.toDouble()
            phase += (140 + 35 * sin(2 * PI * t / 2)) / RATE
            val pulse = if (phase >= 1) { phase -= 1; 1.0 } else 0.0
            val swell = sin(2 * PI * 2 * t).coerceAtLeast(0.0)
            sound[i] = ((pulse + random.nextGaussian() * 0.03) * swell * 20000).toInt().coerceIn(-32000, 32000).toShort()
        }
        return AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(sound.size * 2).build()
            .apply { write(sound, 0, sound.size); setLoopPoints(0, sound.size, -1); play() }
    }

    private fun spectrum(x: ShortArray): List<Double> {
        val size = 2048
        val power = DoubleArray(size / 2)
        val cosine = DoubleArray(size) { cos(2 * PI * it / size) }
        var start = 0
        while (start + size <= x.size) {
            for (k in 8 until 600 step 2) {
                var re = 0.0; var im = 0.0
                for (i in 0 until size) {
                    val v = x[start + i] * (0.5 - 0.5 * cosine[i])
                    val a = (k.toLong() * i % size).toInt()
                    re += v * cosine[a]; im += v * cosine[(a + size * 3 / 4) % size]
                }
                power[k] += re * re + im * im
            }
            start += size * 4
        }
        return ranges.map { (from, to) -> val ks = (8 until 600 step 2).filter { it * RATE / size in from until to }; 10 * log10(ks.sumOf { power[it] } / ks.size + 1) }
    }
}
