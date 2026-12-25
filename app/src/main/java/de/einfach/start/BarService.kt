package de.einfach.start

import android.accessibilityservice.AccessibilityService
import android.view.KeyEvent
import android.accessibilityservice.AccessibilityServiceInfo
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.PowerManager
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Color as Tone

/**
 * Lays our own buttons exactly over Android's navigation bar in every app. Where an app hides that
 * bar (full-screen video), the floating Start button takes over. Being an accessibility service,
 * it is restarted by the system itself, and no app can hide it.
 */
@SuppressLint("AccessibilityPolicy")
class BarService : AccessibilityService() {
    companion object {
        var instance by mutableStateOf<BarService?>(null)

        /** The keyboard brings Android's bar back even on our own pages, so there ours has to cover it too. */
        var typing = false
            set(value) {
                field = value
                instance?.update()
            }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var bar: LinearLayout? = null

    /** Whether Android's own bar is on screen right now. */
    var systemBarVisible = true
        private set

    /** Takes everything off before the screen can come back on with the lock screen. */
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            refuseQuestion()
            update()
        }
    }

    override fun onServiceConnected() {
        App.ready(this)
        if (Safe.on) return // Android's own bar stays
        instance = this
        registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
        addBar()
        // Repaint when sound output or a call changes.
        scope.launch {
            snapshotFlow { listOf(Sound.hearingAidOn, Sound.connected, Sound.callAloud, Config.now, Phone.inCall, Sound.onHearingAid, Sound.waiting, Both.wanted, Nav.current, AlarmService.playing, Aloud.state, Listen.state) }
                .collect { fill(); update() }
        }
        scope.launch { snapshotFlow { Keyboard.connected }.collect(::watchKeys) }
        scope.launch {
            snapshotFlow { Sound.presses }.drop(1).collectLatest {
                try {
                    if (!HomeButton.launcherVisible && !Calls.fullScreen) showLevel()
                    delay(2500)
                } finally {
                    hideLevel()
                }
            }
        }
        scope.launch {
            val power = getSystemService(PowerManager::class.java)
            while (true) {
                if (!HomeButton.launcherVisible && power.isInteractive) look()
                delay(500)
            }
        }
    }

    private val closer = CloseApps(this)

    private fun back() {
        if (!TypingService.hideRow()) performGlobalAction(GLOBAL_ACTION_BACK)
        else launch {
            delay(300) // until Android knows that it is gone
            performGlobalAction(GLOBAL_ACTION_BACK)
        }
    }

    fun closeApps() { launch { closer.run() } }
    fun report() = Report.start(this)

    /** Goes on while other apps are in front. */
    fun launch(what: suspend CoroutineScope.() -> Unit) = scope.launch(block = what)

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (instance == null) return
        val pkg = event?.packageName?.toString()
        // Only real pages: signs and bars of ours lie over other apps.
        if (pkg != null && (pkg != packageName || HomeButton.launcherVisible)) Diary.app(this, pkg)
        look()
    }

    /** Asks Android whether its bar is showing; there is no event for a video going full screen. */
    private fun look() {
        if (bar == null) addBar() // Android had no measurements yet, e.g. right after turning the screen
        systemBarVisible = windows.currentWindowMetrics.windowInsets.isVisible(WindowInsets.Type.navigationBars())
        update()
    }
    override fun onInterrupt() = Unit

    /** On an attached keyboard nothing opens an app. Everything else goes on as if we were not there. */
    override fun onKeyEvent(event: KeyEvent) = Keyboard.leadsAway(event)

    /** Keys pass through here only while there is a keyboard, as each of them waits for us. */
    private fun watchKeys(on: Boolean) {
        val keys = AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        serviceInfo = serviceInfo?.apply { flags = if (on) flags or keys else flags and keys.inv() } ?: return
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (instance == null) return
        removeBar()
        addBar()
    }

    override fun onDestroy() {
        instance = null
        runCatching { unregisterReceiver(screenOff) }
        scope.cancel()
        hideLevel()
        removeBar()
        HomeButton.refresh(applicationContext)
        super.onDestroy()
    }

    private val windows get() = getSystemService(WindowManager::class.java)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun addBar() {
        val height = windows.currentWindowMetrics.windowInsets
            .getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
        if (height < dp(32)) return // swipe navigation: there is no button bar to replace
        val view = LinearLayout(this).apply {
            setPadding(dp(if (small) 3 else 10), dp(3), dp(if (small) 3 else 10), dp(3))
            setBackgroundColor(0xFFE3E7F0.toInt())
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            title = "Einfach Start Leiste"
        }
        if (runCatching { windows.addView(view, params) }.isSuccess) bar = view
        fill()
        update()
    }

    private fun removeBar() {
        bar?.let { runCatching { windows.removeView(it) } }
        bar = null
    }

    private var levelView: View? = null

    /** The same volume display as on the home screen, at the top, where no app has its buttons for calls and films. */
    private fun showLevel() {
        hideLevel()
        val view = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(14))
            background = GradientDrawable().apply { setColor(0xFF1A1C22.toInt()); cornerRadius = dp(28).toFloat() }
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_speaker)
                contentDescription = "Lautstärke ${Sound.level} von ${Sound.levels}"
            }, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(10) })
            repeat(Sound.levels) { i ->
                addView(View(context).apply {
                    background = GradientDrawable().apply {
                        setColor(if (i < Sound.level) 0xFF7FDB95.toInt() else 0xFF4A4D57.toInt())
                        cornerRadius = dp(6).toFloat()
                    }
                }, LinearLayout.LayoutParams(0, dp(26), 1f).apply { marginStart = dp(5) })
            }
        }
        val screen = windows.currentWindowMetrics
        val params = WindowManager.LayoutParams(
            (screen.bounds.width() - dp(24)).coerceAtMost(dp(560)), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            fitInsetsTypes = 0
            y = screen.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()).top + dp(12)
            title = "Einfach Start Lautstärke"
        }
        if (runCatching { windows.addView(view, params) }.isSuccess) levelView = view
    }

    private fun hideLevel() {
        levelView?.let { runCatching { windows.removeView(it) } }
        levelView = null
    }

    val covering get() = bar != null && Config.now.barInApps && systemBarVisible

    fun update() {
        if (own != HomeButton.launcherVisible) fill()
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        // Only drawn see-through instead of removed: a removed window would no longer hear about the bar.
        val here = if (HomeButton.launcherVisible) typing else covering
        val show = here && !Calls.fullScreen && !locked
        bar?.let { v ->
            if ((v.alpha == 1f) != show) {
                v.alpha = if (show) 1f else 0f
                val p = v.layoutParams as WindowManager.LayoutParams
                val pass = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                p.flags = if (show) p.flags and pass.inv() else p.flags or pass
                runCatching { windows.updateViewLayout(v, p) }
            }
        }
        HomeButton.refresh(this)
    }

    /** Whether the bar was last filled for a page of ours. */
    private var own = false

    private fun fill() {
        val v = bar ?: return
        v.removeAllViews()
        val blue = 0xFF0B57D0.toInt()
        val green = 0xFF146C2E.toInt()
        val red = 0xFFB3261E.toInt()
        val hangUp = { button(v, "hangup", "Auflegen", R.drawable.ic_hangup, red) { Phone.hangUp(this) } }
        if (Phone.inCall && "close" !in Config.now.bar) hangUp()
        own = HomeButton.launcherVisible
        Config.now.bar.forEachIndexed { i, name ->
            if (i > 0 && !small && barGroup(name) != barGroup(Config.now.bar[i - 1])) gap(v)
            when (name) {
                "start" -> button(v, name, "Start", R.drawable.ic_home, blue) { goHome(this) }
                "back" -> button(v, name, "Zurück", R.drawable.ic_back, null) { back() }
                // Closing the call's app would not help her; the same place ends the call instead.
                "close" -> if (Phone.inCall) hangUp() else button(v, name, "Alles zu", R.drawable.ic_close_all, null, Red) { closeApps() }
                "report" -> button(v, name, "Problem", R.drawable.ic_report, null) { report() }
                "hearing" -> button(v, name, "Hörgerät", R.drawable.ic_hearing, if (Sound.onHearingAid) green else red, waiting = Sound.waiting) { Sound.useHearingAid(true) }
                "speaker" -> button(v, name, "Lautsprecher", R.drawable.ic_speaker, if (Sound.onSpeaker) green else red, onHold = if (Sound.onHearingAid && !Both.wanted) Both::start else null) { Sound.useHearingAid(false) }
                "quieter" -> button(v, name, "Leiser", R.drawable.ic_quieter, null) { Sound.quieter() }
                "louder" -> button(v, name, "Lauter", R.drawable.ic_louder, null) { Sound.louder() }
            }
            // Over a page of ours, while she types, only what the page needs. The places stay.
            if (own && !barShows(name)) v.getChildAt(v.childCount - 1).visibility = View.INVISIBLE
        }
    }

    private val upright get() = !small && resources.configuration.screenWidthDp <= 1000
    private val small get() = resources.configuration.screenWidthDp < 600

    private fun gap(parent: LinearLayout) = parent.addView(View(this), LinearLayout.LayoutParams(dp(14), 1))

    /** [color] is a strong colour; without one the button is pale in [tone]. */
    private fun button(parent: LinearLayout, name: String, label: String, icon: Int, color: Int?, tone: Tone = Blue, waiting: Boolean = false, onHold: (() -> Unit)? = null, onClick: () -> Unit) {
        val ink = if (color == null) deep(tone).toArgb() else Color.WHITE
        // Held upright there is only room for the words that are really needed.
        val word = !small && (barGroup(name) == 1 || name == "hangup" || barGroup(name) == 0 && name != "report" && !upright)
        val (before, after) = joined(name)
        val left = if (before) 0f else dp(24).toFloat()
        val right = if (after) 0f else dp(24).toFloat()
        fun shape(fill: Int) = GradientDrawable().apply {
            setColor(fill)
            cornerRadii = floatArrayOf(left, left, right, right, right, right, left, left)
        }
        val b = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = RippleDrawable(ColorStateList.valueOf(if (color == null) ink and 0x33FFFFFF else 0x40FFFFFF), shape(color ?: pale(tone).toArgb()), null)
            contentDescription = label
            // Like the bar on the home screen: symbols alone on the phone, with a word on the tablet (volume and "Problem" never).
            addView(if (waiting) circle(ink) else ImageView(context).apply {
                setImageResource(icon)
                setColorFilter(ink)
            }, LinearLayout.LayoutParams(dp(if (word) 28 else 40), dp(if (word) 28 else 40)).apply { if (word) marginEnd = dp(8) })
            if (word) addView(TextView(context).apply {
                text = label
                maxLines = 1
                setTextColor(ink)
                typeface = resources.getFont(R.font.open_sans)
                fontVariationSettings = "'wght' 700"
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, if (resources.configuration.screenWidthDp > 1000) 19f else 14f)
            })
            setOnClickListener { onClick() }
            if (barGroup(name) != 2) onlyMeant(shape(HoldFill.toArgb()), onHold)
        }
        parent.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, if (upright && word) 1.8f else barWeight(name, small)).apply { marginStart = if (before) 0 else dp(3); marginEnd = if (after) 0 else dp(3) })
    }
}

