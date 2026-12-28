package com.notakari.tsukuri.core

import com.notakari.hashiri.files.*
import com.notakari.hashiri.repo.RepoFolder
import com.notakari.tsukuri.core.auto.Memory

// What people keep, each kind with a folder of its own.
enum class Kind(val folder: String) {
    Repository("Repositories"),
    Source("Sources"),
    Extension("Extensions"),
}

// Something found in the Tsukuri folder. The place is the folder it lies in, empty when it lies loose.
data class Kept(val file: File, val kind: Kind, val place: String) {
    val loose: Boolean get() = place.isEmpty()
}

// Everything in the Tsukuri folder, with the folders people can move things to.
class Found(val items: List<Kept> = emptyList(), val folders: List<String> = emptyList(), val empty: Set<String> = emptySet())

// Sorts new things into folders by their kind, and finds what people put anywhere else.
object Shelves {
    private const val Deepest = 5
    private const val MostFolders = 4000
    private const val MostRead = 3_000_000L
    private val methods = Regex("\\b(getMangaDetails|getChapters|getSearchResults|getVideos)\\b")

    val root: File get() = PrefsStore.now.repoFolder

    // Extensions went here before they had a folder people can see.
    private val oldJars: File get() = File(AppPaths.root, "jars")

    // Where a new thing goes.
    fun folder(kind: Kind): File = if (PrefsStore.now.sortFiles) File(root, kind.folder) else root

    fun kindOf(file: File): Kind? = when {
        file.isDirectory -> when {
            RepoFolder.isRepo(file) -> Kind.Repository
            isSource(File(file, "index.js")) -> Kind.Source
            else -> null
        }
        Extensions.isJar(file) -> Kind.Extension
        file.extension.equals("js", ignoreCase = true) && isSource(file) -> Kind.Source
        else -> null
    }

    // Any program can have an index.js, so only one with the methods of a source counts.
    private fun isSource(file: File): Boolean = file.isFile && file.length() < MostRead && runCatching { methods.containsMatchIn(file.readText()) }.getOrDefault(false)

    fun look(): Found {
        val top = root.absoluteFile
        val own = AppPaths.root.absoluteFile
        val items = ArrayList<Kept>()
        val folders = ArrayList<String>()
        val empty = HashSet<String>()
        var seen = 0
        fun walk(folder: File, place: String, depth: Int) {
            for (file in folder.listFiles().orEmpty().sortedBy { it.name.lowercase() }) {
                if (file.name.startsWith(".") || file.name == "node_modules" || file == own) continue
                val kind = kindOf(file)
                when {
                    kind != null -> items += Kept(file, kind, place)
                    !file.isDirectory || depth == Deepest || ++seen > MostFolders -> Unit
                    else -> {
                        val here = if (place.isEmpty()) file.name else "$place/${file.name}"
                        folders += here
                        if (file.list().isNullOrEmpty()) empty += here
                        walk(file, here, depth + 1)
                    }
                }
            }
        }
        walk(top, "", 1)
        oldJars.listFiles().orEmpty().filter(Extensions::isJar).forEach { items += Kept(it, Kind.Extension, "") }
        return Found(items, folders, empty)
    }

    // Puts everything that lies loose into the folder of its kind. What lies in any folder already stays there.
    fun tidy(items: List<Kept>): Moved {
        val moved = LinkedHashMap<File, File>()
        val stuck = ArrayList<String>()
        items.filter { it.loose }.forEach { kept -> runCatching { move(kept, kept.kind.folder, wrap = true) }.onSuccess { moved[kept.file] = it }.onFailure { stuck += kept.file.name } }
        return Moved(moved, stuck)
    }

    class Moved(val files: Map<File, File>, val stuck: List<String>)

    // Moves one thing, and everything Tsukuri knows about it goes along.
    fun move(kept: Kept, place: String, wrap: Boolean = false): File {
        val folder = if (place.isEmpty()) root else inside(place)
        val from = kept.file.absoluteFile
        if (from.parentFile == folder.absoluteFile) return from
        check(folder.isDirectory || folder.mkdirs()) { "The folder ${folder.name} could not be made" }
        val to = (if (wrap && kept.kind == Kind.Source && from.isFile) sourceFile(folder, from.name).apply { parentFile?.mkdirs() } else fresh(folder, from.name)).absoluteFile
        check(from.renameTo(to)) { "${from.name} could not be moved. Close other programs that use it, then try again." }
        follow(from, to)
        return to
    }

    fun newFolder(name: String): String {
        val place = name.split('/', '\\').map(::cleaned).filter { it.isNotEmpty() }.joinToString("/")
        require(place.isNotEmpty()) { "Give the folder a name" }
        val folder = inside(place)
        require(!folder.exists()) { "There is already a $place" }
        check(folder.mkdirs()) { "The folder could not be made" }
        return place
    }

    // Only a folder with nothing in it goes.
    fun removeFolder(place: String) {
        check(inside(place).let { it.list().isNullOrEmpty() && it.delete() }) { "There is still something in $place" }
    }

    // Where a picked file is copied to, before anything has read it.
    fun landing(name: String): File {
        val clean = cleaned(name).ifEmpty { "file" }
        return when (clean.substringAfterLast('.', "").lowercase()) {
            "jar" -> fresh(folder(Kind.Extension).apply { mkdirs() }, clean)
            "js" -> sourceFile(folder(Kind.Source), clean).apply { parentFile?.mkdirs() }
            else -> File(File(AppPaths.root, "picked").apply { deleteRecursively(); mkdirs() }, clean)
        }
    }

    fun landingFolder(name: String): File = fresh(folder(Kind.Repository), cleaned(name).ifEmpty { "folder" })

    // A copied folder is only known for what it is once it is all here.
    fun settle(copied: File): File {
        val kind = kindOf(copied) ?: return copied
        return if (kind == Kind.Repository || !PrefsStore.now.sortFiles) copied else runCatching { move(Kept(copied, kind, ""), kind.folder) }.getOrDefault(copied)
    }

    private fun inside(place: String): File {
        val folder = File(root, place).canonicalFile
        require(folder.startsWith(root.canonicalFile)) { "That is outside of the Tsukuri folder" }
        return File(root, place)
    }

    // A source is called after its folder, so a file on its own gets one.
    private fun sourceFile(parent: File, name: String): File = File(fresh(parent, name.substringBeforeLast('.').let { if (it == "index") "source" else it }), "index.js")

    private fun cleaned(name: String): String = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim('.', ' ')

    private fun fresh(parent: File, name: String): File {
        val dot = name.lastIndexOf('.').takeIf { it > 0 && Extensions.isJar(File(name)) || name.endsWith(".js") } ?: name.length
        return generateSequence(1) { it + 1 }.map { n -> File(parent, if (n == 1) name else "${name.substring(0, dot)}-$n${name.substring(dot)}") }.first { !it.exists() }
    }

    // The recent list, the last repository, where downloads came from, saved runs and what sources last gave are all kept by path.
    internal fun follow(from: File, to: File) {
        val now = { path: String -> moved(path, from, to) }
        PrefsStore.update { p -> p.copy(recent = p.recent.map(now).distinct(), lastRepo = p.lastRepo?.let(now)) }
        runCatching { Workspaces.follow(now) }
        runCatching { History.follow(now) }
        runCatching { Memory.follow(from, to) }
    }

    fun moved(path: String, from: File, to: File): String {
        val file = File(path).absoluteFile
        return when {
            file == from -> to.path
            file.startsWith(from) -> File(to, file.relativeTo(from).path).path
            else -> path
        }
    }
}
