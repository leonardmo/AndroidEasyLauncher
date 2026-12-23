package de.einfach.start

import android.content.ContentUris
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.TextStyle as DayStyle
import java.util.Locale

// ---------- One message ----------

@Composable
fun MessageScreen(notice: Notice) {
    val context = LocalContext.current
    // Show later messages of the same chat as they arrive.
    val n = Notices.all.firstOrNull { it.key == notice.key } ?: notice
    var writing by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    var result by rememberSaveable { mutableStateOf<String?>(null) }

    result?.let {
        Column(Modifier.fillMaxSize(), Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Title(it)
            BigButton("Fertig", Modifier.widthIn(max = 320.dp).fillMaxWidth(), color = Green) { Nav.back() }
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        Title(n.title.ifBlank { n.app })
        ScrollArea(Modifier.weight(1f)) {
            n.lines.forEach { line ->
                Text(
                    line,
                    Modifier.padding(bottom = 10.dp).panel(20.dp, raised = false).padding(16.dp),
                    color = Ink, fontSize = 28.sp, lineHeight = 38.sp,
                )
            }
            if (n.lines.isEmpty()) Info("Kein Text.")
        }
        Spacer(Modifier.height(10.dp))
        if (writing) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    text, { text = it }, Modifier.weight(1f).heightIn(min = 90.dp).focusRequester(focus),
                    textStyle = TextStyle(fontSize = 26.sp, lineHeight = 34.sp, color = Ink),
                    placeholder = { Text("Hier schreiben …", fontSize = 26.sp) }, maxLines = 4,
                )
                BigButton("Senden", Modifier.width(190.dp), color = Green, enabled = text.isNotBlank()) {
                    result = if (Notices.reply(context, n, text.trim())) "✓ Antwort gesendet"
                    else "Das hat nicht geklappt. Bitte in ${n.app} antworten."
                }
            }
        } else {
            val speak = rememberSpeaker()
            val buttons = listOfNotNull<@Composable (Modifier) -> Unit>(
                if (n.reply == null) null else { m -> BigButton("Antworten", m, R.drawable.ic_chat, Green, size = 22) { writing = true } },
                { m ->
                    BigButton("Vorlesen", m, R.drawable.ic_speaker, size = 22) { speak((listOf(n.title) + n.lines).joinToString(". ")) }
                },
                { m -> BigButton("${n.app} öffnen", m, size = 22) { if (Notices.open(context, n)) Nav.home() } },
                { m ->
                    BigButton("Gelesen, weg damit", m, color = Slate, size = 22) {
                        Notices.dismiss(n)
                        Nav.back()
                    }
                },
            )
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                buttons.chunked(if (narrow()) 2 else 4).forEach { line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { line.forEach { it(Modifier.weight(1f)) } }
                }
            }
        }
    }
}

@Composable
private fun rememberSpeaker(): (String) -> Unit {
    val context = LocalContext.current
    val holder = remember { arrayOfNulls<TextToSpeech>(1) }
    DisposableEffect(Unit) { onDispose { holder[0]?.shutdown() } }
    return { text ->
        fun say(t: TextToSpeech) {
            t.language = Locale.GERMANY
            t.setSpeechRate(0.85f)
            t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "message")
        }
        val ready = holder[0]
        if (ready != null) say(ready)
        else holder[0] = TextToSpeech(context.applicationContext) { ok ->
            if (ok == TextToSpeech.SUCCESS) holder[0]?.let(::say)
        }
    }
}

// ---------- Family ----------

