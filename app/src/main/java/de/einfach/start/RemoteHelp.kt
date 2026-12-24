package de.einfach.start

import android.app.Notification
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Keeps TeamViewer Host reachable. Android discards it as an unused app after a while; staying
 * connected to its public service prevents that, and restarts it if it ever stops.
 */
@SuppressLint("StaticFieldLeak") // only ever holds the application context
object RemoteHelp {
    const val HOST = "com.teamviewer.host.market"
    private val main = Handler(Looper.getMainLooper())
    private var app: Context? = null
    private var bound = false
    var running by mutableStateOf(false); private set

    /** TeamViewer waits for connections: it shows a lasting notification for as long as it does. */
    var ready by mutableStateOf(false); private set

    fun onNotices(active: Array<StatusBarNotification>) {
        ready = active.any { it.packageName == HOST && it.notification.flags and Notification.FLAG_FOREGROUND_SERVICE != 0 }
    }

    private val link = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) { running = true }
        override fun onServiceDisconnected(name: ComponentName) { running = false } // Android restarts it
        override fun onBindingDied(name: ComponentName) = again() // e.g. TeamViewer was updated
        override fun onNullBinding(name: ComponentName) { running = true }
    }

    fun installed(c: Context) = c.packageManager.getLaunchIntentForPackage(HOST) != null

    fun connect(context: Context) {
        app = context.applicationContext
        if (bound) return
        val intent = Intent("com.teamviewer.host.IRemoteAccessApiService").setPackage(HOST)
        bound = runCatching {
            app!!.bindService(intent, link, Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT)
        }.getOrDefault(false)
        if (!bound) {
            runCatching { app!!.unbindService(link) }
            if (installed(context)) main.postDelayed({ connect(context) }, 60_000)
        }
    }

    private fun again() {
        running = false
        bound = false
        runCatching { app?.unbindService(link) }
        main.postDelayed({ app?.let(::connect) }, 5_000)
    }
}