/** The loading circle, over other apps. */
fun Context.circle(ink: Int) = ProgressBar(this).apply { indeterminateTintList = ColorStateList.valueOf(ink) }

/** The same as [Modifier.onlyMeant] and [Modifier.holding] for buttons over other apps. */
@SuppressLint("ClickableViewAccessibility") // it only takes taps away
fun View.onlyMeant(filled: Drawable? = null, onHold: (() -> Unit)? = null) {
    val filling = onHold?.let {
        val fill = ClipDrawable(filled, Gravity.START, ClipDrawable.HORIZONTAL)
        foreground = fill
        ValueAnimator.ofInt(0, 10_000).apply {
            startDelay = HOLD_BEGINS
            duration = HOLD - HOLD_BEGINS
            interpolator = null
            addUpdateListener { a -> fill.level = a.animatedValue as Int }
        }
    }
    // The time decides; animations may be switched off on the device.
    val held = Runnable { onHold?.invoke() }
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> if (filling != null) { filling.start(); v.postDelayed(held, HOLD) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { filling?.cancel(); v.removeCallbacks(held); v.foreground?.level = 0 }
        }
        stray(v, e)
    }
}

/** True: this was no real tap, and the button does not get to know of it. */
private fun stray(v: View, e: MotionEvent): Boolean =
    if (e.actionMasked != MotionEvent.ACTION_UP || Touch.meant(e.eventTime - e.downTime)) false
    else {
        v.onTouchEvent(MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL })
        true
    }

/**
 * The way Android's own home button goes. Started like an ordinary app, the home page would exist a second time
 * beside the real one, and both would answer every tap: two listening windows, for example, that disturb each other.
 */
fun goHome(context: Context) {
    Nav.home()
    if (BarService.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) == true) return
    Apps.start(
        context, Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
    )
}
