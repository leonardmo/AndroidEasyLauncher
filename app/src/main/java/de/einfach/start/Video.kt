package de.einfach.start

import android.content.Context
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.FileObserver
import android.os.SystemClock
import android.provider.CallLog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** [people]: the secret of everybody who has a personal link, under an id that says nothing. Who it is stands in [Video.names].
 * [family]: the one of the link all of them have, to the room that is always open. */
data class VideoLogin(val url: String, val key: String, val people: Map<String, String>, val family: String? = null)

/** The page of a video call, as [Talk] is for the landline. [invited]: she calls, and the other one gets a link over WhatsApp. [room]: the family's room; [untold]: the message that she is there did not go out. */
data class VideoTalk(
    val name: String, val photo: ImageBitmap?, val text: String = "", val since: Long? = null, val problem: String? = null, val invited: Person? = null,
    val room: Boolean = false, val untold: Boolean = false,
)

/**
 * Video calls of our own: the family calls from a page in the browser (server/), and this rings, answers and calls back.
 * The sound is ours as in a landline call, so it is as good. [VideoCall] is the call itself, over LiveKit.
 */
object Video {
    private const val FILE = "video.json"
    private const val FAMILY = "family.json"
    private lateinit var app: Context
    private lateinit var file: File
    private lateinit var watcher: FileObserver
    private val scope = MainScope()
    private var bell: Doorbell? = null

    var login by mutableStateOf<VideoLogin?>(null); private set
    var names by mutableStateOf(emptyMap<String, String>()); private set
    var online by mutableStateOf(false); private set
    var talk by mutableStateOf<VideoTalk?>(null); private set
    var call by mutableStateOf<VideoCall?>(null); private set
    /** How many of the family are in their room right now, whether she is or not. */
    var there by mutableIntStateOf(0); private set

    private class Ring(val id: String, val person: String)
    private var ring: Ring? = null
    private var id: String? = null // of the call that is going on
    private var secret = ""
    private var patience: Job? = null
    private var tune: Ringtone? = null

    val inCall get() = talk.let { it != null && it.problem == null }
    /** She sits in the family's room and nobody has come yet: any call may take the place of that. */
    private val waiting get() = talk?.room == true && call == null
    /** Also while it rings: then no other call may take its place. */
    val busy get() = ring != null || inCall && !waiting
    fun on() = login != null
    fun hasRoom() = login?.family != null

    fun init(c: Context) {
        app = c.applicationContext
        file = File(app.noBackupFilesDir, FILE)
        load()
        // scripts/video.sh puts the file there.
        watcher = object : FileObserver(app.noBackupFilesDir, CLOSE_WRITE or MOVED_TO) {
            override fun onEvent(event: Int, path: String?) { if (path == FILE) scope.launch { load(); stop(); Landline.apply() } }
        }.apply { startWatching() }
        scope.launch { snapshotFlow { Device.online }.collect { if (it) bell?.hurry() } }
    }

    private fun load() {
        login = runCatching {
            JSONObject(file.readText()).run {
                val people = getJSONObject("people")
                VideoLogin(getString("url"), getString("key"), people.keys().asSequence().associateWith(people::getString), keys(optString("family").ifEmpty { null }))
            }
        }.getOrNull()
        names = login?.people?.keys.orEmpty().associateWith { store.getString("name:$it", "").orEmpty() }
        findMissed()
    }

    fun name(person: String, name: String) {
        store.edit().putString("name:$person", name.trim()).apply()
        names = names + (person to name)
    }

    fun forget() {
        if (inCall) hangUp()
        file.delete()
        own.delete()
        stop()
        login = null
        Landline.apply()
    }

    /** By [LandlineService], which keeps the device reachable. */
    fun start() {
        if (bell != null) return
        bell = Doorbell(login ?: return, scope, ::heard) { online = it; if (it && talk?.room == true && inCall && call == null) enter() else if (!it) there = 0 }.also { it.open() }
    }

    fun stop() {
        bell?.close()
        bell = null
        online = false
        there = 0
    }

