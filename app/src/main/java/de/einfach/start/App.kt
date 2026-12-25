package de.einfach.start

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.UserManager
import kotlin.concurrent.thread

class App : Application() {
    companion object {
        /** For everything Android may start before the message that the device was unlocked arrives. */
        fun ready(c: Context) = (c.applicationContext as App).start()
    }

    private var started = false

    override fun onCreate() {
        super.onCreate()
        Safe.init(this)
        part("Protokoll") { Diary.init(this) }
        part("Wecker") { Alarms.init(this) }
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
        part("Einstellungen") { Config.init(this) }
        part("Fernhilfe") { RemoteHelp.connect(this) }
        part("Neue Version") { Update.after(this) }
        if (Safe.on) return
        part("Assistent") { Ai.init(this) }
        part("Werbeblocker") { Ads.init(this) }
        part("Ton") { Sound.init(this) }
        part("Gerät") { Device.init(this) }
        part("Telefonnetz") { Signal.init(this) }
        part("Wetter") { Weather.init(this) }
        part("Tastatur") { Keyboard.init(this) }
        part("Hotspot") { Hotspot.init(this) }
        // Keeps the address of the chat for "Problem", see Report.remember.
        part("Problem") { if (Config.now.helper != null) thread { Chats.load(this) } }
        part("Telefon") { Phone.init(this) }
        part("Videoanruf") { Video.init(this) } // before the landline, which starts the service of both
        part("Festnetz") { Landline.init(this) }
        part("Zuhören") { Listen.init(this) }
        part("Beide zugleich") { Both.init(this) }
        part("Hörgerät") { Standby.init(this) }
        part("Protokoll") { Diary.watch() }
    }

    /** One broken part must not take the home screen, the bar and the telephone with it. */
    private fun part(name: String, start: () -> Unit) {
        runCatching(start).onFailure { Diary.note("App", "START GEHT NICHT: $name", it) }
    }
}
