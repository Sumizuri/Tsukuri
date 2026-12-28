package com.notakari.tsukuri.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Commit
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import com.notakari.hashiri.files.*
import com.notakari.hashiri.repo.LocalSource
import com.notakari.tsukuri.core.CheckAll
import com.notakari.tsukuri.core.ConsoleLog
import com.notakari.tsukuri.core.Engine
import com.notakari.tsukuri.core.Extensions
import com.notakari.tsukuri.core.Git
import com.notakari.tsukuri.core.NetworkLog
import com.notakari.tsukuri.core.Opened
import com.notakari.tsukuri.core.PrefsStore
import com.notakari.tsukuri.core.RepoFetch
import com.notakari.tsukuri.core.Schedule
import com.notakari.tsukuri.core.Shelves
import com.notakari.tsukuri.core.SourceSession
import com.notakari.tsukuri.core.StrangerException
import com.notakari.tsukuri.core.Workspace
import com.notakari.tsukuri.core.Workspaces
import com.notakari.tsukuri.system.*
import com.notakari.tsukuri.ui.editor.OpenFile
import com.notakari.tsukuri.ui.screens.PlayState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The screens on the left bar.
enum class Screen(val title: String, val icon: ImageVector) {
    Start("Start", Icons.Outlined.Home),
    Sources("Sources", Icons.Outlined.Inventory2),
    Editor("Editor", Icons.Outlined.Edit),
    Blocks("Blocks", Icons.Outlined.Widgets),
    Playground("Playground", Icons.Outlined.Science),
    CheckAll("Check all sources", Icons.Outlined.TaskAlt),
    Changes("Changes and git", Icons.Outlined.Commit),
    Network("Network", Icons.Outlined.Hub),
    Console("JS console", Icons.Outlined.Terminal),
    Selector("Selector tester", Icons.Outlined.TravelExplore),
    Alerts("Settings", Icons.Outlined.Settings),
}

// What the Sources page is showing, kept while other screens are open.
data class SourceFilters(val find: String = "", val picked: Map<String, Set<String>> = emptyMap(), val sort: String = "Name")

// Everything the window shares: what is open, the picked source and the logs.
class AppState(val scope: CoroutineScope) {
    val console = ConsoleLog()
    val network = NetworkLog()
    val checks = CheckAll()
    val schedule = Schedule(checks)
    val shop = ExtensionShop(this)

    private val openedState = MutableStateFlow<Opened?>(null)
    val opened: StateFlow<Opened?> = openedState.asStateFlow()
    private val sessionState = MutableStateFlow<SourceSession?>(null)
    val session: StateFlow<SourceSession?> = sessionState.asStateFlow()

    var screen by mutableStateOf(Screen.Start)
    var error by mutableStateOf<String?>(null)

    // An extension that waits for a yes or no about its signer, with the key its list names when it came from one.
    class Stranger(val found: StrangerException, val listKey: String?)

    var stranger by mutableStateOf<Stranger?>(null)
    var opening by mutableStateOf<File?>(null)
    var play by mutableStateOf(PlayState())
    var selectorUrl by mutableStateOf("")
    var selectorHtml by mutableStateOf<String?>(null)
    var selectorQuery by mutableStateOf("a")
    var sourceFilters by mutableStateOf(SourceFilters())
    var notice by mutableStateOf<String?>(null)
    var solving by mutableStateOf(false)
    val openFiles = androidx.compose.runtime.mutableStateListOf<OpenFile>()
    var currentFile by mutableStateOf<OpenFile?>(null)
    var expanded by mutableStateOf(emptySet<String>())
    var newSource by mutableStateOf(false)
    var makeSource by mutableStateOf(false)
    var palette by mutableStateOf(false)

    // The list of further screens over a narrow window.
    var more by mutableStateOf(false)
    val transcript = androidx.compose.runtime.mutableStateListOf<Pair<String, com.notakari.hashiri.runtime.EvalResult>>()

    fun go(to: Screen) {
        more = false
        screen = to
    }

    fun open(path: File, goTo: Screen? = null, listKey: String? = null): Boolean {
        stranger = null
        opening = null
        if (Extensions.isJar(path)) return true.also { openExtension(path.absoluteFile, goTo, listKey) }
        val result = runCatching { Engine.open(path) }
        val opened = result.getOrElse {
            error = it.message ?: "could not open ${path.path}"
            return false
        }
        show(opened, goTo)
        return true
    }

    // An extension takes a moment to start, so the window goes on meanwhile. Opening something else drops it.
    private fun openExtension(file: File, goTo: Screen?, listKey: String?) {
        opening = file
        error = null
        scope.launch {
            val result = runCatching { withContext(Background) { Extensions.open(file) } }
            if (opening !== file) return@launch
            opening = null
            result.onSuccess { show(it, goTo) }.onFailure { failure ->
                if (failure is StrangerException) stranger = Stranger(failure, listKey) else error = failure.message ?: "could not open ${file.path}"
                screen = Screen.Start
            }
        }
    }

    private fun show(opened: Opened, goTo: Screen?) {
        error = null
        if (openedState.value?.path != opened.path) sourceFilters = SourceFilters()
        openedState.value = opened
        PrefsStore.remember(opened.path.absolutePath)
        if (opened.isRepo) {
            PrefsStore.update { it.copy(lastRepo = opened.path.absolutePath) }
            checks.showLast(opened.path.absolutePath)
        }
        val keep = PrefsStore.now.lastSource?.let { id -> opened.sources.firstOrNull { it.entry.id == id } }
        select(keep ?: opened.sources.firstOrNull { it.file != null })
        screen = goTo ?: if (opened.isRepo) Screen.Sources else Screen.Playground
    }

