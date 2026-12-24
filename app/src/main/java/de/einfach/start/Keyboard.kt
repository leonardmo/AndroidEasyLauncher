package de.einfach.start

import android.content.Context
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Whether the keyboard in the tablet's cover, or any other one, is attached: typing on it brings Android's bar back. */
object Keyboard {
    var connected by mutableStateOf(false); private set

    fun init(context: Context) {
        val input = context.applicationContext.getSystemService(InputManager::class.java)
        fun look() { connected = input.inputDeviceIds.any { attached(input.getInputDevice(it)) } }
        input.registerInputDeviceListener(object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(id: Int) = look()
            override fun onInputDeviceRemoved(id: Int) = look()
            override fun onInputDeviceChanged(id: Int) = look()
        }, Handler(Looper.getMainLooper()))
        look()
    }

    /** With letters: volume keys, pens and headsets count as keyboards too. */
    private fun attached(d: InputDevice?) =
        d != null && d.isExternal && !d.isVirtual && d.isEnabled && d.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC
}
