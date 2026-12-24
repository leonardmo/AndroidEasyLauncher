package de.einfach.start

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

/** One conversation with the assistant, from the first "Sprechen" until she leaves. It stays while she looks at what was proposed. */
class Conversation(private val where: Where) {
    sealed interface Page {
        /** Nothing said yet. */
        data object New : Page
        data class Working(val sign: String?) : Page
        data class Told(val answer: Answer) : Page
        data class Emergency(val number: String) : Page
        data class Failed(val why: String) : Page
    }

    var page by mutableStateOf<Page>(Page.New); private set
    var heard by mutableStateOf(""); private set

    private var tools: Tools? = null
    private var agent: Agent? = null

    fun hear(text: String) {
        heard = text
        page = Page.Working(null)
    }

    /** From the page, which ends it when she leaves. Does nothing when nothing is to be done. */
    suspend fun work(context: Context) {
        if (page !is Page.Working) return
        val people = withContext(Dispatchers.IO) { People.everybody(context) }
        val layout = Config.now
        Protocol.add(context, "SIE", heard)
        val wish = quick(heard, where, people.map { it.name }, layout, LocalDateTime.now(), Ai.ready, Device.online, first = agent == null) { People.named(it, layout.callPeople.orEmpty(), people).isNotEmpty() }
        when {
            wish != null -> Protocol.add(context, "OHNE MODELL", wish.toString())
            else -> Unit
        }
        when {
            wish is Wish.Emergency -> page = Page.Emergency(wish.number)
            wish != null -> fulfil(context, where, wish, people)
            !Device.online -> { Protocol.add(context, "FEHLER", "Kein Internet."); page = Page.Failed("Kein Internet.") }
            else -> ask(context, layout)
        }
    }

    private suspend fun ask(context: Context, layout: Layout) {
        val t = tools ?: Tools(context.applicationContext, layout).also { tools = it }
        val a = agent ?: Agent(t.all, assistantRules(layout, LocalDateTime.now(), Phone.cellular(context), where)) { messages, offered ->
            Ai.chat(messages, offered, layout.assistantModel)
        }.also { agent = it }
        t.said.append(heard).append('\n')
        val began = System.currentTimeMillis()
        fun note(end: String, e: Throwable? = null) =
            Diary.note("Assistent", "$end nach ${(System.currentTimeMillis() - began + 500) / 1000} s" + if (a.used.isEmpty()) "" else ": ${a.used.joinToString()}", e)
        val out = try {
            a.turn(heard) { page = Page.Working(it) }
        } catch (e: CancellationException) {
            Protocol.add(context, "ABGEBROCHEN", "Sie hat die Seite verlassen.")
            throw e
        } catch (e: Exception) {
            note("GESCHEITERT", e)
            a.trace.forEach { Protocol.add(context, "SCHRITT", it) }
            Protocol.add(context, "FEHLER", e.toString())
            page = Page.Failed(if (Device.online) "Das hat nicht geklappt." else "Kein Internet.")
            return
        }
        note("fertig")
        a.trace.forEach { Protocol.add(context, "SCHRITT", it) }
        out.deeds.forEach { Protocol.add(context, "GETAN", it.title + (it.note?.let { n -> " ($n)" } ?: "")) }
        out.answer?.let { r ->
            Protocol.add(context, "ANTWORT", r.text)
            if (r.aloud.isNotEmpty()) Protocol.add(context, "VORGELESEN", r.aloud)
            r.proposals.forEach { p -> Protocol.add(context, "KNOPF", listOfNotNull(p.deed.title, p.deed.note, p.hint).joinToString(" | ")) }
            if (r.replies.isNotEmpty()) Protocol.add(context, "ANTWORTKNÖPFE", r.replies.joinToString(" | "))
        }
        if (out.emergency) Protocol.add(context, "NOTRUF", "gezeigt")
        Protocol.add(context, "FERTIG", "nach ${(System.currentTimeMillis() - began + 500) / 1000} s")
        if (out.emergency) { page = Page.Emergency("112"); return }
        // Easy wishes need no page of their own; with an answer, "Zurück" leads back to it.
        if (out.answer == null) Nav.back() else page = Page.Told(out.answer)
        out.deeds.forEach { it.act() }
        out.answer?.aloud?.takeIf { it.isNotEmpty() }?.let { Aloud.say(context, it) }
    }
}

/**
 * What needs no language model: at once, for free, and without internet. Null means that it has to think: [ready] with a key, and [online].
 * [first]: not in the middle of a conversation, where "Tagesschau" may be the answer to a question.
 */
fun quick(heard: String, where: Where, names: List<String>, layout: Layout, now: LocalDateTime, ready: Boolean, online: Boolean, first: Boolean = true, known: (String) -> Boolean): Wish? {
    val able = ready && online
    val wish = Rules(names, layout, now).understand(heard)
    // Whatever else she says there is a question for Google: "Wetter in Rom" is not our weather page.
    if (where == Where.Internet) return wish?.takeIf { it is Wish.Emergency || it is Wish.Call || it is Wish.Message || it is Wish.Ring || it is Wish.Web } ?: Wish.Web(heard)
    val short = heard.trim().split(Regex("\\s+")).size
    val sure = when (wish) {
        null -> false
        is Wish.Call -> !able || known(wish.name)
        is Wish.Message -> !able || known(wish.name)
        is Wish.Live -> first
        // Looking for a person or app, the name of a programme is not meant as a programme.
        is Wish.Episodes -> first && (where == Where.Everything || where == Where.Films)
        is Wish.Open -> !able || wish.tile != Tiles.WEATHER || short <= 2 && first
        else -> true
    }
    if (sure) return wish
    // One or two words are a name to look for, except where anything can be meant.
    val name = short <= 3 && !question.containsMatchIn(heard.trim())
    if (!ready || name && first && (!online || where != Where.Everything)) return Wish.Find(heard)
    return null
}

private val question = Regex("^(wer|was|wie|wo|wann|warum|wieso|weshalb|welche\\w*|woher|wohin|wieviele?)\\b", RegexOption.IGNORE_CASE)
