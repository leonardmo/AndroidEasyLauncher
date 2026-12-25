package de.einfach.start

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.net.wifi.WifiManager
import android.os.PowerManager
import org.json.JSONObject

/**
 * How things are on this device, for the button "Info" on the family's page: whoever helps sees it without TeamViewer.
 * Only while somebody has it open. Bare values, the words are made in server/public/info.js. It goes through the doorbell,
 * not through the encrypted call: nothing about people, messages or other apps.
 */
object VideoInfo {
    suspend fun state(c: Context, call: VideoCall?): JSONObject = JSONObject().apply {
        put("version", Update.version(c))
        put("aid", JSONObject().apply {
            put("bluetooth", Sound.hearingAidOn)
            put("connected", Sound.connected)
            put("searching", Sound.searching)
            put("telephoneOnly", Sound.telephoneOnly)
            Sound.lastName(c)?.let { name -> put("name", name); if (Sound.connected) battery(c, name)?.let { put("battery", it) } }
        })
        put("volume", Sound.level)
        put("volumes", Sound.levels)
        put("rings", Sound.rings)
        put("battery", Device.battery)
        put("charging", Device.charging)
        put("landline", Landline.online)
        put("remote", RemoteHelp.ready)
        put("seen", Calls.inFront)
        put("screen", c.getSystemService(PowerManager::class.java).isInteractive)
        put("heat", c.getSystemService(PowerManager::class.java).currentThermalStatus)
        runCatching { wifi(c) }.getOrNull()?.let { put("wifi", it) }
        if (call != null) put("call", call.info())
    }

    @Suppress("DEPRECATION") // the new way tells nothing without the permission to know where the device is
    private fun wifi(c: Context) = c.applicationContext.getSystemService(WifiManager::class.java).connectionInfo?.takeIf { it.rssi > -120 && it.linkSpeed > 0 }
        ?.let { JSONObject().put("dbm", it.rssi).put("mbit", it.linkSpeed) }

    /** Android knows it, but offers it to apps only by the back door; a device that does not tell gives -1. */
    @SuppressLint("MissingPermission", "DiscouragedPrivateApi")
    private fun battery(c: Context, name: String): Int? = runCatching {
        val device = c.getSystemService(BluetoothManager::class.java).adapter.bondedDevices.firstOrNull { it.name == name || it.alias == name }
        (BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(device) as Int).takeIf { it in 0..100 }
    }.getOrNull()
}
