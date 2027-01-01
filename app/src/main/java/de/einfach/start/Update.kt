package de.einfach.start

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import java.time.LocalDateTime
import kotlin.concurrent.thread

/** A version offered for download: its number and where the file is. */
data class Release(val code: Long, val url: String, val size: Long)

/** The newest release as GitHub describes it; null if it is not newer than [installed] or has no file of ours. */
fun newerRelease(json: String, installed: Long, repository: String = Update.REPOSITORY): Release? {
    val o = JSONObject(json)
    val code = o.optString("tag_name").removePrefix("v").toLongOrNull() ?: return null
    if (code <= installed) return null
    val assets = o.optJSONArray("assets") ?: return null
    for (i in 0 until assets.length()) {
        val a = assets.getJSONObject(i)
        val url = a.optString("browser_download_url")
        if (a.optString("name").endsWith(".apk") && url.startsWith("https://github.com/$repository/releases/download/")) {
            return Release(code, url, a.optLong("size"))
        }
    }
    return null
}

/**
 * A new version without a cable: the newest release of the repository on GitHub (`scripts/release.sh` makes one) is
 * downloaded and handed to Android. Only a helper starts it, in the settings or on the page of [Safe], usually over TeamViewer.
 * Android installs it only if it is signed with the same key as this one. Where Android allows it the app is replaced
 * without a question, otherwise its own window asks once ("Aktualisieren"). That window takes no taps from TeamViewer, so
 * the bar presses the button: the helper has said yes on our own page already.
 */
object Update {
    const val REPOSITORY = "leonardmo/AndroidEasyLauncher"
    private const val RESULT = "de.einfach.start.UPDATE_RESULT"
    private val main = Handler(Looper.getMainLooper())
    private var listening = false

    var state by mutableStateOf<String?>(null); private set
    var busy by mutableStateOf(false); private set
    var found by mutableStateOf<Release?>(null); private set

    fun version(c: Context) = c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode
    fun allowed(c: Context) = c.packageManager.canRequestPackageInstalls()
    private fun prefs(c: Context) = c.getSharedPreferences("update", Context.MODE_PRIVATE)
    private fun file(c: Context) = File(c.cacheDir, "update.apk")

    /** Looks for a newer version; with [then] it is installed at once. */
    fun check(c: Context, then: Boolean = false) = work {
        state = "Suche läuft …"
        val http = URL("https://api.github.com/repos/$REPOSITORY/releases/latest").openConnection() as HttpURLConnection
        http.connectTimeout = 15_000
        http.readTimeout = 15_000
        http.setRequestProperty("Accept", "application/vnd.github+json")
        val release = when (http.responseCode) {
            200 -> newerRelease(http.inputStream.bufferedReader().use { it.readText() }, version(c))
            404 -> null // no release yet
            else -> error("GitHub antwortet mit ${http.responseCode}")
        }
        found = release
        state = if (release == null) "✓  Version ${version(c)} ist die neueste." else "Version ${release.code} ist da (${release.size / 1_000_000} MB)."
        busy = false
        if (release != null && then) install(c)
    }

    fun install(c: Context) {
        val release = found ?: return
        unfit(c)?.let { state = it; return }
        work {
            download(release, file(c))
            val info = c.packageManager.getPackageArchiveInfo(file(c).path, 0)
            check(info != null && info.packageName == c.packageName && info.longVersionCode == release.code) { "die Datei ist nicht Version ${release.code} dieser App" }
            state = "Wird installiert …"
            Diary.note("Update", "Version ${version(c)} → ${release.code}")
            // An update can leave the bar switched off; after() switches it on again if it was on.
            prefs(c).edit().putBoolean("bar", BarService.instance != null).commit()
            hand(c)
        }
    }

    /** Why not now, in words; null if nothing is in the way. Android ends the app for a moment, and with it a call or an alarm. */
    private fun unfit(c: Context): String? {
        if (!allowed(c)) return "✗  Die App darf noch keine Apps installieren (oben „Erlauben“)."
        if (runCatching { Phone.inCall || Calls.ringing != null }.getOrDefault(false)) return "✗  Gerade läuft ein Anruf. Bitte danach."
        val alarm = runCatching { Alarms.nextNoise() }.getOrNull()
        if (alarm != null && Duration.between(LocalDateTime.now(), alarm).toMinutes() < 10) return "✗  Gleich klingelt der Wecker oder der Timer. Bitte danach."
        return null
    }

    private fun download(release: Release, to: File) {
        val http = URL(release.url).openConnection() as HttpURLConnection
        http.connectTimeout = 15_000
        http.readTimeout = 30_000
        check(http.responseCode == 200) { "Laden: Antwort ${http.responseCode}" }
        val all = release.size.coerceAtLeast(1)
        var done = 0L
        var shown = -1L
        http.inputStream.use { from ->
            to.outputStream().use { out ->
                val part = ByteArray(1 shl 16)
                while (true) {
                    val n = from.read(part)
                    if (n < 0) break
                    out.write(part, 0, n)
                    done += n
                    val percent = done * 100 / all
                    if (percent != shown) { shown = percent; state = "Wird geladen: $percent %" }
                }
            }
        }
        check(release.size == 0L || done == release.size) { "die Datei kam nicht ganz an" }
    }

