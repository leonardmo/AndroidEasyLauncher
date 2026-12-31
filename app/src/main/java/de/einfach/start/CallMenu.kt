package de.einfach.start

import android.provider.CallLog
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class CallTab(val word: String, val icon: Int) {
    Favourites("Favoriten", R.drawable.ic_star), All("Alle", R.drawable.ic_people), Recent("Zuletzt", R.drawable.ic_recent)
}

/**
 * The one page for calling, the same on phone and tablet: type a name, or favourites, everybody by the first letter
 * of the first or last name, and the people of the last calls. "WhatsApp" is the same page with its latest chats, and a tap opens the chat. What is shown lives in the page itself, so "Zurück" from a person finds it again.
 */
@Composable
fun CallMenu(at: Screen.People) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val phone = narrow()
    val names = Config.now.callPeople
    val people by produceState<Contacts?>(null, Device.visits, names) {
        value = withContext(Dispatchers.IO) { if (at.write) People.writable(context, names) else People.callable(context, names) }
    }
    val chats by produceState<List<Person>?>(null, Device.visits) { if (at.write) value = withContext(Dispatchers.IO) { Chats.load(context) } }
    var failed by remember(at) { mutableStateOf(false) }
    val calls by produceState<List<RecentCall>?>(null, Device.visits, Phone.inCall) {
        value = withContext(Dispatchers.IO) { Phone.recent(context) }
    }
    val known = people
    val tab = at.tab ?: if (known?.favourites?.isEmpty() == true) CallTab.All else CallTab.Favourites
    val typing = typing()
    if (tab == CallTab.Recent && !at.write) LaunchedEffect(Unit) { Notices.dismissMissedCalls() }

    val dial = @Composable { m: Modifier -> BigButton("Nummer", m.height(76.dp), R.drawable.ic_dial, size = if (phone) 17 else 24, above = phone) { Nav.go(Screen.Dial) } }
    // What only WhatsApp itself has: older chats, and people who are not in Contacts.
    val app = @Composable { m: Modifier -> BigButton("WhatsApp", m.height(76.dp), R.drawable.ic_chat, size = if (phone) 17 else 24, above = phone) { failed = !Apps.launch(context, Tiles.WHATSAPP) } }
    val more = if (at.write) app else dial.takeIf { Phone.possible(context) }
    val tabs: List<@Composable (Modifier) -> Unit> = CallTab.entries.map { t ->
        { m -> Tab(t, if (at.write && t == CallTab.Recent) R.drawable.ic_history else t.icon, t == tab && at.text.isBlank(), m.height(76.dp)) {
            keyboard?.hide()
            Nav.replace(Screen.People(t, write = at.write))
        } }
    }
    val beside = beside()
    val page = @Composable { Column(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp)) {
        if (at.write && !typing) Title("WhatsApp")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SearchField(at.text, "Name", { Nav.replace(at.copy(text = it)) }, Modifier.weight(1f)) { keyboard?.hide() }
            if (!beside) more?.invoke(Modifier.width(if (phone) 104.dp else 220.dp))
        }
        // On the phone the keyboard needs this room.
        if (!beside && !(typing && phone)) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { tabs.forEach { it(Modifier.weight(1f)) } }
        if (failed) Info("Das hat nicht geklappt. Bitte WhatsApp öffnen.")
        Box(Modifier.weight(1f).fillMaxWidth()) {
            known ?: return@Box Waiting()
            val open = { p: Person -> if (at.write) failed = !People.chat(context, p) else Nav.go(Screen.OnePerson(p)) }
            when {
                at.text.isNotBlank() -> key(at.text) {
                    val found = known.all.filter { Search.matches(at.text, it.name) }
                    if (found.isEmpty()) Info("Nichts gefunden.")
                    else if (typing) Names(found.take(if (phone) 3 else 6), if (phone) 3 else 2, onClick = open)
                    else Names(found, onClick = open)
                }
                tab == CallTab.Recent && at.write -> chats?.let { if (it.isEmpty()) Info("Noch keine Chats.") else key(tab) { Names(it, onClick = open) } } ?: Waiting()
                tab == CallTab.Recent -> if (calls == null) Waiting() else calls?.let { list ->
                    if (list.isEmpty()) Info("Noch keine Anrufe.") else BoxWithConstraints {
                        // As many as there is room for, two lines of text each.
                        fun fit(room: Dp) = ((room + 12.dp) / 92.dp).toInt().coerceIn(1, 8)
                        val rows = fit(maxHeight).let { if (beside || list.size <= it) it else fit(maxHeight - 88.dp) }
                        PagedGrid(list, 1, rows, 1, phoneRows(list)) { call, m -> known.of(call.person).let { p -> RecentCard(call, p, m) { open(p) } } }
                    }
                }
                tab == CallTab.Favourites ->
                    if (known.favourites.isEmpty()) Info("Noch keine Favoriten.") else key(tab) { Names(known.favourites, onClick = open) }
                known.all.isEmpty() -> Info("Noch keine Kontakte vorhanden.")
                // Few enough to see at once: no detour over the letters.
                at.letter == null && known.all.size > (if (phone) 5 else 12) -> Letters(known.all.flatMap { it.letters }.distinct().sortedWith(compareBy({ it == '#' }, { it }))) { Nav.go(at.copy(tab = tab, letter = it)) }
                else -> key(at.letter) { Names(known.all.filter { at.letter == null || at.letter in it.letters }, letter = at.letter, onClick = open) }
            }
        }
    } }
    if (beside) Sided(if (more != null) tabs + more else tabs, content = page) else page()
}

