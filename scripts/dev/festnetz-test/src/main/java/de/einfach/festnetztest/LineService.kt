package de.einfach.festnetztest

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.PowerManager

/** Keeps the tablet reachable while its screen is off. */
class LineService : Service() {
    private lateinit var wake: PowerManager.WakeLock
    private lateinit var wifi: WifiManager.WifiLock
    private val notices by lazy { getSystemService(NotificationManager::class.java) }

    override fun onBind(intent: Intent?) = null

    @SuppressLint("WakelockTimeout")
    @Suppress("DEPRECATION")
    override fun onCreate() {
        notices.createNotificationChannel(NotificationChannel("line", "Verbindung", NotificationManager.IMPORTANCE_LOW))
        notices.createNotificationChannel(
            NotificationChannel("call", "Anrufe", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) }, // the library rings
        )
        startForeground(1, notice("line", "Mit dem Festnetz verbunden").setOngoing(true).build())
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "festnetz:line").apply { acquire() }
        wifi = getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "festnetz:line").apply { acquire() }
        Line.ringing = { on ->
            if (on) notices.notify(2, notice("call", "Anruf auf dem Festnetz").setFullScreenIntent(open(), true).build())
            else notices.cancel(2)
        }
        Line.start(this)
    }

    private fun open() = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    private fun notice(channel: String, text: String) = Notification.Builder(this, channel)
        .setSmallIcon(android.R.drawable.sym_action_call).setContentTitle(text).setContentIntent(open())
        .setCategory(if (channel == "call") Notification.CATEGORY_CALL else Notification.CATEGORY_SERVICE)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onDestroy() {
        Line.stop()
        wake.release()
        wifi.release()
    }
}
