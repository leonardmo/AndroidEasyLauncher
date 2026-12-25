package de.einfach.start

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.concurrent.Executors

/**
 * What the app did, for whoever has to find out later why "it did not work": one small text file a day, kept for two
 * weeks on the device. It says which page and app was open and what connected, broke or failed, never what somebody
 * wrote or said, and no names or numbers. Read it with scripts/log.sh or on the helper's settings page.
 */
object Diary {
    private const val DAYS = 14L
    private const val MOST = 2_000_000L // a day; something would have to go round in circles
    private val writer = Executors.newSingleThreadExecutor()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val clock = DateTimeFormatter.ofPattern("HH:mm:ss")
    private var folder: File? = null

    /** Before everything else and even before the first unlock: the alarm clock writes here too. */
    fun init(context: Context) {
        val safe = context.createDeviceProtectedStorageContext()
        folder = File(safe.filesDir, "diary").apply { mkdirs() }
        val version = context.packageManager.getPackageInfo(context.packageName, 0)
        note("App", "gestartet, Stand ${LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(version.lastUpdateTime), java.time.ZoneId.systemDefault()).truncatedTo(ChronoUnit.MINUTES)}, ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
        writer.execute { runCatching { clean() } }
        ends(context, safe)
        Safe.news.forEach { note("App", it) }
    }

    /** At once: the next moment the app is gone. */
    fun crash(why: Throwable) =
        append(line("App", "ABSTURZ " + why.stackTraceToString().lines().filter { "de.einfach" in it || !it.startsWith("\tat") }.take(25).joinToString("\n    ") { it.trim() }))

    /** Why the app ended the last times; Android remembers that even when the app could not write any more. */
    private fun ends(context: Context, safe: Context) = runCatching {
        val seen = safe.getSharedPreferences("diary", Context.MODE_PRIVATE)
        val last = seen.getLong("ends", 0)
        val new = context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 8).filter { it.timestamp > last }
        new.sortedBy { it.timestamp }.forEach { e ->
            val what = if (Safe.broke(e) && e.reason == ApplicationExitInfo.REASON_EXIT_SELF) "Absturz" else when (e.reason) {
                ApplicationExitInfo.REASON_CRASH -> "Absturz"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "Absturz (nativ)"
                ApplicationExitInfo.REASON_ANR -> "hing fest"
                ApplicationExitInfo.REASON_LOW_MEMORY -> "zu wenig Speicher"
                else -> "Grund ${e.reason}"
            }
            val time = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(e.timestamp), java.time.ZoneId.systemDefault()).truncatedTo(ChronoUnit.SECONDS)
            note("App", "war beendet um $time: $what, ${e.description}")
        }
        new.maxOfOrNull { it.timestamp }?.let { seen.edit().putLong("ends", it).apply() }
    }

    /** Everything whose changes tell the story. Once the rest of the app has started. */
    fun watch() {
        // Without a page on the screen nobody else passes changes on.
        val main = Handler(Looper.getMainLooper())
        var pending = false
        Snapshot.registerGlobalWriteObserver {
            if (!pending) {
                pending = true
                main.post { pending = false; Snapshot.sendApplyNotifications() }
            }
        }
        on("Internet") { if (Device.online) "da" else "WEG" }
        on("Telefonnetz") { Signal.problem?.let { "FEHLT: ${it.text}" } ?: "da" }
        on("Akku") { "${Device.battery / 10 * 10} %" + if (Device.charging) ", lädt" else "" }
        on("Hörgerät") { if (Sound.connected) "verbunden" else if (Sound.searching) "wird gesucht" else if (Sound.hearingAidOn) "NICHT GEFUNDEN" else "getrennt, Bluetooth aus" }
        on("Beide zugleich") { if (Both.wanted) "an" else "aus" }
        on("Lautstärke") { "${Sound.level} von ${Sound.levels}" }
        on("Klingel") { if (Sound.rings) "laut" else "LAUTLOS" }
        on("Festnetz") { if (Landline.online) "angemeldet" else "nicht angemeldet" }
        on("Anruf") { if (Phone.inCall) "läuft" else "keiner" }
        on("Videoanruf") { if (!Video.on()) "nicht eingerichtet" else if (Video.online) "erreichbar" else "nicht erreichbar" }
        on("Anruf") { Landline.talk?.problem?.let { "PROBLEM $it" } }
        on("Zuhören") { Listen.state.name + (Listen.problem?.let { ", PROBLEM $it" } ?: "") }
        on("Fernhilfe") { if (RemoteHelp.ready) "bereit" else "nicht bereit" }
        on("Ton") {
            when (val p = AlarmService.playing) {
                null -> "kein Radio oder Wecker"
                is Playing.Ringing -> if (Alarms.isTimer(p.alarm)) "Timer klingelt" else "Wecker klingelt"
                is Playing.Radio -> "Radio ${p.station.name}" + if (p.failed) " GEHT NICHT" else if (p.loading) " wird geladen" else " läuft"
            }
        }
        on("Timer") { if (Alarms.timer != null) "läuft" else "keiner" }
        on("Knopfleiste") { if (BarService.instance != null) "läuft" else "AUS" }
        on("Seite") { Nav.current.javaClass.simpleName }
        on("Einstellungen") { Config.error?.let { "FEHLER $it" } }
    }

    private fun on(area: String, state: () -> String?) {
        // Whatever goes wrong in here must not take the app with it. Asked once before, because an object that is only
        // now created may not set up its state inside snapshotFlow.
        val safe = { runCatching(state).getOrElse { "nicht lesbar: $it" } }
        safe()
        scope.launch { snapshotFlow(safe).collect { if (it != null) { states[area] = it; note(area, it) } } }
    }

    private val states = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** How things are right now, in one line: what is wrong may have begun long before the last lines. */
    fun state() = listOf("Internet", "Telefonnetz", "Akku", "Hörgerät", "Lautstärke", "Festnetz", "Fernhilfe").mapNotNull { a -> states[a]?.let { "$a $it" } }.joinToString(" · ")

    private var front = ""

    /** Which app she is in. Android's own bars and keyboards come and go over it and do not count. */
    fun app(context: Context, pkg: String) {
        if (pkg == front || pkg == "com.android.systemui" || "inputmethod" in pkg || "honeyboard" in pkg) return
        front = pkg
        note("Vorne", if (pkg == context.packageName) "Einfach Start" else "${Apps.label(context, pkg)} ($pkg)")
    }

    fun note(area: String, text: String, why: Throwable? = null) {
        val all = if (why == null) text else "$text: $why" + (why.cause?.let { ", $it" } ?: "")
        if (why == null) Log.i("Einfach$area", all) else Log.w("Einfach$area", text, why)
        val line = line(area, all) // the time it happened, not the time it was written
        writer.execute { runCatching { append(line) } }
    }

    private fun line(area: String, text: String) = "${LocalTime.now().format(clock)}  $area: ${discreet(text)}\n"

    private fun file(day: LocalDate = LocalDate.now()) = File(folder, "$day.txt")

    private fun append(line: String) {
        val f = file()
        if (f.length() < MOST) f.appendText(line)
    }

    private fun clean() {
        val oldest = LocalDate.now().minusDays(DAYS).toString()
        folder?.listFiles()?.filter { it.name < oldest }?.forEach { it.delete() }
    }

    /** Blocking. The last [count] lines, from yesterday too if today has fewer. */
    fun last(count: Int): List<String> {
        writer.submit {}.get()
        val today = LocalDate.now()
        val lines = file(today).takeIf { it.exists() }?.readLines().orEmpty()
        if (lines.size >= count) return lines.takeLast(count)
        return (file(today.minusDays(1)).takeIf { it.exists() }?.readLines().orEmpty() + "--- $today" + lines).takeLast(count)
    }

    /** Blocking. All days in one file, to be sent. */
    fun all(to: File) {
        writer.submit {}.get()
        to.printWriter().use { out ->
            folder?.listFiles()?.sortedBy { it.name }?.forEach { f -> out.println("=== ${f.name.removeSuffix(".txt")}"); out.print(f.readText()) }
        }
    }
}

/** Telephone numbers and addresses do not belong in the diary, whoever hands them over. */
fun discreet(text: String) = text
    .replace(Regex("sips?:[^\\s>;,]+"), "sip:…")
    .replace(Regex("https?://([^/\\s]+)\\S*"), "$1/…")
    .replace(Regex("(?<![\\w.:-])(\\+|00?)[1-9][\\d /-]{4,}\\d"), "…")
