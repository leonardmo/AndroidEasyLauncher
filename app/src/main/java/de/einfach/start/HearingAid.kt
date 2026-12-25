package de.einfach.start

import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.provider.Settings
import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import java.util.UUID

/**
 * Android connects a hearing aid again after losing it, but not after Bluetooth was switched off by a button, and it
 * lets no app ask for it. So this taps the hearing aid on Android's own Bluetooth page, behind a sign.
 */
object HearingAid {
    private const val SETTINGS = "com.android.settings"
    private var job: Job? = null

    fun stop() { job?.cancel(); job = null }

    /** Called once Bluetooth is on. */
    fun connect(service: BarService) {
        if (job?.isActive == true) return
        job = service.launch {
            if (connected(1500)) return@launch
            // The first attempt often comes before the hearing aid is listening. It is only for the one used last: anything else that
            // is paired may be in use with another device, and would be taken away from there.
            repeat(2) { i ->
                // Until somebody answers, the call page has to stay in front, or the microphone stays off (Landline.apply).
                while (Landline.inCall && Landline.talk?.since == null) delay(250)
                if (Sound.connected) return@launch
                val tapped = (!Calls.fullScreen || talking) && tap(service, paired(service).let { all -> if (i == 0) all.take(1) else all })
                Diary.note("Hörgerät", "Versuch ${i + 1}: " + if (tapped) "angetippt" else "NICHT ANGETIPPT")
                if (tapped && connected(14_000)) return@launch
            }
        }
    }

    /** The page of an answered call may be covered for a moment; one that rings or an alarm may not. */
    private val talking get() = Landline.talk?.since != null && Calls.ringing == null && !Calls.alarmInFront

    private suspend fun connected(millis: Int): Boolean {
        repeat(millis / 250) {
            if (Sound.connected) return true
            delay(250)
        }
        return Sound.connected
    }

    private suspend fun tap(service: BarService, names: List<String>): Boolean {
        if (names.isEmpty()) return false
        val sign = service.showSign("Hörgerät wird verbunden", R.drawable.ic_hearing)
        val duringCall = Calls.inFront
        var opened = false
        try {
            opened = Apps.start(service, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            if (!opened) return false
            repeat(30) {
                delay(150)
                // A tap on a connected one would disconnect it.
                if (Sound.connected) return true
                val pages = service.windows.mapNotNull { it.root }.filter { it.packageName == SETTINGS }
                val row = names.firstNotNullOfOrNull { name ->
                    pages.firstNotNullOfOrNull { page ->
                        page.findAccessibilityNodeInfosByText(name).firstOrNull { visible(it.text) == visible(name) }?.clickable()
                    }
                }
                if (row?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) {
                    delay(500)
                    return true
                }
            }
            return false
        } finally {
            if (opened) service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            if (opened && duringCall && Landline.inCall) Landline.showCall()
            service.hideSignSoon(sign)
        }
    }

    /** Samsung puts invisible marks for the writing direction around names. */
    private fun visible(text: CharSequence?) = text?.filterNot { Character.getType(it) == Character.FORMAT.toInt() }?.toString()?.trim()

    /** Names of everything paired that plays sound, the one used last first. */
    @SuppressLint("MissingPermission")
    private fun paired(service: BarService): List<String> = runCatching {
        service.getSystemService(BluetoothManager::class.java).adapter.bondedDevices
            .filter { it.playsSound() }.mapNotNull { it.alias ?: it.name }
            .sortedByDescending { it == Sound.lastName(service) }
    }.getOrDefault(emptyList())

    @SuppressLint("MissingPermission")
    private fun BluetoothDevice.playsSound() = bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO ||
        uuids.orEmpty().any { it.uuid == MUSIC } // some headphones do not say what they are

    /** What a device offers that plays music (A2DP sink). */
    private val MUSIC = UUID.fromString("0000110b-0000-1000-8000-00805f9b34fb")
}

/** The thing itself or whatever around it takes the tap. */
fun AccessibilityNodeInfo.clickable(): AccessibilityNodeInfo? = generateSequence(this) { it.parent }.take(8).firstOrNull { it.isClickable && it.isEnabled }
