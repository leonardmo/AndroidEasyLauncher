package de.einfach.festnetztest

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** For the helper, not for her: one page with everything needed to try the landline on the tablet. */
@SuppressLint("SetTextI18n")
class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var facts: TextView
    private lateinit var history: TextView
    private lateinit var login: View
    private lateinit var dialer: View
    private lateinit var ringing: View
    private lateinit var talking: View
    private lateinit var output: Button
    private lateinit var mic: Button
    private lateinit var silence: Button
    private val green = Color.rgb(0x1B, 0x6E, 0x34)
    private val red = Color.rgb(0xB3, 0x26, 0x1E)
    private val blue = Color.rgb(0x1D, 0x51, 0x96)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val saved = Login.load(this)
        val number = field("Festnetznummer mit Vorwahl", saved.number, InputType.TYPE_CLASS_PHONE)
        val user = field("Benutzername", saved.user, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        val password = field("Passwort", saved.password, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val server = field("Server", saved.server, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val udp = CheckBox(this).apply { text = "UDP statt TCP"; textSize = 18f; isChecked = saved.udp }
        val target = field("Nummer anrufen", "", InputType.TYPE_CLASS_PHONE)

        status = label(26f)
        facts = label(20f)
        history = label(14f).apply { setTextIsSelectable(true) }
        login = column(number, user, password, server, udp, button("Anmelden", green) {
            if (number.text.isBlank()) return@button say("Bitte die Festnetznummer eingeben.")
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                ask()
                return@button say("Bitte das Mikrofon erlauben und noch einmal anmelden.")
            }
            Login("${number.text}".trim(), "${user.text}".trim(), "${password.text}", "${server.text}".trim(), udp.isChecked).save(this)
            startForegroundService(Intent(this, LineService::class.java))
        }, button("Zugangsdaten löschen", red) {
            Login.delete(this)
            recreate()
        })
        dialer = column(
            target,
            button("Anrufen", green) { Line.dial("${target.text}")?.let(::say) },
            button("Abmelden", red) { stopService(Intent(this, LineService::class.java)) },
        )
        silence = button("Hier stumm (Telefon klingelt weiter)", blue) { Line.silence() }
        ringing = column(button("Annehmen", green) { Line.accept() }, silence)
        output = button("", blue) { Line.useSpeaker(!Line.speaker) }
        mic = button("", blue) { Line.useHearingAidMic(!Line.hearingAidMic) }
        talking = column(button("Auflegen", red) { Line.hangUp() }, output, mic)

        val page = column(status, facts, ringing, talking, login, dialer, button("Akku: im Hintergrund erlauben", blue) {
            if (getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) say("Ist schon erlaubt.")
            else startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        }, history)
        page.setPadding(48, 32, 48, 32)
        setContentView(ScrollView(this).apply {
            addView(page)
            setOnApplyWindowInsetsListener { v, i ->
                val b = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(b.left, b.top, b.right, b.bottom)
                WindowInsets.CONSUMED
            }
        })
        ask()
    }

    private fun ask() = requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.BLUETOOTH_CONNECT), 1)

    override fun onStart() {
        super.onStart()
        Line.changed = { runOnUiThread(::show) }
        tick.run()
    }

    override fun onStop() {
        super.onStop()
        Line.changed = {}
        status.removeCallbacks(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            show()
            status.removeCallbacks(this)
            status.postDelayed(this, 1000)
        }
    }

    private fun show() {
        val call = Line.call
        val rings = Line.isRinging
        status.text = when {
            rings -> "Es klingelt: ${call?.remoteAddress?.username ?: "unbekannt"}"
            call != null -> "Im Gespräch: ${call.remoteAddress.username}"
            else -> Line.registration
        }
        facts.text = if (call != null && !rings) Line.reality(this) + "\n" + Line.quality()
        else "Hörgerät: " + (Line.hearingAid()?.deviceName ?: if (Line.running) "nicht verbunden" else "–")
        output.text = if (Line.speaker) "Ton auf Hörgerät legen" else "Ton auf Lautsprecher legen"
        mic.text = if (Line.hearingAidMic) "Mikrofon des Tablets nehmen" else "Mikrofon des Hörgeräts nehmen"
        silence.isEnabled = !Line.silenced
        login.show(!Line.running)
        dialer.show(Line.running && call == null)
        ringing.show(rings)
        talking.show(call != null && !rings)
        // Without a hearing aid there is nothing to choose.
        output.show(Line.hearingAid() != null)
        mic.show(Line.hearingAid() != null)
        val text = Line.history(this)
        if (history.text.toString() != text) history.text = text
    }

    private fun View.show(on: Boolean) { visibility = if (on) View.VISIBLE else View.GONE }
    private fun say(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    private fun label(size: Float) = TextView(this).apply { textSize = size; setTextColor(Color.BLACK); setPadding(0, 12, 0, 12) }
    private fun field(name: String, value: String, type: Int) = EditText(this).apply {
        hint = name; contentDescription = name; inputType = type; setText(value); textSize = 20f
    }
    private fun column(vararg views: View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        views.forEach { addView(it, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 12 }) }
    }
    private fun button(name: String, color: Int, tap: () -> Unit) = Button(this).apply {
        text = name; isAllCaps = false; textSize = 22f; setTextColor(Color.WHITE)
        backgroundTintList = android.content.res.ColorStateList.valueOf(color)
        setOnClickListener { tap() }
    }
}
