package de.einfach.start

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

enum class Repeat(val label: String) { Once("Nur einmal"), Daily("Jeden Tag"), Workdays("Montag bis Freitag") }

/** [date] is only used for [Repeat.Once]: the one day it rings. [station] null means the alarm tone. */
data class Alarm(
    val id: Int, val hour: Int = 7, val minute: Int = 0, val repeat: Repeat = Repeat.Daily,
    val station: Station? = null, val date: LocalDate? = null,
) {
    val time get() = "%d:%02d".format(hour, minute)
}

/** The next moment this alarm rings, strictly after [now], or null. */
fun nextRing(a: Alarm, now: LocalDateTime): LocalDateTime? {
    if (a.repeat == Repeat.Once) return a.date?.atTime(a.hour, a.minute)?.takeIf { it > now }
    return (0L..7L).map { now.toLocalDate().plusDays(it).atTime(a.hour, a.minute) }.first {
        it > now && (a.repeat == Repeat.Daily || it.dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY))
    }
}

/** For a one-time alarm with the day filled in. */
fun armed(a: Alarm, now: LocalDateTime): Alarm {
    val today = now.toLocalDate()
    val date = if (today.atTime(a.hour, a.minute) > now) today else today.plusDays(1)
    return a.copy(date = if (a.repeat == Repeat.Once) date else null)
}

/** "heute um 7:00 Uhr", "morgen um …", "am Montag um …" */
fun ringDay(at: LocalDateTime, now: LocalDateTime): String {
    val day = when (at.toLocalDate()) {
        now.toLocalDate() -> "heute"
        now.toLocalDate().plusDays(1) -> "morgen"
        else -> "am " + at.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.GERMANY)
    }
    return "$day um %d:%02d Uhr".format(at.hour, at.minute)
}

/** Kept in storage that is readable before the first unlock, so a restart in the night cannot lose an alarm. */
object Alarms {
    const val RING = "de.einfach.start.RING"

    /** Rings like an alarm, but is in no list. */
    private const val TIMER = -2
    fun isTimer(a: Alarm) = isTimer(a.id)
    fun isTimer(id: Int) = id == TIMER

    private lateinit var app: Context
    private lateinit var sp: SharedPreferences

    var all by mutableStateOf(emptyList<Alarm>()); private set

    /** Epoch milliseconds of a postponed ring, with the alarm it belongs to. */
    private var snoozed: Pair<Alarm, Long>? = null

    /** When the timer ends, in epoch milliseconds; null if none is running. */
    var timer by mutableStateOf<Long?>(null); private set

    /** How loud all of them ring, in percent. From the config, which cannot be read before the first unlock. */
    val volume get() = sp.getInt("volume", 100)
    fun keepVolume(percent: Int) { if (percent != volume) sp.edit().putInt("volume", percent).apply() }

    fun init(context: Context) {
        app = context.applicationContext
        sp = app.createDeviceProtectedStorageContext().getSharedPreferences("alarms", Context.MODE_PRIVATE)
        all = runCatching {
            val list = JSONArray(sp.getString("all", "[]"))
            // Those switched off are from an earlier version. One that is due at this very moment has to stay: see [take].
            List(list.length()) { list.getJSONObject(it) }.filter { it.optBoolean("on", true) }.map(::read).filter { it.repeat != Repeat.Once || nextRing(it, LocalDateTime.now().minusDays(1)) != null }
        }.getOrDefault(emptyList())
        sp.getString("snoozed", null)?.let { s ->
            runCatching { JSONObject(s).let { snoozed = read(it.getJSONObject("alarm")) to it.getLong("at") } }
        }
        // Ended while the device was switched off: still rings if that was only a moment ago.
        timer = sp.getLong("timer", 0).takeIf { it > System.currentTimeMillis() - 30 * 60_000 }
        schedule()
    }

    fun startTimer(minutes: Int) = keepTimer(System.currentTimeMillis() + minutes.coerceIn(1, LONGEST_TIMER) * 60_000L)
    fun stopTimer() = keepTimer(null)

    private fun keepTimer(end: Long?) {
        storeTimer(end)
        schedule()
    }

