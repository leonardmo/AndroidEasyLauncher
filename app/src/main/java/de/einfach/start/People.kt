package de.einfach.start

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import android.provider.ContactsContract.CommonDataKinds.Phone as PhoneRow
import android.telephony.PhoneNumberUtils
import android.provider.ContactsContract.Data

data class Person(
    val id: Long, val name: String, val photo: Uri?,
    val chat: Uri?, val voice: Uri?, val video: Uri?, val number: String? = null,
    /** Known only from a WhatsApp chat (see Chats), with its picture there. */
    val chatId: String? = null, val picture: ImageBitmap? = null,
    /** WhatsApp is usually on the mobile number, which need not be the one to call. */
    val mobile: String? = null,
)

/** Favourites are the contacts with a star. [all] also has everybody else who can be reached. */
data class Contacts(val favourites: List<Person>, val all: List<Person>)

/** Contacts with a telephone number or WhatsApp. The number also leads to the WhatsApp chat. */
object People {
    private const val CHAT = "vnd.android.cursor.item/vnd.com.whatsapp.profile"
    private const val VOICE = "vnd.android.cursor.item/vnd.com.whatsapp.voip.call"
    private const val VIDEO = "vnd.android.cursor.item/vnd.com.whatsapp.video.call"

    fun load(context: Context): Contacts {
        val found = LinkedHashMap<Long, Person>()
        val starred = HashSet<Long>()
        val main = HashSet<Long>()
        val types = listOf(CHAT, VOICE, VIDEO, PhoneRow.CONTENT_ITEM_TYPE)
        runCatching {
            context.contentResolver.query(
                Data.CONTENT_URI,
                arrayOf(
                    Data._ID, Data.CONTACT_ID, Data.DISPLAY_NAME, Data.PHOTO_URI, Data.STARRED, Data.MIMETYPE,
                    PhoneRow.NUMBER, Data.IS_SUPER_PRIMARY, PhoneRow.TYPE,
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
                        else -> {
                            val n = c.getString(6)
                            val better = c.getInt(7) != 0 && main.add(id)
                            p.copy(
                                number = if (p.number == null || better) n else p.number,
                                mobile = p.mobile ?: n.takeIf { c.getInt(8) == PhoneRow.TYPE_MOBILE },
                            )
                        }
                    }
                }
            }
        }
        val all = found.values.toList()
        return Contacts(all.filter { it.id in starred }, all)
    }

    /** Contacts, each with their WhatsApp chat if there is one; then chats with people or groups that are no contacts. */
    fun everybody(context: Context): List<Person> {
        val chats = Chats.load(context)
        val known = load(context).all.map { p ->
            chats.firstOrNull { it.name == p.name }?.let { p.copy(chatId = it.chatId, picture = it.picture) } ?: p
        }
        return known + chats.filter { chat -> known.none { it.name == chat.name } }
    }

    /** The people named in the config, in that order: by full name, otherwise everybody with that first or last name. */
    fun chosen(names: List<String>, all: List<Person>): List<Person> = names.flatMap { name ->
        all.filter { it.name.equals(name, ignoreCase = true) }.ifEmpty {
            val words = name.lowercase().split(" ")
            all.filter { p -> p.name.lowercase().split(" ", "-", ",").containsAll(words) }
        }
    }.distinct()

    /** Somebody just mentioned: the exact name first, then with a wrong letter. If several fit, the one she usually calls. */
    fun named(name: String, usual: List<String>, all: List<Person>): List<Person> {
        val fit = chosen(listOf(name), all).ifEmpty { all.filter { Search.matches(name, it.name) } }
        return chosen(usual, all).filter { it in fit }.takeIf { it.size == 1 } ?: fit
    }

    fun chat(c: Context, p: Person) = when {
        p.chatId != null -> Chats.open(c, p.chatId)
        p.chat != null -> open(c, p.chat, CHAT)
        else -> chatByNumber(c, p.mobile ?: p.number)
    }

    /** Works without WhatsApp knowing the contact; if the number has no WhatsApp, WhatsApp says so. */
    private fun chatByNumber(c: Context, number: String?): Boolean {
        val full = PhoneNumberUtils.formatNumberToE164(number ?: return false, "DE") ?: return false
        return Apps.start(c, Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${full.drop(1)}")).setPackage(Tiles.WHATSAPP))
    }

    fun voice(c: Context, p: Person) = open(c, p.voice, VOICE)
    fun video(c: Context, p: Person) = open(c, p.video, VIDEO)

    private fun open(c: Context, row: Uri?, type: String): Boolean {
        row ?: return false
        return Apps.start(
            c, Intent(Intent.ACTION_VIEW).setDataAndType(row, type).setPackage(Tiles.WHATSAPP),
        )
    }
}
