// The Windows setup file: the launcher cargo builds from this folder, then the app folder as zstd chunks, the list of the files and a footer, written to build/installer.
import com.github.luben.zstd.Zstd
import java.io.ByteArrayOutputStream
import java.io.RandomAccessFile
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

buildscript {
    repositories { mavenCentral() }
    dependencies { classpath("com.github.luben:zstd-jni:1.5.7-3") }
}

// Writes numbers the way the launcher reads them, low byte first.
class Bytes : ByteArrayOutputStream() {
    fun u8(value: Int) = write(value)

    fun u16(value: Int) = repeat(2) { write(value ushr (8 * it) and 0xFF) }

    fun u32(value: Int) = repeat(4) { write(value ushr (8 * it) and 0xFF) }

    fun u64(value: Long) = repeat(8) { write((value ushr (8 * it)).toInt() and 0xFF) }
}

// How the launcher starts the setup: Java itself, with the jars the setup window needs, from the folder of the app.
object SetupStart {
    // The files the setup window never opens, unpacked behind it once it is open: JavaFX and the browser helper.
    val later = listOf(
        Regex("app/javafx-[^/]*\\.jar"),
        Regex("app/jdk-jsobject[^/]*\\.jar"),
        Regex("app/resources/hashiri-web\\.exe"),
        Regex("app/resources/WebView2Loader\\.dll"),
    )

    // Light options for a short run: one small collector, the quick compiler only, and no counters.
    private val options = listOf(
        "-Dcompose.application.resources.dir=app/resources",
        "-Dcompose.application.configure.swing.globals=true",
        "-Dskiko.library.path=app",
        "--enable-native-access=ALL-UNNAMED",
        "-Xmx384m",
        "-XX:+UseSerialGC",
        "-XX:TieredStopAtLevel=1",
        "-XX:-UsePerfData",
    )

    private fun config(root: File) = File(root, "app/Tsukuri.cfg").readLines()

    // The jars of the app in the order its launcher has them, without the later ones, with paths from the folder of the app.
    fun classPath(root: File): String = config(root)
        .filter { it.startsWith("app.classpath=") }
        .map { "app/" + it.substringAfterLast('\\').substringAfterLast('/') }
        .filter { name -> later.none { it.matches(name) } }
        .joinToString(";")

    fun mainClass(root: File): String = config(root).first { it.startsWith("app.mainclass=") }.substringAfter('=')

    // The version the app reads, from the options its own launcher passes.
    private fun version(root: File): List<String> = config(root).filter { it.startsWith("java-options=-Djpackage.app-version=") }.map { it.substringAfter('=') }

    fun args(root: File): List<String> = options + version(root) + listOf("-cp", classPath(root), mainClass(root))
}

// Packs the folder after the launcher, with the start of the setup in a group of its own. Each chunk is packed on its own, and kept plain when zstd cannot make it smaller.
abstract class PackSetup : DefaultTask() {
    @get:InputDirectory
    abstract val image: DirectoryProperty

    @get:InputFile
    abstract val launcher: RegularFileProperty

    @get:OutputFile
    abstract val output: RegularFileProperty

    private class Piece(val file: Int, val start: Long, val length: Int)

