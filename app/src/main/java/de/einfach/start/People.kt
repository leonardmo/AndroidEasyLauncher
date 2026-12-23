package de.einfach.start

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone as PhoneRow
import android.provider.ContactsContract.Data

data class Person(
    val id: Long, val name: String, val photo: Uri?,
    val chat: Uri?, val voice: Uri?, val video: Uri?, val number: String? = null,
)

/** Favourites are the contacts with a star. [all] also has everybody else who can be reached. */
data class Contacts(val favourites: List<Person>, val all: List<Person>)

/** Contacts reachable by telephone (if this device can call) or over WhatsApp. */
object People {
    private const val CHAT = "vnd.android.cursor.item/vnd.com.whatsapp.profile"
    private const val VOICE = "vnd.android.cursor.item/vnd.com.whatsapp.voip.call"
    private const val VIDEO = "vnd.android.cursor.item/vnd.com.whatsapp.video.call"

    fun load(context: Context): Contacts {
        val found = LinkedHashMap<Long, Person>()
        val starred = HashSet<Long>()
        val main = HashSet<Long>()
        val types = listOfNotNull(CHAT, VOICE, VIDEO, PhoneRow.CONTENT_ITEM_TYPE.takeIf { Phone.possible(context) })
        runCatching {
            context.contentResolver.query(
                Data.CONTENT_URI,
                arrayOf(
                    Data._ID, Data.CONTACT_ID, Data.DISPLAY_NAME, Data.PHOTO_URI, Data.STARRED, Data.MIMETYPE,
                    PhoneRow.NUMBER, Data.IS_SUPER_PRIMARY,
                ),
                "${Data.MIMETYPE} IN (${types.joinToString(",") { "?" }})", types.toTypedArray(),
                "${Data.DISPLAY_NAME} COLLATE LOCALIZED ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(1)
                    if (c.getInt(4) == 1) starred += id
                    val row = ContentUris.withAppendedId(Data.CONTENT_URI, c.getLong(0))
                    val p = found[id] ?: Person(
                        id, c.getString(2) ?: "Unbekannt", c.getString(3)?.let(Uri::parse), null, null, null,
                    )
                    // With several numbers: the one marked as default in Contacts, otherwise the first.
                    found[id] = when (c.getString(5)) {
                        CHAT -> p.copy(chat = p.chat ?: row)
                        VOICE -> p.copy(voice = p.voice ?: row)
                        VIDEO -> p.copy(video = p.video ?: row)
                        else -> if (p.number == null || (c.getInt(7) != 0 && main.add(id))) p.copy(number = c.getString(6)) else p
                    }
                }
            }
        }
        val all = found.values.toList()
        return Contacts(all.filter { it.id in starred }, all)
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
