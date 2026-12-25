package de.einfach.start

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
