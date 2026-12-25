package de.einfach.start

import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

/**
 * The latest WhatsApp chats, people and groups. WhatsApp hands them to whichever app is the home screen, with
 * name and picture; opening one leads straight into that chat. Works without any access to contacts.
 */
object Chats {
    private fun apps(c: Context) = c.getSystemService(LauncherApps::class.java)

    fun load(c: Context): List<Person> = runCatching {
        val query = LauncherApps.ShortcutQuery().setPackage(Tiles.WHATSAPP)
            .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
        // Conversations are the long-lived ones; the others are functions such as "camera".
        apps(c).getShortcuts(query, Process.myUserHandle()).orEmpty()
            .filter { it.isEnabled && it.isDynamic && !it.categories.isNullOrEmpty() }
            .sortedBy { it.rank }
            .map { s ->
                val name = (s.shortLabel ?: s.longLabel ?: "").toString()
                val picture = runCatching { apps(c).getShortcutIconDrawable(s, 0)?.toBitmap(256, 256)?.asImageBitmap() }.getOrNull()
                Person(s.id.hashCode().toLong(), name, null, null, null, null, chatId = s.id, picture = picture)
            }
            .filter { it.name.isNotBlank() }
            .also { Report.remember(c, it) }
    }.getOrDefault(emptyList())

    fun open(c: Context, id: String): Boolean =
        runCatching { apps(c).startShortcut(Tiles.WHATSAPP, id, null, null, Process.myUserHandle()) }.isSuccess
}
