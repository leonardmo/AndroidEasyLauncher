package de.einfach.start

import android.media.AudioDeviceInfo
import android.media.AudioManager

/** Where a landline call plays and records; the reasons are in cpp/callsound.c. Takes effect when the sound is opened. */
object CallSound {
    private val works = runCatching { System.loadLibrary("callsound") }.onFailure { Diary.note("Festnetz", "load", it) }.isSuccess

    /** The voice goes to the hearing aid over its music channel, and so follows the volume of music. */
    var music = false; private set

    fun begin(audio: AudioManager) {
        if (!works) return
        val channel = if (Sound.callAloud) 0 else audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }?.id ?: 0
        if (channel != 0 && !music) audible(audio)
        music = channel != 0
        val own = audio.getDevices(AudioManager.GET_DEVICES_INPUTS).filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
        set(channel, (own.firstOrNull { it.address == "bottom" } ?: own.firstOrNull())?.id ?: 0)
    }

    fun end() {
        music = false
        if (works) set(0, 0)
    }

    /** Music may be switched off completely, a caller must not be. */
    private fun audible(audio: AudioManager) {
        val least = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) / 2
        if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) < least) runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, least, 0) }
    }

    private external fun set(channel: Int, microphone: Int)
}
