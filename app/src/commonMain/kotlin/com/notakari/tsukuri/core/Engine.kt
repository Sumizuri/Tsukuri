package com.notakari.tsukuri.core

import com.notakari.hashiri.files.*
import com.notakari.hashiri.net.ExchangeListener
import com.notakari.hashiri.net.HttpRules
import com.notakari.hashiri.net.Transport
import com.notakari.hashiri.repo.LocalSource
import com.notakari.hashiri.repo.RepoFolder
import com.notakari.hashiri.repo.SourceEntry
import com.notakari.hashiri.runtime.EngineOptions
import kotlinx.coroutines.runBlocking

// Builds engine options from the preferences, so every screen, the command line and MCP run sources the same way.
object Engine {
    fun options(transport: Transport, console: ConsoleLog? = null, listener: ExchangeListener? = null): EngineOptions {
        val prefs = PrefsStore.now
        return EngineOptions(
            transport = transport,
            host = TsukuriHost(console),
            rules = HttpRules(userAgent = prefs.userAgent.ifBlank { HttpRules.IphoneWebViewAgent }),
            listener = listener,
            giveAtob = prefs.actLike == "boundless",
            callTimeoutMillis = prefs.callTimeoutSeconds.coerceIn(5, 600) * 1000L,
            browser = if (prefs.useBrowser) Browser.broker else null,
            pictures = Platform.pictures,
            checkJars = prefs.checkSigners,
            shelf = Extensions.Kept,
        )
    }

    fun transport(): AppTransport = AppTransport()

    // Opens a repository folder, a source folder or one file as a list of sources. An extension has to start for that,
    // so a window opens one through Extensions instead of waiting here.
    fun open(path: File): Opened {
        val target = path.absoluteFile
        if (Extensions.isJar(target)) return runBlocking { Extensions.open(target) }
        if (target.isDirectory && RepoFolder.isRepo(target)) {
            val repo = RepoFolder(target)
            return Opened(target, repo.index.repositoryName.ifBlank { target.name }, repo.sources, repo)
        }
        val file = if (target.isDirectory) File(target, "index.js") else target
        require(file.isFile) { "No versioning.json or index.js in ${target.path}" }
        val repoRoot = generateSequence(file.parentFile) { it.parentFile }.take(4).firstOrNull { RepoFolder.isRepo(it) }
        val listed = repoRoot?.let { root -> RepoFolder(root).sources.firstOrNull { it.file?.absoluteFile == file.absoluteFile } }
        val folderName = file.parentFile?.name.orEmpty()
        val source = listed ?: LocalSource(SourceEntry(id = folderName, name = folderName, medium = if (plays(file)) "anime" else "comics"), file)
        return Opened(file, source.entry.name, listOf(source), null)
    }
}

// What was opened: a whole repository or a single source.
class Opened(val path: File, val title: String, val sources: List<LocalSource>, val repo: RepoFolder?) {
    val isRepo: Boolean get() = repo != null
}

// A file on its own has no entry that says what it shows, so its methods do.
private fun plays(file: File): Boolean = runCatching { Regex("\\bgetVideos\\s*\\(").containsMatchIn(file.readText()) }.getOrDefault(false)
