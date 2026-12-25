package de.einfach.start

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.Display
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.coroutines.resume

/**
 * "Problem": a picture of the screen as it is, with the last lines of the diary, to the helper named in the config (a person
 * or a group), over WhatsApp. Both also stay on the device (the last ten times), so nothing is lost if sending fails.
 */
object Report {
    private const val KEEP = 10
    private var running = false

    fun start(service: BarService) {
        if (Config.now.helper == null || running) return
        running = true
        // The page she was on, before anything of ours covers it.
        val from = if (HomeButton.launcherVisible) null else service.rootInActiveWindow?.packageName?.toString()
        service.launch {
            try {
                Diary.note("Problem", "GEMELDET")
                val shot = picture(service)
                val file = withContext(Dispatchers.IO) { runCatching { keep(service, shot) }.onFailure { Diary.note("Problem", "BILD NICHT GESPEICHERT", it) }.getOrNull() }
                val person = withContext(Dispatchers.IO) { recipient(service) }
                if (!service.ask("Bild schicken und um Hilfe bitten?", R.drawable.ic_report, Green)) {
                    Diary.note("Problem", "nicht geschickt")
                    return@launch
                }
                val words = withContext(Dispatchers.IO) { caption(Diary.state(), Diary.last(40)) }
                if (person == null || file == null || !WhatsApp.picture(service, person, uri(service, file), words) { back(service, from) }) {
                    Diary.note("Problem", "GING NICHT: " + if (person == null) "Helfer oder Gruppe nicht gefunden" else if (file == null) "kein Bild" else "WhatsApp geht nicht auf")
                    val sign = service.showSign("Das ging leider nicht", R.drawable.ic_report, waiting = false)
                    delay(SIGN_TIME)
                    service.hideSign(sign)
                }
            } finally {
                running = false
            }
        }
    }

    private fun store(c: Context) = c.getSharedPreferences("report", Context.MODE_PRIVATE)

    /** WhatsApp names only its latest chats. So the address of the helper's one is kept whenever it is among them. */
    fun remember(c: Context, chats: List<Person>, helper: String? = Config.now.helper) {
        // Renamed: the address stays, and the page in WhatsApp is recognised by the new name.
        val old = store(c)
        if (old.getString("name", null) == helper) chats.firstOrNull { it.chatId == old.getString("chat", null) }?.let { old.edit().putString("title", it.name).apply() }
        val chat = chats.firstOrNull { it.name.equals(helper, ignoreCase = true) } ?: return
        store(c).edit().putString("name", helper).putString("chat", chat.chatId).putString("title", chat.name).apply()
    }

    /** Who gets it. A group that was renamed meanwhile is still the same one, under its new name. */
    fun recipient(c: Context): Person? {
        val helper = Config.now.helper ?: return null
        val all = People.everybody(c)
        all.firstOrNull { it.name.equals(helper, ignoreCase = true) }?.let { return it }
        val chat = store(c).getString("chat", null)?.takeIf { store(c).getString("name", null) == helper }
            ?: return People.chosen(listOf(helper), all).firstOrNull()
        return Chats.load(c).firstOrNull { it.chatId == chat } ?: Person(-1, store(c).getString("title", null) ?: helper, null, null, null, null, chatId = chat)
    }

    /** To where she was when it went wrong. */
    private fun back(service: BarService, pkg: String?) {
        if (pkg == null || pkg == service.packageName || !Apps.launch(service, pkg)) goHome(service)
    }

    private suspend fun picture(service: AccessibilityService): Bitmap? = suspendCancellableCoroutine { waiting ->
        service.takeScreenshot(Display.DEFAULT_DISPLAY, service.mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
            override fun onSuccess(shot: AccessibilityService.ScreenshotResult) {
                val picture = shot.hardwareBuffer.use { Bitmap.wrapHardwareBuffer(it, shot.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false) }
                waiting.resume(picture)
            }
            override fun onFailure(code: Int) {
                Diary.note("Problem", "kein Bild, Fehler $code")
                waiting.resume(null)
            }
        })
    }

    private fun folder(c: Context) = File(c.filesDir, "reports").apply { mkdirs() }

    private fun keep(c: Context, shot: Bitmap?): File? {
        val name = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"))
        val file = shot?.let { File(folder(c), "$name.jpg").apply { outputStream().use { out -> it.compress(Bitmap.CompressFormat.JPEG, 85, out) } } }
        folder(c).listFiles()?.sortedByDescending { it.name }?.drop(KEEP)?.forEach { it.delete() }
        return file
    }

    private fun uri(c: Context, f: File): Uri = FileProvider.getUriForFile(c, "${c.packageName}.files", f)

    /** For the helper's settings page: the whole diary, to whichever app they choose. */
    suspend fun shareDiary(c: Context) {
        val file = File(folder(c), "Protokoll.txt")
        if (withContext(Dispatchers.IO) { runCatching { Diary.all(file) }.isFailure }) return Diary.note("Problem", "PROTOKOLL NICHT GESPEICHERT")
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri(c, file)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = android.content.ClipData.newRawUri(null, uri(c, file))
        Apps.start(c, Intent.createChooser(send, "Protokoll senden").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }
}

/** WhatsApp allows about 1000 characters below a picture: the newest lines count. */
fun caption(state: String, lines: List<String>, most: Int = 900): String {
    var room = most - state.length
    val fit = lines.map { it.take(160) }.takeLastWhile { room -= it.length + 1; room >= 0 }
    return "Problem gemeldet\n$state\n\n" + fit.joinToString("\n")
}
