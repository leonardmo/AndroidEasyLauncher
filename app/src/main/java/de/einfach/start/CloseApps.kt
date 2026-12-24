package de.einfach.start

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.res.Resources
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.PixelFormat
import android.media.AudioManager
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Closes everything with one tap. No app may close another one, so this presses "Alle schließen" on
 * Android's own page of recent apps. A sign covers the screen meanwhile, so that nothing flickers.
 */
class CloseApps(private val service: AccessibilityService) {
    private var running = false

    suspend fun run() {
        if (running) return
        running = true
        HomeButton.paused = true
        HomeButton.refresh(service)
        var sign: View? = null
        try {
            // Closing WhatsApp could end the call that is going on in it.
            if (service.getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL) {
                sign = service.showSign("Bitte erst auflegen", R.drawable.ic_hangup)
                delay(2500)
                return
            }
            if (!service.ask("Alles schließen?", R.drawable.ic_close_all)) return
            sign = service.showSign("Apps werden geschlossen", R.drawable.ic_close_all)
            val done = clear()
            goHome(service)
            delay(400)
            service.hideSign(sign)
            sign = service.showSign(if (done) "Alles geschlossen" else "Das ging leider nicht", R.drawable.ic_close_all)
            delay(1500)
        } finally {
            service.hideSign(sign)
            running = false
            HomeButton.paused = false
            HomeButton.refresh(service)
        }
    }

    private suspend fun clear(): Boolean {
        if (!service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)) return false
        repeat(30) { i ->
            delay(150)
            // Not "the active window": that is our own bar, because it was touched last.
            val page = service.windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .firstNotNullOfOrNull { w -> w.root?.takeIf { it.packageName == recentsPackage } } ?: return@repeat
            val button = page.findAccessibilityNodeInfosByViewId("$recentsPackage:id/clear_all").firstOrNull { it.isEnabled }
            if (button?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) {
                delay(900) // the apps leave one after the other
                return true
            }
            if (nothingOpen.any { page.findAccessibilityNodeInfosByText(it).isNotEmpty() }) return true
            // Google's page has the button at the far end of the list.
            if (i % 3 == 2) scrollable(page)?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
        }
        return false
    }

    private fun scrollable(n: AccessibilityNodeInfo): AccessibilityNodeInfo? =
        if (n.isScrollable) n else (0 until n.childCount).firstNotNullOfOrNull { i -> n.getChild(i)?.let(::scrollable) }

    private val nothingOpen = listOf("Keine kürzlich verwendeten", "No recent")

    @SuppressLint("DiscouragedApi") // the only place where Android says which app shows the recent apps
    private val recentsPackage = Resources.getSystem().run {
        val id = getIdentifier("config_recentsComponentName", "string", "android")
        if (id == 0) null else ComponentName.unflattenFromString(getString(id))?.packageName
    }
}

/** A question over whatever is open. No answer for a while means no: the button may have been brushed by accident. */
private suspend fun AccessibilityService.ask(text: String, icon: Int): Boolean {
    fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    val answer = CompletableDeferred<Boolean>()
    val sign = showSign(text, icon) {
        fun choice(word: String, fill: Int, ink: Int, yes: Boolean) = TextView(this@ask).apply {
            this.text = word
            gravity = Gravity.CENTER
            setTextColor(ink)
            typeface = resources.getFont(R.font.open_sans)
            fontVariationSettings = "'wght' 700"
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 30f)
            background = GradientDrawable().apply { setColor(fill); cornerRadius = dp(28).toFloat() }
            setOnClickListener { answer.complete(yes) }
            onlyMeant()
        }
        val row = LinearLayout(context).apply {
            addView(choice("Nein", pale(Blue).toArgb(), deep(Blue).toArgb(), false), LinearLayout.LayoutParams(dp(150), dp(100)))
            addView(choice("Ja", Red.toArgb(), Color.WHITE, true), LinearLayout.LayoutParams(dp(150), dp(100)).apply { marginStart = dp(24) })
        }
        addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(36) })
    }
    return try {
        withTimeoutOrNull(10_000) { answer.await() } == true
    } finally {
        hideSign(sign)
    }
}

/** Covers the screen while something is pressed in another app, so that nothing flickers and she knows what happens. */
fun AccessibilityService.showSign(text: String, icon: Int, buttons: (LinearLayout.() -> Unit)? = null): View? {
    fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    val view = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setBackgroundColor(Paper.toArgb())
        addView(ImageView(context).apply {
            setImageResource(icon)
            setColorFilter(deep(Blue).toArgb())
        }, LinearLayout.LayoutParams(dp(96), dp(96)))
        addView(TextView(context).apply {
            this.text = text
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(20), dp(24), 0)
            setTextColor(Ink.toArgb())
            typeface = resources.getFont(R.font.open_sans)
            fontVariationSettings = "'wght' 700"
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 30f)
        })
        buttons?.invoke(this)
    }
    val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        // Not touchable, or Android would no longer tell us about the page underneath.
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or (if (buttons == null) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0) or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        fitInsetsTypes = 0
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        title = "Einfach Start Schild"
    }
    val windows = getSystemService(WindowManager::class.java)
    return view.takeIf { runCatching { windows.addView(it, params) }.isSuccess }
}

fun AccessibilityService.hideSign(view: View?) {
    if (view != null) runCatching { getSystemService(WindowManager::class.java).removeView(view) }
}

/** After going back: the page underneath needs a moment to disappear. */
fun BarService.hideSignSoon(view: View?) {
    if (view != null) view.postDelayed({ hideSign(view) }, 500)
}
