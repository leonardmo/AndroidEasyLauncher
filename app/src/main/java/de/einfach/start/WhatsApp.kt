package de.einfach.start

import android.content.Context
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

    /** False if it cannot even be tried, so the page can say so. */
    fun call(c: Context, p: Person, video: Boolean): Boolean {
        WhatsAppCalls.add(c, p.name, CallLog.Calls.OUTGOING_TYPE)
        if (if (video) People.video(c, p) else People.voice(c, p)) return true
        val icon = if (video) R.drawable.ic_video else R.drawable.ic_call
        return inChat(c, p, "Anruf wird gestartet", icon, { People.chat(c, p) }, { false }, { if (video) "Bitte oben auf die Kamera tippen" else "Bitte oben auf den Hörer tippen" }) { chat ->
            val names = if (video) listOf("Videoanruf", "Video call") else listOf("Sprachanruf", "Voice call")
            val button = names.firstNotNullOfOrNull { name ->
                chat().firstNotNullOfOrNull { root ->
                    root.findAccessibilityNodeInfosByText(name).firstOrNull { it.isClickable && it.contentDescription?.toString() == name }
                }
            }
            button.click() && confirm(chat)
        }
    }

    /**
     * WhatsApp itself writes the text into the chat; this only presses its arrow. If that does not work, the message
     * still stands there ready to go, and if not even that, she gets back to it: she never has to write it again.
     */
    fun send(c: Context, p: Person, text: String): Boolean {
        fun List<AccessibilityNodeInfo>.field() = firstNotNullOfOrNull { it.byId("entry") }
        fun List<AccessibilityNodeInfo>.written() = field()?.takeIf { !it.isShowingHintText }?.text?.toString()?.trim() == text.trim()
        return inChat(c, p, "Nachricht wird gesendet", R.drawable.ic_send, { People.draft(c, p, text) }, { it.written() }, { chat ->
            if (chat().written()) "Bitte auf den grünen Pfeil tippen"
            else {
                goHome(c)
                delay(800) // arriving there clears all pages
                Nav.go(Screen.Write(p, text, failed = true))
                null
            }
        }) { chat ->
            if (!chat().written()) chat().field()?.performAction(
                AccessibilityNodeInfo.ACTION_SET_TEXT,
                Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) },
            )
            // The arrow only appears once there is something to send. An empty field afterwards means it is on its way.
            until { chat().written() } && until { chat().firstNotNullOfOrNull { it.arrow() }.click() } && until { chat().field() != null && !chat().written() }
        }
    }

    /** Its name inside WhatsApp, or else what WhatsApp tells blind people about it. */
    private fun AccessibilityNodeInfo.arrow() = (byId("send") ?: byId("send_container") ?: listOf("Senden", "Send").firstNotNullOfOrNull { word ->
        findAccessibilityNodeInfosByText(word).firstOrNull { it.contentDescription?.toString() == word }
    })?.clickable()

    /** [mine]: another sign, besides the name at the top, that this is the right chat. [otherwise]: what to tell her if it did not work. */
    private fun inChat(
        c: Context, p: Person, busy: String, icon: Int, open: () -> Boolean, mine: (List<AccessibilityNodeInfo>) -> Boolean,
        otherwise: suspend (() -> List<AccessibilityNodeInfo>) -> String?, act: suspend (() -> List<AccessibilityNodeInfo>) -> Boolean,
    ): Boolean {
        val service = BarService.instance ?: return open()
        if (running) return true
        if (!open()) return false
        running = true
        service.launch {
            var sign = service.showSign(busy, icon)
            try {
                val chat = { service.windows.mapNotNull { it.root }.filter { it.packageName == Tiles.WHATSAPP } }
                // Another chat may still be open there: nothing is pressed until it is surely the right one.
                val right = until(8000) { mine(chat()) || chat().any { root -> root.byId("conversation_contact_name")?.text?.let { isFor(p, it.toString()) } == true } }
                if (!right || !act(chat)) {
                    // Not told to go on herself if it may be somebody else's chat.
                    val advice = otherwise(chat)
                    if (advice != null) {
                        service.hideSign(sign)
                        sign = service.showSign(if (right) advice else "Bitte oben den Namen prüfen", icon)
                    }
                    if (advice != null) delay(2500)
                }
            } finally {
                service.hideSign(sign)
                running = false
            }
        }
        return true
    }

    /** The first calls are followed by a question whether to call. She has just said so. */
    private suspend fun confirm(chat: () -> List<AccessibilityNodeInfo>): Boolean {
        until(1500) { chat().firstNotNullOfOrNull { root -> root.findAccessibilityNodeInfosByViewId("android:id/button1").firstOrNull() }.click() }
        return true
    }

    /** The whole name, or the end of the number if WhatsApp does not know the name. Half of a name is not enough: families share it. */
    fun isFor(p: Person, title: String): Boolean {
        fun digits(s: String) = s.filter(Char::isDigit).takeLast(8)
        fun words(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.toSet()
        val number = (p.mobile ?: p.number)?.let(::digits).orEmpty()
        return words(p.name) == words(title) || (number.length >= 6 && title.none(Char::isLetter) && digits(title) == number)
    }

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
            all.getJSONObject(i).run { RecentCall(Person(-1, getString("name"), null, null, null, null), getInt("type"), getLong("time"), "WhatsApp") }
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
