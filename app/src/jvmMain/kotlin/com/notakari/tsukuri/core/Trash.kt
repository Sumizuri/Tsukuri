package com.notakari.tsukuri.core

import java.awt.Desktop
import java.io.File
import java.net.URLEncoder
import java.nio.file.Files
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

// Moves files to the trash of the system, so a delete can be undone there.
object Trash {
    private val os = System.getProperty("os.name").lowercase()

    // What the system calls its trash.
    val name: String = if ("win" in os) "Recycle Bin" else "Trash"

    private val desktop: Boolean get() = Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH)

    // Java can use the trash on Windows and Mac. Linux uses the desktop's own command or the shared trash folder.
    fun available(): Boolean = desktop || "linux" in os

    fun move(file: File): Boolean = when {
        desktop -> Desktop.getDesktop().moveToTrash(file)
        "linux" in os -> gio(file) || shared(file)
        else -> false
    }

    private fun gio(file: File): Boolean = try {
        val run = ProcessBuilder("gio", "trash", file.absolutePath).redirectErrorStream(true).start()
        run.waitFor(20, TimeUnit.SECONDS) && run.exitValue() == 0 && !file.exists()
    } catch (_: Exception) {
        false
    }

    // The trash folder every Linux desktop reads: the file goes in files, and a note of where it was goes in info.
    private fun shared(file: File): Boolean {
        val home = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() } ?: (System.getProperty("user.home") + "/.local/share")
        val trash = File(home, "Trash")
        val files = File(trash, "files").apply { mkdirs() }
        val info = File(trash, "info").apply { mkdirs() }
        var name = file.name
        var n = 1
        while (File(files, name).exists() || File(info, "$name.trashinfo").exists()) name = "${file.name}.${n++}"
        val path = file.absolutePath.split('/').joinToString("/") { URLEncoder.encode(it, Charsets.UTF_8).replace("+", "%20") }
        val date = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss"))
        val note = File(info, "$name.trashinfo")
        note.writeText("[Trash Info]\nPath=$path\nDeletionDate=$date\n")
        return try {
            Files.move(file.toPath(), File(files, name).toPath())
            true
        } catch (_: Exception) {
            note.delete()
            false
        }
    }
}
