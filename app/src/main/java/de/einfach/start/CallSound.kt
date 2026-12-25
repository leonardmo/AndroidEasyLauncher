package de.einfach.start

import android.media.AudioDeviceInfo
import android.media.AudioManager

/** Where a landline call plays and records; the reasons are in cpp/callsound.c. Takes effect when the sound is opened. */
object CallSound {
    private val works = runCatching { System.loadLibrary("callsound") }.onFailure { Diary.note("Festnetz", "load", it) }.isSuccess

    /** What Android calls the device the voice is played on as music (hearing aid or loudspeaker); 0 = as a telephone call. */
    var output = 0; private set
    /** The voice follows the volume of music. */
    val music get() = output != 0
    var onHearingAid = false; private set

    fun begin(audio: AudioManager) {
        if (!works) return
        val all = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val aid = if (Sound.callAloud) null else all.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
        // A device that only has a telephone channel is left to the library.
        val other = !Sound.callAloud && Sound.telephoneOnly
        val out = aid ?: if (other) null else all.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        if (out != null && out.id != output) audible(audio)
        output = out?.id ?: 0
        onHearingAid = aid != null
        val own = audio.getDevices(AudioManager.GET_DEVICES_INPUTS).filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
        set(output, (own.firstOrNull { it.address == "bottom" } ?: own.firstOrNull())?.id ?: 0)
    }

    fun end() {
        output = 0
        onHearingAid = false
        if (works) set(0, 0)
    }

    /** Music may be switched off completely, a caller must not be. */
    private fun audible(audio: AudioManager) {
        val least = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) / 2
        if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) < least) runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, least, 0) }
    }

    /** Whether the voice really comes out of the hearing aid, whatever was asked for. */
    fun heardInAid(audio: AudioManager): Boolean {
        val id = if (works) playing() else 0
        return audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.id == id && it.type in Sound.bluetoothOutputs }
    }

    private external fun set(channel: Int, microphone: Int)
    private external fun playing(): Int
}