/** Green is where she is. The place of the three never changes. */
@Composable
private fun Tab(tab: CallTab, icon: Int, active: Boolean, modifier: Modifier, onClick: () -> Unit) = BigButton(
    tab.word, modifier.semantics { selected = active }, icon, if (active) Green else Slate,
    size = if (narrow()) 18 else 26, above = narrow(), onClick = onClick,
)

/** Like the register of an old telephone book; only letters that somebody has. */
@Composable
private fun Letters(letters: List<Char>, onClick: (Char) -> Unit) {
    val columns = if (!narrow()) 7 else if (letters.size > 16) 5 else 4
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(10.dp)) {
        letters.chunked(columns).forEach { line ->
            Row(Modifier.weight(1f, fill = false).height(120.dp), Arrangement.spacedBy(10.dp)) {
                repeat(columns) { i ->
                    val m = Modifier.weight(1f).fillMaxHeight()
                    line.getOrNull(i)?.let { Card(m, onClick = { onClick(it) }) { FitText("$it", 44) } } ?: Spacer(m)
                }
            }
        }
    }
}

/** Fewer when the buttons for turning pages need their room too. */
private fun phoneRows(list: List<*>) = if (list.size > 5) 4 else 5

/** People as names, large. The picture is only a small help, most have none. */
@Composable
fun Names(list: List<Person>, rows: Int? = null, letter: Char? = null, onClick: (Person) -> Unit) = PagedGrid(list, 3, rows ?: 4, 1, rows ?: phoneRows(list)) { p, m ->
    NameCard(m, { onClick(p) }, { Portrait(p, Modifier.size(52.dp), 26) }) { PersonName(p, letter) }
}

@Composable
private fun NameCard(modifier: Modifier, onClick: () -> Unit, symbol: @Composable () -> Unit, tone: Color? = null, words: @Composable () -> Unit) =
    Card(modifier, tone, onClick) {
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 2.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Box(Modifier.size(52.dp), Alignment.Center) { symbol() }
            Column(Modifier.weight(1f)) { words() }
        }
    }

/** After tapping a letter, the name it found is bold: the first, the last or both. */
@Composable
private fun PersonName(p: Person, letter: Char?, size: Int = 28) {
    val text = buildAnnotatedString {
        append(p.name)
        fun bold(from: Int, length: Int) { if (from >= 0) addStyle(SpanStyle(fontWeight = FontWeight.Bold), from, from + length) }
        if (letter == null) bold(0, p.name.length) else {
            if (letter(p.first) == letter) bold(p.name.indexOf(p.first), p.first.length)
            if (letter(p.last) == letter) bold(p.name.lastIndexOf(p.last), p.last.length)
        }
    }
    Text(
        text, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = size.sp, lineHeight = (size * 1.2f).sp,
        autoSize = TextAutoSize.StepBased(minFontSize = 17.sp, maxFontSize = size.sp, stepSize = 1.sp),
    )
}

/** A list of calls as on every telephone: everybody once, what became of the last call and when. A call she missed is red, until one of them has called again. */
@Composable
private fun RecentCard(call: RecentCall, p: Person, modifier: Modifier, onClick: () -> Unit) {
    val missed = call.type == CallLog.Calls.MISSED_TYPE
    Device.now // re-evaluated every minute
    val time = called(call.time, LocalDateTime.now())
    val phone = narrow()
    NameCard(modifier, onClick, {
        if (missed) Icon(painterResource(R.drawable.ic_missed), null, Modifier.size(42.dp), tint = Red) else Portrait(p, Modifier.size(52.dp), 26)
    }, if (missed) Red else null) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                PersonName(p, null)
                FitText(kind(call.type) + if (phone) ", $time" else "", 20, FontWeight.Normal, align = TextAlign.Start, color = if (missed) deep(Red) else Soft)
            }
            if (!phone) Text(time, color = Ink, fontSize = 24.sp, lineHeight = 30.sp, maxLines = 1)
        }
    }
}

private fun kind(type: Int) = when (type) {
    CallLog.Calls.MISSED_TYPE -> "Verpasst"
    CallLog.Calls.OUTGOING_TYPE -> "Angerufen"
    CallLog.Calls.REJECTED_TYPE, CallLog.Calls.BLOCKED_TYPE -> "Abgelehnt"
    else -> "Angenommen"
}