    @TaskAction
    fun pack() {
        val started = System.nanoTime()
        val root = image.get().asFile
        val target = output.get().asFile
        val launcherFile = launcher.get().asFile
        val setup = File(temporaryDir, "setup").apply {
            deleteRecursively()
            mkdirs()
        }
        File(setup, "setup.args").writeText(SetupStart.args(root).joinToString("\n"))
        // The archive of classes is made on each computer after the install, so one left from a test run is never packed.
        val shipped = root.walkTopDown().filter { it.isFile && !it.name.startsWith("tsukuri.jsa") }.sortedBy { it.relativeTo(root).invariantSeparatorsPath }.toList()
        val extra = setup.listFiles().orEmpty().sortedBy { it.name }
        val files = shipped + extra
        val names = shipped.map { it.relativeTo(root).invariantSeparatorsPath } + extra.map { it.name }
        val groups = shipped.indices.map { if (SetupStart.later.any { re -> re.matches(names[it]) }) 1 else 0 } + extra.map { 2 }
        val pieces = files.flatMapIndexed { index, file ->
            (0 until file.length() step CHUNK.toLong()).map { start -> Piece(index, start, minOf(CHUNK.toLong(), file.length() - start).toInt()) }
        }
        val pool = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors().coerceAtMost(4))
        val packed = pieces.map { piece ->
            pool.submit<ByteArray> {
                val raw = ByteArray(piece.length)
                RandomAccessFile(files[piece.file], "r").use {
                    it.seek(piece.start)
                    it.readFully(raw)
                }
                val small = Zstd.compress(raw, LEVEL)
                if (small.size < raw.size) small else raw
            }
        }
        target.parentFile.mkdirs()
        val chunks = Array(files.size) { mutableListOf<Triple<Long, Int, Int>>() }
        target.outputStream().buffered(1 shl 20).use { out ->
            launcherFile.inputStream().use { it.copyTo(out) }
            var offset = launcherFile.length()
            pieces.forEachIndexed { index, piece ->
                val data = packed[index].get()
                out.write(data)
                chunks[piece.file] += Triple(offset, data.size, piece.length)
                offset += data.size
            }
            pool.shutdown()
            val index = Bytes()
            index.u32(files.size)
            files.forEachIndexed { at, file ->
                val name = names[at].toByteArray(Charsets.UTF_8)
                index.u8(groups[at])
                index.u16(name.size)
                index.write(name)
                index.u64(file.length())
                // In steps of 100 nanoseconds, as fine as Windows keeps it.
                index.u64(java.nio.file.Files.getLastModifiedTime(file.toPath()).to(TimeUnit.NANOSECONDS) / 100)
                index.u32(chunks[at].size)
                for ((place, size, raw) in chunks[at]) {
                    index.u64(place)
                    index.u32(size)
                    index.u32(raw)
                }
            }
            out.write(index.toByteArray())
            val footer = Bytes()
            footer.write("TSKSETUP".toByteArray(Charsets.US_ASCII))
            footer.u64(offset)
            footer.u64(index.size().toLong())
            out.write(footer.toByteArray())
        }
        logger.lifecycle("Packed ${target.name}, ${target.length() / 1_048_576} MB, in ${(System.nanoTime() - started) / 1_000_000_000} s.")
    }

    companion object {
        // Big files are cut into chunks of this size, so every core can unpack a part of them at once.
        const val CHUNK = 4 shl 20
        const val LEVEL = 19
    }
}

val launcherDir = layout.projectDirectory.dir("launcher")
val appImage = layout.buildDirectory.dir("compose/binaries/main/app/Tsukuri")
val setupVersion = providers.gradleProperty("app.version").orElse("1.0.0")

// Cargo from the cargo property, from where rustup puts it, or from the path.
val buildSetupLauncher = tasks.register<Exec>("buildSetupLauncher") {
    group = "compose desktop"
    val chosen = providers.gradleProperty("cargo")
    val home = File(System.getProperty("user.home"), ".cargo/bin/cargo.exe")
    inputs.dir(launcherDir.dir("src"))
    inputs.files(launcherDir.file("Cargo.toml"), launcherDir.file("Cargo.lock"), launcherDir.file("build.rs"), launcherDir.file("setup.rc"), launcherDir.file("splash-logo.png"))
    inputs.file(layout.projectDirectory.file("icons/app-icon.ico"))
    inputs.property("version", setupVersion)
    outputs.file(launcherDir.file("target/release/tsukuri-setup.exe"))
    onlyIf { System.getProperty("os.name").lowercase().contains("win") }
    workingDir(launcherDir)
    environment("TSUKURI_VERSION", setupVersion.get())
    executable(chosen.orNull ?: if (home.isFile) home.absolutePath else "cargo")
    args("build", "--release", "--locked", "-j", "4")
}

tasks.register<PackSetup>("packageSetup") {
    group = "compose desktop"
    description = "Builds the Windows setup file in build/installer."
    // A test can pack another folder with the setupImage property, which skips the app build.
    val chosenImage = providers.gradleProperty("setupImage")
    dependsOn(buildSetupLauncher)
    if (!chosenImage.isPresent) dependsOn("createDistributable")
    image.fileProvider(chosenImage.map { File(it) }.orElse(appImage.map { it.asFile }))
    launcher.set(launcherDir.file("target/release/tsukuri-setup.exe"))
    output.set(layout.buildDirectory.file(setupVersion.map { "installer/Tsukuri-$it-setup.exe" }))
    onlyIf { System.getProperty("os.name").lowercase().contains("win") }
}
