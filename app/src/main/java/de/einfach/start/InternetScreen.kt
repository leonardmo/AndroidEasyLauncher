package de.einfach.start

import android.webkit.WebView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** The way into the internet: type or say something, or tap one of her websites. */
@Composable
fun InternetScreen(text: String) {
    val keyboard = LocalSoftwareKeyboardController.current
    val phone = narrow()
    fun search() {
        if (text.isBlank()) return
        keyboard?.hide()
        Nav.go(Screen.Web(Internet.find(text)))
    }
    val field = @Composable { m: Modifier -> SearchField(text, Where.Internet.hint, { Nav.replace(Screen.Internet(it)) }, m, ::search) }
    val beside = beside()
    val find: (@Composable (Modifier) -> Unit)? = if (text.isBlank()) null else ({ m ->
        val site = Internet.website(text) != null
        BigButton(if (site) "Öffnen" else "Bei Google suchen", m, if (site) R.drawable.ic_globe else R.drawable.ic_search, Green, size = 28, onClick = ::search)
    })
    val page = @Composable { Column(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp)) {
        if (beside) field(Modifier.fillMaxWidth())
        else if (phone) {
            field(Modifier.fillMaxWidth())
            if (!typing()) SpeakButton(Where.Internet, Modifier.fillMaxWidth())
        } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            field(Modifier.weight(2.4f))
            if (!speakingBelow()) SpeakButton(Where.Internet, Modifier.weight(1f))
        }
        if (find != null) { if (!beside) find(Modifier.fillMaxWidth()) }
        else if (!typing()) PagedGrid(Config.now.websites, 3, 2) { site, m ->
            Card(m, onClick = { Nav.go(Screen.Web(site.url)) }) {
                Column(Modifier.fillMaxSize().padding(10.dp), Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                    Sign(site, Modifier.weight(1f, fill = false).sizeIn(maxWidth = 84.dp, maxHeight = 84.dp).aspectRatio(1f))
                    TileLabel(site.name, 26, if (phone) 1 else 2, TextAlign.Center)
                }
            }
        }
    } }
    val speak = @Composable { m: Modifier -> SpeakButton(Where.Internet, m) }
    if (beside) Sided(listOfNotNull(speak.takeIf { !speakingBelow() }, find), content = page) else page()
}

/** The website's own sign; until it is there, or without one, its first letter. */
@Composable
private fun Sign(site: Website, modifier: Modifier) = key(site) {
    val picture by produceState(Internet.known(site.url), Device.online) { if (value == null) value = withContext(Dispatchers.IO) { Internet.sign(site.url) } }
    Box(modifier.clip(RoundedCornerShape(20.dp)).background(if (picture == null) personColor(site.name) else Color.White), Alignment.Center) {
        picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize()) }
            ?: Text(site.name.take(1).uppercase(), color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Bold)
    }
}

private enum class Shown { Loading, Original, Article, Warning, Failed }

/**
 * One website, as large as possible: the only page she scrolls with her finger, and with one bar of its own.
 * An article is shown as our own page, always alike; everything else as it is. "Zurück" goes back page by page, "Start" always leads out.
 */
