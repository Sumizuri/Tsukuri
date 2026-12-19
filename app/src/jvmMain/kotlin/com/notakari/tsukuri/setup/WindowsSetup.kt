package com.notakari.tsukuri.setup

import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

// Tsukuri as it is already on this computer: its folder and its version.
internal data class Installed(val folder: File, val version: String?)

// What the setup does on Windows: find what is installed, close the app, copy it, and leave the records Windows uses to list it and take it away. Everything is for the person only, in their own folders and their part of the registry.
internal object WindowsSetup {
    const val Exe = "Tsukuri.exe"
    private const val Uninstall = "Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall"
    const val OurKey = "$Uninstall\\Tsukuri"

    private val home = File(System.getProperty("user.home"))
    private val localAppData = File(System.getenv("LOCALAPPDATA") ?: File(home, "AppData\\Local").path)
    private val appData = File(System.getenv("APPDATA") ?: File(home, "AppData\\Roaming").path)

    fun defaultAppFolder(): File = File(localAppData, "Programs\\Tsukuri")

    // Where Tsukuri keeps its settings and runs, which the removal may take away. Repositories live elsewhere and always stay.
    fun dataFolder(): File = File(appData, "Tsukuri")

    // The folder of the app this setup comes with: the one the launcher that started it sits in. A run from the build can name one for trying the setup out.
    fun appImage(): File? {
        val chosen = System.getProperty("tsukuri.setup.source")?.let(::File)
        val launcher = System.getProperty("jpackage.app-path")?.let { File(it).parentFile }
        return (chosen ?: launcher)?.takeIf { File(it, Exe).isFile && File(it, "app").isDirectory && File(it, "runtime").isDirectory }
    }

    fun installed(): Installed? {
        val folder = WinRegistry.text(OurKey, "InstallLocation")?.let(::File)?.takeIf { File(it, Exe).isFile } ?: return null
        return Installed(folder, WinRegistry.text(OurKey, "DisplayVersion"))
    }

    // Copies of Tsukuri that run from any of the folders given, other than this one and the ones that started it.
    fun running(folders: List<File>): List<ProcessHandle> {
        val roots = folders.map { it.absolutePath.lowercase().trimEnd('\\') + "\\" }
        val mine = lineage().map { it.pid() }.toSet()
        return ProcessHandle.allProcesses().filter { process ->
            val command = process.info().command().orElse(null)?.lowercase() ?: return@filter false
            process.pid() !in mine && roots.any { command.startsWith(it) } && (command.endsWith(Exe.lowercase()) || command.endsWith("java.exe") || command.endsWith("hashiri-web.exe"))
        }.toList()
    }

    // This process and those that started it, nearest first, so far as Windows still knows them.
    fun lineage(): List<ProcessHandle> = generateSequence(ProcessHandle.current()) { it.parent().orElse(null) }.take(16).toList()

    fun registeredAt(folder: File): Boolean = WinRegistry.text(OurKey, "InstallLocation")?.let { File(it).absoluteFile == folder.absoluteFile } == true

    // Asks each to end, and ends it when it does not within a few seconds.
    fun close(processes: List<ProcessHandle>) {
        for (process in processes) {
            process.destroy()
            runCatching { process.onExit().get(5, TimeUnit.SECONDS) }.onFailure { process.destroyForcibly() }
        }
    }

    fun sizeOf(folder: File): Long = folder.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    // Copies the app into its folder. An update first takes out the old app and runtime. A folder that holds something else is never cleared.
    fun copy(from: List<File>, to: File, onFile: (String) -> Unit, progress: (done: Long, total: Long) -> Unit) {
        if (File(to, Exe).isFile) {
            for (old in listOf(File(to, "app"), File(to, "runtime"))) {
                old.walkTopDown().filter { it.isFile && !it.canWrite() }.forEach { it.setWritable(true) }
                old.deleteRecursively()
            }
        }
        val files = from.flatMap { root -> root.walkTopDown().filter { it.isFile }.map { root to it } }
        val total = files.sumOf { it.second.length() }.coerceAtLeast(1)
        var done = 0L
        val buffer = ByteArray(1 shl 20)
        for ((root, file) in files) {
            val name = file.relativeTo(root).path
            onFile(name)
            val target = File(to, name)
            target.parentFile.mkdirs()
            file.inputStream().use { input ->
                target.outputStream().use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        progress(done, total)
                    }
                }
            }
            target.setLastModified(file.lastModified())
        }
    }

    // Lists the app in the apps of Windows, with its version and size, and what takes it away again.
    fun register(folder: File, version: String, bytes: Long) {
        val exe = File(folder, Exe).absolutePath
        WinRegistry.write(
            OurKey,
            texts = mapOf(
                "DisplayName" to "Tsukuri",
                "DisplayVersion" to version,
                "Publisher" to "Tsukuri",
                "DisplayIcon" to "$exe,0",
                "InstallLocation" to folder.absolutePath,
                "UninstallString" to "\"$exe\" --uninstall",
                "InstallDate" to LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE),
            ),
            numbers = mapOf("NoModify" to 1, "NoRepair" to 1, "EstimatedSize" to (bytes / 1024).toInt()),
        )
    }

    private fun shortcut(place: String): File = when (place) {
        "menu" -> File(shellFolder("Programs", File(appData, "Microsoft\\Windows\\Start Menu\\Programs")), "Tsukuri.lnk")
        else -> File(shellFolder("Desktop", File(home, "Desktop")), "Tsukuri.lnk")
    }

    // A folder of the person, such as the desktop, which they may have moved, as Windows keeps it.
    private fun shellFolder(name: String, fallback: File): File {
        val raw = WinRegistry.text("Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\User Shell Folders", name) ?: return fallback
        val path = Regex("%([^%]+)%").replace(raw) { found -> System.getenv(found.groupValues[1]) ?: found.value }
        return File(path).takeIf { it.isDirectory } ?: fallback
    }

    fun hasShortcut(place: String): Boolean = shortcut(place).isFile

    fun shortcutFiles(): List<File> = listOf("menu", "desktop").map(::shortcut)

    // Makes or takes away the shortcuts of the Start menu and the desktop.
    fun shortcuts(folder: File, menu: Boolean, desktop: Boolean) {
        val wanted = mapOf("menu" to menu, "desktop" to desktop)
        for ((place, keep) in wanted) if (!keep) shortcut(place).delete()
        for (place in wanted.filterValues { it }.keys) ShellLinks.make(shortcut(place), File(folder, Exe), "Tsukuri, the source maker")
    }

    // Opens the app, apart from the setup so it stays open when the setup ends.
    fun launch(folder: File) {
        val exe = File(folder, Exe)
        if (!StartApart.start("\"${exe.absolutePath}\"", folder, hidden = false)) ProcessBuilder(exe.absolutePath).directory(folder).start()
    }
}