    private fun heard(m: JSONObject) {
        val which = m.optString("call")
        when (m.optString("type")) {
            "ring" -> ring(which, m.optString("person"))
            "there" -> { there = m.optInt("count"); if (talk?.room == true && inCall) somebody() }
            "family" -> { fits(m.optString("hash")); answer?.complete(Unit) }
            "room" -> if (talk?.room == true && inCall && call == null && there > 0 && !sending) { id = which; secret = login?.family.orEmpty(); connect(m.getString("url"), m.getString("token")) }
            "info" -> scope.launch { val state = VideoInfo.state(app, call); bell?.say("info") { put("state", state) } }
            "noroom" -> if (talk?.room == true) finish("Den Raum gibt es gerade nicht.")
            "talk" -> if (which == id) connect(m.getString("url"), m.getString("token"))
            "invited" -> if (talk?.invited != null && id == null) { id = which; sendLink() }
            "gone" -> if (which == ring?.id) { missed(ring!!.person); quiet(); Calls.phone(app, null) } else if (which == id) finish()
            "ended", "declined", "busy" -> if (which == id) finish()
            // Perhaps only the doorbell was lost: the call itself does not go through it.
            "left" -> if (which == id) scope.launch { delay(3000); if (which == id && call?.alone != false) finish() }
        }
    }

    // ---------- Somebody calls ----------