/** When a call was: "heute 14:32", "gestern 14:32", "Montag 14:32", "3. Dezember". */
fun called(time: Long, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): String {
    val at = Instant.ofEpochMilli(time).atZone(zone).toLocalDateTime()
    val clock = at.format(DateTimeFormatter.ofPattern("HH:mm"))
    return when (ChronoUnit.DAYS.between(at.toLocalDate(), now.toLocalDate())) {
        0L -> "heute $clock"
        1L -> "gestern $clock"
        in 2L..6L -> at.format(DateTimeFormatter.ofPattern("EEEE", Locale.GERMANY)) + " $clock"
        else -> at.format(DateTimeFormatter.ofPattern("d. MMMM", Locale.GERMANY))
    }
}

// ---------- One person ----------

/** One way to call. WhatsApp has its own sign. */
@Composable
private fun WayButton(text: String, icon: Int, whatsApp: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val context = LocalContext.current
    PanelButton(onClick, modifier, fill = Green, ink = Color.White) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            Icon(painterResource(icon), null, Modifier.size(44.dp))
            FitText(text, 34, modifier = Modifier.weight(1f, fill = false))
            if (whatsApp) Apps.icon(context, Tiles.WHATSAPP)?.let { Image(it, null, Modifier.size(44.dp)) }
        }
    }
}

@Composable
fun PersonScreen(given: Person) {
    val context = LocalContext.current
    val phone = narrow()
    val mobile = Phone.cellular(context)
    var failed by remember { mutableStateOf(false) }
    val people by produceState<Contacts?>(null, Config.now.callPeople) {
        val names = Config.now.callPeople
        value = withContext(Dispatchers.IO) { People.callable(context, names) }
    }
    // A missed call knows only name or number; the other ways to reach that person come from Contacts.
    val bare = given.id < 0 && given.source == null
    val p = if (bare) people?.of(given) ?: given else given

    val name = @Composable {
        Portrait(p, Modifier.size(if (phone) 64.dp else 88.dp), if (phone) 30 else 42)
        Spacer(Modifier.height(10.dp))
        FitText(p.name, if (phone) 42 else 60, lines = 2)
        if (p.number != null) Text(Phone.pretty(p.number), color = Soft, fontSize = 24.sp, lineHeight = 32.sp)
        if (!p.source.isNullOrEmpty()) Text("Gefunden bei ${p.source}", color = Soft, fontSize = 20.sp, lineHeight = 28.sp)
    }
    // Somebody from the internet is in no list to be kept in.
    val favourite = @Composable { m: Modifier -> if (p.source == null) {
        val on = people?.favourites?.any { it.name == p.name } == true
        Choice("Favorit", null, R.drawable.ic_star, on, m) {
            people?.let { Config.savePeople(People.toggled(Config.now.callPeople ?: it.favourites.map(Person::name), it.all, p.name)) }
        }
    } }
    val ways = @Composable { if (bare && people == null) Waiting() else {
        val m = Modifier.fillMaxWidth().height(if (phone) 88.dp else 100.dp)
        val number = p.number?.takeIf { Phone.possible(context) }
        val chat = People.hasWhatsApp(p)
        if (number != null) WayButton("Anrufen", R.drawable.ic_call, false, m) { failed = !Phone.call(context, number) }
        // The phone calls as a phone does. WhatsApp calls belong to the tablet, and always with picture: without one "Anrufen" is better.
        // Whoever has a page of ours to call from is called that way, see Video.
        val own = Video.knows(p)
        if (own || !mobile && chat) WayButton("Mit Bild", R.drawable.ic_video, !own, m) { failed = !(own && Video.call(context, p) || WhatsApp.call(context, p)) }
        if (!chat && number == null) BigButton("WhatsApp öffnen", m, R.drawable.ic_chat) { failed = !Apps.launch(context, Tiles.WHATSAPP) }
        if (chat && (!mobile || p.chat != null || p.chatId != null)) BigButton("Nachricht", m, R.drawable.ic_chat, size = 28) { failed = !People.chat(context, p) }
        if (failed) Text("Das hat nicht geklappt. Bitte noch einmal versuchen.", Modifier.fillMaxWidth(), color = Red, fontSize = 24.sp, textAlign = TextAlign.Center)
    } }
    if (phone) Column(Modifier.fillMaxSize(), Arrangement.SpaceEvenly, Alignment.CenterHorizontally) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) { name() }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ways()
            favourite(Modifier.fillMaxWidth())
        }
    } else Row(Modifier.fillMaxSize(), Arrangement.spacedBy(32.dp), Alignment.CenterVertically) {
        val left = Config.now.controlsLeft
        if (left) Column(Modifier.weight(1f), Arrangement.spacedBy(16.dp)) { ways() }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            name()
            favourite(Modifier.padding(top = 24.dp).width(260.dp))
        }
        if (!left) Column(Modifier.weight(1f), Arrangement.spacedBy(16.dp)) { ways() }
    }
}
