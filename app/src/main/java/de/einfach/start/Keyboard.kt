package de.einfach.start

import android.content.Context
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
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

    /** Keys that open an app, a search or a panel of their own. What Samsung adds has no name in Android, only the number of the key. */
    private val apps = setOf(
        KeyEvent.KEYCODE_ASSIST, KeyEvent.KEYCODE_VOICE_ASSIST, KeyEvent.KEYCODE_SEARCH, KeyEvent.KEYCODE_ALL_APPS, KeyEvent.KEYCODE_APP_SWITCH,
        KeyEvent.KEYCODE_RECENT_APPS, KeyEvent.KEYCODE_NOTIFICATION, KeyEvent.KEYCODE_SETTINGS, KeyEvent.KEYCODE_EXPLORER, KeyEvent.KEYCODE_ENVELOPE,
        KeyEvent.KEYCODE_CONTACTS, KeyEvent.KEYCODE_CALENDAR, KeyEvent.KEYCODE_MUSIC, KeyEvent.KEYCODE_CALCULATOR, KeyEvent.KEYCODE_CAMERA,
        KeyEvent.KEYCODE_BOOKMARK, KeyEvent.KEYCODE_CALL, KeyEvent.KEYCODE_TV, KeyEvent.KEYCODE_GUIDE,
        KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT,
    )
    private val samsung = setOf(430, 701, 704, 705, 707, 708, 709, 710, 712, 716, 757, 758, 759, 760)

    /** Whether a key would lead her out of what she is doing. With the Windows key held every letter opens another app. */
    fun leadsAway(e: KeyEvent): Boolean {
        val alone = e.keyCode in apps || e.scanCode in samsung
        if (alone && e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) Diary.note("Tastatur", "Taste ${KeyEvent.keyCodeToString(e.keyCode)} (${e.scanCode}) tut nichts")
        return alone || e.isMetaPressed || e.keyCode == KeyEvent.KEYCODE_TAB && e.isAltPressed
    }
}