    /** The next moment anything here makes a noise. */
    fun nextNoise(): LocalDateTime? = listOfNotNull(
        next(LocalDateTime.now())?.second,
        (timer?.let(::listOf).orEmpty() + listOfNotNull(snoozed?.second)).minOrNull()?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()) },
    ).minOrNull()

    fun next(now: LocalDateTime): Pair<Alarm, LocalDateTime>? =
        all.mapNotNull { a -> nextRing(a, now)?.let { a to it } }.minByOrNull { it.second }

    fun newId() = (all.maxOfOrNull { it.id } ?: 0) + 1

    /** Setting the same time twice replaces the old alarm instead of adding a twin. */
    fun save(a: Alarm) {
        fun same(b: Alarm) = b.id == a.id || (b.time == a.time && b.repeat == a.repeat)
        store((all.filterNot(::same) + a).sortedBy { it.hour * 60 + it.minute })
        if (snoozed?.first?.id == a.id) snooze(null, 0)
        schedule()
    }

    fun remove(id: Int) {
        store(all.filter { it.id != id })
        if (snoozed?.first?.id == id) snooze(null, 0)
        schedule()
    }

    fun postpone(a: Alarm, minutes: Int) {
        if (isTimer(a)) return startTimer(minutes)
        snooze(a, System.currentTimeMillis() + minutes * 60_000L)
        schedule()
    }

    /** Called when the system wakes us: which alarm is due? Removes one-time alarms and sets the next one. */
    fun take(id: Int): Alarm? {
        if (id == TIMER) {
            // She may have ended it in this very moment.
            val due = timer.let { it != null && it <= System.currentTimeMillis() + 1000 }
            if (due) storeTimer(null)
            schedule()
            return if (due) Alarm(TIMER) else null
        }
        val pending = snoozed
        val now = LocalDateTime.now()
        val due = if (pending != null && pending.first.id == id && pending.second <= System.currentTimeMillis() + 1000) {
            snooze(null, 0)
            pending.first
        } else all.firstOrNull { it.id == id }
        store(all.filter { nextRing(it, now) != null })
        schedule()
        return due
    }

    /** One system alarm for the earliest ring; everything that changes an alarm ends up here. */
    fun schedule() {
        val now = LocalDateTime.now()
        val zone = ZoneId.systemDefault()
        val regular = next(now)?.let { (a, at) -> a.id to at.atZone(zone).toInstant().toEpochMilli() }
        val later = snoozed?.let { (a, at) -> a.id to at }
        val manager = app.getSystemService(AlarmManager::class.java)
        val first = listOfNotNull(regular, later, timer?.let { TIMER to it }).minByOrNull { it.second }
        val ring = PendingIntent.getForegroundService(
            app, 1, Intent(app, AlarmService::class.java).setAction(RING).putExtra("id", first?.first ?: -1),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (first == null) return manager.cancel(ring)
        val show = PendingIntent.getActivity(app, 2, Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        runCatching { manager.setAlarmClock(AlarmManager.AlarmClockInfo(first.second, show), ring) }
            .onFailure { Diary.note("Wecker", "could not be set", it) }
    }

    // commit() instead of apply(): the phone may be switched off a second later.
    private fun store(list: List<Alarm>) {
        all = list
        sp.edit().putString("all", JSONArray(list.map(::write)).toString()).commit()
    }

    private fun snooze(a: Alarm?, at: Long) {
        snoozed = a?.let { it to at }
        sp.edit().putString("snoozed", a?.let { JSONObject().put("alarm", write(it)).put("at", at).toString() }).commit()
    }

    private fun storeTimer(end: Long?) {
        timer = end
        sp.edit().apply { if (end == null) remove("timer") else putLong("timer", end) }.commit()
    }

    private fun write(a: Alarm) = JSONObject().put("id", a.id).put("hour", a.hour).put("minute", a.minute)
        .put("repeat", a.repeat.name).put("date", a.date?.toString())
        .put("station", a.station?.name).put("stream", a.station?.stream)

    private fun read(o: JSONObject) = Alarm(
        o.getInt("id"), o.getInt("hour"), o.getInt("minute"), Repeat.valueOf(o.getString("repeat")),
        if (o.has("station")) Station(o.getString("station"), o.getString("stream")) else null,
        if (o.has("date")) LocalDate.parse(o.getString("date")) else null,
    )
}

/** Restart, app update, clock or time zone changed: work out the next ring again. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Alarms.schedule()
}
