package de.einfach.start

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.res.Resources
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.SystemClock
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
import androidx.compose.ui.graphics.Color as Tone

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
        try {
            // Closing WhatsApp could end the call that is going on in it.
            if (service.getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL) {
                val sign = service.showSign("Bitte erst auflegen", R.drawable.ic_hangup, waiting = false)
                delay(SIGN_TIME)
                service.hideSign(sign)
                return
            }
            if (!service.ask("Alles schließen?", R.drawable.ic_close_all, Red)) return
            // One sign for all of it: the circle while it works, then what came of it.
            val sign = service.showSign("", R.drawable.ic_close_all)
            try {
                val done = clear()
                Diary.note("Alles zu", if (done) "geschlossen" else "GING NICHT")
                goHome(service)
                delay(400)
                sign?.say(if (done) "Alles geschlossen" else "Das ging leider nicht")
                delay(SIGN_TIME)
            } finally {
                service.hideSign(sign)
            }
        } finally {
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

private var question: CompletableDeferred<Boolean>? = null

/** The screen went dark: nobody is there to answer. */
fun refuseQuestion() { question?.complete(false) }

/** A question over whatever is open. It waits for her answer; only a call or an alarm takes it away. */
suspend fun AccessibilityService.ask(text: String, icon: Int, yes: Tone): Boolean {
    fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    val answer = CompletableDeferred<Boolean>().also { question = it }
    val sign = showSign(text, icon, waiting = false) {
        fun choice(word: String, fill: Int, ink: Int, meant: Boolean) = TextView(this@ask).apply {
            this.text = word
            gravity = Gravity.CENTER
            setTextColor(ink)
            typeface = resources.getFont(R.font.open_sans)
            fontVariationSettings = "'wght' 700"
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 30f)
            background = GradientDrawable().apply { setColor(fill); cornerRadius = dp(28).toFloat() }
            setOnClickListener { answer.complete(meant) }
            onlyMeant()
        }
        val row = LinearLayout(context).apply {
            addView(choice("Nein", pale(Blue).toArgb(), deep(Blue).toArgb(), false), LinearLayout.LayoutParams(dp(150), dp(100)))
            addView(choice("Ja", yes.toArgb(), Color.WHITE, true), LinearLayout.LayoutParams(dp(150), dp(100)).apply { marginStart = dp(24) })
        }
        addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(36) })
    }
    return try {
        while (!answer.isCompleted) {
            if (Calls.fullScreen || Calls.ringing != null || AlarmService.playing is Playing.Ringing) answer.complete(false)
            withTimeoutOrNull(300) { answer.join() }
        }
        answer.await()
    } finally {
        question = null
        hideSign(sign)
    }
}

/** How long a sign can be read. The same for all of them; if the work behind one takes longer, it stays until that is done. */
const val SIGN_TIME = 3000L

/** Covers the screen while something is pressed in another app, so that nothing flickers and she knows what happens. */
class Sign(context: Context, text: String, icon: Int, waiting: Boolean) : LinearLayout(context) {
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private val words = TextView(context)
    private val circle = context.circle(Blue.toArgb())
    private val since = SystemClock.uptimeMillis()

    /** What is still missing of the time to read it. */
    val left get() = (since + SIGN_TIME - SystemClock.uptimeMillis()).coerceAtLeast(0)

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        setBackgroundColor(Paper.toArgb())
        addView(ImageView(context).apply {
            setImageResource(icon)
            setColorFilter(deep(Blue).toArgb())
        }, LayoutParams(dp(96), dp(96)))
        words.apply {
            this.text = text
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(20), dp(24), 0)
            setTextColor(Ink.toArgb())
            typeface = resources.getFont(R.font.open_sans)
            fontVariationSettings = "'wght' 700"
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 30f)
        }
        addView(words)
        if (waiting) addView(circle, LayoutParams(dp(72), dp(72)).apply { topMargin = dp(24) })
    }

    /** The work is over; the circle leaves its place empty, so that nothing jumps. */
    fun say(text: String) {
        words.text = text
        circle.visibility = View.INVISIBLE
    }
}

fun AccessibilityService.showSign(text: String, icon: Int, waiting: Boolean = true, buttons: (LinearLayout.() -> Unit)? = null): Sign? {
    val view = Sign(this, text, icon, waiting)
    buttons?.invoke(view)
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

/** The work is done: takes the sign off once it could be read, and the page underneath has had its moment to disappear. */
fun AccessibilityService.hideSignSoon(sign: Sign?) {
    sign ?: return
    // What lies underneath cannot be seen, so it must not be tapped either.
    val p = sign.layoutParams as WindowManager.LayoutParams
    p.flags = p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
    runCatching { getSystemService(WindowManager::class.java).updateViewLayout(sign, p) }
    sign.postDelayed({ hideSign(sign) }, sign.left.coerceAtLeast(500))
}
