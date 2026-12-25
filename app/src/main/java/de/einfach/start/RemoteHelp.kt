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
 *
 * Its process can live on while its waiting service was stopped ("App anhalten") or its notification swiped away.
 * TeamViewer starts the one and shows the other again whenever somebody connects anew, so [repair] does just that.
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
        if (ready) {
            tries = 0
            main.removeCallbacks(repair)
        } else if (!main.hasCallbacks(repair)) main.postDelayed(repair, 3_000)
    }

    private var tries = 0

    /** Tried before the sign turns red (after 15 seconds), later once a minute. Android may show the notification 10 seconds late. */
    private val repair = object : Runnable {
        override fun run() {
            val c = app ?: return
            if (ready || !installed(c)) return
            tries++
            Diary.note("Fernhilfe", "TeamViewer does not wait for connections, connecting anew ($tries)")
            again(500)
            main.postDelayed(this, if (tries < 2) 12_000 else 60_000)
        }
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
            if (installed(context)) later(60_000)
        }
    }

    private val retry = Runnable { app?.let(::connect) }

    /** Only ever one try waiting, whoever asks for it. */
    private fun later(wait: Long) {
        main.removeCallbacks(retry)
        main.postDelayed(retry, wait)
    }

    private fun again(wait: Long = 5_000) {
        running = false
        bound = false
        runCatching { app?.unbindService(link) }
        later(wait)
    }
}