@Composable
fun WebScreen(start: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val phone = narrow()

    var url by remember { mutableStateOf(start) }
    var shown by remember { mutableStateOf(Shown.Loading) }
    var visit by remember { mutableIntStateOf(0) }
    var life by remember { mutableIntStateOf(0) } // a new view if the old one has died; it waits for her, as the page may be the reason
    var web by remember { mutableStateOf<WebView?>(null) }
    var leaving by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var article by remember { mutableStateOf<Article?>(null) }
    var paper by remember { mutableStateOf<WebView?>(null) }
    var reading by remember { mutableStateOf(false) }
    // Websites she wants to see although they ask for a password.
    val allowed = remember { mutableSetOf<String>() }

    val voice = remember { Voice(context, { paper?.evaluateJavascript(Internet.followScript(it.top), null) }, { failed -> reading = false; if (failed) note = "Vorlesen geht gerade nicht." }) }
    fun quiet() { voice.stop(); reading = false }
    fun readAloud() {
        reading = true
        scope.launch {
            val rest = sentences(paper?.ask(Internet.SENTENCES))
            if (reading) voice.read(rest)
        }
    }

    val watcher = remember {
        object : Watcher {
            override fun started(url_: String) {
                url = url_
                shown = Shown.Loading
                leaving = false
                problem = null
                article = null
                quiet()
                visit++
            }
            override fun leaving() { leaving = true }
            override fun failed(why: String?) {
                problem = problem ?: why
                Diary.note("Webseite", "GEHT NICHT: $why")
                leaving = false
                shown = Shown.Failed
            }
            override fun refused(what: String) { leaving = false; note = what }
            override fun gone() { web = null; paper = null; life++; failed(null) }
        }
    }
    fun open(address: String) {
        // Out of an article the address comes straight from the website, so it has to pass the same gate.
        if (address.startsWith("https://") || address.startsWith("http://")) {
            leaving = true
            web?.loadUrl(address.replaceFirst("http://", "https://"))
        } else note = "Das geht hier nicht."
    }

    DisposableEffect(Unit) {
        val inside = { web?.takeIf { it.canGoBack() }?.goBack() != null }
        Nav.inside = inside
        onDispose {
            if (Nav.inside === inside) Nav.inside = null
            voice.close()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { quiet(); web?.onPause() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { web?.onResume() }
    LaunchedEffect(note) { if (note != null) { delay(6000); note = null } }

    // Asks the page how far it is, and what it is.
    LaunchedEffect(visit) {
        if (visit == 0) return@LaunchedEffect
        var waited = 0
        var asked = ""
        var again = false
        while (true) {
            delay(if (shown == Shown.Loading) 400 else 1500)
            waited += 400
            val view = web ?: continue
            val look = view.ask(Internet.LOOK)?.let { runCatching { JSONObject(it) }.getOrNull() }
            val ready = look?.optString("ready").orEmpty()
            if (shown == Shown.Loading) when {
                Internet.isGoogle(url) -> if (ready == "interactive" || ready == "complete") shown = Shown.Original
                else -> {
                    // Once when the text is there, and once more when everything else is.
                    if (ready != asked && (ready == "interactive" || ready == "complete")) {
                        asked = ready
                        article = view.ask(Internet.articleScript(context))?.let { runCatching { Internet.article(it) }.getOrNull() }
                    }
                    if (article != null) shown = Shown.Article
                    else if (ready == "complete" || waited > 8000) shown = Shown.Original
                }
            }
            // Some texts come later than the page. It does not change under her eyes, but "Lesen" can be tapped then.
            else if (shown == Shown.Original && article == null && !again && !Internet.isGoogle(url)) {
                again = true
                article = view.ask(Internet.articleScript(context))?.let { runCatching { Internet.article(it) }.getOrNull() }
            }
            if (shown == Shown.Original && look?.optBoolean("secret") == true && Internet.host(url) !in allowed) shown = Shown.Warning
        }
    }
    val google = Internet.isGoogle(url)
    val website = @Composable { m: Modifier ->
        Box(m) {
            key(life) {
                AndroidView({ c -> browser(c, if (phone) 115 else 130, watcher).also { web = it; if (life == 0) it.loadUrl(url) } }, Modifier.fillMaxSize(), onRelease = {
                    if (web === it) web = null
                    it.destroy()
                })
            }
            val text = article
            if (shown == Shown.Article && text != null) key(text, life) {
                AndroidView({ c ->
                    lateinit var view: WebView
                    view = articleView(c, ::open, { paper = view }, watcher::gone)
                    view.loadDataWithBaseURL(url, Internet.page(text, ((if (phone) 22 else 28) * Config.now.textScale).toInt()), "text/html", "utf-8", null)
                    view
                }, Modifier.fillMaxSize(), onRelease = {
                    if (paper === it) paper = null
                    it.destroy()
                })
            }
            if (leaving) LinearProgressIndicator(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(8.dp), color = Blue, trackColor = pale(Blue))
            // Over the website, which goes on underneath and must not be touched.
            if (shown == Shown.Loading || shown == Shown.Warning || shown == Shown.Failed) Column(
                Modifier.fillMaxSize().background(Paper).pointerInput(Unit) { detectTapGestures {} },
                Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
            ) {
                val m = Modifier.widthIn(max = 480.dp).fillMaxWidth().heightIn(min = 90.dp)
                when (shown) {
                    Shown.Warning -> {
                        Title("Vorsicht")
                        Info("Diese Seite fragt nach einem Passwort oder nach Geld. Bitte nichts eingeben.")
                        BigButton("Zurück", m, R.drawable.ic_back, Green, size = 30) { Nav.back() }
                        BigButton("Trotzdem zeigen", m) { allowed += Internet.host(url); shown = Shown.Original }
                    }
                    Shown.Failed -> {
                        Info(problem ?: if (Device.online) "Diese Seite geht gerade nicht." else "Kein Internet.")
                        if (problem == null) BigButton("Noch einmal versuchen", m, color = Green) { shown = Shown.Loading; web?.loadUrl(url) }
                        BigButton("Zurück", m, R.drawable.ic_back) { Nav.back() }
                    }
                    else -> Waiting("Seite wird geladen")
                }
            }
            note?.let { FitText(it, 26, modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).panel(28.dp, Ink).padding(horizontal = 24.dp, vertical = 14.dp), color = Color.White) }
        }
    }

    val page = shown == Shown.Original || shown == Shown.Article
    val sites = Config.now.websites
    val favourite = sites.any { Internet.same(it.url, url) }
    // Google's page is only a way to others.
    val tools: List<@Composable (Modifier) -> Unit> = if (google) emptyList() else listOf(
        { m ->
            if (reading) Tool("Stopp", R.drawable.ic_pause, m, Red, onClick = ::quiet)
            else Tool("Vorlesen", R.drawable.ic_play, m, enabled = shown == Shown.Article, onClick = ::readAloud)
        },
        { m ->
            if (shown == Shown.Article) Tool("Original", R.drawable.ic_globe, m) { quiet(); shown = Shown.Original }
            else Tool("Lesen", R.drawable.ic_book, m, enabled = shown == Shown.Original && article != null) { shown = Shown.Article }
        },
        { m ->
            Tool("Favorit", R.drawable.ic_star, m, if (favourite) Green else Slate, page) {
                Config.saveWebsites(
                    if (favourite) sites.filterNot { Internet.same(it.url, url) }
                    else sites + Website(Internet.shortName(article?.title ?: web?.title.orEmpty(), url), url),
                )
            }
        },
    )
    // In a call "close" is "Auflegen".
    val ways = if (Phone.inCall) listOf("close", "start", "back") else listOf("start", "back")
    val volume = listOf("quieter", "louder")
    val sound = Config.now.bar.filter { barGroup(it) == 1 }
    val typing = typing()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val beside = maxWidth > maxHeight
        val low = maxHeight < 560.dp // a phone held sideways
        val gap = Arrangement.spacedBy(8.dp)
        // Always the same call of the website, or turning the device would load it again.
        val side = if (beside && !typing) (if (low) 190.dp else 164.dp) else 0.dp
        val below = if (!beside && !typing) 88.dp else 0.dp
        val left = Config.now.controlsLeft
        website(Modifier.fillMaxSize().padding(start = if (left) side else 0.dp, end = if (left) 0.dp else side, bottom = below))
        if (typing) Unit
        // Wide screens are short of height, so the bar stands at the side, "Zurück" in its usual corner.
        else if (beside) Column(Modifier.align(if (left) Alignment.CenterStart else Alignment.CenterEnd).width(side).fillMaxHeight().padding(8.dp), Arrangement.SpaceBetween) {
            Column(verticalArrangement = gap) {
                sound.forEach { SoundTool(it == "hearing", Modifier.fillMaxWidth()) }
                BarGroup(volume, Modifier.fillMaxWidth())
            }
            Column(verticalArrangement = gap) {
                tools.chunked(if (low) 2 else 1).forEach { some -> Row(horizontalArrangement = gap) { some.forEach { it(Modifier.weight(1f)) } } }
            }
            if (low) Row(horizontalArrangement = gap) {
                val m = Modifier.weight(1f)
                if (Phone.inCall) Tool("Auflegen", R.drawable.ic_hangup, m, Red) { Phone.hangUp(context) }
                Tool("Start", R.drawable.ic_home, m, strong = true) { Nav.home() }
                Tool("Zurück", R.drawable.ic_back, m) { Nav.back() }
            }
            else Column(verticalArrangement = gap) { ways.forEach { BarGroup(listOf(it), Modifier.fillMaxWidth()) } }
        } else Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(below).padding(horizontal = 8.dp, vertical = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            sound.forEach { SoundTool(it == "hearing", Modifier.weight(1.3f)) }
            // The phone has keys for the volume.
            if (google || !phone) BarGroup(volume, Modifier.weight(1.8f))
            tools.forEach { it(Modifier.weight(1.15f)) }
            BarGroup(ways, Modifier.weight(ways.size * 0.9f))
        }
    }
}

/** The two sound buttons of the bar, for the narrow one of a website. */
@Composable
private fun SoundTool(hearing: Boolean, modifier: Modifier) =
    if (hearing) Tool("Hörgerät", R.drawable.ic_hearing, modifier, if (Sound.onHearingAid) Green else Red, waiting = Sound.waiting) { Sound.useHearingAid(true) }
    else Tool("Lautsprecher", R.drawable.ic_speaker, modifier.holding(Sound.onHearingAid && !Both.wanted) { Both.start() }, if (Sound.onSpeaker) Green else Red) { Sound.useHearingAid(false) }

/** Symbol above its word, as narrow as it can be. */
@Composable
private fun Tool(
    text: String, icon: Int, modifier: Modifier, color: Color = Blue, enabled: Boolean = true, strong: Boolean = color == Green || color == Red,
    waiting: Boolean = false, onClick: () -> Unit,
) {
    PanelButton(
        onClick, modifier.height(76.dp).onlyMeant(), radius = 24.dp, enabled = enabled,
        fill = if (!enabled) OffFill else if (strong) color else pale(color), ink = if (!enabled) OffInk else if (strong) Color.White else deep(color),
    ) {
        Column(Modifier.padding(horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (waiting) Circle(36.dp, Color.White) else Icon(painterResource(icon), null, Modifier.size(36.dp))
            FitText(text, if (narrow()) 14 else 20)
        }
    }
}
