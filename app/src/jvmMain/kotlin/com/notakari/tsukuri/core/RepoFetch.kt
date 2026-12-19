package com.notakari.tsukuri.core

import com.notakari.hashiri.net.HttpRequest
import com.notakari.hashiri.net.RawResponse
import com.notakari.hashiri.net.Transport
import com.notakari.hashiri.net.resolveUrl
import com.notakari.hashiri.repo.RepoIndex
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream

// Where a repository lives online: a project on GitHub, or a published folder that serves versioning.json.
sealed interface Origin {
    val name: String

    data class GitHub(val owner: String, val repo: String, val branch: String?) : Origin {
        override val name: String get() = repo
        val cloneUrl: String get() = "https://github.com/$owner/$repo.git"
    }

    data class Published(val base: String) : Origin {
        override val name: String get() = base.substringAfter("://").trimEnd('/').substringAfterLast('/').ifBlank { "repository" }
    }
}

// What an update of a downloaded folder did.
data class UpdateResult(val replaced: Int, val added: Int, val kept: List<String>, val note: String = "")

// Downloads a repository into a local folder that is then the user's own to edit.
object RepoFetch {
    private val folders = listOf("comics", "novels", "anime", "donghua", "drama", "western", "mixed")
    private val page = Regex("https?://(?:www\\.)?github\\.com/([^/]+)/([^/?#]+?)(?:\\.git)?(?:/(?:tree|blob)/([^/?#]+).*)?/?")
    private val raw = Regex("https?://raw\\.githubusercontent\\.com/([^/]+)/([^/]+)/(?:refs/heads/)?([^/?#]+).*")
    private val short = Regex("([\\w-]+)/([\\w.-]+)")
    private val agent = mapOf("User-Agent" to "Tsukuri")

    fun originOf(typed: String): Origin? {
        val text = typed.trim().removeSuffix("/").removeSuffix("/versioning.json").removeSuffix("/")
        page.matchEntire(text)?.destructured?.let { (o, r, b) -> return Origin.GitHub(o, r, b.ifEmpty { null }?.takeIf { it != "HEAD" }) }
        raw.matchEntire(text)?.destructured?.let { (o, r, b) -> return Origin.GitHub(o, r, b.takeIf { it != "HEAD" }) }
        short.matchEntire(text)?.destructured?.let { (o, r) -> return Origin.GitHub(o, r.removeSuffix(".git"), null) }
        return when {
            text.startsWith("http://") || text.startsWith("https://") -> Origin.Published(text)
            '.' in text.substringBefore('/') && ' ' !in text -> Origin.Published("https://$text")
            else -> null
        }
    }

    // Puts the repository in a new folder under parent and returns that folder.
    suspend fun get(transport: Transport, typed: String, parent: File, progress: (String) -> Unit = {}): File {
        val origin = originOf(typed) ?: error("\"$typed\" is not a GitHub project or a link")
        val target = File(parent, origin.name)
        require(!target.exists() || target.list().isNullOrEmpty()) { "${target.path} already exists. Open it from Start, or pick another folder." }
        parent.mkdirs()
        val kind = when (origin) {
            is Origin.GitHub -> if (Git.installed) clone(origin, target, progress) else zip(transport, origin, target, progress)
            is Origin.Published -> published(transport, origin, target, progress)
        }
        val baseline = if (kind == "git") emptyMap() else Workspaces.hashes(target)
        Workspaces.save(Workspace(target.absolutePath, typed.trim(), kind, System.currentTimeMillis(), baseline = baseline))
        return target
    }

    // Brings a downloaded folder up to date, never writing over a file that was edited here.
    suspend fun update(transport: Transport, workspace: Workspace, progress: (String) -> Unit = {}): UpdateResult {
        val folder = File(workspace.path)
        if (workspace.isGit) {
            progress("Pulling")
            val result = Git.pull(folder)
            check(result.ok) { result.out.lines().lastOrNull { it.isNotBlank() } ?: "git pull failed" }
            return UpdateResult(0, 0, emptyList(), result.out.lines().lastOrNull().orEmpty())
        }
        val origin = originOf(workspace.origin) ?: error("The saved link no longer reads as a link")
        val fresh = File(folder.parentFile, ".${folder.name}.update").apply { deleteRecursively() }
        try {
            when (origin) {
                is Origin.GitHub -> zip(transport, origin, fresh, progress)
                is Origin.Published -> published(transport, origin, fresh, progress)
            }
            val now = Workspaces.hashes(folder)
            val incoming = Workspaces.hashes(fresh)
            val kept = mutableListOf<String>()
            var replaced = 0
            var added = 0
            val baseline = workspace.baseline.toMutableMap()
            for ((path, hash) in incoming) {
                val local = now[path]
                when {
                    local == hash -> baseline[path] = hash
                    local == null -> { copy(fresh, folder, path); baseline[path] = hash; added++ }
                    local == workspace.baseline[path] -> { copy(fresh, folder, path); baseline[path] = hash; replaced++ }
                    else -> kept += path
                }
            }
            Workspaces.save(workspace.copy(updatedAt = System.currentTimeMillis(), baseline = baseline))
            return UpdateResult(replaced, added, kept)
        } finally {
            fresh.deleteRecursively()
        }
    }

