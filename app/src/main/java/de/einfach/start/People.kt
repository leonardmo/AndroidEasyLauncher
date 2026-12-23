package de.einfach.start

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract.Data

data class Person(
    val id: Long, val name: String, val photo: Uri?,
    val chat: Uri?, val voice: Uri?, val video: Uri?,
)

/** Contacts reachable over WhatsApp. Favourites (star in Contacts) only, or everybody if none are set. */
object People {
    private const val CHAT = "vnd.android.cursor.item/vnd.com.whatsapp.profile"
    private const val VOICE = "vnd.android.cursor.item/vnd.com.whatsapp.voip.call"
    private const val VIDEO = "vnd.android.cursor.item/vnd.com.whatsapp.video.call"

    fun load(context: Context): List<Person> {
        val found = LinkedHashMap<Long, Person>()
        val starred = HashSet<Long>()
        runCatching {
            context.contentResolver.query(
                Data.CONTENT_URI,
                arrayOf(Data._ID, Data.CONTACT_ID, Data.DISPLAY_NAME, Data.PHOTO_URI, Data.STARRED, Data.MIMETYPE),
                "${Data.MIMETYPE} IN (?,?,?)", arrayOf(CHAT, VOICE, VIDEO),
                "${Data.DISPLAY_NAME} COLLATE LOCALIZED ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(1)
                    if (c.getInt(4) == 1) starred += id
                    val row = ContentUris.withAppendedId(Data.CONTENT_URI, c.getLong(0))
                    val p = found[id] ?: Person(
                        id, c.getString(2) ?: "Unbekannt", c.getString(3)?.let(Uri::parse), null, null, null,
                    )
                    // Keep the first number when a contact has several.
                    found[id] = when (c.getString(5)) {
                        CHAT -> p.copy(chat = p.chat ?: row)
                        VOICE -> p.copy(voice = p.voice ?: row)
                        else -> p.copy(video = p.video ?: row)
                    }
                }
            }
        }
        val all = found.values.toList()
        return if (starred.isEmpty()) all else all.filter { it.id in starred }
    }

    fun chat(c: Context, p: Person) = open(c, p.chat, CHAT)
    fun voice(c: Context, p: Person) = open(c, p.voice, VOICE)
    fun video(c: Context, p: Person) = open(c, p.video, VIDEO)

    private fun open(c: Context, row: Uri?, type: String): Boolean {
        row ?: return false
        return Apps.start(
            c, Intent(Intent.ACTION_VIEW).setDataAndType(row, type).setPackage(Tiles.WHATSAPP),
        )
    }
}
