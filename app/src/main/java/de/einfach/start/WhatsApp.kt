package de.einfach.start

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CallLog
import org.json.JSONArray
import org.json.JSONObject
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.delay

/**
 * Calls and messages in one tap, for people WhatsApp has put no call entry into the contacts for: opens the chat
 * and presses WhatsApp's own button there. Only ever started by a tap on "Anrufen" or "Senden".
 */
object WhatsApp {
    private const val ID = "com.whatsapp:id/"
    private var running = false

    /** Always with picture. False if it cannot even be tried, so the page can say so. */
    fun call(c: Context, p: Person): Boolean {
        WhatsAppCalls.add(c, p.name, CallLog.Calls.OUTGOING_TYPE)
        if (People.video(c, p)) return true
        return inChat(c, p, "Anruf wird gestartet", R.drawable.ic_video, { People.chat(c, p) }, { false }, { "Bitte oben auf die Kamera tippen" }) { chat ->
            val button = listOf("Videoanruf", "Video call").firstNotNullOfOrNull { name ->
                chat().firstNotNullOfOrNull { root ->
                    root.findAccessibilityNodeInfosByText(name).firstOrNull { it.isClickable && it.contentDescription?.toString() == name }
                }
            }
            button.click() && large(c, chat)
        }
    }

    /**
     * WhatsApp itself writes the text into the chat; this only presses its arrow. If that does not work, the message
     * still stands there ready to go, and if not even that, she gets back to it: she never has to write it again.
     */
    fun send(c: Context, p: Person, text: String): Boolean {
        return inChat(c, p, "Nachricht wird gesendet", R.drawable.ic_send, { People.draft(c, p, text) }, { it.written(text) }, { chat ->
            if (chat().written(text)) "Bitte auf den grünen Pfeil tippen"
            else {
                goHome(c)
                delay(800) // arriving there clears all pages
                Nav.go(Screen.Write(p, text, failed = true))
                null
            }
        }) { chat -> write(chat, text) }
    }

    /** The link to a video call. If it does not go out, the page of the call says so: she never sees the link itself. */
    fun link(c: Context, p: Person, text: String, then: (Boolean) -> Unit) =
        inChat(c, p, "Nachricht wird geschickt", R.drawable.ic_send, { People.draft(c, p, text) }, { it.written(text) }, { null }, then) { chat -> write(chat, text) }

    private fun List<AccessibilityNodeInfo>.field() = firstNotNullOfOrNull { it.byId("entry") }
    private fun List<AccessibilityNodeInfo>.written(text: String) = field()?.takeIf { !it.isShowingHintText }?.text?.toString()?.trim() == text.trim()

