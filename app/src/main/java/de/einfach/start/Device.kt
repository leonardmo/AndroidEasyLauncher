package de.einfach.start

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDateTime

/** Battery and internet, so the home screen can say in words when something is wrong. */
object Device {
    var battery by mutableIntStateOf(100); private set
    var charging by mutableStateOf(false); private set
    var online by mutableStateOf(true); private set

    /** Current time, updated every minute while the screen is on. */
    var now by mutableStateOf(LocalDateTime.now()); private set

    /** Changes whenever the launcher comes back to the front: read it to re-check permissions etc. */
    var visits by mutableIntStateOf(0); private set

    fun onVisible() {
        now = LocalDateTime.now()
        visits++
        Sound.refresh()
        Sound.loudRinger()
        Hotspot.refresh()
        Weather.refresh()
    }

    fun init(context: Context) {
        context.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                now = LocalDateTime.now()
                if (now.minute % 30 == 0) Weather.refresh()
            }
        }, IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })

        context.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                battery = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) * 100 / scale
                charging = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            }
        }, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

        val cm = context.getSystemService(ConnectivityManager::class.java)
        online = cm.activeNetwork != null
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                online = true
                Weather.refresh()
            }
            override fun onLost(network: Network) { online = false }
        }, Handler(Looper.getMainLooper()))
    }
}
