package de.einfach.start

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDateTime

/** The same everywhere: listens at once until "Fertig", then does what was said. */
@Composable
fun SpeakButton(where: Where, modifier: Modifier) =
    BigButton("Sprechen", modifier, R.drawable.ic_mic, Green) { Nav.go(Screen.Assistant(where)) }

/** Listens, then does what was said, answers or asks back. [said] was typed instead. Whatever happens in between is with [talk]. */
@Composable
fun AssistantScreen(where: Where, said: String, talk: Conversation) {
    val context = LocalContext.current
    val page = talk.page
    val speaking = rememberSpeaking(awake = page is Conversation.Page.Working || Aloud.state != Aloud.State.Off) { talk.hear(it) }
    LaunchedEffect(talk) { if (talk.page == Conversation.Page.New) { if (said.isEmpty()) speaking.toggle() else talk.hear(said) } }
    LaunchedEffect(talk, talk.heard, page is Conversation.Page.Working) { talk.work(context) }

    if (page is Conversation.Page.Told) return Told(talk, page.answer, speaking)
    val speak = @Composable { m: Modifier -> SpeakingButton(speaking, m) }
    val search = @Composable { m: Modifier -> SearchButton(where, m) }
    val hearing = speaking.busy || speaking.problem != null
    Centred(when {
        hearing -> listOfNotNull(speak, search.takeIf { speaking.problem != null })
        page is Conversation.Page.Emergency -> if (!Phone.cellular(context)) emptyList() else listOf { m -> BigButton(page.number, m, R.drawable.ic_call, Green, size = 48) { Phone.call(context, page.number) } }
        page is Conversation.Page.Failed -> listOf({ m -> BigButton("Noch einmal versuchen", m, size = 28) { talk.hear(talk.heard) } }, speak, search)
        page is Conversation.Page.Working -> emptyList()
        else -> listOf(speak, search)
    }) {
        when {
            hearing -> SpeakingSign(speaking)
            page is Conversation.Page.Emergency -> {
                Title("Notruf")
                if (!Phone.cellular(context)) Info("Bitte am Telefon ${page.number} wählen.")
            }
            page is Conversation.Page.Failed -> {
                Info("„${talk.heard}“")
                Info(page.why)
            }
            page is Conversation.Page.Working -> {
                Info("„${talk.heard}“")
                Waiting(page.sign ?: "Einen Moment bitte")
            }
        }
    }
}

/** The answer, what can be done with it, and always the same two buttons below. */
@Composable
private fun Told(talk: Conversation, answer: Answer, speaking: Speaking) {
    val context = LocalContext.current
    val phone = narrow()
    Sided(listOf(
        { m -> when (Aloud.state) {
            Aloud.State.Off -> BigButton("Vorlesen", m, R.drawable.ic_speaker, enabled = !speaking.busy, size = 30, above = phone) { Aloud.say(context, answer.text.ifEmpty { answer.aloud }) }
            Aloud.State.Loading -> Box(m, Alignment.Center) { Circle(56.dp) }
            Aloud.State.Speaking -> BigButton("Stopp", m, R.drawable.ic_pause, Red, size = 30, above = phone) { Aloud.stop() }
        } },
        { m -> SpeakingButton(speaking, m, above = phone) },
    )) { Heard(talk, answer, speaking) }
}

@Composable
private fun Heard(talk: Conversation, answer: Answer, speaking: Speaking) = Column(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp)) {
    val phone = narrow()
    val busy = speaking.busy || speaking.problem != null
    Text("„${talk.heard}“", Modifier.fillMaxWidth(), color = Soft, fontSize = 22.sp, lineHeight = 28.sp, maxLines = if (phone) 1 else 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    val text = @Composable { Text(answer.text.ifEmpty { answer.aloud }, Modifier.fillMaxWidth().panel(24.dp).padding(if (phone) 14.dp else 20.dp), color = Ink, fontSize = if (phone) 23.sp else 30.sp, lineHeight = if (phone) 31.sp else 42.sp) }
    val choices = @Composable {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            answer.proposals.forEach { ProposalButton(it) }
            answer.replies.forEach { r -> BigButton(r, Modifier.fillMaxWidth(), size = 26) { Aloud.stop(); talk.hear(r) } }
        }
    }
    val some = answer.proposals.isNotEmpty() || answer.replies.isNotEmpty()
    when {
        phone -> {
            ScrollArea(Modifier.weight(1f).fillMaxWidth()) {
                text()
                if (some && !busy) { Spacer(Modifier.height(12.dp)); choices() }
            }
            if (busy) SpeakingSign(speaking, Modifier.fillMaxWidth())
        }
        some || busy -> Row(Modifier.weight(1f), Arrangement.spacedBy(16.dp)) {
            ScrollArea(Modifier.weight(1f), main = true) { text() }
            if (busy) SpeakingSign(speaking, Modifier.weight(1f)) else ScrollArea(Modifier.weight(1f)) { choices() }
        }
        else -> ScrollArea(Modifier.weight(1f).fillMaxWidth(), main = true) { text() }
    }
}

