package de.einfach.start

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val PhotoColor = tileColor(Tiles.PHOTOS)

/** Faces are rarely at the bottom: what is cut off an upright photo is cut off there. */
private val Upper = BiasAlignment(0f, -0.5f)

/** One folder: its folders first, then its photos, all as large pictures. The page is the same however deep it lies. */
@Composable
fun PhotosScreen(screen: Screen.Photos) = key(screen) {
    val context = LocalContext.current
    val folders = Config.now.photoFolders
    val loaded by produceState(screen.album, Device.visits, folders) {
        if (screen.album == null) value = withContext(Dispatchers.IO) { Photos.first(Photos.load(context).orEmpty(), folders) }
    }
    Column {
        val album = loaded
        Title(album?.title ?: "Fotos")
        when {
            album == null -> Waiting()
            album.count == 0 -> Info("Noch keine Fotos vorhanden.")
            else -> PagedGrid(album.albums + album.photos.indices.toList(), Photos.PAGE / 2, 2, at = screen.at) { entry, m ->
                if (entry is Album) AlbumCard(entry, m)
                else (entry as Int).let { i ->
                    Card(m, onClick = { Nav.go(Screen.OnePhoto(album, i, screen)) }) { Small(album.photos[i], "Foto ${i + 1}", Modifier.fillMaxSize()) }
                }
            }
        }
    }
}

@Composable
private fun AlbumCard(album: Album, modifier: Modifier) = Card(modifier, PhotoColor, { Nav.go(Screen.Photos(album)) }) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth()) { album.cover?.let { Small(it, null, Modifier.fillMaxSize()) } }
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            FitText(album.title, 24)
            FitText(album.note.ifEmpty { if (album.count == 1) "1 Foto" else "${album.count} Fotos" }, 18, FontWeight.Normal)
        }
    }
}

@Composable
private fun Small(photo: Photo, description: String?, modifier: Modifier) = key(photo) {
    val context = LocalContext.current
    BoxWithConstraints(modifier) {
        val (width, height) = constraints.maxWidth to constraints.maxHeight
        val image by produceState(Photos.ready(photo, width, height), width, height) {
            value = withContext(Photos.reading) { Photos.thumbnail(context, photo, width, height) }
        }
        image?.let { Image(it, description, Modifier.fillMaxSize(), alignment = Upper, contentScale = ContentScale.Crop) }
    }
}

/** One photo on black, as large as the screen allows, with its buttons always in the same place. */
@Composable
fun PhotoScreen(screen: Screen.OnePhoto) {
    val context = LocalContext.current
    val photos = screen.album.photos
    val i = screen.index.coerceIn(photos.indices)
    // Null: cannot be shown. Only this photo and its neighbours are kept, as they are large.
    val images = remember { mutableStateMapOf<Int, ImageBitmap?>() }
    val side = context.resources.displayMetrics.run { maxOf(widthPixels, heightPixels) }.coerceAtMost(2560)

    fun show(index: Int) {
        screen.index = index
        // "Zurück" leads to the page of the folder this photo is on.
        screen.from.at.intValue = screen.album.albums.size + index
    }
    LaunchedEffect(i) {
        images.keys.filter { it !in i - 1..i + 1 }.forEach { images.remove(it) }
        for (n in listOf(i, i + 1, i - 1)) if (n in photos.indices && n !in images) images[n] = withContext(Dispatchers.IO) { Photos.large(context, photos[n], side) }
    }

    val picture = @Composable { m: Modifier ->
        Box(m, Alignment.Center) {
            val image = images[i]
            if (image != null) Image(image, "Foto ${i + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            else if (i in images) FitText("Dieses Foto lässt sich nicht zeigen.", 26, color = Color.White)
            else key(i) { Waiting(ink = Color.White) }
        }
    }
        val where = @Composable { m: Modifier ->
            Column(m, horizontalAlignment = Alignment.CenterHorizontally) {
                FitText(screen.album.title, 20, color = Color.White)
                FitText("${i + 1} von ${photos.size}", 20, FontWeight.Normal, color = Color.White)
            }
        }
        val previous = @Composable { m: Modifier -> PhotoButton("Voriges", R.drawable.ic_previous, m, enabled = i > 0) { show(i - 1) } }
        val next = @Composable { m: Modifier -> PhotoButton("Nächstes", R.drawable.ic_next, m, enabled = i < photos.lastIndex) { show(i + 1) } }
        val back = @Composable { m: Modifier -> BarGroup(listOf("back"), m) }
    // Beside the photo, as on every page. Most photos are not as wide as the screen, so nothing of them is lost.
    if (beside()) return Row(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp)) {
        val left = Config.now.controlsLeft
        if (!left) picture(Modifier.weight(1f).fillMaxHeight())
        Column(Modifier.width(184.dp).fillMaxHeight().padding(vertical = 8.dp), Arrangement.SpaceBetween) {
            where(Modifier.fillMaxWidth())
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                previous(Modifier.fillMaxWidth())
                next(Modifier.fillMaxWidth())
            }
            back(Modifier.fillMaxWidth())
        }
        if (left) picture(Modifier.weight(1f).fillMaxHeight())
    }
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(8.dp)) {
        picture(Modifier.weight(1f).fillMaxWidth())
        // "Zurück" leads away from the photos, so it stands apart from the two that turn them.
        if (narrow()) {
            where(Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { previous(Modifier.weight(1f)); next(Modifier.weight(1f)) }
            back(Modifier.padding(top = APART).fillMaxWidth())
        } else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            where(Modifier.weight(0.9f))
            previous(Modifier.weight(1.3f))
            next(Modifier.weight(1.3f))
            Spacer(Modifier.width(APART))
            back(Modifier.weight(1.3f))
        }
    }
}

@Composable
private fun PhotoButton(text: String, icon: Int, modifier: Modifier, enabled: Boolean, onClick: () -> Unit) =
    BigButton(text, modifier.heightIn(max = 76.dp), icon, enabled = enabled, onClick = onClick)
