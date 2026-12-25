package de.einfach.start

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

/** Tile ids: "@name" is built in, everything else is a package name. */
object Tiles {
    const val PEOPLE = "@people"
    const val WEATHER = "@weather"
    const val PHOTOS = "@photos"
    const val TV = "@tv"
    const val CAMERA = "@camera"
    const val DIAL = "@dial"
    const val RECENT = "@recent"
    const val HOTSPOT = "@hotspot"
    const val ALARM = "@alarm"
    const val RADIO = "@radio"
    const val TIMER = "@timer"
    const val LISTEN = "@listen"
    const val ALL = "@all"
    const val SEARCH = "@search"
    const val ASSISTANT = "@assistant"
    const val INTERNET = "@internet"
    const val FAMILY = "@family"
    const val WHATSAPP = "com.whatsapp"
    const val ZDF = "com.zdf.android.mediathek"
    const val ARD = "de.swr.avp.ard"

    val builtIn = listOf(ASSISTANT, SEARCH, PEOPLE, DIAL, RECENT, HOTSPOT, ALARM, TIMER, RADIO, WEATHER, TV, INTERNET, PHOTOS, CAMERA, LISTEN, FAMILY)
}

data class AppInfo(val pkg: String, val label: String)

object Apps {
    private val icons = HashMap<String, ImageBitmap?>()

    fun all(context: Context): List<AppInfo> {
        val pm = context.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(main, 0)
            .map { AppInfo(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .filter { it.pkg != context.packageName }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }

    /** Our own pages that make sense on this device. */
    fun pages(context: Context): List<String> = (Tiles.builtIn - Tiles.SEARCH - Tiles.ASSISTANT).filter {
        when (it) {
            Tiles.DIAL, Tiles.RECENT -> Phone.possible(context)
            Tiles.HOTSPOT -> Phone.cellular(context)
            Tiles.LISTEN -> "hearing" in Config.now.bar
            Tiles.FAMILY -> Video.hasRoom()
            else -> true
        }
    }

    fun label(context: Context, id: String): String = when (id) {
        Tiles.SEARCH -> "Suchen"
        Tiles.ASSISTANT -> "Sprechen"
        Tiles.INTERNET -> "Internet"
        Tiles.PEOPLE -> "Anrufen"
        Tiles.DIAL -> "Nummer wählen"
        Tiles.RECENT -> "Letzte Anrufe"
        Tiles.HOTSPOT -> "Internet fürs Tablet"
        Tiles.ALARM -> "Wecker"
        Tiles.RADIO -> "Radio"
        Tiles.TIMER -> "Timer"
        Tiles.ALL -> "Alle Apps"
        Tiles.WEATHER -> "Wetter"
        Tiles.PHOTOS -> "Fotos"
        Tiles.TV -> "Fernsehen"
        Tiles.CAMERA -> "Kamera"
        Tiles.LISTEN -> "Zuhören"
        Tiles.FAMILY -> "Videoanruf"
        Tiles.WHATSAPP -> "WhatsApp"
        Tiles.ZDF -> "ZDF"
        Tiles.ARD -> "ARD"
        else -> runCatching {
            val pm = context.packageManager
            pm.getApplicationInfo(id, 0).loadLabel(pm).toString()
        }.getOrDefault(id)
    }

    fun icon(context: Context, pkg: String): ImageBitmap? = icons.getOrPut(pkg) {
        runCatching {
            context.packageManager.getApplicationIcon(pkg).toBitmap(192, 192).asImageBitmap()
        }.getOrNull()
    }

    /**
     * False when the app is missing, so the caller can explain that.
     * The app's old screens are closed first, so a tile always leads to the same start page.
     * Not during a call: that would close the call screen.
     */
    fun launch(context: Context, pkg: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        if (Notices.all.none { it.isCall && it.pkg == pkg }) intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return start(context, intent)
    }

    fun camera(context: Context): Boolean =
        start(context, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))

    fun store(context: Context, pkg: String): Boolean =
        start(context, Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")))

    fun start(context: Context, intent: Intent): Boolean = runCatching {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
}
