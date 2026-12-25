package de.einfach.start

import android.content.Context
import android.view.KeyCharacterMap
import android.view.KeyEvent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Where a search looks. The page is always the same one. */
enum class Where(val hint: String) {
    Everything("Name, App oder Film"), People("Name"), Apps("App"), Films("Film oder Sendung"), Internet("Frage oder Internetseite")
}

private sealed interface Hit {
    data class Human(val person: Person) : Hit
    data class Program(val id: String, val name: String) : Hit
    data class Video(val film: Film) : Hit
    /** The films are still being looked for. */
    data object Pending : Hit
}

/** The way into the search from every page that has something to look for. */
@Composable
fun SearchButton(where: Where, modifier: Modifier = Modifier) =
    BigButton("Suchen", modifier, R.drawable.ic_search) { Nav.go(if (where == Where.Internet) Screen.Internet() else Screen.Search(where)) }

/** Speak or type, then tap the answer. The words live in the page itself, so "Zurück" from a film finds them again. */
@Composable
fun SearchScreen(where: Where, text: String) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val phone = narrow()
    fun set(t: String) = Nav.replace(Screen.Search(where, t))

    val speak = @Composable { m: Modifier -> SpeakButton(where, m) }
    val field = @Composable { m: Modifier ->
        SearchField(text, where.hint, ::set, m) {
            keyboard?.hide()
            // A whole sentence, typed: the same as if it had been said.
            if (text.trim().count { it == ' ' } >= 2) Nav.go(Screen.Assistant(where, text))
        }
    }

    val beside = beside()
    // Above the keyboard of the phone there is only room for the answers.
    val online: (@Composable (Modifier) -> Unit)? = if ((where == Where.Everything || where == Where.Apps) && text.isNotBlank() && !(phone && typing()))
        ({ m -> BigButton("Im Internet suchen", m, R.drawable.ic_globe) { keyboard?.hide(); Nav.go(Screen.Web(Internet.find(text))) } }) else null
    val page = @Composable { Column(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp)) {
        if (beside) field(Modifier.fillMaxWidth())
        else if (phone) {
            field(Modifier.fillMaxWidth())
            if (!typing()) speak(Modifier.fillMaxWidth())
        } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            field(Modifier.weight(2.4f))
            if (!speakingBelow()) speak(Modifier.weight(1f))
        }
        Box(Modifier.weight(1f)) { Hits(context, where, Search.essence(text)) }
        if (!beside) online?.invoke(Modifier.fillMaxWidth())
    } }
    if (beside) Sided(listOfNotNull(speak.takeIf { !speakingBelow() }, online), content = page) else page()
}

/**
 * What is typed on an attached keyboard goes into the search field of the page, without a tap into it first. Not chosen from the
 * start, so that nothing on the page has to make room for the row of words before she types.
 */
object Typing {
    class Field(val focus: FocusRequester) {
        var text = ""
        var set: (String) -> Unit = {}
        /** What the field itself knows already; the next letters may come before it has heard of the last ones. */
        var seen = ""
        var chosen = false
        /** When a letter was last put in from here: until she pauses it goes on this way, as the field takes a moment to wake up. */
        var last = 0L
    }

    var field: Field? = null

    /** True: the key is done with. */
    fun typed(e: KeyEvent): Boolean {
        val f = field ?: return false
        if (e.action != KeyEvent.ACTION_DOWN || e.isCtrlPressed || e.isMetaPressed || f.chosen && f.seen == f.text && e.eventTime - f.last > 700) return false
        val c = e.unicodeChar
        f.text = when {
            e.keyCode == KeyEvent.KEYCODE_DEL && f.text.isNotEmpty() -> f.text.dropLast(1)
            // An accent waits for its letter, and that is for the field to put together.
            c and KeyCharacterMap.COMBINING_ACCENT != 0 -> return false.also { f.last = 0; f.focus.requestFocus() }
            c > 32 || c == 32 && f.text.isNotEmpty() -> f.text + c.toChar()
            else -> return false
        }
        f.last = e.eventTime
        f.set(f.text)
        f.focus.requestFocus()
        return true
    }
}

@Composable
fun SearchField(text: String, hint: String, set: (String) -> Unit, modifier: Modifier, done: () -> Unit) {
    val field = remember { Typing.Field(FocusRequester()) }
    // Text that comes from elsewhere is gone on with at its end.
    var value by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    if (value.text != text) value = TextFieldValue(text, TextRange(text.length))
    SideEffect { field.text = text; field.seen = text; field.set = set }
    DisposableEffect(field) {
        Typing.field = field
        onDispose { if (Typing.field === field) Typing.field = null }
    }
    OutlinedTextField(
        value, { val new = it.text != value.text; value = it; if (new) set(it.text) },
        modifier.height(76.dp).focusRequester(field.focus).onFocusChanged { field.chosen = it.isFocused }, singleLine = true, shape = RoundedCornerShape(28.dp),
        textStyle = TextStyle(fontSize = 28.sp, color = Ink, fontFamily = Legible),
        placeholder = { Text(hint, fontSize = if (narrow()) 22.sp else 26.sp, color = Soft, maxLines = 1) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null, Modifier.padding(start = 8.dp).size(34.dp), tint = Soft) },
        trailingIcon = if (text.isEmpty()) null else ({
            PanelButton({ set("") }, Modifier.padding(end = 8.dp).size(56.dp), fill = Surface) {
                Icon(painterResource(R.drawable.ic_erase), "Löschen", Modifier.size(34.dp))
            }
        }),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { done() }),
    )
}

