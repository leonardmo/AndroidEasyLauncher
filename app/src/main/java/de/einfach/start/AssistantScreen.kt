package de.einfach.start

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

private val speech = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE")
    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Bitte sprechen")

/** The same everywhere: opens the listening window at once, then does what was said. */
@Composable
fun SpeakButton(where: Where, modifier: Modifier) =
    BigButton("Sprechen", modifier, R.drawable.ic_mic, Green) { Nav.go(Screen.Assistant(where)) }

private var listeningSince = 0L

@Composable
private fun rememberListener(onHeard: (String) -> Unit, onDeaf: () -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val heard = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (r.resultCode == Activity.RESULT_OK && !heard.isNullOrBlank()) onHeard(heard)
    }
    return {
        // A second window would take the microphone away from the first.
        val now = SystemClock.elapsedRealtime()
        if (now - listeningSince > 1000) {
            listeningSince = now
            if (runCatching { launcher.launch(speech) }.isFailure) onDeaf()
        }
    }
}

/** Listens, understands, and leads to the page where the wish comes true. Whatever is no command is searched for in [where]. */
@Composable
fun AssistantScreen(where: Where, said: String) {
    val context = LocalContext.current
    var heard by remember { mutableStateOf(said) }
    var turn by remember { mutableStateOf(0) }
    var answer by remember { mutableStateOf<String?>(null) }
    var emergency by remember { mutableStateOf<String?>(null) }
    var reply by remember { mutableStateOf<String?>(null) }
    val listen = rememberListener({ heard = it; turn++ }, { answer = "Sprechen geht auf diesem Gerät nicht." })
    LaunchedEffect(Unit) { if (said.isEmpty()) listen() }
    LaunchedEffect(turn, heard) {
        if (heard.isEmpty()) return@LaunchedEffect
        answer = null
        emergency = null
        reply = null
        val (wish, people) = withContext(Dispatchers.IO) {
            val people = People.everybody(context)
            understand(heard, where, people) to people
        }
        when (wish) {
            is Wish.Say -> answer = wish.text
            is Wish.Answer -> reply = wish.text
            is Wish.Emergency -> emergency = wish.number
            else -> fulfil(context, wish, people)
        }
    }

    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(24.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        val number = emergency
        val told = reply
        val m = Modifier.widthIn(max = 520.dp).fillMaxWidth()
        when {
            number != null -> {
                Title("Notruf")
                if (Phone.cellular(context)) BigButton(number, m.heightIn(min = 120.dp), R.drawable.ic_call, Green, size = 48) { Phone.call(context, number) }
                else Info("Bitte am Telefon $number wählen.")
            }
            told != null -> {
                Info("„$heard“")
                ScrollArea(Modifier.weight(1f).fillMaxWidth()) {
                    Text(told, Modifier.fillMaxWidth().panel(24.dp).padding(20.dp), color = Ink, fontSize = 32.sp, lineHeight = 44.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val half = Modifier.weight(1f).heightIn(min = 100.dp)
                    BigButton(if (narrow()) "Internet" else "Im Internet suchen", half, R.drawable.ic_globe) { Nav.go(Screen.Web(Internet.find(heard))) }
                    BigButton("Sprechen", half, R.drawable.ic_mic, Green, size = 30, onClick = listen)
                }
            }
            answer != null || heard.isEmpty() -> {
                answer?.let { Info(it) }
                BigButton("Sprechen", m.heightIn(min = 120.dp), R.drawable.ic_mic, Green, size = 34, onClick = listen)
                SearchButton(where, m)
            }
            else -> {
                Info("„$heard“")
                Waiting("Einen Moment bitte")
            }
        }
    }
}

/** Blocking. First the rules, then the language model for longer sentences, otherwise it is a search. */
private fun understand(heard: String, where: Where, people: List<Person>): Wish {
    val layout = Config.now
    val now = LocalDateTime.now()
    if (where == Where.Internet) return Rules(people.map { it.name }, layout, now).understand(heard)
        // Whatever else she says there is a question for Google: "Wetter in Rom" is not our weather page.
        ?.takeIf { it is Wish.Emergency || it is Wish.Call || it is Wish.Message || it is Wish.Ring || it is Wish.Web } ?: Wish.Web(heard)
    Rules(people.map { it.name }, layout, now).understand(heard)?.let { wish ->
        // Looking for a person or app, the name of a programme is not meant as a programme.
        if (wish !is Wish.Episodes || where == Where.Everything || where == Where.Films) return wish
    }
    val asks = Regex("^(wer|was|wie|wo|wann|warum|wieso|weshalb|welche\\w*|woher|wohin|wieviele?)\\b", RegexOption.IGNORE_CASE).containsMatchIn(heard.trim())
    if (heard.trim().split(Regex("\\s+")).size <= 3 && !asks || !Ai.ready) return Wish.Find(heard)
    return Ai.understand(heard, layout, now)
        ?: Wish.Say(if (Device.online) "Das habe ich nicht verstanden." else "Kein Internet.")
}

/** Nothing here calls, writes or sets an alarm: it only opens the page with the green button for it. */
private fun fulfil(context: Context, wish: Wish, people: List<Person>) {
    fun find(name: String) = People.named(name, Config.now.callPeople.orEmpty(), people)
    when (wish) {
        is Wish.Call -> Nav.replace(who(wish.name, find(wish.name), null))
        is Wish.Message -> Nav.replace(who(wish.name, find(wish.name), wish.text))
        is Wish.Ring -> Nav.replace(Screen.AlarmAsk(ring(wish)))
        is Wish.Live -> Nav.replace(Screen.Live(wish.channel))
        is Wish.Episodes -> Nav.replace(Screen.Films(wish.show))
        is Wish.Film -> Nav.replace(Screen.Search(Where.Films, wish.words))
        is Wish.Find -> Nav.replace(Screen.Search((Nav.current as? Screen.Assistant)?.where ?: Where.Everything, Search.essence(wish.words)))
        is Wish.Web -> Nav.replace(Screen.Web(Internet.find(wish.words)))
        is Wish.Radio -> {
            Nav.replace(Screen.Radio)
            wish.station?.let { AlarmService.radio(context, it) }
        }
        Wish.RadioOff -> { AlarmService.off(); Nav.back() }
        Wish.Louder -> { Nav.back(); Sound.louder() }
        Wish.Quieter -> { Nav.back(); Sound.quieter() }
        is Wish.Open -> { Nav.back(); openTile(context, wish.tile) }
        is Wish.Emergency, is Wish.Say, is Wish.Answer -> Unit
    }
}

private fun who(name: String, found: List<Person>, text: String?) = when (found.size) {
    0 -> Screen.Search(Where.People, name)
    1 -> if (text == null) Screen.OnePerson(found[0]) else Screen.Write(found[0], text)
    else -> Screen.Which(found, text)
}

/** Several people of that name. What she wanted to write ([text]) is kept. */
@Composable
fun WhichScreen(people: List<Person>, text: String?) = Column {
    Title("Wen meinen Sie?")
    Names(people) { p -> Nav.go(if (text == null) Screen.OnePerson(p) else Screen.Write(p, text)) }
}

private fun ring(w: Wish.Ring): Alarm {
    val a = Alarm(Alarms.newId(), w.time.hour, w.time.minute, w.repeat)
    val now = LocalDateTime.now()
    return if (w.day != null && w.day.atTime(w.time) > now) a.copy(date = w.day) else armed(a, now)
}

/** The whole message, large, before it goes out. Without a text it asks for one. */
@Composable
fun WriteScreen(p: Person, text: String, again: Boolean) {
    val context = LocalContext.current
    var failed by remember(again) { mutableStateOf(if (again) "Das hat nicht geklappt." else null) }
    val listen = rememberListener({ Nav.replace(Screen.Write(p, it.replaceFirstChar(Char::uppercase))) }, { failed = "Sprechen geht auf diesem Gerät nicht." })
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            Portrait(p, Modifier.height(88.dp), 40)
            FitText("An ${p.name}", if (narrow()) 28 else 36, modifier = Modifier.weight(1f, fill = false))
        }
        ScrollArea(Modifier.weight(1f).fillMaxWidth()) {
            if (text.isEmpty()) Info("Was möchten Sie schreiben?", Modifier.padding(top = 24.dp))
            else Text(text, Modifier.fillMaxWidth().panel(24.dp).padding(20.dp), color = Ink, fontSize = 32.sp, lineHeight = 44.sp)
        }
        failed?.let { Info(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val m = Modifier.weight(1f).heightIn(min = 100.dp)
            if (text.isEmpty()) BigButton("Sprechen", m, R.drawable.ic_mic, Green, size = 30, onClick = listen)
            else {
                BigButton("Neu", m, R.drawable.ic_mic, size = 30, onClick = listen)
                BigButton("Senden", m, R.drawable.ic_chat, Green, size = 30) {
                    if (WhatsApp.send(context, p, text)) Nav.home() else failed = "Das hat nicht geklappt."
                }
            }
        }
    }
}

/** One question instead of the five steps of the alarm clock; "Ändern" leads there. */
@Composable
fun AlarmAskScreen(a: Alarm) = Column(Modifier.fillMaxSize(), Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    Title("Wecker stellen?")
    nextRing(a, Device.now)?.let { FitText(ringDay(it, Device.now), 40, lines = 2) }
    if (a.repeat != Repeat.Once) Info(a.repeat.label)
    val m = Modifier.widthIn(max = 500.dp).fillMaxWidth().heightIn(min = 100.dp)
    BigButton("Ja", m, R.drawable.ic_alarm, Green, size = 34) {
        Alarms.save(a)
        Nav.replace(Screen.AlarmEdit(a, AlarmStep.Done))
    }
    BigButton("Ändern", m, size = 28) { Nav.replace(Screen.AlarmEdit(a, AlarmStep.Time)) }
}
