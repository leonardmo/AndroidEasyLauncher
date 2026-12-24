package de.einfach.start

import android.content.ContentUris
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ---------- WhatsApp ----------

/** The latest WhatsApp chats; one tap leads straight into the chat. */
@Composable
fun ChatsScreen() {
    val context = LocalContext.current
    val chats by produceState<List<Person>?>(null, Device.visits) { value = withContext(Dispatchers.IO) { Chats.load(context) } }
    var failed by remember { mutableStateOf(false) }
    Column {
        Title("WhatsApp")
        val list = chats ?: return@Column Waiting()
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
