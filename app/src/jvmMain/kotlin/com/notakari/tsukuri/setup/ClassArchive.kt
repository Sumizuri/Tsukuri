package com.notakari.tsukuri.setup

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.notakari.tsukuri.core.PrefsStore
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Screen
import com.notakari.tsukuri.ui.Shell
import com.notakari.tsukuri.ui.TsukuriTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.system.exitProcess

private const val Name = "tsukuri.jsa"

// How long after the start the archive is made, so it never competes with the app opening.
private const val StartAfterMs = 15_000L

// A half done archive this recent means another start is still making it.
private const val BusyMs = 10 * 60_000L
private const val StepMinutes = 20L

// The archive of the classes of the installed app, which lets Java start them without reading and checking each one. It is made in the background after an install or an update, at low priority, and used from the next start on.
object ClassArchive {
    private val version: String get() = (System.getProperty("tsukuri.version") ?: System.getProperty("jpackage.app-version")) ?: "dev"

    fun makeLater() {
        // Only the Windows app reads the archive. The app folder on Mac and Linux belongs to the system.
        if (!System.getProperty("os.name").lowercase().contains("win")) return
        val appDir = System.getProperty("compose.application.resources.dir")?.let { File(it).parentFile } ?: return
        val java = javaOf(appDir) ?: return
        val archive = File(appDir, Name)
        val stamp = File(appDir, "$Name.version")
        if (archive.isFile && stamp.isFile && stamp.readText() == version) return
        if (!appDir.canWrite()) return
        val half = File(appDir, "$Name.part")
        if (half.isFile && System.currentTimeMillis() - half.lastModified() < BusyMs) return
        thread(isDaemon = true, name = "class-archive", priority = Thread.MIN_PRIORITY) {
            Thread.sleep(StartAfterMs)
            runCatching { make(appDir, java, archive, half, stamp) }.onFailure { SetupLog.warn("archive", "the class archive could not be made: $it") }
        }
    }

    // Makes the archive at once and waits for it, for a check from the command line.
    fun makeNow() {
        val appDir = System.getProperty("compose.application.resources.dir")?.let { File(it).parentFile } ?: return
        val java = javaOf(appDir) ?: return
        make(appDir, java, File(appDir, Name), File(appDir, "$Name.part"), File(appDir, "$Name.version"))
    }

    // First a hidden run lists the classes the app uses, then Java writes the archive from that list.
    private fun make(appDir: File, java: File, archive: File, half: File, stamp: File) {
        val lines = File(appDir, "Tsukuri.cfg").takeIf { it.isFile }?.readLines() ?: return
        val here = appDir.absolutePath
        fun value(line: String) = line.substringAfter('=').replace("\$APPDIR", here)
        val classPath = lines.filter { it.startsWith("app.classpath=") }.joinToString(File.pathSeparator, transform = ::value)
        val main = lines.firstOrNull { it.startsWith("app.mainclass=") }?.let(::value) ?: return
        val options = lines.filter { it.startsWith("java-options=") }.map(::value).filterNot { "SharedArchiveFile" in it }
        val work = Files.createTempDirectory("tsukuri-archive").toFile()
        try {
            val list = File(work, "classes.lst")
            val started = System.nanoTime()
            run(java, work, "list", listOf("-Xshare:off", "-XX:DumpLoadedClassList=${list.path}") + options + listOf("-cp", classPath, main, "--warm"))
            if (!list.isFile) return
            half.delete()
            run(java, work, "dump", listOf("-Xshare:dump", "-XX:SharedClassListFile=${list.path}", "-XX:SharedArchiveFile=${half.path}") + options + listOf("-cp", classPath))
            if (!half.isFile) return
            // Java writes the archive read only, which on Windows would stop the next update from replacing it.
            half.setWritable(true)
            archive.setWritable(true)
            archive.delete()
            if (!half.renameTo(archive)) return
            stamp.writeText(version)
            SetupLog.info("archive", "made the class archive in ${(System.nanoTime() - started) / 1_000_000_000} s, ${archive.length() shr 20} MB")
        } finally {
            work.deleteRecursively()
        }
    }

    // Runs Java with its options in a file, as the class path is longer than a command may be, at low priority on Windows.
    private fun run(java: File, work: File, name: String, args: List<String>) {
        val file = File(work, "$name.args")
        file.writeText(args.joinToString("\n") { "\"" + it.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" })
        val windows = File.separatorChar == '\\'
        val command = if (windows) listOf("cmd", "/c", "start", "", "/low", "/b", "/wait", java.path, "@${file.path}") else listOf(java.path, "@${file.path}")
        val process = ProcessBuilder(command).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        if (!process.waitFor(StepMinutes, TimeUnit.MINUTES)) process.destroyForcibly()
    }

    private fun javaOf(appDir: File): File? {
        val root = appDir.parentFile ?: return null
        return listOf(File(root, "runtime/bin/java.exe"), File(root, "runtime/bin/java")).firstOrNull { it.isFile }
    }

    // The hidden run the list of classes comes from: every screen drawn once off screen, then the end.
    fun warmUp(): Nothing {
        PrefsStore.readOnly = true
        runCatching {
            val app = AppState(CoroutineScope(SupervisorJob() + Dispatchers.Default))
            val scene = ImageComposeScene(1200, 800, Density(1f)) { TsukuriTheme { Shell(app) } }
            var time = 0L
            for (screen in Screen.entries) {
                app.screen = screen
                repeat(3) {
                    scene.render(time)
                    time += 16_000_000
                }
            }
            scene.close()
        }.onFailure { SetupLog.warn("archive", "the warm run failed: $it") }
        exitProcess(0)
    }
}
