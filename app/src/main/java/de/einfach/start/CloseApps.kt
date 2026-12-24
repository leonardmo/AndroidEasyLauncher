package de.einfach.start

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.res.Resources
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
import kotlinx.coroutines.delay

/**
 * Closes everything with one tap. No app may close another one, so this presses "Alle schließen" on
 * Android's own page of recent apps. A sign covers the screen meanwhile, so that nothing flickers.
 */
class CloseApps(private val service: AccessibilityService) {
    var running = false; private set

    suspend fun run() {
        if (running) return
        running = true
        HomeButton.paused = true
        HomeButton.refresh(service)
        HomeButton.refresh(service)
        var sign: View? = null
        try {
            // Closing WhatsApp could end the call that is going on in it.
            if (service.getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL) {
                sign = show("Bitte erst auflegen", R.drawable.ic_hangup)
                delay(2500)
                return
            }
            sign = show("Apps werden geschlossen", R.drawable.ic_close_all)
            val done = clear()
            goHome(service)
            delay(400)
            hide(sign)
            sign = show(if (done) "Alles geschlossen" else "Das ging leider nicht", R.drawable.ic_close_all)
            delay(1500)
        } finally {
            hide(sign)
            running = false
            HomeButton.paused = false
            HomeButton.refresh(service)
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

    private fun show(text: String, icon: Int): View? {
        fun dp(v: Int) = (v * service.resources.displayMetrics.density).toInt()
        val view = LinearLayout(service).apply {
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
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Not touchable, or Android would no longer tell us about the page underneath.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            title = "Einfach Start Schließen"
        }
        val windows = service.getSystemService(WindowManager::class.java)
        return view.takeIf { runCatching { windows.addView(it, params) }.isSuccess }
    }

    private fun hide(view: View?) {
        if (view != null) runCatching { service.getSystemService(WindowManager::class.java).removeView(view) }
    }
}
