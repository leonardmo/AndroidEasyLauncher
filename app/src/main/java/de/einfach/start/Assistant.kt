package de.einfach.start

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** What she wants. A fixed list: nothing else can happen, whatever was said or answered. */
sealed interface Wish {
    data class Call(val name: String) : Wish
    /** [text] is empty if she has not said yet what to write. */
    data class Message(val name: String, val text: String) : Wish
    data class Ring(val time: LocalTime, val repeat: Repeat = Repeat.Once, val day: LocalDate? = null) : Wish
    data class Live(val channel: Int) : Wish
    data class Episodes(val show: Show) : Wish
    data class Film(val words: String) : Wish
    data class Radio(val station: Station?) : Wish
    data object RadioOff : Wish
    data object Louder : Wish
    data object Quieter : Wish
    data class Open(val tile: String) : Wish
    data class Emergency(val number: String) : Wish
    data class Find(val words: String) : Wish
    /** Words for Google, or the address of a website. */
    data class Web(val words: String) : Wish
    data class Say(val text: String) : Wish
    /** The answer to a question. */
    data class Answer(val text: String) : Wish
}

/** The usual sentences, understood on the device: at once, for free, and without internet. */
class Rules(private val names: List<String>, private val layout: Layout, private val now: LocalDateTime) {
    fun understand(spoken: String): Wish? {
        val s = spoken.trim().trimEnd('.', '!', '?').replace(Regex("\\s+"), " ")
            .replace(Regex("^((hallo|hey|bitte|kannst du|kannst du mir|können sie|könntest du|ich möchte|ich will|ich würde gerne?|mal|jetzt)[ ,]+)+", I), "")
        return emergency(s) ?: web(s) ?: alarm(s) ?: message(s) ?: call(s) ?: device(s) ?: watch(s)
    }

    private fun emergency(s: String): Wish? {
        val known = names.any { it.contains("polizei", true) }
        return when {
            Regex("\\b(notruf|notarzt|krankenwagen|rettungswagen|feuerwehr|112)\\b", I).containsMatchIn(s) -> Wish.Emergency("112")
            Regex("\\b110\\b", I).containsMatchIn(s) || !known && Regex("^(ruf\\w* )?(die )?polizei( an| anrufen| rufen)?$", I).matches(s) -> Wish.Emergency("110")
            else -> null
        }
    }

    /** Only what clearly means the internet: "Google …", "Suche im Internet nach …", "Öffne chefkoch.de". */
    private fun web(s: String): Wish? {
        if (Regex("^((öffne|zeig\\w*|starte)( mir)? )?(das )?internet( öffnen)?$", I).matches(s)) return Wish.Open(Tiles.INTERNET)
        listOf(
            "^goog(?:le|el)n? (?:mal |bitte )*(?:nach )?(.+)$",
            "^(?:such|schau|guck|find)\\w*(?: bitte| mal| mir)* (?:im (?:internet|netz)|(?:bei|in) google) (?:nach )?(.+)$",
            "^(?:im (?:internet|netz)|bei google) (?:nach )?(.+?) (?:suchen|schauen|gucken)$",
            "^(.+?) (?:googeln|googlen|im internet suchen)$",
        ).firstNotNullOfOrNull { Regex(it, I).find(s)?.groupValues?.get(1) }?.let { return Wish.Web(it) }
        val named = s.replace(Regex("^(öffne|zeig\\w*|geh\\w* auf)( mir)?( die (seite|internetseite|webseite))? ", I), "")
        return Wish.Web(named).takeIf { Internet.website(named) != null }
    }

    private fun alarm(s: String): Wish? {
        if (!Regex("\\bweck", I).containsMatchIn(s)) return null
        val time = time(s)
        if (time == null || Regex("\\b(aus|lösch\\w*|ändern)\\b", I).containsMatchIn(s)) return Wish.Open(Tiles.ALARM)
        val repeat = when {
            Regex("jeden (tag|morgen)|täglich", I).containsMatchIn(s) -> Repeat.Daily
            Regex("montag bis freitag|werktags|unter der woche", I).containsMatchIn(s) -> Repeat.Workdays
            else -> Repeat.Once
        }
        return Wish.Ring(time, repeat, if (repeat == Repeat.Once) day(s) else null)
    }

