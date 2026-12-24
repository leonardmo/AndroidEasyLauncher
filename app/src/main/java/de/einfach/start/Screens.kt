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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            n.from?.let { Portrait(it, Modifier.height(64.dp), 32) }
            FitText(n.title.ifBlank { n.app }, if (narrow()) 28 else 36, modifier = Modifier.weight(1f, fill = false))
        }
        ScrollArea(Modifier.weight(1f)) {
            n.lines.forEach { line ->
                Text(
                    line,
                    Modifier.padding(bottom = 10.dp).panel(24.dp).padding(16.dp),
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
                { m -> BigButton(if (n.from != null) "Chat öffnen" else "${n.app} öffnen", m, size = 22) { if (Notices.open(context, n)) Nav.home() } },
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

// ---------- WhatsApp ----------

/** The latest WhatsApp chats; one tap leads straight into the chat. */
@Composable
fun ChatsScreen() {
    val context = LocalContext.current
    val chats by produceState<List<Person>?>(null, Device.visits) { value = withContext(Dispatchers.IO) { Chats.load(context) } }
    var failed by remember { mutableStateOf(false) }
    Column {
        Title("WhatsApp")
        val list = chats ?: return@Column
        if (failed) Info("Das hat nicht geklappt. Bitte WhatsApp öffnen.")
        if (list.isEmpty()) Info("Noch keine Chats.")
        Box(Modifier.weight(1f)) { if (list.isNotEmpty()) Names(list) { failed = !People.chat(context, it) } }
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp)) {
            SearchButton(Where.People, Modifier.weight(1f))
            BigButton(if (narrow()) "Alle Chats" else "Alle Chats in WhatsApp", Modifier.weight(1f), R.drawable.ic_chat, Green) { failed = !Apps.launch(context, Tiles.WHATSAPP) }
        }
    }
}

/** Without a photo everybody still keeps a colour of their own. */
fun personColor(name: String) = listOf(
    Color(0xFF1D5196), Color(0xFF6A3FA0), Color(0xFF0B6B74), Color(0xFFA8480C), Color(0xFF9C2F6B), Color(0xFF3F6212),
)[Math.floorMod(name.hashCode(), 6)]

@Composable
fun Portrait(p: Person, modifier: Modifier, letter: Int = if (narrow()) 40 else 60) = key(p) { // never the face of whoever was in this place before
    val context = LocalContext.current
    val photo by produceState(p.picture, p) {
        if (p.photo != null) value = withContext(Dispatchers.IO) {
            p.photo?.let { uri ->
                runCatching {
                    context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
                }.getOrNull()
            }
        }
    }
    Box(modifier.aspectRatio(1f, matchHeightConstraintsFirst = true).clip(CircleShape).background(personColor(p.name)), contentAlignment = Alignment.Center) {
        photo?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: Text(p.name.take(1).uppercase(), color = Color.White, fontSize = letter.sp, fontWeight = FontWeight.Bold)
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
        PageButtons(if (narrow()) "Voriges" else "Voriges Foto", if (narrow()) "Nächstes" else "Nächstes Foto", (if (narrow()) "" else "Foto ") + "${i + 1} von ${list.size}", i > 0, i < list.lastIndex,
            { index = i - 1 }, { index = i + 1 })
    }
}
