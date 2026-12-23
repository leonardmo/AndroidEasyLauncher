package de.einfach.start

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.lang.reflect.Proxy
import java.util.concurrent.Executor

/**
 * Shares the phone's internet with the tablet. Android has no public call for this; up to Android 15 its
 * own one works for apps allowed to "modify system settings". If refused, the settings page opens instead.
 */
@SuppressLint("PrivateApi", "StaticFieldLeak") // only ever holds the application context
object Hotspot {
    private const val WIFI = 0
    private val main = Handler(Looper.getMainLooper())
    private lateinit var app: Context

    var on by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set

    fun init(context: Context) {
        app = context.applicationContext
        app.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val state = i.getIntExtra("wifi_state", 11)
                on = state == 13
                busy = state == 10 || state == 12
            }
        }, IntentFilter("android.net.wifi.WIFI_AP_STATE_CHANGED"))
        refresh()
    }

    /** That broadcast only reports changes; this one Android keeps, so it also tells how things are now. */
    fun refresh() {
        if (busy) return
        val now = app.registerReceiver(null, IntentFilter("android.net.conn.TETHER_STATE_CHANGED")) ?: return
        on = now.getStringArrayListExtra("tetherArray").orEmpty().any { "wlan" in it || it.startsWith("ap") }
    }

    fun allowed(c: Context) = Settings.System.canWrite(c)

    fun toggle() {
        if (busy) return
        val start = !on
        if (!allowed(app)) return openSettings()
        busy = true
        main.postDelayed({ busy = false }, 10_000)
        runCatching { if (start) start() else stop() }.onFailure { failed(it.cause ?: it) }
    }

    private val manager get() = Class.forName("android.net.TetheringManager")

    private fun start() {
        val callback = Class.forName("android.net.TetheringManager\$StartTetheringCallback")
        val proxy = Proxy.newProxyInstance(callback.classLoader, arrayOf(callback)) { self, method, args ->
            when (method.name) {
                "onTetheringFailed" -> failed(IllegalStateException("tethering error ${args?.firstOrNull()}"))
                "hashCode" -> return@newProxyInstance System.identityHashCode(self)
                "equals" -> return@newProxyInstance self === args?.firstOrNull()
                "toString" -> return@newProxyInstance "StartTetheringCallback"
            }
            null
        }
        manager.getMethod("startTethering", Int::class.java, Executor::class.java, callback)
            .invoke(app.getSystemService("tethering"), WIFI, Executor { main.post(it) }, proxy)
    }

    private fun stop() {
        manager.getMethod("stopTethering", Int::class.java).invoke(app.getSystemService("tethering"), WIFI)
    }

    private fun failed(why: Throwable) {
        Log.w("EinfachHotspot", "not switched directly", why)
        busy = false
        openSettings()
    }

    fun openSettings() {
        if (!Apps.start(app, Intent("android.settings.TETHER_SETTINGS"))) {
            Apps.start(app, Intent(Settings.ACTION_WIRELESS_SETTINGS))
        }
    }
}