    private fun day(s: String): LocalDate? {
        val today = now.toLocalDate()
        weekdays.entries.firstOrNull { Regex("\\b${it.key}\\b", I).containsMatchIn(s) }?.let { (_, d) ->
            return (1L..7L).map(today::plusDays).first { it.dayOfWeek == d }
        }
        return when {
            Regex("\\bübermorgen\\b", I).containsMatchIn(s) -> today.plusDays(2)
            Regex("(?<!heute )(?<!jeden )\\bmorgen\\b", I).containsMatchIn(s) -> today.plusDays(1)
            else -> null
        }
    }

    private fun time(s: String): LocalTime? {
        Regex("\\bin ($NUMBER) (minute|stunde)", I).find(s)?.let { m ->
            val n = number(m.groupValues[1]) ?: return null
            return now.toLocalTime().withSecond(0).withNano(0).let { if (m.groupValues[2].startsWith("m", true)) it.plusMinutes(n.toLong()) else it.plusHours(n.toLong()) }
        }
        fun at(hour: Int?, minute: Int): LocalTime? {
            var h = hour ?: return null
            if (h < 12 && Regex("\\b(abends?|nachmittags?)\\b", I).containsMatchIn(s)) h += 12
            return if (h in 0..24 && minute in 0..59) LocalTime.of(h % 24, minute) else null
        }
        Regex("\\bhalb ($NUMBER)\\b", I).find(s)?.let { return at(number(it.groupValues[1])?.minus(1)?.let { h -> if (h == 0) 12 else h }, 30) }
        Regex("\\bdreiviertel ($NUMBER)\\b", I).find(s)?.let { return at(number(it.groupValues[1])?.minus(1), 45) }
        Regex("\\bviertel (vor|nach) ($NUMBER)\\b", I).find(s)?.let { m ->
            val h = number(m.groupValues[2]) ?: return null
            return if (m.groupValues[1].equals("vor", true)) at(h - 1, 45) else at(h, 15)
        }
        Regex("\\b(\\d{1,2})[:.](\\d{2})\\b").find(s)?.let { return at(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
        Regex("\\b($NUMBER) uhr(?: ($NUMBER))?", I).find(s)?.let { return at(number(it.groupValues[1]), it.groupValues[2].ifEmpty { "0" }.let(::number) ?: 0) }
        return Regex("\\b(?:um|auf) ($NUMBER)\\b", I).find(s)?.let { at(number(it.groupValues[1]), 0) }
    }

    private fun message(s: String): Wish? {
        val rest = Regex("^(?:(?:schreib|sag|schick|send)(?:e|en)?|(?:eine |neue )?nachricht)\\b(.*)$", I).find(s)?.groupValues?.get(1)?.trim() ?: return null
        val words = rest.replace(Regex("^((bitte|mal|eine|ne|nachricht|whatsapp|an|der|dem|die|den|meiner|meinem) )+", I), "").split(" ").filter { it.isNotEmpty() }
        // The longest beginning that is somebody's name; what follows is the message.
        val size = (minOf(3, words.size) downTo 1).firstOrNull { n -> known(words.take(n).joinToString(" ") { it.trim(',', ':') }) } ?: return null
        val name = words.take(size).joinToString(" ") { it.trim(',', ':') }
        val text = words.drop(size).joinToString(" ").replace(Regex("^(eine nachricht|bitte)\\b[ ,:]*", I), "").trim(' ', ',', ':')
        // "…, dass ich später komme" has to be turned round, which takes more than rules.
        if (Regex("^(dass|das|ob)\\b", I).containsMatchIn(text)) return Wish.Message(name, "").takeIf { !Ai.ready }
        return Wish.Message(name, text.replaceFirstChar { it.uppercase() })
    }

    private fun known(name: String) = names.any { n -> n.lowercase().split(" ", "-").containsAll(name.lowercase().split(" ")) } ||
        (name.length >= 4 && ' ' !in name && names.any { Search.matches(name, it) })

    private fun call(s: String): Wish? {
        val name = listOf(
            "^ruf(?:e|en)? (.+?) an(?: bitte)?$", "^(.+?) anrufen$", "^(?:video)?anruf (?:mit|bei|an) (.+)$",
            "^mit (.+?) (?:telefonieren|sprechen|reden)$",
        ).firstNotNullOfOrNull { Regex(it, I).find(s)?.groupValues?.get(1) } ?: return null
        val clean = name.replace(Regex("^((bitte|mal|doch|den|die|der|meine|meinen|bei) )+", I), "").removeSuffix(" bitte")
        return Wish.Call(clean).takeIf { clean.split(" ").size <= 3 && !Regex("\\b(mich|jemand\\w*)\\b", I).containsMatchIn(clean) }
    }

    private fun device(s: String): Wish? {
        fun has(p: String) = Regex(p, I).containsMatchIn(s)
        if (s.split(" ").size > 8) return null
        return when {
            has("^(mach\\w* )?(es |das |den ton )?(etwas |bitte |viel )*lauter$") -> Wish.Louder
            has("^(mach\\w* )?(es |das |den ton )?(etwas |bitte |viel )*leiser$") -> Wish.Quieter
            has("\\bradio\\b") && has("\\b(aus|stop\\w*|ausschalten)$") -> Wish.RadioOff
            has("\\b(radio|sender|hören)\\b") -> layout.stations.firstOrNull { squeezed(it.name) in squeezed(s) }.let { station ->
                if (station != null) Wish.Radio(station) else if (has("\\bradio\\b")) Wish.Radio(null) else null
            }
            has("\\b(wetter|regnet|regen|schnee|schneit|regenschirm)\\b") -> Wish.Open(Tiles.WEATHER)
            has("^(zeig\\w* )?(mir )?(die |meine )?(fotos|bilder)( zeigen| ansehen)?$") -> Wish.Open(Tiles.PHOTOS)
            else -> null
        }
    }

    private fun watch(s: String): Wish? {
        val what = Search.essence(s).split(" ").filter { it.lowercase() !in television }.joinToString(" ")
        if (what.isEmpty() && s.contains("fernseh", true)) return Wish.Open(Tiles.TV)
        val bare = what.replace(Regex("^(der|die|das|den) ", I), "")
        val wanted = squeezed(if (bare.equals("ard", true) || bare.equals("erste", true)) "Das Erste" else bare)
        layout.channels.indexOfFirst { squeezed(it.name) == wanted }.takeIf { it >= 0 }?.let { return Wish.Live(it) }
        return layout.shows.firstOrNull { squeezed(it.name) == wanted || squeezed(it.name) == squeezed(what) }?.let(Wish::Episodes)
    }

    private fun squeezed(s: String) = s.lowercase().filter(Char::isLetterOrDigit)

    companion object {
        private val I = RegexOption.IGNORE_CASE
        private val spelled = listOf("null", "ein", "zwei", "drei", "vier", "fünf", "sechs", "sieben", "acht", "neun", "zehn", "elf", "zwölf")
        private val NUMBER = "\\d{1,2}|eins|einer|" + spelled.reversed().joinToString("|")
        private fun number(s: String) = s.toIntOrNull() ?: if (s.startsWith("ein", true)) 1 else spelled.indexOf(s.lowercase()).takeIf { it >= 0 }
        private val television = setOf("fernsehen", "fernseher", "schalte", "schalt", "mach", "mache", "ein", "live", "jetzt", "im", "bitte", "auf", "läuft", "einschalten", "anschauen", "ansehen", "gucken", "programm")
        private val weekdays = mapOf(
            "montag" to DayOfWeek.MONDAY, "dienstag" to DayOfWeek.TUESDAY, "mittwoch" to DayOfWeek.WEDNESDAY, "donnerstag" to DayOfWeek.THURSDAY,
            "freitag" to DayOfWeek.FRIDAY, "samstag" to DayOfWeek.SATURDAY, "sonnabend" to DayOfWeek.SATURDAY, "sonntag" to DayOfWeek.SUNDAY,
        )
    }
}

/**
 * Freely spoken sentences go to a small language model at openrouter.ai. It only picks from the list of [Wish]es, or answers a question.
 * Sent are the sentence, the time and the names of channels and stations, never contacts or messages of others.
 */
object Ai {
    /** Tests on an emulator bring their own server, see scripts/dev/fake-openrouter.py; never anything but this very device. */
    private val host get() = other?.takeIf { it.startsWith("http://localhost:") } ?: "https://openrouter.ai/api/v1"
    private val other get() = File(file.path + "-host").takeIf { it.exists() }?.readText()?.trim()
    val testing get() = other != null
    private lateinit var file: File
    private var stamp = 0L
    private var saved = ""

    fun init(c: Context) { file = File(c.noBackupFilesDir, "openrouter-key") }

    /** Not part of the layout file, which gets printed and copied around. scripts/config.sh key writes it as well. */
    var key: String
        get() {
            if (!::file.isInitialized) return ""
            val now = file.lastModified()
            if (now != stamp) { stamp = now; saved = runCatching { file.readText().trim() }.getOrDefault("") }
            return saved
        }
        set(value) { if (value.isBlank()) file.delete() else file.writeText(value.trim()) }

    val ready get() = key.isNotEmpty()

    /** Null if there was no usable answer. Blocking. */
    fun understand(spoken: String, layout: Layout, now: LocalDateTime): Wish? = runCatching {
        wish(JSONObject(http("/chat/completions", question(spoken, layout, now))), layout)
    }.getOrNull()

    /** What was said in a recording; "" if nothing. Blocking, and throws if there was no answer. */
    fun transcribe(wav: ByteArray, model: String): String = JSONObject(
        http(
            "/audio/transcriptions", JSONObject().put("model", model).put("language", "de")
                .put("input_audio", JSONObject().put("format", "wav").put("data", java.util.Base64.getEncoder().encodeToString(wav))),
            wait = 15_000 + wav.size / 100, // a long recording takes longer
        ),
    ).optString("text")

    /** For the helper: what the key is good for, in words. Blocking. */
    fun check(): String = runCatching {
        val d = JSONObject(http("/key", null)).getJSONObject("data")
        val left = if (d.isNull("limit_remaining")) null else d.getDouble("limit_remaining")
        val period = mapOf("daily" to "heute", "weekly" to "diese Woche", "monthly" to "diesen Monat")[d.optString("limit_reset")]
        if (left == null) "✓  Der Schlüssel gilt, hat aber kein Ausgabenlimit. Bitte bei openrouter.ai eines setzen."
        else "✓  Der Schlüssel gilt. Noch %.2f $ übrig".format(java.util.Locale.GERMANY, left) + (period?.let { " ($it)." } ?: ".")
    }.getOrElse { if (it is Refused && it.code == 401) "✗  Der Schlüssel ist ungültig." else if (it is Refused) "✗  OpenRouter meldet Fehler ${it.code}." else "✗  Keine Verbindung." }

    private class Refused(val code: Int) : Exception()

    private fun http(path: String, body: JSONObject?, wait: Int = 15_000): String {
        val c = URL(host + path).openConnection() as HttpURLConnection
        c.connectTimeout = 8_000
        c.readTimeout = wait
        c.setRequestProperty("Authorization", "Bearer $key")
        try {
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            if (c.responseCode != 200) throw Refused(c.responseCode)
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private val actions = listOf("call", "message", "alarm", "live_tv", "film", "radio", "radio_off", "weather", "photos", "emergency", "search", "question", "unknown")

    fun question(spoken: String, layout: Layout, now: LocalDateTime): JSONObject {
        val text = JSONObject().put("type", "string")
        val fields = JSONObject().put("action", JSONObject().put("type", "string").put("enum", JSONArray(actions)))
        listOf("name", "text", "time", "date", "repeat").forEach { fields.put(it, text) }
        val schema = JSONObject().put("type", "object").put("properties", fields)
            .put("required", JSONArray(listOf("action", "name", "text", "time", "date", "repeat"))).put("additionalProperties", false)
        val rules = """
            You turn one spoken German sentence of a person into one action of their tablet. The sentence comes from
            speech recognition and may contain wrong words. Unused fields are "". Never invent names, times or content.
            call: name = the person as spoken. message: name = the person, text = the message in German, written from the
            speaker to that person ("sag Anna, dass ich später komme" -> "Ich komme später."); "" if no content was said.
            alarm: time = HH:MM (24 h), date = YYYY-MM-DD only if a day was said, repeat = "daily", "workdays" or "".
            live_tv: name = one of: ${layout.channels.joinToString { it.name }}. film: name = title of a film or programme.
            radio: name = one of: ${layout.stations.joinToString { it.name }}, or "". emergency: medical emergency, fire or crime happening now.
            search: name = a person, app or film to look for. question: they want to know or chat about
            something: text = your answer in German, friendly, formal ("Sie"), at most five short sentences, plain text without lists.
            If the answer changes from day to day (news, prices, opening hours, results), say that you do not know it and that
            "Im Internet suchen" helps. On illness or medicine, advise asking the doctor or pharmacist.
            unknown: anything else, or if you are not sure.
            Now it is ${now.dayOfWeek}, ${now.toLocalDate()}, ${now.toLocalTime().withSecond(0).withNano(0)}.
        """.trimIndent()
        fun say(role: String, content: String) = JSONObject().put("role", role).put("content", content)
        return JSONObject().put("model", layout.assistantModel).put("max_tokens", 1000)
            .put("messages", JSONArray().put(say("system", rules)).put(say("user", spoken.take(500))))
            .put("response_format", JSONObject().put("type", "json_schema").put("json_schema", JSONObject().put("name", "action").put("strict", true).put("schema", schema)))
            // Only providers that keep nothing for training.
            .put("provider", JSONObject().put("data_collection", "deny").put("require_parameters", true))
    }

    /** Everything is checked again here: an answer outside the list becomes null. */
    fun wish(answer: JSONObject, layout: Layout): Wish? {
        val content = answer.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
        val o = JSONObject(content.substring(content.indexOf('{'), content.lastIndexOf('}') + 1))
        val name = o.optString("name").trim()
        fun same(other: String) = other.filter(Char::isLetterOrDigit).equals(name.filter(Char::isLetterOrDigit), ignoreCase = true)
        return when (o.optString("action")) {
            "call" -> Wish.Call(name).takeIf { name.isNotEmpty() }
            "message" -> Wish.Message(name, o.optString("text").trim()).takeIf { name.isNotEmpty() }
            "alarm" -> runCatching { LocalTime.parse(o.getString("time")) }.getOrNull()?.let { time ->
                val repeat = when (o.optString("repeat")) { "daily" -> Repeat.Daily; "workdays" -> Repeat.Workdays; else -> Repeat.Once }
                Wish.Ring(time, repeat, runCatching { LocalDate.parse(o.getString("date")) }.getOrNull().takeIf { repeat == Repeat.Once })
            } ?: Wish.Open(Tiles.ALARM)
            "live_tv" -> layout.channels.indexOfFirst { same(it.name) }.let { if (it >= 0) Wish.Live(it) else Wish.Open(Tiles.TV) }
            "film" -> layout.shows.firstOrNull { same(it.name) }?.let(Wish::Episodes) ?: Wish.Film(name).takeIf { name.isNotEmpty() }
            "radio" -> Wish.Radio(layout.stations.firstOrNull { same(it.name) })
            "radio_off" -> Wish.RadioOff
            "weather" -> Wish.Open(Tiles.WEATHER)
            "photos" -> Wish.Open(Tiles.PHOTOS)
            "emergency" -> Wish.Emergency("112")
            "search" -> Wish.Find(name).takeIf { name.isNotEmpty() }
            "question" -> Wish.Answer(o.optString("text").trim().replace("**", "")).takeIf { it.text.isNotEmpty() }
            else -> null
        }
    }
}