@Composable
fun PeopleScreen() {
    val context = LocalContext.current
    val people by produceState<Contacts?>(null, Device.visits) {
        value = withContext(Dispatchers.IO) { People.load(context) }
    }
    var everybody by rememberSaveable { mutableStateOf(false) }
    Column {
        Title("Wen anrufen?")
        val known = people ?: return@Column
        if (known.all.isEmpty()) {
            Info(
                if (Phone.possible(context)) "Hier erscheinen die Kontakte. Ein Helfer kann sie in der Kontakte-App anlegen und mit einem Stern markieren."
                else "Hier erscheinen Kontakte mit WhatsApp. Ein Helfer kann sie in der Kontakte-App anlegen und mit einem Stern markieren.",
            )
            return@Column
        }
        val some = known.favourites.isNotEmpty() && known.favourites.size < known.all.size
        val list = if (known.favourites.isEmpty() || everybody) known.all else known.favourites
        Box(Modifier.weight(1f)) {
            PagedGrid(list, 4, 2) { p, m ->
                Card(m, onClick = { Nav.go(Screen.OnePerson(p)) }) {
                    Column(Modifier.fillMaxSize().padding(8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                        Portrait(p, Modifier.weight(1f))
                        FitText(p.name, if (narrow()) 22 else 26)
                    }
                }
            }
        }
        // On a phone the whole address book has to be in reach, on the tablet the favourites are enough.
        if (some && Phone.possible(context)) BigButton(
            if (everybody) "Nur die Wichtigsten zeigen" else "Alle Kontakte zeigen", Modifier.padding(top = 12.dp).fillMaxWidth(),
            color = Slate, size = 22,
        ) { everybody = !everybody }
    }
}

/** Without a photo everybody still keeps a colour of their own. */
fun personColor(name: String) = listOf(
    Color(0xFF1D5196), Color(0xFF6A3FA0), Color(0xFF0B6B74), Color(0xFFA8480C), Color(0xFF9C2F6B), Color(0xFF3F6212),
)[Math.floorMod(name.hashCode(), 6)]

@Composable
private fun Portrait(p: Person, modifier: Modifier) {
    val context = LocalContext.current
    val photo by produceState<ImageBitmap?>(null, p.photo) {
        value = withContext(Dispatchers.IO) {
            p.photo?.let { uri ->
                runCatching {
                    context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
                }.getOrNull()
            }
        }
    }
    Box(modifier.aspectRatio(1f, matchHeightConstraintsFirst = true).clip(CircleShape).background(personColor(p.name)), contentAlignment = Alignment.Center) {
        photo?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: Text(p.name.take(1).uppercase(), color = Color.White, fontSize = if (narrow()) 40.sp else 60.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun PersonScreen(p: Person) {
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    val picture = @Composable { size: Int ->
        Portrait(p, Modifier.height(size.dp))
        Spacer(Modifier.height(12.dp))
        FitText(p.name, if (narrow()) 34 else 42, lines = 2)
        if (p.number != null) Text(Phone.pretty(p.number), color = Soft, fontSize = 22.sp, lineHeight = 30.sp)
    }
    val buttons = @Composable { height: Int ->
        val m = Modifier.fillMaxWidth().heightIn(min = height.dp)
        if (p.number != null) BigButton("Anrufen", m, R.drawable.ic_call, Green, size = 34) { failed = !Phone.call(context, p.number) }
        if (p.number == null || p.video != null) BigButton("Anrufen mit Bild", m, R.drawable.ic_video, Green, p.video != null) { failed = !People.video(context, p) }
        if (p.number == null) BigButton("Anrufen ohne Bild", m, R.drawable.ic_call, Green, p.voice != null) { failed = !People.voice(context, p) }
        if (p.number == null || p.chat != null) BigButton("Nachricht schreiben", m, R.drawable.ic_chat, Blue, p.chat != null) { failed = !People.chat(context, p) }
        if (failed) Text("Das hat nicht geklappt. Bitte noch einmal versuchen.", Modifier.fillMaxWidth(), color = Red, fontSize = 24.sp, textAlign = TextAlign.Center)
    }
    if (narrow()) Column(Modifier.fillMaxSize(), Arrangement.SpaceEvenly, Alignment.CenterHorizontally) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) { picture(170) }
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { buttons(92) }
    } else Row(Modifier.fillMaxSize(), Arrangement.spacedBy(32.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.Center, Alignment.CenterHorizontally) { picture(320) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(18.dp)) { buttons(104) }
    }
}

// ---------- Weather ----------

@Composable
fun WeatherScreen() {
    val f = Weather.forecast
    Column(Modifier.fillMaxSize()) {
        if (f == null) {
            Title("Wetter")
            Info(
                when {
                    Config.now.place == null -> "Der Ort fehlt noch. Ein Helfer kann ihn in den Einstellungen eintragen."
                    Weather.failed -> "Das Wetter konnte nicht geladen werden. Bitte später noch einmal versuchen."
                    else -> "Wetter wird geladen …"
                },
            )
            if (Config.now.place != null && Weather.failed) {
                BigButton("Noch einmal versuchen", Modifier.align(Alignment.CenterHorizontally).padding(top = 20.dp).widthIn(max = 420.dp).fillMaxWidth()) { Weather.refresh(true) }
            }
            return@Column
        }
        val big = if (narrow()) 44 else 72
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(if (narrow()) 10.dp else 20.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            Text(Weather.symbol(f.code, f.isDay), fontSize = big.sp, lineHeight = (big * 1.17f).sp)
            Text("${f.temp} °C", color = Ink, fontSize = (big * 0.88f).sp, lineHeight = big.sp, fontWeight = FontWeight.Bold)
            Column(Modifier.weight(1f, fill = false)) {
                Text(Weather.words(f.code), color = Ink, fontSize = if (narrow()) 24.sp else 32.sp, lineHeight = if (narrow()) 28.sp else 38.sp, fontWeight = FontWeight.Bold)
                Text("Jetzt in ${f.place.name}", color = Ink, fontSize = 22.sp, lineHeight = 28.sp)
            }
        }
        Weather.advice(f)?.let {
            Text(
                it, Modifier.padding(vertical = 8.dp).fillMaxWidth().background(Color(0xFFFFE9A8), RoundedCornerShape(14.dp)).padding(14.dp),
                color = Ink, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(8.dp))
        val days = f.days.drop(1).take(if (narrow()) 4 else 5).map { d ->
            val name = if (d.date == LocalDate.now().plusDays(1)) "Morgen"
            else d.date.dayOfWeek.getDisplayName(DayStyle.FULL, Locale.GERMANY)
            Cell(name, d.code, "${d.min} bis ${d.max} °C", d.rain)
        }
        val parts = f.parts.map { Cell(it.name, it.code, "${it.temp} °C", it.rain) }
        val lines = if (narrow()) parts.chunked(2) + days.chunked(2) else listOf(parts, days)
        Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) {
            lines.forEach { line ->
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    line.forEach { WeatherCell(it, Modifier.weight(1f)) }
                }
            }
        }
    }
}

private class Cell(val name: String, val code: Int, val temp: String, val rain: Int)

@Composable
private fun WeatherCell(c: Cell, modifier: Modifier) {
    val box = modifier.fillMaxHeight().panel(20.dp, raised = false).padding(8.dp)
    if (narrow()) Column(box, Arrangement.Center, Alignment.CenterHorizontally) {
        FitText(c.name, 19)
        FitText("${Weather.symbol(c.code)} ${c.temp}", 21)
        FitText("Regen ${c.rain} %", 16, FontWeight.Normal)
    } else Column(box, Arrangement.SpaceEvenly, Alignment.CenterHorizontally) {
        FitText(c.name, 23)
        Text(Weather.symbol(c.code), fontSize = 38.sp, lineHeight = 44.sp)
        FitText(c.temp, 25)
        FitText("Regen ${c.rain} %", 18, FontWeight.Normal)
    }
}

// ---------- Photos ----------

private fun loadPhotos(context: Context): List<Uri> = runCatching {
    val base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    context.contentResolver.query(
        base, arrayOf(MediaStore.Images.Media._ID), null, null, "${MediaStore.Images.Media.DATE_ADDED} DESC",
    )?.use { c -> buildList { while (c.moveToNext()) add(ContentUris.withAppendedId(base, c.getLong(0))) } }
}.getOrNull().orEmpty()

@Composable
private fun rememberPhotos(): List<Uri>? {
    val context = LocalContext.current
    val photos by produceState<List<Uri>?>(null, Device.visits) {
        value = withContext(Dispatchers.IO) { loadPhotos(context) }
    }
    return photos
}

@Composable
private fun Picture(uri: Uri, size: Int, scale: ContentScale, modifier: Modifier) {
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(null, uri) {
        value = null
        value = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.loadThumbnail(uri, Size(size, size), null).asImageBitmap() }.getOrNull()
        }
    }
    Box(modifier) { image?.let { Image(it, "Foto", Modifier.fillMaxSize(), contentScale = scale) } }
}

@Composable
fun PhotosScreen() {
    Column {
        Title("Fotos")
        val list = rememberPhotos() ?: return@Column
        if (list.isEmpty()) {
            Info("Noch keine Fotos vorhanden.")
            return@Column
        }
        PagedGrid(list.indices.toList(), 4, 2) { i, m ->
            Card(m, onClick = { Nav.go(Screen.OnePhoto(i)) }) { Picture(list[i], 500, ContentScale.Crop, Modifier.fillMaxSize()) }
        }
    }
}

@Composable
fun PhotoScreen(first: Int) {
    val list = rememberPhotos() ?: return
    if (list.isEmpty()) return
    var index by rememberSaveable { mutableStateOf(first) }
    val i = index.coerceIn(list.indices)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Picture(list[i], 2000, ContentScale.Fit, Modifier.weight(1f).fillMaxWidth())
        PageButtons("Voriges Foto", "Nächstes Foto", "Foto ${i + 1} von ${list.size}", i > 0, i < list.lastIndex,
            { index = i - 1 }, { index = i + 1 })
    }
}
