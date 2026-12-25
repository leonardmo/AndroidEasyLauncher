package de.einfach.start

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.concurrent.thread

/** One end of the app: when, and whether it broke, or was told to try again. */
data class End(val time: Long, val broke: Boolean, val again: Boolean = false)

/** Has it broken so often lately that starting as usual is pointless? */
fun keepsBreaking(ends: List<End>, now: Long) =
    ends.sortedByDescending { it.time }.takeWhile { !it.again && now - it.time < 10 * 60_000 }.count { it.broke } >= 3

/**
 * After a single crash of the home app Android forgets that it is the home app and asks "Select a Home app", and after two
 * it leaves the bar off. So the app never lets Android see a crash: it writes it down and ends by itself, and Android
 * simply starts it again. If that does not help, only a page with the bare necessities opens ([on]).
 * Nothing here may need free storage: how the app ended before is remembered by Android.
 */
object Safe {
    private const val BROKE = 77
    private const val AGAIN = 78
    private const val BROKE_NATIVE = 79

    /** Only the page with the bare necessities; nothing else of the app is started. */
    var on = false; private set

    /** For the diary, which opens after this. */
    val news = mutableListOf<String>()

    private external fun watch(file: String, status: Int)

    fun init(c: Context) {
        Thread.setDefaultUncaughtExceptionHandler { _, why ->
            runCatching { Diary.crash(why) }
            leave(BROKE)
        }
        runCatching {
            val note = File(c.createDeviceProtectedStorageContext().filesDir, "native.txt")
            if (note.exists()) {
                news += "ABSTURZ in einer Bibliothek: ${note.readText()}"
                note.delete()
            }
            System.loadLibrary("safe")
            watch(note.path, BROKE_NATIVE)
        }.onFailure { news += "ABSTURZSCHUTZ FEHLT: $it" }
        on = runCatching {
            // What an update may have repaired does not count any more.
            val since = c.packageManager.getPackageInfo(c.packageName, 0).lastUpdateTime
            val ends = c.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 16)
                .filter { it.processName == c.packageName && it.timestamp > since }.map { End(it.timestamp, broke(it), it.reason == ApplicationExitInfo.REASON_EXIT_SELF && it.status == AGAIN) }
            keepsBreaking(ends, System.currentTimeMillis())
        }.getOrDefault(false)
        if (!on) return
        news += "NOTBETRIEB: zu oft abgestürzt"
        // Perhaps it was only for a while. Tried where she does not see it, never while she is using the page.
        val start = SystemClock.elapsedRealtime()
        c.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { if (SystemClock.elapsedRealtime() - start > 10 * 60_000) again() }
        }, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }

    fun broke(e: ApplicationExitInfo) = e.reason == ApplicationExitInfo.REASON_CRASH || e.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
        e.reason == ApplicationExitInfo.REASON_ANR || e.reason == ApplicationExitInfo.REASON_EXIT_SELF && (e.status == BROKE || e.status == BROKE_NATIVE)

    /** Ends the app; Android opens the home page anew, as usual. */
    fun again() = leave(AGAIN)

    private fun leave(status: Int) {
        // Some library might not let go when the app ends.
        thread(isDaemon = true) { Thread.sleep(1500); Process.killProcess(Process.myPid()) }
        Runtime.getRuntime().halt(status)
    }
}

/** Uses only what comes with Android, so that calling, WhatsApp and remote help work whatever is broken here. */
@Composable
fun SafePage() {
    val context = LocalContext.current
    fun there(pkg: String) = context.packageManager.getLaunchIntentForPackage(pkg) != null
    Column(
        Modifier.fillMaxSize().backdrop().safeDrawingPadding().padding(16.dp),
        Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        val wide = Modifier.widthIn(max = 700.dp).fillMaxWidth()
        Title("Etwas ist kaputt.")
        if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
            BigButton("Anrufen", wide.weight(1f, fill = false).height(150.dp), R.drawable.ic_call, Green, size = 34) { Apps.start(context, Intent(Intent.ACTION_DIAL)) }
        }
        if (there(Tiles.WHATSAPP)) BigButton("WhatsApp", wide.height(110.dp), R.drawable.ic_chat, size = 30) { Apps.launch(context, Tiles.WHATSAPP) }
        BigButton("Neu versuchen", wide.height(110.dp), R.drawable.ic_home, size = 30) { Safe.again() }
        Spacer(Modifier.height(10.dp))
        if (there(RemoteHelp.HOST)) BigButton("Fernhilfe", wide, R.drawable.ic_remote) { Apps.launch(context, RemoteHelp.HOST) }
        BigButton("Einstellungen", wide) { Apps.start(context, Intent(Settings.ACTION_SETTINGS)) }
        // For the helper: a repaired version may be the only way out of this page.
        BigButton("Neue Version", wide, enabled = !Update.busy, note = Update.state) { Update.check(context, then = true) }
        if (Update.busy) Circle(28.dp)
    }
}
