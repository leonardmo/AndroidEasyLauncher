package de.einfach.start

import android.accessibilityservice.AccessibilityService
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
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.PowerManager
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Lays our own buttons exactly over Android's navigation bar in every app. Where an app hides that
 * bar (full-screen video), the floating Start button takes over. Being an accessibility service,
 * it is restarted by the system itself, and no app can hide it.
 */
@SuppressLint("AccessibilityPolicy")
class BarService : AccessibilityService() {
    companion object {
        var instance by mutableStateOf<BarService?>(null)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var bar: LinearLayout? = null

    /** Whether Android's own bar is on screen right now. */
    var systemBarVisible = true
        private set

    /** Takes everything off before the screen can come back on with the lock screen. */
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = update()
    }

    override fun onServiceConnected() {
        instance = this
        registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
        RemoteHelp.connect(this)
        addBar()
        // Repaint when sound output or the number of messages changes.
        scope.launch {
            snapshotFlow { listOf(Sound.hearingAidOn, Sound.connected, Notices.visible.size, Config.now, Phone.inCall) }
                .collect { fill(); update() }
        }
        scope.launch {
            val power = getSystemService(PowerManager::class.java)
            while (true) {
                if (!HomeButton.launcherVisible && power.isInteractive) look()
                delay(500)
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = look()

    /** Asks Android whether its bar is showing; there is no event for a video going full screen. */
    private fun look() {
        systemBarVisible = windows.currentWindowMetrics.windowInsets.isVisible(WindowInsets.Type.navigationBars())
        update()
    }
    override fun onInterrupt() = Unit

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        removeBar()
        addBar()
    }

    override fun onDestroy() {
        instance = null
        runCatching { unregisterReceiver(screenOff) }
        scope.cancel()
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
            setBackgroundColor(0xFFF4F1EA.toInt())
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

    val covering get() = bar != null && Config.now.barInApps && systemBarVisible

    fun update() {
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        // Only drawn see-through instead of removed: a removed window would no longer hear about the bar.
        val show = covering && !HomeButton.launcherVisible && !Calls.fullScreen && !locked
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

    private fun fill() {
        val v = bar ?: return
        v.removeAllViews()
        val news = Notices.visible.size
        val blue = 0xFF1D5196.toInt()
        val green = 0xFF1A7440.toInt()
        val red = 0xFFB3261E.toInt()
        val on = Sound.hearingAidOn
        if (Phone.inCall) button(v, "Auflegen", R.drawable.ic_hangup, red) { Phone.hangUp(this) }
        Config.now.bar.forEachIndexed { i, name ->
            if (i > 0 && !small && barGroup(name) != barGroup(Config.now.bar[i - 1])) gap(v)
            when (name) {
                "start" -> button(
                    v, if (news == 0 || small) "Start" else "Start · $news neu",
                    R.drawable.ic_home, if (news > 0 && !small) red else blue,
                ) { goHome(this) }
                "back" -> button(v, "Zurück", R.drawable.ic_back, null) { performGlobalAction(GLOBAL_ACTION_BACK) }
                "hearing" -> button(v, "Hörgerät", R.drawable.ic_hearing, if (on) green else null) { Sound.useHearingAid(true) }
                "speaker" -> button(v, "Lautsprecher", R.drawable.ic_speaker, if (on) null else green) { Sound.useHearingAid(false) }
                "quieter" -> button(v, "Leiser", R.drawable.ic_quieter, null) { Sound.quieter() }
                "louder" -> button(v, "Lauter", R.drawable.ic_louder, null) { Sound.louder() }
            }
        }
    }

    private val small get() = resources.configuration.screenWidthDp < 600

    private fun gap(parent: LinearLayout) = parent.addView(View(this), LinearLayout.LayoutParams(dp(14), 1))

    private fun button(parent: LinearLayout, label: String, icon: Int, color: Int?, onClick: () -> Unit) {
        val ink = if (color == null) 0xFF163D70.toInt() else Color.WHITE
        val shape = GradientDrawable().apply {
            setColor(color ?: 0xFFE2E8F1.toInt())
            cornerRadius = dp(14).toFloat()
            if (color == null) setStroke(dp(1), 0xFFB2C4DB.toInt())
        }
        val b = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = RippleDrawable(ColorStateList.valueOf(if (color == null) 0x331D5196 else 0x40FFFFFF), shape, null)
            contentDescription = label
            // Like the bar on the home screen: symbols alone on the phone, with a word on the tablet.
            addView(ImageView(context).apply {
                setImageResource(icon)
                setColorFilter(ink)
            }, LinearLayout.LayoutParams(dp(if (small) 40 else 28), dp(if (small) 40 else 28)).apply { if (!small) marginEnd = dp(8) })
            if (!small) addView(TextView(context).apply {
                text = label
                maxLines = 1
                setTextColor(ink)
                typeface = resources.getFont(R.font.open_sans)
                fontVariationSettings = "'wght' 700"
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, if (resources.configuration.screenWidthDp > 1000) 19f else 14f)
            })
            setOnClickListener { onClick() }
        }
        parent.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginStart = dp(3); marginEnd = dp(3) })
    }
}

fun goHome(context: Context) {
    Apps.start(
        context, Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
    )
}
