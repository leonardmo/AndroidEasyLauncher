package de.einfach.start

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.app.Person as Caller
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.provider.CallLog
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.graphics.drawable.toBitmap

data class Notice(
    val key: String, val pkg: String, val app: String, val title: String, val lines: List<String>,
    val time: Long, val isCall: Boolean, val phone: Boolean, val open: PendingIntent?,
    /** The one who wrote, with the picture from the chat; null if this is no chat. */
    val from: Person? = null,
    /** Whose missed call this is, as far as it says so. */
    val caller: Person? = null,
)

/** What the notification of a running call offers. */
class RunningCall(val hangUp: PendingIntent, val show: PendingIntent?)

object Notices {
    var all by mutableStateOf(emptyList<Notice>())
    var service: NoticeService? = null

    /** The WhatsApp call going on right now. */
    var talk by mutableStateOf<RunningCall?>(null)

    /** What she sees: calls, missed calls and the few apps named in the config. Everything else stays silent. */
    val visible get() = all.filter { it.isCall || it.phone || it.pkg in Config.now.messageApps }.let { shown ->
        val missed = (if (Landline.on()) Landline.missed else emptyList()) + Video.missed
        if (missed.isEmpty()) shown else (shown + missed).sortedWith(newestFirst)
    }

    /** Running calls before everything else. */
    val newestFirst = compareByDescending<Notice> { it.isCall }.thenByDescending { it.time }

    /** In a group every message needs its sender; in a chat with one person the title already says it. */
    fun withSender(title: String, sender: String?, text: String) =
        if (sender.isNullOrBlank() || title.startsWith(sender)) text else "$sender: $text"

    /** Looking at the recent calls is all a missed call asks for. */
    fun dismissMissedCalls() {
        all.filter { it.phone && !it.isCall }.forEach(::dismiss)
        Landline.missedSeen()
        Video.missedSeen()
    }

    /** Only this one: she is on the page of that person. */
    fun seen(n: Notice) = when {
        n.key.startsWith(LANDLINE) -> Landline.missedSeen(n.key.removePrefix(LANDLINE))
        n.key.startsWith(VIDEO) -> Video.missedSeen(n.key.removePrefix(VIDEO))
        else -> dismiss(n)
    }

    const val LANDLINE = "landline:"
    const val VIDEO = "video:"

    private val missedCall = Regex("^\\W*(\\d+ )?(verpasste[rn]? \\S*anruf|missed .*call).*", RegexOption.IGNORE_CASE)

    /** The name in WhatsApp's message about a missed call: its title, or the text below. Null if it is something else, or about several people. */
    fun missedCaller(title: String, text: String): String? = when {
        !missedCall.matches(title) -> title.takeIf { it.isNotBlank() && missedCall.matches(text) }
        title.any { it.isDigit() } -> null
        else -> text.removePrefix("von ").removePrefix("from ").trim().ifEmpty { null }
    }

    fun allowed(c: Context) = c.packageName in NotificationManagerCompat.getEnabledListenerPackages(c)

    fun open(c: Context, n: Notice): Boolean {
        val ok = send(c, n.open)
        if (!ok && !Apps.launch(c, n.pkg)) return false
        if (!n.isCall) dismiss(n)
        return true
    }

    fun send(c: Context, intent: PendingIntent?): Boolean = intent != null && runCatching {
        intent.send(c, 0, null, null, null, null, startOptions())
    }.isSuccess

    fun dismiss(n: Notice) {
        runCatching { service?.cancelNotification(n.key) }
        all = all.filter { it.key != n.key }
    }

    private fun startOptions(): Bundle? {
        if (Build.VERSION.SDK_INT < 34) return null
        @Suppress("DEPRECATION")
        return ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
        ).toBundle()
    }
}

class NoticeService : NotificationListenerService() {
    override fun onListenerConnected() {
        App.ready(this)
        Notices.service = this
        update()
        if (!Safe.on) HomeButton.refresh(this)
    }

