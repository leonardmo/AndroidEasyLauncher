package de.einfach.start

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import android.provider.ContactsContract.CommonDataKinds.Phone as PhoneRow
import android.telephony.PhoneNumberUtils
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.Data

data class Person(
    val id: Long, val name: String, val photo: Uri?,
    val chat: Uri?, val voice: Uri?, val video: Uri?, val number: String? = null,
    /** Known only from a WhatsApp chat (see Chats), with its picture there. */
    val chatId: String? = null, val picture: ImageBitmap? = null,
    /** WhatsApp is usually on the mobile number, which need not be the one to call. */
    val mobile: String? = null,
    /** What everybody is sorted by. */
    val last: String = lastName(name),
    /** All of them, to recognise the one being dialled. */
    val numbers: List<String> = listOfNotNull(number),
    /** Not from Contacts: the website the number was found on, or "" if she has said it herself. */
    val source: String? = null,
) {
    val first: String get() = firstName(name)

    /** The letters to find somebody under in the calling menu: first and last name. */
    val letters: Set<Char> get() = setOf(letter(first), letter(last))

    /** The number that begins with what has been dialled so far, or ends with it: at home nobody dials the area code. */
    fun dialled(typed: String): String? {
        val t = national(typed)
        if (t.length < 3) return null
        return numbers.firstOrNull { national(it).startsWith(t) } ?: numbers.firstOrNull { t.length >= 5 && t[0] != '0' && national(it).endsWith(t) }
    }
}

/** +49 30 123, 0049 30 123 and 030 123 are the same number. */
private fun national(number: String) = internationalNumber(number).let { if (it.startsWith("+49")) "0" + it.drop(3) else it }

/** Umlauts belong to their vowel; whoever has no letter at all, such as a bare number, comes under "#". */
fun letter(word: String) = Search.plain(word).firstOrNull()?.uppercaseChar()?.takeIf { it in 'A'..'Z' } ?: '#'

private fun firstName(name: String) =
    name.substringAfter(',').ifBlank { name }.split(Regex("\\s+")).firstOrNull { it.firstOrNull()?.isLetter() == true } ?: name

/** The family name from Contacts, otherwise the last word that is a name. "von der" does not count, as in a telephone book. */
fun lastName(name: String, family: String? = null): String {
    val words = (family?.ifBlank { null } ?: name.substringBefore(',')).replace(Regex("\\(.*?\\)"), " ")
        .split(Regex("\\s+")).filter { it.firstOrNull()?.isLetter() == true }
    if (family.isNullOrBlank()) return words.lastOrNull() ?: name
    return words.dropWhile { it.lowercase() in particles }.joinToString(" ").ifEmpty { family }
}

private val particles = setOf("von", "vom", "van", "der", "den", "dem", "de", "zu", "zur", "zum")

/** Favourites are the contacts with a star. [all] also has everybody else who can be reached. */
data class Contacts(val favourites: List<Person>, val all: List<Person>) {
    /** A recent call knows only number and name; the contact also knows the other ways. The number called stays. */
    fun of(p: Person) = all.firstOrNull { it.name == p.name }?.let { it.copy(number = p.number ?: it.number) } ?: p
}

/** Contacts with a telephone number or WhatsApp. The number also leads to the WhatsApp chat. */
object People {
    private const val CHAT = "vnd.android.cursor.item/vnd.com.whatsapp.profile"
    private const val VOICE = "vnd.android.cursor.item/vnd.com.whatsapp.voip.call"
    private const val VIDEO = "vnd.android.cursor.item/vnd.com.whatsapp.video.call"