    private suspend fun write(chat: () -> List<AccessibilityNodeInfo>, text: String): Boolean {
        if (!chat().written(text)) chat().field()?.performAction(
            AccessibilityNodeInfo.ACTION_SET_TEXT,
            Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) },
        )
        // The arrow only appears once there is something to send. An empty field afterwards means it is on its way.
        return until { chat().written(text) } && until { chat().firstNotNullOfOrNull { it.arrow() }.click() } && until { chat().field() != null && !chat().written(text) }
    }

    /**
     * WhatsApp shows the picture with [words] below and the one it is for; this presses the arrow there. Only if that
     * name is right: otherwise the page stays open, and she or somebody beside her can see to it.
     */
    fun picture(c: BarService, p: Person, picture: Uri, words: String, then: () -> Unit): Boolean {
        if (running) return true
        val number = (p.mobile ?: p.number)?.let(::internationalNumber)?.takeIf { it.startsWith("+") }
        val chat = p.chatId?.takeIf { '@' in it } ?: number?.let { "${it.drop(1)}@s.whatsapp.net" }
        if (chat == null && p.chatId == null) return false
        val send = Intent(Intent.ACTION_SEND).setPackage(Tiles.WHATSAPP).setType("image/jpeg")
            .putExtra(Intent.EXTRA_STREAM, picture).putExtra(Intent.EXTRA_TEXT, words).putExtra("jid", chat)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // The way Android's own "Share" names a chat; it works for groups too.
        if (p.chatId != null) send.putExtra(Intent.EXTRA_SHORTCUT_ID, p.chatId)
        send.clipData = ClipData.newRawUri(null, picture)
        if (!Apps.start(c, send)) return false
        running = true
        c.launch {
            val sign = c.showSign("Bild wird geschickt", R.drawable.ic_send)
            try {
                val pages = { c.windows.mapNotNull { it.root }.filter { it.packageName == Tiles.WHATSAPP } }
                val named = { pages().any { root -> root.everything().any { it.text?.let { t -> isFor(p, t.toString()) } == true } } }
                val right = until(8000) { named() && pages().any { it.arrow() != null } }
                val sent = right && pages().firstNotNullOfOrNull { it.arrow() }.click() && until(6000) { pages().none { it.arrow() != null } }
                Diary.note("Problem", if (sent) "über WhatsApp geschickt" else if (right) "PFEIL GEHT NICHT" else if (named()) "PFEIL FEHLT" else "NAME FEHLT in WhatsApp")
                sign?.say(if (sent) "Bild geschickt" else if (right) "Bitte auf den grünen Pfeil tippen" else "Bitte den Namen prüfen und auf den grünen Pfeil tippen")
                if (sent) {
                    delay(500)
                    then()
                }
                delay(SIGN_TIME)
            } finally {
                c.hideSignSoon(sign)
                running = false
            }
        }
        return true
    }

    /** Its name inside WhatsApp, or else what WhatsApp tells blind people about it. */
    private fun AccessibilityNodeInfo.arrow() = (byId("send") ?: byId("send_container") ?: listOf("Senden", "Send").firstNotNullOfOrNull { word ->
        findAccessibilityNodeInfosByText(word).firstOrNull { it.contentDescription?.toString() == word }
    })?.clickable()

    /** [mine]: another sign, besides the name at the top, that this is the right chat. [otherwise]: what to tell her if it did not work. */
    private fun inChat(
        c: Context, p: Person, busy: String, icon: Int, open: () -> Boolean, mine: (List<AccessibilityNodeInfo>) -> Boolean,
        otherwise: suspend (() -> List<AccessibilityNodeInfo>) -> String?, then: (Boolean) -> Unit = {}, act: suspend (() -> List<AccessibilityNodeInfo>) -> Boolean,
    ): Boolean {
        val service = BarService.instance ?: return open()
        if (running) return true
        if (!open()) return false
        running = true
        service.launch {
            val sign = service.showSign(busy, icon)
            var worked = false
            try {
                val chat = { service.windows.mapNotNull { it.root }.filter { it.packageName == Tiles.WHATSAPP } }
                // Another chat may still be open there: nothing is pressed until it is surely the right one.
                val right = until(8000) { mine(chat()) || chat().any { root -> root.byId("conversation_contact_name")?.text?.let { isFor(p, it.toString()) } == true } }
                worked = right && act(chat)
                Diary.note("WhatsApp", busy + if (worked) ": ging" else if (right) ": KNOPF NICHT GEFUNDEN" else ": CHAT NICHT GEFUNDEN")
                if (!worked) {
                    // Not told to go on herself if it may be somebody else's chat.
                    val advice = otherwise(chat)
                    if (advice != null) {
                        sign?.say(if (right) advice else "Bitte oben den Namen prüfen")
                        delay(SIGN_TIME)
                    }
                }
            } finally {
                service.hideSignSoon(sign)
                running = false
                then(worked)
            }
        }
        return true
    }

    /**
     * The sign stays until the call fills the screen. WhatsApp may take 5 seconds for that and shows the chat meanwhile, as if the
     * call were only a small thing at its edge; and if it stays that way, the notification of the call leads to its page.
     * The first calls are followed by a question whether to call. She has just said so.
     */
    private suspend fun large(c: Context, chat: () -> List<AccessibilityNodeInfo>): Boolean {
        var confirmed = false
        var asked = 0
        var large = 0
        repeat(60) { i -> // 9 seconds
            val pages = chat()
            val question = pages.firstNotNullOfOrNull { root -> root.findAccessibilityNodeInfosByViewId("android:id/button1").firstOrNull() }
            // Twice in a row: between two pages there is a moment that looks the same.
            large = if (Phone.inCall && pages.isNotEmpty() && question == null && pages.none { it.byId("conversation_contact_name") != null }) large + 1 else 0
            if (large == 2) {
                if (asked > 0) Diary.note("WhatsApp", "Anruf war klein, groß geholt")
                return true
            }
            if (!confirmed) confirmed = question.click()
            // After 3 and after 6 seconds.
            if (i == 20 * (asked + 1)) { asked++; Notices.send(c, Notices.talk?.show) }
            delay(150)
        }
        Diary.note("WhatsApp", "ANRUF BLEIBT KLEIN")
        return true
    }

    /** The whole name, or the end of the number if WhatsApp does not know the name. Half of a name is not enough: families share it. */
    fun isFor(p: Person, title: String): Boolean {
        fun digits(s: String) = s.filter(Char::isDigit).takeLast(8)
        fun words(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.toSet()
        val number = (p.mobile ?: p.number)?.let(::digits).orEmpty()
        return words(p.name) == words(title) || (number.length >= 6 && title.none(Char::isLetter) && digits(title) == number)
    }

    private fun AccessibilityNodeInfo.everything(): Sequence<AccessibilityNodeInfo> =
        sequenceOf(this) + (0 until childCount).asSequence().mapNotNull(::getChild).flatMap { it.everything() }

    private fun AccessibilityNodeInfo.byId(id: String) = findAccessibilityNodeInfosByViewId(ID + id).firstOrNull()
    private fun AccessibilityNodeInfo?.click() = this?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true

    private suspend fun until(millis: Int = 3000, done: () -> Boolean?): Boolean {
        repeat(millis / 150) {
            if (done() == true) return true
            delay(150)
        }
        return false
    }
}

/** WhatsApp keeps its calls to itself, so "Zuletzt" remembers those that went through this app or rang here. */
object WhatsAppCalls {
    private fun store(c: Context) = c.getSharedPreferences("whatsapp", Context.MODE_PRIVATE)

    fun recent(c: Context): List<RecentCall> = runCatching {
        val all = JSONArray(store(c).getString("calls", "[]"))
        List(all.length()) { i ->
            all.getJSONObject(i).run { RecentCall(Person(-1, getString("name"), null, null, null, null), getInt("type"), getLong("time")) }
        }
    }.getOrDefault(emptyList())

    private fun save(c: Context, calls: List<RecentCall>) = store(c).edit().putString(
        "calls", JSONArray(calls.take(40).map { JSONObject().put("name", it.person.name).put("type", it.type).put("time", it.time) }).toString(),
    ).apply()

    fun add(c: Context, name: String, type: Int) =
        save(c, listOf(RecentCall(Person(-1, name, null, null, null, null), type, System.currentTimeMillis())) + recent(c))

    /** A call counts as missed until it turns out that it was answered or refused. */
    fun rang(c: Context, type: Int) {
        val all = recent(c)
        val last = all.firstOrNull()?.takeIf { it.type == CallLog.Calls.MISSED_TYPE && System.currentTimeMillis() - it.time < 120_000 } ?: return
        save(c, listOf(last.copy(type = type)) + all.drop(1))
    }
}
