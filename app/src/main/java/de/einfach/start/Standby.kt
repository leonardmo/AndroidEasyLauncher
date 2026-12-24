package de.einfach.start

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.PowerManager
import android.os.SystemClock

/** With the screen off for a while ("hearingAidOffMinutes") the hearing aid is let go, so that it saves its battery. */
@SuppressLint("StaticFieldLeak") // only ever holds the application context
object Standby {
    private const val TIME = "de.einfach.start.STANDBY"
    private lateinit var app: Context
    private val alarms get() = app.getSystemService(AlarmManager::class.java)
    private val later by lazy {
        PendingIntent.getBroadcast(app, 0, Intent(TIME).setPackage(app.packageName), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag") // only needed from targetSdk 34 on, and it must be reachable by our own alarm
    fun init(c: Context) {
        app = c.applicationContext
        app.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = when (i.action) {
                Intent.ACTION_SCREEN_OFF -> wait(Config.now.hearingAidOffMinutes)
                Intent.ACTION_SCREEN_ON -> alarms.cancel(later)
                else -> over()
            }
        }, IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON); addAction(TIME) })
        if (!awake) wait(Config.now.hearingAidOffMinutes)
    }

    private val awake get() = app.getSystemService(PowerManager::class.java).isInteractive

    private fun wait(minutes: Int) {
        if (minutes == 0) return
        val at = SystemClock.elapsedRealtime() + minutes * 60_000L
        runCatching { alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, later) }
            .onFailure { alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, later) }
    }

    private fun over() {
        if (awake || !Sound.hearingAidOn || Config.now.hearingAidOffMinutes == 0) return
        // Radio or a call with the screen off is not standby.
        val audio = app.getSystemService(AudioManager::class.java)
        if (audio.isMusicActive || audio.mode != AudioManager.MODE_NORMAL || Phone.inCall || Listen.state != Listen.State.Off) return wait(10)
        Sound.useHearingAid(false)
    }
}
