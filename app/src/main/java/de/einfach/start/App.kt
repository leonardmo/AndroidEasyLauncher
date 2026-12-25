package de.einfach.start

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.UserManager

class App : Application() {
    private var started = false

    override fun onCreate() {
        super.onCreate()
        Diary.init(this)
        Alarms.init(this)
        // After a restart in the night only the alarm clock may run until somebody unlocks the device.
        if (getSystemService(UserManager::class.java).isUserUnlocked) start()
        else registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                unregisterReceiver(this)
                start()
            }
        }, IntentFilter(Intent.ACTION_USER_UNLOCKED))
    }

    /** Safe to call again: everything that needs the unlocked storage makes sure of it this way. */
    fun start() {
        if (started) return
        started = true
        Config.init(this)
        Ai.init(this)
        Ads.init(this)
        Sound.init(this)
        Device.init(this)
        Weather.init(this)
        Keyboard.init(this)
        Hotspot.init(this)
        Phone.init(this)
        Landline.init(this)
        Listen.init(this)
        Both.init(this)
        Standby.init(this)
        Diary.watch()
    }
}
