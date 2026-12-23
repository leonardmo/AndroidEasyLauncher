package de.einfach.start

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.PowerManager
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** The floating "Start" button: the way home where our bar cannot be, such as full-screen video. Never on the lock screen. */
@SuppressLint("StaticFieldLeak") // only ever holds the application context
object HomeButton {
    private var view: View? = null
    private var owner: WindowManager? = null
    private var shownState: Any? = null
    private var shownCount = 0
    var launcherVisible = false

    /** Redraws only when the number of new messages changed. */
    fun onNotices(context: Context) {
        if (view != null && Notices.visible.size != shownCount) refresh(context)
    }

    /** Shows the button wherever our bar is not visible; does nothing if it is already right. */
    fun refresh(context: Context) {
        val service = BarService.instance
        val c: Context = service ?: context.applicationContext
        val awake = c.getSystemService(PowerManager::class.java).isInteractive &&
            !c.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val wanted = awake && !launcherVisible && !Calls.fullScreen && Config.now.barInApps && service?.covering != true &&
            (service != null || Settings.canDrawOverlays(c))
        val state = if (wanted) Triple(service, Notices.visible.size, Config.now.startButtonLeft) else null
        if (state == shownState) return
        view?.let { old -> runCatching { owner?.removeView(old) } }
        view = null
        shownState = null
        if (state == null) return
        shownCount = Notices.visible.size
        val wm = c.getSystemService(WindowManager::class.java)
        val v = build(c)
        val side = if (Config.now.startButtonLeft) Gravity.START else Gravity.END
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            if (service != null) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            else WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = side or Gravity.CENTER_VERTICAL }
        if (runCatching { wm.addView(v, params) }.isSuccess) {
            view = v
            owner = wm
            shownState = state
        }
    }

    private fun build(c: Context): View {
        fun dp(v: Int) = (v * c.resources.displayMetrics.density).toInt()
        val r = dp(20).toFloat()
        return LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(14), dp(12), dp(14))
            alpha = 0.9f
            background = GradientDrawable().apply {
                orientation = GradientDrawable.Orientation.TOP_BOTTOM
                colors = if (shownCount > 0) intArrayOf(0xFFD0453C.toInt(), 0xFFA31F18.toInt())
                else intArrayOf(0xFF2A62AB.toInt(), 0xFF1D5196.toInt())
                setStroke(dp(2), Color.WHITE)
                cornerRadii = if (Config.now.startButtonLeft) floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
                else floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
            }
            contentDescription = "Zurück zur Startseite"
            addView(ImageView(c).apply { setImageResource(R.drawable.ic_home) }, dp(44), dp(44))
            addView(TextView(c).apply {
                text = if (shownCount > 0) "Start\n$shownCount neu" else "Start"
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f)
            })
            setOnClickListener { goHome(c) }
        }
    }
}
