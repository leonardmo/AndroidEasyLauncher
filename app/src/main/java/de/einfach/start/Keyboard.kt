package de.einfach.start

import android.content.Context
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The keyboard in the tablet's cover, or any other one attached. Switched off, its keys do nothing and Android shows
 * the one on the screen instead; [BarService] does both, because only an accessibility service may.
 */
object Keyboard {
    var connected by mutableStateOf(false); private set
    var on by mutableStateOf(true); private set

    /** Off only counts while there is one. */
    val ignored get() = connected && !on

    private lateinit var app: Context
    private val store get() = app.getSharedPreferences("keyboard", Context.MODE_PRIVATE)

    fun init(context: Context) {
        app = context.applicationContext
        on = store.getBoolean("on", true)
        val input = app.getSystemService(InputManager::class.java)
        fun look() { connected = input.inputDeviceIds.any { attached(input.getInputDevice(it)) } }
        input.registerInputDeviceListener(object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(id: Int) = look()
            override fun onInputDeviceRemoved(id: Int) = look()
            override fun onInputDeviceChanged(id: Int) = look()
        }, Handler(Looper.getMainLooper()))
        look()
    }

    fun toggle() {
        on = !on
        store.edit().putBoolean("on", on).apply()
    }

    /** With letters: volume keys, pens and headsets count as keyboards too. */
    fun attached(d: InputDevice?) =
        d != null && d.isExternal && !d.isVirtual && d.isEnabled && d.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC
}
