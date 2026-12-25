package de.einfach.videotest

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import io.livekit.android.renderer.TextureViewRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/** For the helper, not for her: one video call between two devices, to judge sound and picture. Nobody is seen or heard before "Annehmen". */
@SuppressLint("SetTextI18n")
class MainActivity : Activity() {
    private val scope = CoroutineScope(Dispatchers.Main)
    private var call: Call? = null
    private lateinit var picture: FrameLayout
    private lateinit var own: FrameLayout
    private lateinit var facts: TextView
    private lateinit var begin: Button
    private lateinit var end: Button
    private lateinit var ways: List<Button>
    private var way = Way.CLEAR
    private var bell: Bell? = null
    private var there = false
    private var ring: JSONObject? = null // somebody is ringing
    private var talk: JSONObject? = null // access to the call that is going on
    private var person = ""
    private var tune: Ringtone? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        remember(intent)
        picture = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        own = FrameLayout(this)
        facts = TextView(this).apply { textSize = 14f; setTextColor(Color.WHITE); setBackgroundColor(0x99000000.toInt()); setPadding(16, 12, 16, 12) }
        begin = button("Annehmen", 0xFF1B6E34) { ring?.let { bell?.say("answer", it.getString("call")); quiet() } }
        end = button("Auflegen", 0xFFB3261E) {
            ring?.let { bell?.say("decline", it.getString("call")) }
            talk?.let { bell?.say("end", it.getString("call")) }
            finishCall()
        }
        ways = Way.entries.map { w -> button(w.label, 0xFF1D5196) { way = w; if (talk != null) connect() else show() } }

        val density = resources.displayMetrics.density
        val stage = FrameLayout(this).apply {
            addView(picture, FrameLayout.LayoutParams(-1, -1))
            addView(own, FrameLayout.LayoutParams((150 * density).toInt(), (150 * density).toInt(), Gravity.TOP or Gravity.END))
            addView(facts, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START))
        }
        fun row(vararg buttons: Button) = LinearLayout(this).apply { buttons.forEach { addView(it, LinearLayout.LayoutParams(0, (64 * density).toInt(), 1f)) } }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setOnApplyWindowInsetsListener { v, i ->
                val bars = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom); i
            }
            addView(stage, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(row(*ways.toTypedArray()))
            addView(row(begin, end))
        })
        show()
        val wanted = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        if (wanted.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) requestPermissions(wanted, 1)
        listen()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("measure", false) && ring == null && talk == null) { finishCall(); Thread { Microphones.measure(applicationContext) }.start(); return }
        remember(intent)
        listen()
    }

    override fun onDestroy() {
        finishCall()
        bell?.close()
        scope.cancel()
        super.onDestroy()
    }

    private val access get() = getSharedPreferences("access", MODE_PRIVATE)

    /** scripts/dev/video-test/call.mjs hands over the address of the doorbell, the tablet's key and those of the people. */
    private fun remember(from: Intent) {
        val given = listOf("url", "key", "people").associateWith { from.getStringExtra(it) }
        if (given.values.any { it == null }) return
        access.edit().clear().apply { given.forEach { (k, v) -> putString(k, v) } }
            .putBoolean("tone", from.getBooleanExtra("tone", false)).putBoolean("camera", from.getBooleanExtra("camera", true)).commit()
    }

    private fun listen() {
        bell?.close()
        there = false
        show()
        val url = access.getString("url", null) ?: return
        bell = Bell(url.replaceFirst("http", "ws"), access.getString("key", "")!!, scope, ::heard) { there = it; show() }.also { it.open() }
    }

    private fun heard(m: JSONObject) {
        when (m.getString("type")) {
            "ring" -> if (talk != null) bell?.say("busy", m.getString("call")) else {
                quiet()
                ring = m
                person = m.getString("person")
                tune = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))?.apply { isLooping = true; play() }
                show()
            }
            "talk" -> { quiet(); talk = m; connect() }
            "gone", "ended" -> finishCall()
            "left" -> scope.launch { delay(3000); if (talk != null && call?.alone != false) finishCall() } // perhaps only the doorbell was lost
        }
    }

    private fun quiet() { tune?.stop(); tune = null; ring = null }

    private fun finishCall() { quiet(); talk = null; hangUp() }

    private fun connect() {
        val talk = talk ?: return
        if (way == Way.HEARING_AID && Sound.hearingAid(this) == null) { way = Way.CLEAR }
        val key = Keys.call(JSONObject(access.getString("people", "{}")!!).optString(person), talk.getString("call"))
        hangUp()
        val now = Call(applicationContext, way, access.getBoolean("tone", false), access.getBoolean("camera", true))
        call = now
        show()
        facts.text = "Verbinde …"
        scope.launch {
            val large = TextureViewRenderer(this@MainActivity)
            val small = TextureViewRenderer(this@MainActivity)
            picture.addView(large, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            own.addView(small, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END))
            runCatching { now.start(talk.getString("url"), talk.getString("token"), key, large, small) }
                .onFailure { Log.e(TAG, "connect", it); if (call === now) { hangUp(); facts.text = "Keine Verbindung: ${it.message}" }; return@launch }
            while (call === now) {
                facts.text = now.facts().also { Log.i(TAG, it.replace("\n", " | ")) }
                delay(2000)
            }
        }
    }

    private fun hangUp() {
        call?.stop()
        call = null
        for (place in listOf(picture, own)) {
            val old = place.getChildAt(0) as? TextureViewRenderer
            place.removeAllViews()
            old?.release()
        }
        show()
    }

    private fun show() {
        begin.visibility = if (ring != null) View.VISIBLE else View.GONE
        end.visibility = if (ring != null || talk != null) View.VISIBLE else View.GONE
        end.text = if (ring != null) "Ablehnen" else "Auflegen"
        ways.forEachIndexed { i, b -> b.alpha = if (Way.entries[i] == way) 1f else 0.45f }
        if (call == null) facts.text = when {
            ring != null -> "Es klingelt: $person"
            !access.contains("url") -> "Kein Zugang. Erst call.mjs ausführen."
            there -> "Bereit, wartet auf einen Anruf"
            else -> "Verbinde mit der Klingel …"
        }
    }

    private fun button(words: String, colour: Long, tap: () -> Unit) = Button(this).apply {
        text = words; textSize = 18f; isAllCaps = false; setTextColor(Color.WHITE); setBackgroundColor(colour.toInt()); setOnClickListener { tap() }
    }
}

const val TAG = "VideoTest"