/** What it does stands there large, in our words; why the assistant proposes it, below. */
@Composable
private fun ProposalButton(p: Proposal, context: Context = LocalContext.current) = PanelButton({ Aloud.stop(); Protocol.add(context, "GETIPPT", p.deed.title); p.deed.act() }, Modifier.fillMaxWidth().heightIn(min = 84.dp), fill = pale(Blue), ink = deep(Blue)) {
    val small = if (narrow()) 16.sp else 18.sp
    Row(Modifier.fillMaxWidth().padding(horizontal = if (narrow()) 12.dp else 16.dp, vertical = 8.dp), Arrangement.spacedBy(if (narrow()) 10.dp else 14.dp), Alignment.CenterVertically) {
        Icon(painterResource(p.deed.icon), null, Modifier.size(if (narrow()) 32.dp else 40.dp))
        Column(Modifier.weight(1f)) {
            Text(p.deed.title, fontSize = if (narrow()) 20.sp else 24.sp, lineHeight = if (narrow()) 25.sp else 29.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            p.deed.note?.let { Text(it, fontSize = small, lineHeight = 23.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            p.hint?.let { Text(it, fontSize = small, lineHeight = 23.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** Nothing here calls, writes or sets an alarm: it only opens the page with the green button for it. */
fun fulfil(context: Context, where: Where, wish: Wish, people: List<Person>) {
    fun find(name: String) = People.named(name, Config.now.callPeople.orEmpty(), people)
    when (wish) {
        is Wish.Call -> Nav.replace(who(wish.name, find(wish.name), null))
        is Wish.Message -> Nav.replace(who(wish.name, find(wish.name), wish.text))
        is Wish.Ring -> Nav.replace(Screen.AlarmAsk(ring(wish)))
        is Wish.Timer -> Nav.replace(Screen.TimerAsk(wish.minutes))
        is Wish.Live -> Nav.replace(Screen.Live(wish.channel))
        is Wish.Episodes -> Nav.replace(Screen.Films(wish.show))
        is Wish.Find -> Nav.replace(Screen.Search(where, Search.essence(wish.words)))
        is Wish.Web -> Nav.replace(Screen.Web(Internet.find(wish.words)))
        is Wish.Radio -> {
            Nav.replace(Screen.Radio)
            wish.station?.let { AlarmService.radio(context, it) }
        }
        Wish.RadioOff -> { AlarmService.off(); Nav.back() }
        Wish.Louder -> { Nav.back(); Sound.louder() }
        Wish.Quieter -> { Nav.back(); Sound.quieter() }
        is Wish.Open -> { Nav.back(); openTile(context, wish.tile) }
        is Wish.Emergency -> Unit
    }
}

fun who(name: String, found: List<Person>, text: String?) = when (found.size) {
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

fun ring(w: Wish.Ring): Alarm {
    val a = Alarm(Alarms.newId(), w.time.hour, w.time.minute, w.repeat)
    val now = LocalDateTime.now()
    return if (w.day != null && w.day.atTime(w.time) > now) a.copy(date = w.day) else armed(a, now)
}

/** The whole message, large, before it goes out. Without a text it asks for one. */
@Composable
fun WriteScreen(p: Person, text: String, again: Boolean) {
    val context = LocalContext.current
    var failed by remember(again) { mutableStateOf(if (again) "Das hat nicht geklappt." else null) }
    val speaking = rememberSpeaking { failed = null; Nav.replace(Screen.Write(p, it.replaceFirstChar(Char::uppercase))) }
    Sided(
        if (text.isEmpty() || speaking.busy) listOf { m -> SpeakingButton(speaking, m) }
        else listOf(
            { m -> SpeakingButton(speaking, m, "Neu", strong = false) },
            { m -> BigButton("Senden", m, R.drawable.ic_chat, Green, size = 30) {
                if (WhatsApp.send(context, p, text)) Nav.home() else failed = "Das hat nicht geklappt."
            } },
        ),
    ) { Column(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            Portrait(p, Modifier.height(88.dp), 40)
            FitText("An ${p.name}", if (narrow()) 28 else 36, modifier = Modifier.weight(1f, fill = false))
        }
        ScrollArea(Modifier.weight(1f).fillMaxWidth(), main = true) {
            if (speaking.busy || speaking.problem != null) SpeakingSign(speaking, Modifier.padding(top = 24.dp).fillMaxWidth())
            else if (text.isEmpty()) Info("Was möchten Sie schreiben?", Modifier.padding(top = 24.dp))
            else Text(text, Modifier.fillMaxWidth().panel(24.dp).padding(20.dp), color = Ink, fontSize = 32.sp, lineHeight = 44.sp)
        }
        failed?.let { Info(it) }
    } }
}

/** What she said, before it counts. If it was misunderstood, "Zurück" and once more. */
@Composable
fun AlarmAskScreen(a: Alarm) = Centred(listOf { m ->
    BigButton("Ja", m, R.drawable.ic_alarm, Green, size = 34) {
        Alarms.save(a)
        Nav.replace(Screen.AlarmList)
        Nav.settle()
    }
}) {
    Title("Wecker stellen?")
    nextRing(a, Device.now)?.let { FitText(ringDay(it, Device.now), 40, lines = 2) }
    if (a.repeat != Repeat.Once) Info(a.repeat.label)
}