    override fun onListenerDisconnected() {
        Notices.service = null
        Notices.all = emptyList()
        Notices.talk = null
        runCatching { requestRebind(ComponentName(this, NoticeService::class.java)) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = update()
    override fun onNotificationRemoved(sbn: StatusBarNotification) = update()

    private fun update() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        RemoteHelp.onNotices(active)
        if (Safe.on) return
        Notices.all = active.mapNotNull(::read)
            .sortedWith(Notices.newestFirst)
        val talk = active.firstNotNullOfOrNull(::talking)
        if (talk?.hangUp != Notices.talk?.hangUp) Notices.talk = talk
        if (talk != null) WhatsAppCalls.rang(this, CallLog.Calls.INCOMING_TYPE)
        Calls.update(this, active.firstNotNullOfOrNull(::ringing))
    }

    /** A WhatsApp call she is in, or is waiting to be answered by the other one. */
    private fun talking(sbn: StatusBarNotification): RunningCall? {
        val n = sbn.notification
        if (sbn.packageName != Tiles.WHATSAPP || n.extras.getInt(Notification.EXTRA_CALL_TYPE, 0) == Notification.CallStyle.CALL_TYPE_INCOMING) return null
        // Current versions use Android's call style, older ones only have a labelled button.
        val end = n.extras.intent(Notification.EXTRA_HANG_UP_INTENT) ?: n.actions?.firstOrNull { a ->
            sbn.isOngoing && listOf("auflegen", "anruf beenden", "hang up", "end call").any { a.title?.contains(it, ignoreCase = true) == true }
        }?.actionIntent
        return end?.let { RunningCall(it, n.contentIntent) }
    }

    /** An incoming call that has not been answered yet, or null. */
    private fun ringing(sbn: StatusBarNotification): Ringing? {
        val n = sbn.notification
        if (sbn.packageName == packageName || n.category != Notification.CATEGORY_CALL) return null
        if (Phone.handles(this, sbn.packageName)) return null
        val extras = n.extras
        // Current apps use Android's call style with fixed fields; older ones only have labelled buttons.
        val type = extras.getInt(Notification.EXTRA_CALL_TYPE, 0)
        if (type != 0 && type != Notification.CallStyle.CALL_TYPE_INCOMING) return null
        val answer = extras.intent(Notification.EXTRA_ANSWER_INTENT)
            ?: n.action("annehmen", "answer", "accept", "video")
        val decline = n.decline()
        if (answer == null || decline == null) return null
        @Suppress("DEPRECATION")
        val person = extras.getParcelable(Notification.EXTRA_CALL_PERSON) as? Caller
        val name = person?.name ?: extras.getCharSequence(Notification.EXTRA_TITLE) ?: "Unbekannt"
        val photo = runCatching {
            (n.getLargeIcon() ?: person?.icon)?.loadDrawable(this)?.toBitmap(600, 600)?.asImageBitmap()
        }.getOrNull()
        return Ringing(sbn.key, name.toString(), Apps.label(this, sbn.packageName), photo, { Notices.send(it, answer) }, { Notices.send(it, decline) })
    }

    private fun Notification.action(vararg words: String) = actions?.firstOrNull { a ->
        words.any { a.title?.contains(it, ignoreCase = true) == true }
    }?.actionIntent

    private fun Notification.decline() = extras.intent(Notification.EXTRA_DECLINE_INTENT) ?: action("ablehnen", "decline", "reject")

    /** "Ablehnen" of the device's phone app: it means the ringing call, whatever else is going on. */
    fun declineCall() = runCatching { activeNotifications }.getOrNull()
        ?.firstNotNullOfOrNull { if (Phone.handles(this, it.packageName)) it.notification.decline() else null }

    @Suppress("DEPRECATION")
    private fun Bundle.intent(key: String) = getParcelable(key) as? PendingIntent

    private fun read(sbn: StatusBarNotification): Notice? {
        val n = sbn.notification
        if (sbn.packageName == packageName) return null
        val call = n.category == Notification.CATEGORY_CALL
        if (!sbn.isClearable && !call || talking(sbn) != null) return null
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        val extras = n.extras
        val title = (extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
            ?: extras.getCharSequence(Notification.EXTRA_TITLE))?.toString().orEmpty()
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        val lines = style?.messages?.takeIf { it.isNotEmpty() }?.takeLast(6)?.map { m ->
            Notices.withSender(title, m.person?.name?.toString(), (m.text ?: "Bild").toString())
        } ?: listOfNotNull(
            (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.takeIf { it.isNotBlank() },
        )
        if (title.isBlank() && lines.isEmpty()) return null
        Config.markSeen(sbn.packageName)
        val from = if (style == null || call) null else {
            val icon = n.getLargeIcon() ?: style.messages.lastOrNull()?.person?.icon?.toIcon(this)
            val picture = runCatching { icon?.loadDrawable(this)?.toBitmap(256, 256)?.asImageBitmap() }.getOrNull()
                ?: if (sbn.packageName == Tiles.WHATSAPP) Chats.load(this).firstOrNull { it.name == title }?.picture else null
            Person(0, title.ifBlank { "?" }, null, null, null, null, picture = picture)
        }
        return Notice(
            sbn.key, sbn.packageName, Apps.label(this, sbn.packageName), title, lines, sbn.postTime, call,
            Phone.handles(this, sbn.packageName),
            n.contentIntent,
            from,
            if (call || sbn.packageName != Tiles.WHATSAPP) null else Notices.missedCaller(title, lines.lastOrNull().orEmpty())?.let { name ->
                Person(-1, name, null, null, null, null, name.takeIf { it.none(Char::isLetter) }, picture = from?.picture)
            },
        )
    }
}