    fun load(context: Context): Contacts {
        val found = LinkedHashMap<Long, Person>()
        val starred = HashSet<Long>()
        val main = HashSet<Long>()
        val family = HashMap<Long, String>()
        val types = listOf(CHAT, VOICE, VIDEO, PhoneRow.CONTENT_ITEM_TYPE, StructuredName.CONTENT_ITEM_TYPE)
        runCatching {
            context.contentResolver.query(
                Data.CONTENT_URI,
                arrayOf(
                    Data._ID, Data.CONTACT_ID, Data.DISPLAY_NAME, Data.PHOTO_URI, Data.STARRED, Data.MIMETYPE,
                    PhoneRow.NUMBER, Data.IS_SUPER_PRIMARY, PhoneRow.TYPE,
                    StructuredName.FAMILY_NAME,
                ),
                "${Data.MIMETYPE} IN (${types.joinToString(",") { "?" }})", types.toTypedArray(),
                "${Data.DISPLAY_NAME} COLLATE LOCALIZED ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(1)
                    if (c.getInt(4) == 1) starred += id
                    if (c.getString(5) == StructuredName.CONTENT_ITEM_TYPE) {
                        c.getString(9)?.let { family.putIfAbsent(id, it) }
                        continue
                    }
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
                                numbers = p.numbers + listOfNotNull(n),
                                number = if (p.number == null || better) n else p.number,
                                mobile = p.mobile ?: n.takeIf { c.getInt(8) == PhoneRow.TYPE_MOBILE },
                            )
                        }
                    }
                }
            }
        }
        val all = found.values.map { it.copy(last = lastName(it.name, family[it.id])) }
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

    /** Everybody this device can call, by last name: the phone calls numbers, the tablet also over WhatsApp. */
    fun callable(context: Context, names: List<String>?): Contacts {
        val found = load(context)
        return sorted(found, if (Phone.cellular(context)) found.all.filter { it.number != null } else everybody(context), names)
    }

    /** Everybody who can be written to over WhatsApp, the groups among its latest chats as well. */
    fun writable(context: Context, names: List<String>?): Contacts = sorted(load(context), everybody(context).filter(::hasWhatsApp), names)

    private fun sorted(found: Contacts, who: List<Person>, names: List<String>?): Contacts {
        val all = who.sortedWith(compareBy({ it.letters == setOf('#') }, { Search.plain(it.last) }, { Search.plain(it.name) }))
        val stars = found.favourites.map { it.id }.toSet()
        return Contacts(if (names == null) all.filter { it.id in stars } else chosen(names, all), all)
    }

    /** The favourites with [name] added at the end, or taken out. Somebody who cannot be found just now stays in. */
    fun toggled(names: List<String>, all: List<Person>, name: String): List<String> {
        val now = names.flatMap { n -> chosen(listOf(n), all).map { it.name }.ifEmpty { listOf(n) } }.distinct()
        return if (name in now) now - name else now + name
    }

    /** Only a guess for somebody without a chat so far: a landline number has no WhatsApp. */
    fun hasWhatsApp(p: Person) = p.source == null && (p.chat != null || p.voice != null || p.chatId != null ||
        listOfNotNull(p.mobile, p.number).any { n -> internationalNumber(n).let { it.startsWith("+") && (!it.startsWith("+49") || it.startsWith("+491")) } })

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

    /** The chat with [text] already written into it, which WhatsApp only offers for numbers. */
    fun draft(c: Context, p: Person, text: String) = chatByNumber(c, p.mobile ?: p.number, text) || chat(c, p) || p.chatId != null && share(c, p.chatId, text)

    /** A group that is no longer among WhatsApp's latest chats, which are the only ones it lets others open. */
    private fun share(c: Context, chat: String, text: String) = Apps.start(
        c, Intent(Intent.ACTION_SEND).setPackage(Tiles.WHATSAPP).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).putExtra("jid", chat),
    )

    /** Works without WhatsApp knowing the contact; if the number has no WhatsApp, WhatsApp says so. */
    private fun chatByNumber(c: Context, number: String?, text: String? = null): Boolean {
        val full = PhoneNumberUtils.formatNumberToE164(number ?: return false, "DE") ?: return false
        return Apps.start(c, Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${full.drop(1)}" + if (text == null) "" else "?text=${Uri.encode(text)}")).setPackage(Tiles.WHATSAPP))
    }

    fun video(c: Context, p: Person) = open(c, p.video, VIDEO)

    private fun open(c: Context, row: Uri?, type: String): Boolean {
        row ?: return false
        return Apps.start(
            c, Intent(Intent.ACTION_VIEW).setDataAndType(row, type).setPackage(Tiles.WHATSAPP),
        )
    }
}