    // Downloads a repository into a new folder of its own, then opens it. Returns what happened.
    suspend fun getRepo(url: String, parent: File, progress: (String) -> Unit = {}): String {
        val folder = runCatching { withContext(Background) { Engine.transport().use { RepoFetch.get(it, url, parent, progress) } } }
            .getOrElse { return it.message ?: "Could not get $url" }
        open(folder, Screen.Sources)
        return "Saved to ${folder.path}. It is your folder now, edit anything."
    }

    // Brings the open repository up to date from where it came from, keeping every local edit.
    suspend fun updateRepo(progress: (String) -> Unit = {}): String {
        val folder = openedState.value?.path ?: return "Nothing is open"
        val workspace = Workspaces.of(folder)
            ?: if (Git.isRepo(folder)) Workspace(folder.absolutePath, Git.remote(folder).orEmpty(), "git", 0) else return "This folder was not downloaded by Tsukuri"
        val result = runCatching { withContext(Background) { Engine.transport().use { RepoFetch.update(it, workspace, progress) } } }
            .getOrElse { return it.message ?: "Could not update" }
        refresh()
        return when {
            workspace.isGit -> "Pulled. ${result.note}"
            result.kept.isEmpty() -> "Updated ${result.replaced} files, added ${result.added}"
            else -> "Updated ${result.replaced}, added ${result.added}, kept your edits in ${result.kept.size}: ${result.kept.take(3).joinToString()}"
        }
    }

    // Moves things in the Tsukuri folder. What is open stays open at its new place.
    suspend fun moveFiles(things: List<File>, work: () -> Map<File, File>): Boolean {
        val touched = { file: File -> things.any { file.absoluteFile == it.absoluteFile || file.absoluteFile.startsWith(it.absoluteFile) } }
        openFiles.firstOrNull { it.dirty && touched(it.file) }?.let { notice = "Save ${it.name} first"; return false }
        if (blocks?.let { it.dirty && touched(it.index) } == true) { notice = "Save the blocks first"; return false }
        if (checks.run.value.running && things.any { it.absolutePath == checks.run.value.repo }) { notice = "Wait until the check is done"; return false }
        val moved = runCatching { withContext(Background) { work() } }.getOrElse { notice = it.message ?: "Could not move it"; return false }
        shop.look()
        openFiles.removeAll { touched(it.file) }
        if (currentFile !in openFiles) currentFile = openFiles.lastOrNull()
        val path = openedState.value?.path?.absoluteFile ?: return true
        val now = moved.entries.fold(path.path) { at, (from, to) -> Shelves.moved(at, from.absoluteFile, to) }
        if (now != path.path) {
            blocks = null
            sessionState.value?.close()
            sessionState.value = null
            open(File(now), screen)
        }
        return true
    }

    // Opens a file in the editor, at a line when one is given.
    fun edit(file: File, line: Int? = null) {
        val target = file.absoluteFile
        if (Extensions.isJar(target)) {
            notice = "${target.name} is an extension, not a text to edit"
            return
        }
        val open = openFiles.firstOrNull { it.file == target } ?: runCatching { OpenFile(target) }.getOrElse {
            notice = "Could not open ${target.name}: ${it.message}"
            return
        }.also { openFiles += it }
        line?.let { open.goTo = it }
        currentFile = open
        val root = openedState.value?.path
        if (root != null) expanded = expanded + generateSequence(target.parentFile) { it.parentFile }.takeWhile { it.startsWith(root) && it != root }.map { it.path }
        screen = Screen.Editor
    }

    fun closeFile(file: OpenFile) {
        val at = openFiles.indexOf(file)
        openFiles.remove(file)
        if (currentFile == file) currentFile = openFiles.getOrNull(at.coerceAtMost(openFiles.lastIndex))
    }

    // Picks the source whose file this is and shows it in the Playground.
    fun runFile(file: File) {
        val source = openedState.value?.sources?.firstOrNull { it.file?.absoluteFile == file.absoluteFile }
        if (source != null) select(source) else open(file, Screen.Playground)
        screen = Screen.Playground
    }

    fun refreshIfIndex(file: File) {
        if (file.name == "versioning.json" && file.parentFile?.absoluteFile == openedState.value?.path?.absoluteFile) refresh()
    }

    private var blocks: com.notakari.tsukuri.ui.blocks.BlocksState? = null

    // The Blocks screen of a source, kept while other screens are open.
    fun blocksFor(source: LocalSource): com.notakari.tsukuri.ui.blocks.BlocksState =
        blocks?.takeIf { it.source.entry.id == source.entry.id && it.index == (source.file ?: it.index) }
            ?: com.notakari.tsukuri.ui.blocks.BlocksState(source, this).also { blocks = it }

    fun select(source: LocalSource?) {
        val before = sessionState.value?.source
        if (source?.entry?.id == before?.entry?.id && source?.file == before?.file) return
        sessionState.value?.close()
        sessionState.value = source?.let { SourceSession(it, console, network) }
        play = PlayState()
        source?.let { s -> PrefsStore.update { it.copy(lastSource = s.entry.id) } }
    }

    fun refresh() {
        val current = openedState.value?.takeIf { !Extensions.isJar(it.path) } ?: return
        val id = sessionState.value?.source?.entry?.id
        runCatching { Engine.open(current.path) }.onSuccess { opened ->
            openedState.value = opened
            sessionState.value?.close()
            sessionState.value = null
            select(opened.sources.firstOrNull { it.entry.id == id })
        }
    }
}