    private fun hand(c: Context) {
        val app = c.applicationContext
        if (!listening) {
            listening = true
            if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(result, IntentFilter(RESULT), Context.RECEIVER_NOT_EXPORTED)
            else app.registerReceiver(result, IntentFilter(RESULT))
        }
        val installer = app.packageManager.packageInstaller
        val wish = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
            setSize(file(app).length())
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(wish)
        installer.openSession(id).use { session ->
            session.openWrite("app", 0, file(app).length()).use { out ->
                file(app).inputStream().use { it.copyTo(out, 1 shl 16) }
                session.fsync(out)
            }
            val answer = PendingIntent.getBroadcast(app, id, Intent(RESULT).setPackage(app.packageName), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            session.commit(answer.intentSender)
        }
    }

    /** Success is usually not heard here: Android has ended the app by then and starts the new one. */
    private val result = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    @Suppress("DEPRECATION")
                    i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.let { runCatching { c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                    confirm(c)
                }
                PackageInstaller.STATUS_SUCCESS -> { state = "✓  Installiert."; busy = false }
                else -> {
                    val why = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
                    Diary.note("Update", "NICHT INSTALLIERT: $why")
                    state = "✗  Nicht installiert: $why"
                    busy = false
                }
            }
        }
    }

    /** Presses "Aktualisieren" in Android's window, only for this app and only right after [hand]. */
    private fun confirm(c: Context) {
        val byHand = "Bitte am Gerät selbst „Aktualisieren“ antippen. Über TeamViewer nimmt Android das nicht an."
        val service = BarService.instance ?: run { state = byHand; return }
        service.launch {
            repeat(50) {
                delay(300)
                val button = service.windows.mapNotNull { it.root }.filter { it.packageName?.endsWith("packageinstaller") == true }
                    .firstOrNull { it.findAccessibilityNodeInfosByText(c.getString(R.string.app_name)).isNotEmpty() }
                    ?.let { page -> page.findAccessibilityNodeInfosByViewId("android:id/button1").firstOrNull() ?: YES.firstNotNullOfOrNull { word -> page.findAccessibilityNodeInfosByText(word).firstOrNull { it.text?.toString().equals(word, ignoreCase = true) } } }
                if (button?.clickable()?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) {
                    Diary.note("Update", "„Aktualisieren“ gedrückt")
                    return@launch
                }
            }
            Diary.note("Update", "„Aktualisieren“ NICHT GEFUNDEN")
            if (busy) state = byHand
        }
    }

    private val YES = listOf("Aktualisieren", "Update", "Installieren", "Install")

    private fun work(what: () -> Unit) {
        if (busy) return
        busy = true
        thread(name = "update") {
            runCatching(what).onFailure {
                Diary.note("Update", "GEHT NICHT", it)
                state = "✗  Das ging nicht: ${it.message ?: it.javaClass.simpleName}"
                busy = false
            }
        }
    }

    /** At every start: was the app replaced since the last one? Then the bar is looked after, and the file is removed. */
    fun after(c: Context) {
        val now = version(c)
        val before = prefs(c).getLong("version", now)
        prefs(c).edit().putLong("version", now).apply()
        file(c).delete()
        if (before == now) return
        Diary.note("Update", "läuft jetzt als Version $now (vorher $before)")
        if (prefs(c).getBoolean("bar", false)) main.postDelayed({ if (BarService.instance == null) barAgain(c) }, 10_000)
    }

    /** Off and on again, as `setup.sh` does it. Needs the permission that only `setup.sh` can give. */
    private fun barAgain(c: Context) {
        if (c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED) {
            Diary.note("Update", "LEISTE FEHLT nach der neuen Version, und die App darf sie nicht selbst einschalten")
            return
        }
        runCatching {
            val key = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            val bar = ComponentName(c, BarService::class.java)
            val others = Settings.Secure.getString(c.contentResolver, key).orEmpty().split(':')
                .filter { it.isNotBlank() && ComponentName.unflattenFromString(it) != bar }
            Settings.Secure.putString(c.contentResolver, key, others.joinToString(":"))
            main.postDelayed({
                runCatching {
                    Settings.Secure.putString(c.contentResolver, key, (others + bar.flattenToString()).joinToString(":"))
                    Settings.Secure.putString(c.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, "1")
                    Diary.note("Update", "Leiste nach der neuen Version wieder eingeschaltet")
                }.onFailure { Diary.note("Update", "LEISTE EINSCHALTEN GEHT NICHT", it) }
            }, 1000)
        }.onFailure { Diary.note("Update", "LEISTE EINSCHALTEN GEHT NICHT", it) }
    }
}
