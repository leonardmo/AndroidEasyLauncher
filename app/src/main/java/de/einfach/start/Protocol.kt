package de.einfach.start

import android.content.Context
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

/**
 * What she asked the assistant and what came of it, word for word, to find out later what works and what does not.
 * Unlike the [Diary] this is private: it stays on the device, is never part of "Problem" or of the diary that can be sent,
 * and is only read with "scripts/log.sh <serial> assistant". Only text, one file a day.
 */
object Protocol {
    private const val DAYS = 60L
    private val writer = Executors.newSingleThreadExecutor()
    private val clock = DateTimeFormatter.ofPattern("HH:mm:ss")

    private fun folder(c: Context) = File(c.noBackupFilesDir, "assistant")

    fun add(c: Context, what: String, text: String) {
        val line = protocolLine(LocalTime.now().format(clock), what, text)
        writer.execute {
            runCatching {
                val folder = folder(c).apply { mkdirs() }
                val today = LocalDate.now()
                val file = File(folder, "$today.txt")
                if (!file.exists()) folder.listFiles()?.filter { it.name < today.minusDays(DAYS).toString() }?.forEach { it.delete() }
                file.appendText(line)
            }.onFailure { Diary.note("Assistent", "MITSCHRIFT GEHT NICHT", it) }
        }
    }
}

/** A new request begins after an empty line; further lines of a text are set in. */
fun protocolLine(time: String, what: String, text: String) =
    (if (what == "SIE") "\n" else "") + "$time  $what: ${text.trim().replace(Regex("\\s*\\n\\s*"), "\n              ")}\n"