    private fun ring(which: String, person: String) {
        if (which == ring?.id || which == id) return // told again after the line was lost
        if (Phone.inCall && !waiting || Calls.ringing != null) {
            Diary.note("Videoanruf", "klingelt, aber besetzt")
            bell?.say("busy") { put("call", which) }
            missed(person)
            return
        }
        Diary.note("Videoanruf", "klingelt")
        val now = Ring(which, person)
        ring = now
        scope.launch {
            val (name, photo) = who(person)
            if (ring !== now) return@launch
            Sound.loudRinger()
            tune = runCatching { RingtoneManager.getRingtone(app, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))?.apply { isLooping = true; play() } }.getOrNull()
            Calls.phone(app, Ringing("phone", name, "Videoanruf", photo, { accept(name, photo) }, { decline(name) }))
        }
    }

    private fun accept(name: String, photo: ImageBitmap?): Boolean {
        val r = ring ?: return false
        if (bell?.say("answer") { put("call", r.id) } != true) return false
        WhatsAppCalls.add(app, name, CallLog.Calls.INCOMING_TYPE)
        missedSeen(name)
        id = r.id
        secret = login?.people?.get(r.person).orEmpty()
        quiet()
        begin(VideoTalk(name, photo, "Wird verbunden"))
        Calls.phone(app, null)
        wait(20_000, "Die Verbindung hat nicht geklappt.")
        return true
    }

    private fun decline(name: String): Boolean {
        val r = ring ?: return false
        bell?.say("decline") { put("call", r.id) }
        WhatsAppCalls.add(app, name, CallLog.Calls.REJECTED_TYPE)
        quiet()
        return true
    }

    private fun quiet() { tune?.stop(); tune = null; ring = null }

    // ---------- She calls ----------

    /** Somebody who can be called this way right now. Everybody else is called over WhatsApp. */
    fun knows(p: Person) = online && p.name in names.values && People.hasWhatsApp(p)

    /** The other one gets a link over WhatsApp that is good for this one call, and she waits on our page. */
    fun call(c: Context, p: Person): Boolean {
        if (Phone.inCall) return false
        secret = CallKeys.new()
        id = null
        if (bell?.say("invite") { put("hash", CallKeys.hash(CallKeys.auth(secret))) } != true) return false
        Diary.note("Videoanruf", "ruft an")
        WhatsAppCalls.add(app, p.name, CallLog.Calls.OUTGOING_TYPE)
        begin(VideoTalk(p.name, null, "Nachricht wird geschickt", invited = p))
        scope.launch { face(p.name)?.let { f -> talk = talk?.copy(photo = f) } }
        wait(10_000, NO_ANSWER_FROM_BELL)
        Calls.show(c)
        return true
    }

    private fun sendLink() {
        val p = talk?.invited ?: return
        val which = id
        patience?.cancel()
        val text = "Videoanruf: Bitte hier tippen und annehmen.\n${login?.url}/#i.$secret\nDer Link gilt nur für diesen einen Anruf."
        if (!WhatsApp.link(app, p, text) { sent ->
                if (which != id || talk?.since != null) return@link
                Calls.show(app)
                if (sent) { talk = talk?.copy(text = "Nachricht geschickt. Bitte warten"); wait(180_000, "${p.first} hat nicht geantwortet.") }
                else finish("Die Nachricht ging nicht hinaus.")
            }) finish("Die Nachricht ging nicht hinaus.")
    }

    /** The old way, if nobody comes. */
    fun overWhatsApp(c: Context) {
        val p = talk?.invited ?: return
        if (inCall) finish(home = false)
        talk = null
        WhatsApp.call(c, p)
    }

    // ---------- The family's room ----------

    private var sending = false
    private var told = 0L // when the family last got a message that she is there

    /** One tap and she is there. If nobody else is, the family's chat hears of it, with the link; camera and microphone only begin when somebody comes. */
    fun join(c: Context) {
        if (inCall) return Calls.show(c)
        if (Phone.inCall) return
        if (!hasRoom()) return
        id = null
        Diary.note("Familie", "kommt dazu, schon da: $there")
        begin(VideoTalk("Familie", null, "Wird verbunden", room = true))
        Calls.show(c)
        if (!online) return finish("Gerade keine Verbindung.")
        if (there > 0) somebody() else { empty(); tell() }
    }

    private fun enter() { bell?.say("room") { } }

    /** Somebody came, or the last one left. */
    private fun somebody() {
        if (there > 0 && call == null && !sending) { talk = talk?.copy(text = "Wird verbunden"); wait(30_000, "Die Verbindung hat nicht geklappt."); enter() }
        else if (there == 0 && call == null) empty()
        else if (there == 0) scope.launch { delay(3000); if (there == 0 && call?.alone == true) emptied() }
    }

    private fun empty(words: String = "Gerade ist niemand da. Bitte warten") {
        talk = talk?.copy(text = words, since = null, untold = false)
        wait(ROOM_PATIENCE, "Gerade kommt niemand.")
    }

    /** Everybody left, or the line was lost: she stays, without camera, until somebody comes back or she hangs up. */
    private fun emptied() {
        val c = call ?: return
        Diary.note("Familie", if (there == 0) "alle gegangen" else "VERBINDUNG VERLOREN")
        call = null
        id = null
        c.stop()
        Sound.callPlays(null)
        empty()
        if (there > 0) scope.launch { delay(3000); if (talk?.room == true && inCall) somebody() }
    }

    /** To the chat that also gets "Problem". Not again if she only went out for a moment. */
    private fun tell() {
        if (SystemClock.elapsedRealtime() - told < 60_000 && told != 0L) return
        val mine = talk
        sending = true
        scope.launch {
            delay(600) // our page first, so that she sees what she pressed
            val chat = withContext(Dispatchers.IO) { runCatching { Report.recipient(app) }.getOrNull() }
            if (!renew()) return@launch toldThem(false)
            val text = "Ich bin jetzt im Familienraum. Zum Dazukommen hier tippen:\n${login?.url}/#f.${login?.family}"
            val went = chat != null && talk?.room == true && inCall && WhatsApp.link(app, chat, text) { sent -> toldThem(sent) }
            if (!went) { if (chat == null) Diary.note("Familie", "NIEMAND FÜR DIE NACHRICHT EINGETRAGEN"); toldThem(false) }
            // If WhatsApp was busy with something else it never answers.
            delay(25_000)
            if (sending && talk === mine) toldThem(false)
        }
    }

    private fun toldThem(sent: Boolean) {
        if (!sending) return
        sending = false
        if (sent) told = SystemClock.elapsedRealtime()
        else if (renewed) bell?.say("unkey") { }
        renewed = false
        if (talk?.room != true || !inCall) return goHomeFromChat()
        Calls.show(app)
        if (there > 0) somebody() else {
            empty(if (sent) "Nachricht geschickt. Bitte warten" else "Die Nachricht ging nicht hinaus.")
            talk = talk?.copy(untold = !sent)
        }
    }

    // A new key for the room, if nobody was there for a day: the message brings everybody the new link, and an old one that got into
    // the wrong hands ends. The doorbell decides whether it is time. The keys are made here, as nobody else may know them.

    private val own get() = File(app.noBackupFilesDir, FAMILY)
    private var given: String? = null // by scripts/video.sh
    private var keys = emptyList<String>() // made here since then: the newest, and the one before
    private var answer: CompletableDeferred<Unit>? = null
    private var renewed = false

    /** The one in use. A new one from the computer ends all that were made here. */
    private fun keys(given: String?): String? {
        this.given = given
        val o = runCatching { JSONObject(own.readText()) }.getOrNull()?.takeIf { it.optString("given") == given }
        keys = o?.getJSONArray("keys")?.let { a -> List(a.length(), a::getString) }.orEmpty()
        return o?.getString("now") ?: given
    }

    private fun keep(now: String) = runCatching {
        val new = File(app.noBackupFilesDir, "$FAMILY.new")
        new.writeText(JSONObject().put("given", given).put("now", now).put("keys", JSONArray(keys)).toString())
        check(new.renameTo(own))
    }.onFailure { Diary.note("Familie", "SCHLÜSSEL NICHT GESPEICHERT", it) }.isSuccess

    /** The doorbell says which key it goes by, whatever was lost on the way. */
    private fun fits(hash: String) {
        val key = (keys + listOfNotNull(given)).firstOrNull { CallKeys.hash(CallKeys.auth(it)) == hash }
        if (key == null) return Diary.note("Familie", "SCHLÜSSEL PASST NICHT, scripts/video.sh")
        if (key == login?.family) return
        login = login?.copy(family = key)
        keep(key)
    }

    /** False if the doorbell does not answer: then no link may go out, as nobody knows which one is good. */
    private suspend fun renew(): Boolean {
        val before = login?.family ?: return false
        val next = CallKeys.new()
        keys = listOf(next, before)
        if (!keep(before)) return true // the old one does as well
        val wait = CompletableDeferred<Unit>().also { answer = it }
        if (bell?.say("rekey") { put("hash", CallKeys.hash(CallKeys.auth(next))) } != true || withTimeoutOrNull(5000) { wait.await() } == null) {
            Diary.note("Familie", "KLINGEL ANTWORTET NICHT")
            bell?.say("unkey") { } // in case it only answers late
            return false
        }
        renewed = login?.family != before
        if (renewed) Diary.note("Familie", "neuer Link")
        return true
    }

    fun tellAgain() { if (!sending) { talk = talk?.copy(untold = false); empty(); tell() } }

    /** She hung up while the message was on its way. */
    private fun goHomeFromChat() { if (ring == null && Calls.ringing == null) goHome(app) }

    /** A call comes while nobody is in the room yet: she can take it. */
    fun makeWay() { if (waiting && inCall) finish(home = false) }

    // ---------- The call ----------

    private fun begin(now: VideoTalk) {
        talk = now
        AlarmService.pauseForCall()
        focus(true)
        Landline.apply() // asked for again while our page is in front: only then camera and microphone stay on behind other apps
    }

    private fun connect(url: String, token: String) {
        patience?.cancel()
        if (call != null) return
        val now = VideoCall(app, CallKeys.call(secret, id.orEmpty()), {
            if (talk?.since == null) talk = talk?.copy(since = SystemClock.elapsedRealtime(), text = "")
        }) { why -> if (talk?.room == true) emptied() else if (id != null) finish(why) }
        call = now
        talk = talk?.copy(text = "Wird verbunden")
        CallSound.audible(audio)
        Calls.show(app)
        Landline.apply()
        wait(30_000, "Die Verbindung hat nicht geklappt.")
        scope.launch {
            runCatching { now.start(url, token) }.onFailure {
                Diary.note("Videoanruf", "KEINE VERBINDUNG", it)
                if (call === now) finish("Die Verbindung hat nicht geklappt.")
            }
        }
    }

    private fun wait(millis: Long, problem: String) {
        patience?.cancel()
        patience = scope.launch { delay(millis); if (inCall && talk?.since == null) finish(problem) }
    }

    fun hangUp(): Boolean { finish(); return true }

    /** With [problem] the page stays and says it, until she has read it. */
    private fun finish(problem: String? = null, home: Boolean = true) {
        patience?.cancel()
        if (talk?.room != true) id?.let { which -> bell?.say("end") { put("call", which) } }
        id = null
        Diary.note(if (talk?.room == true) "Familie" else "Videoanruf", if (problem == null) "aufgelegt" else "ENDET: $problem")
        val c = call
        call = null // the page lets go of the pictures first
        c?.stop()
        if (problem == null) close(home) else talk = talk?.copy(problem = problem, since = null)
        focus(false)
        Sound.callPlays(null)
        Sound.callOver()
    }

    fun read() { if (talk?.problem != null) close(true) }

    /** After a call with a link WhatsApp lies behind our page. */
    private fun close(home: Boolean) {
        if (home && (talk?.invited != null || talk?.room == true) && Calls.inFront) goHome(app)
        talk = null
    }

    /** The hearing aid came or went, or she chose the other one. */
    fun route() { call?.route() }

    private val audio get() = app.getSystemService(AudioManager::class.java)
    private val quietOthers by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(VideoCall.attributes).setOnAudioFocusChangeListener { }.build()
    }
    private fun focus(on: Boolean) { runCatching { if (on) audio.requestAudioFocus(quietOthers) else audio.abandonAudioFocusRequest(quietOthers) } }

    // ---------- People ----------

    private suspend fun who(person: String) = names[person].orEmpty().ifBlank { "Unbekannt" }.let { it to face(it) }

    private suspend fun face(name: String): ImageBitmap? = withContext(Dispatchers.IO) {
        runCatching {
            People.load(app).all.firstOrNull { it.name == name }?.photo?.let { uri -> app.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it) }?.asImageBitmap() }
        }.getOrNull()
    }

    private val store get() = app.getSharedPreferences("video", Context.MODE_PRIVATE)

    /** Missed calls as messages, until she has looked at the recent calls. */
    var missed by mutableStateOf(emptyList<Notice>()); private set

    private fun missed(person: String) {
        val name = names[person].orEmpty().ifBlank { "Unbekannt" }
        WhatsAppCalls.add(app, name, CallLog.Calls.MISSED_TYPE)
        Diary.note("Videoanruf", "verpasst")
        val all = every()
        val before = all.firstOrNull { it.first == name }
        save(listOf(Triple(name, System.currentTimeMillis(), (before?.third ?: 0) + 1)) + all.filter { it.first != name })
    }

    private fun every() = runCatching {
        JSONArray(store.getString("missed", "[]")).let { a -> List(a.length()) { a.getJSONObject(it).run { Triple(getString("name"), getLong("time"), getInt("times")) } } }
    }.getOrDefault(emptyList())

    private fun save(all: List<Triple<String, Long, Int>>) {
        store.edit().putString("missed", JSONArray(all.take(10).map { (n, t, k) -> JSONObject().put("name", n).put("time", t).put("times", k) }).toString()).apply()
        findMissed()
    }

    private fun findMissed() {
        missed = every().map { (name, time, times) ->
            Notice(
                Notices.VIDEO + name, "", "Videoanruf", name, listOf(if (times == 1) "Verpasster Anruf" else "$times verpasste Anrufe"), time,
                isCall = false, phone = true, open = null, caller = Person(-1, name, null, null, null, null),
            )
        }
    }

    fun missedSeen(name: String) { if (missed.any { it.title == name }) save(every().filter { it.first != name }) }
    fun missedSeen() { if (missed.isNotEmpty()) save(emptyList()) }

    private const val ROOM_PATIENCE = 15 * 60_000L
    private const val NO_ANSWER_FROM_BELL = "Gerade keine Verbindung."
}
