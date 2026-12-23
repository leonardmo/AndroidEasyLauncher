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
import androidx.compose.ui.graphics.Brush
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
            BigButton("Fertig", Modifier.width(320.dp), color = Green) { Nav.back() }
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        Title(n.title.ifBlank { n.app })
        ScrollArea(Modifier.weight(1f)) {
            n.lines.forEach { line ->
                Text(
                    line,
                    Modifier.padding(bottom = 10.dp).glass(20.dp, raised = false).padding(16.dp),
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
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (n.reply != null) BigButton("Antworten", Modifier.weight(1f), R.drawable.ic_chat, Green) { writing = true }
                BigButton("Vorlesen", Modifier.weight(1f), R.drawable.ic_speaker) {
                    speak((listOf(n.title) + n.lines).joinToString(". "))
                }
                BigButton("${n.app} öffnen", Modifier.weight(1f)) {
                    if (Notices.open(context, n)) Nav.home()
                }
                BigButton("Gelesen, weg damit", Modifier.weight(1f), color = Color(0xFF55607A)) {
                    Notices.dismiss(n)
                    Nav.back()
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
    val people by produceState<List<Person>?>(null, Device.visits) {
        value = withContext(Dispatchers.IO) { People.load(context) }
    }
    Column {
        Title("Wen möchten Sie anrufen?")
        val list = people ?: return@Column
        if (list.isEmpty()) {
            Info("Hier erscheinen Kontakte mit WhatsApp. Ein Helfer kann sie in der Kontakte-App anlegen und mit einem Stern markieren.")
            return@Column
        }
        PagedGrid(list, 4, 2) { p, m ->
            Card(m, onClick = { Nav.go(Screen.OnePerson(p)) }) {
                Column(Modifier.fillMaxSize().padding(10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                    Portrait(p, Modifier.weight(1f))
                    FitText(p.name, 26)
                }
            }
        }
    }
}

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
    Box(modifier.aspectRatio(1f, matchHeightConstraintsFirst = true).clip(CircleShape).background(Brush.verticalGradient(listOf(Color(0xFF3B82CC), Blue))), contentAlignment = Alignment.Center) {
        photo?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: Text(p.name.take(1).uppercase(), color = Color.White, fontSize = 60.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun PersonScreen(p: Person) {
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxSize(), Arrangement.spacedBy(32.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.Center, Alignment.CenterHorizontally) {
            Portrait(p, Modifier.weight(1f, fill = false).heightIn(max = 340.dp))
            Spacer(Modifier.height(12.dp))
            FitText(p.name, 42, lines = 2)
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(18.dp)) {
            val m = Modifier.fillMaxWidth().heightIn(min = 104.dp)
            BigButton("Anrufen mit Bild", m, R.drawable.ic_video, Green, p.video != null) { failed = !People.video(context, p) }
            BigButton("Anrufen ohne Bild", m, R.drawable.ic_call, Green, p.voice != null) { failed = !People.voice(context, p) }
            BigButton("Nachricht schreiben", m, R.drawable.ic_chat, Blue, p.chat != null) { failed = !People.chat(context, p) }
            if (failed) Text("Das hat nicht geklappt. Bitte WhatsApp öffnen.", color = Red, fontSize = 24.sp)
        }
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
                    Prefs.place == null -> "Der Ort fehlt noch. Ein Helfer kann ihn in den Einstellungen eintragen."
                    Weather.failed -> "Das Wetter konnte nicht geladen werden. Bitte später noch einmal versuchen."
                    else -> "Wetter wird geladen …"
                },
            )
            if (Prefs.place != null && Weather.failed) {
                BigButton("Noch einmal versuchen", Modifier.padding(top = 20.dp).width(420.dp)) { Weather.refresh(true) }
            }
            return@Column
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
            Text(Weather.symbol(f.code, f.isDay), fontSize = 72.sp, lineHeight = 84.sp)
            Text("${f.temp} °C", color = Ink, fontSize = 64.sp, lineHeight = 72.sp, fontWeight = FontWeight.Bold)
            Column(Modifier.weight(1f)) {
                Text(Weather.words(f.code), color = Ink, fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold)
                Text("Jetzt in ${f.place.name}", color = Ink, fontSize = 22.sp, lineHeight = 28.sp)
            }
        }
        Weather.advice(f)?.let {
            Text(
                it, Modifier.padding(vertical = 8.dp).fillMaxWidth().background(Color(0xFFFFE9A8), RoundedCornerShape(14.dp)).padding(14.dp),
                color = Ink, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            f.parts.forEach { WeatherCell(it.name, it.code, "${it.temp} °C", it.rain, Modifier.weight(1f)) }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            f.days.drop(1).take(5).forEach { d ->
                val name = if (d.date == LocalDate.now().plusDays(1)) "Morgen"
                else d.date.dayOfWeek.getDisplayName(DayStyle.FULL, Locale.GERMANY)
                WeatherCell(name, d.code, "${d.min} bis ${d.max} °C", d.rain, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun WeatherCell(name: String, code: Int, temp: String, rain: Int, modifier: Modifier) {
    Column(
        modifier.fillMaxHeight().glass(24.dp, raised = false).padding(8.dp),
        Arrangement.SpaceEvenly, Alignment.CenterHorizontally,
    ) {
        FitText(name, 23)
        Text(Weather.symbol(code), fontSize = 38.sp, lineHeight = 44.sp)
        FitText(temp, 25)
        FitText("Regen $rain %", 18, FontWeight.Normal)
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
