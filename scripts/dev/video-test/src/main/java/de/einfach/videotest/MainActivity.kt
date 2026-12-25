package de.einfach.videotest

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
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

/** For the helper, not for her: one video call between two devices, to judge sound and picture. Nothing connects without a tap. */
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
    private var way = Way.CALL

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        remember(intent)
        picture = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        own = FrameLayout(this)
        facts = TextView(this).apply { textSize = 14f; setTextColor(Color.WHITE); setBackgroundColor(0x99000000.toInt()); setPadding(16, 12, 16, 12) }
        begin = button("Verbinden", 0xFF1B6E34) { connect() }
        end = button("Auflegen", 0xFFB3261E) { hangUp() }
        ways = Way.entries.map { w -> button(w.label, 0xFF1D5196) { way = w; if (call != null) connect() else show() } }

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
        way = if (Sound.hearingAid(this) != null) Way.HEARING_AID else Way.CALL
        show()
        val wanted = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        if (wanted.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) requestPermissions(wanted, 1)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        remember(intent)
        show()
    }

    override fun onDestroy() {
        hangUp()
        scope.cancel()
        super.onDestroy()
    }

    /** scripts/dev/video-test/call.mjs hands over the access; it is valid for a day and only for one room. */
    private fun remember(from: Intent) {
        val given = listOf("url", "token", "key").associateWith { from.getStringExtra(it) }
        if (given.values.any { it == null }) return
        getSharedPreferences("access", MODE_PRIVATE).edit().apply { given.forEach { (k, v) -> putString(k, v) } }
            .putBoolean("tone", from.getBooleanExtra("tone", false)).putBoolean("camera", from.getBooleanExtra("camera", true)).commit()
    }

    private fun connect() {
        val access = getSharedPreferences("access", MODE_PRIVATE)
        val url = access.getString("url", null) ?: return run { facts.text = "Kein Zugang. Erst call.mjs ausführen." }
        if (way == Way.HEARING_AID && Sound.hearingAid(this) == null) return run { facts.text = "Kein Hörgerät verbunden." }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return run { facts.text = "Bitte Mikrofon und Kamera erlauben." }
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
            runCatching { now.start(url, access.getString("token", "")!!, access.getString("key", "")!!, large, small) }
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
        begin.visibility = if (call == null) View.VISIBLE else View.GONE
        end.visibility = if (call == null) View.GONE else View.VISIBLE
        ways.forEachIndexed { i, b -> b.alpha = if (Way.entries[i] == way) 1f else 0.45f }
        if (call == null) facts.text = (if (getSharedPreferences("access", MODE_PRIVATE).contains("url")) "Bereit" else "Kein Zugang. Erst call.mjs ausführen.") + "\n${Build.MODEL}"
    }

    private fun button(words: String, colour: Long, tap: () -> Unit) = Button(this).apply {
        text = words; textSize = 18f; isAllCaps = false; setTextColor(Color.WHITE); setBackgroundColor(colour.toInt()); setOnClickListener { tap() }
    }
}

const val TAG = "VideoTest"