    private fun copy(from: File, to: File, path: String) {
        File(from, path).copyTo(File(to, path).apply { parentFile.mkdirs() }, overwrite = true)
    }

    private fun clone(origin: Origin.GitHub, target: File, progress: (String) -> Unit): String {
        progress("Cloning ${origin.owner}/${origin.repo} with git")
        val args = buildList {
            add("clone")
            origin.branch?.let { add("--branch"); add(it) }
            add(origin.cloneUrl)
            add(target.absolutePath)
        }
        val result = Git.run(target.absoluteFile.parentFile, *args.toTypedArray(), timeoutSeconds = 900)
        check(result.ok) { result.out.lines().lastOrNull { it.isNotBlank() } ?: "git clone failed" }
        return "git"
    }

    private suspend fun zip(transport: Transport, origin: Origin.GitHub, target: File, progress: (String) -> Unit): String {
        progress("Downloading ${origin.owner}/${origin.repo} as a zip")
        val ref = origin.branch ?: "HEAD"
        val bytes = bytes(transport, "https://codeload.github.com/${origin.owner}/${origin.repo}/zip/$ref")
            ?: error("GitHub gave no zip for ${origin.owner}/${origin.repo}")
        progress("Unpacking ${bytes.size / 1024} KB")
        target.mkdirs()
        val root = target.canonicalFile
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            generateSequence { zip.nextEntry }.forEach { entry ->
                val inside = entry.name.substringAfter('/', "")
                if (inside.isEmpty()) return@forEach
                val out = File(root, inside).canonicalFile
                require(out.toPath().startsWith(root.toPath())) { "The zip has a file outside its folder: ${entry.name}" }
                if (entry.isDirectory) out.mkdirs() else out.apply { parentFile.mkdirs() }.writeBytes(zip.readBytes())
            }
        }
        return "zip"
    }

    private suspend fun published(transport: Transport, origin: Origin.Published, target: File, progress: (String) -> Unit): String {
        val base = origin.base.trimEnd('/')
        progress("Reading versioning.json")
        val indexText = bytes(transport, "$base/versioning.json")?.decodeToString() ?: error("No versioning.json at $base")
        val index = RepoIndex.parse(indexText)
        target.mkdirs()
        val order = folders.toMutableList()
        val gate = Semaphore(8)
        var done = 0
        val missing = coroutineScope {
            index.sources.map { entry ->
                async {
                    gate.withPermit {
                        val found = find(transport, base, entry.id, order)
                        synchronized(this@RepoFetch) { progress("Downloading ${++done} of ${index.sources.size} sources") }
                        if (found == null) return@withPermit entry.id
                        File(target, found.first).apply { parentFile.mkdirs() }.writeText(found.second)
                        null
                    }
                }
            }.awaitAll().filterNotNull()
        }
        File(target, "versioning.json").writeText(indexText)
        if (missing.isNotEmpty()) progress("Not found: ${missing.joinToString()}")
        return "published"
    }

    // A file next to the index, or one folder deeper by kind, trying the folder that worked last first.
    private suspend fun find(transport: Transport, base: String, id: String, order: MutableList<String>): Pair<String, String>? {
        bytes(transport, "$base/$id/index.js")?.let { return "$id/index.js" to it.decodeToString() }
        for (folder in synchronized(order) { order.toList() }) {
            val code = bytes(transport, "$base/$folder/$id/index.js") ?: continue
            synchronized(order) { order.remove(folder); order.add(0, folder) }
            return "$folder/$id/index.js" to code.decodeToString()
        }
        return null
    }

    private suspend fun bytes(transport: Transport, url: String): ByteArray? {
        var address = url
        var response: RawResponse = runCatching { transport.send(HttpRequest(address, headers = agent)) }.getOrNull() ?: return null
        var hops = 0
        while (response.status in 300..399 && hops++ < 5) {
            address = resolveUrl(address, response.headers["location"] ?: break)
            response = runCatching { transport.send(HttpRequest(address, headers = agent)) }.getOrNull() ?: return null
        }
        return if (response.status in 200..299) response.body else null
    }
}