/** A keyboard takes half of the page. The row of words above a real one does not. */
@Composable
fun typing() = with(LocalDensity.current) { WindowInsets.ime.getBottom(this).toDp() > 200.dp }

/** Our keyboard has its own "Sprechen": two of them at once would do different things. */
@Composable
fun speakingBelow() = WindowInsets.ime.getBottom(LocalDensity.current) > 0 && typingChosen(LocalContext.current)

@Composable
private fun Hits(context: Context, where: Where, words: String) {
    val near by produceState(emptyList<Hit>(), where, words) {
        value = if (words.isBlank()) emptyList() else withContext(Dispatchers.IO) { local(context, where, words) }
    }
    // Null while looking. Waits until she has stopped typing.
    var films by remember { mutableStateOf<List<Film>?>(emptyList()) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(where, words, attempt) {
        failed = false
        films = emptyList()
        if (words.length < 3 || (where != Where.Films && where != Where.Everything)) return@LaunchedEffect
        films = null
        delay(600)
        val found = withContext(Dispatchers.IO) { Mediathek.search(words) }
        failed = found == null
        films = found.orEmpty()
    }
    val hits = near + (films?.map(Hit::Video) ?: listOf(Hit.Pending))
    when {
        words.isBlank() -> return
        hits == listOf(Hit.Pending) -> Waiting("Suche läuft")
        hits.isNotEmpty() -> {
            // Above the keyboard there is room for the best answers only, without buttons to turn pages.
            val typing = typing()
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)) {
                    PagedGrid(if (typing) hits.take(if (narrow()) 2 else 4) else hits, 4, if (typing) 1 else 2, 1, if (typing) 2 else 3) { hit, m -> HitCard(context, hit, m) }
                }
                // People and apps were found, but the films are missing.
                if (failed && !typing) FilmsFailed { attempt++ }
            }
        }
        failed -> FilmsFailed { attempt++ }
        else -> Info("Nichts gefunden.")
    }
}

private fun local(context: Context, where: Where, words: String): List<Hit> {
    fun fits(name: String) = Search.matches(words, name)
    val people = if (where == Where.Everything || where == Where.People) People.everybody(context).filter { fits(it.name) }.map(Hit::Human) else emptyList()
    val apps = if (where == Where.Everything || where == Where.Apps) {
        (Apps.pages(context).map { Hit.Program(it, Apps.label(context, it)) } + Apps.all(context).map { Hit.Program(it.pkg, it.label) }).filter { fits(it.name) }
    } else emptyList()
    return people + apps
}

@Composable
private fun HitCard(context: Context, hit: Hit, modifier: Modifier) = when (hit) {
    is Hit.Human -> Result(hit.person.name, "Person", modifier, { Portrait(hit.person, it) }) { Nav.go(Screen.OnePerson(hit.person)) }
    is Hit.Program -> Result(hit.name, "App", modifier, { m ->
        Box(m, Alignment.Center) {
            val icon = if (hit.id.startsWith("@")) null else Apps.icon(context, hit.id)
            if (icon != null) Image(icon, null, Modifier.size(64.dp)) else TilePicture(hit.id, 64.dp, plain = false, tileColor(hit.id))
        }
    }) { openTile(context, hit.id) }
    is Hit.Video -> FilmCard(hit.film, modifier)
    Hit.Pending -> Box(modifier, Alignment.Center) { Waiting("Filme werden gesucht") }
}

/** One answer: picture, name, and what it is. Beside each other on the phone, above each other on the tablet. */
@Composable
private fun Result(name: String, what: String, modifier: Modifier, picture: @Composable (Modifier) -> Unit, onClick: () -> Unit) =
    Card(modifier, onClick = onClick) {
        if (narrow()) Row(Modifier.fillMaxSize().padding(12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            picture(Modifier.size(64.dp))
            Column(Modifier.weight(1f)) {
                FitText(name, 24)
                FitText(what, 18, FontWeight.Normal)
            }
        } else Column(Modifier.fillMaxSize().padding(10.dp), Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            picture(Modifier.weight(1f, fill = false).size(96.dp))
            FitText(name, 24)
            FitText(what, 18, FontWeight.Normal)
        }
    }
