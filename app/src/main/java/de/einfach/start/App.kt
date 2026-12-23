package de.einfach.start

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        Sound.init(this)
        Device.init(this)
        Weather.init(this)
    }
}
