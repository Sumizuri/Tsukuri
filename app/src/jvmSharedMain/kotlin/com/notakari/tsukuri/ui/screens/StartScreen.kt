package com.notakari.tsukuri.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.notakari.hashiri.check.Outcome
import com.notakari.tsukuri.core.History
import com.notakari.tsukuri.core.Git
import com.notakari.tsukuri.core.RepoFetch
import com.notakari.tsukuri.core.Workspaces
import com.notakari.tsukuri.core.Platform
import com.notakari.tsukuri.core.repoFolder
import com.notakari.tsukuri.core.PrefsStore
import com.notakari.tsukuri.core.Template
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Files
import com.notakari.tsukuri.ui.HLine
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Label
import com.notakari.tsukuri.ui.LocalNarrow
import com.notakari.tsukuri.ui.Mono
import com.notakari.tsukuri.ui.Panel
import com.notakari.tsukuri.ui.Pill
import com.notakari.tsukuri.ui.Screen
import com.notakari.tsukuri.ui.ScreenBar
import com.notakari.tsukuri.ui.Stat
import com.notakari.tsukuri.ui.Tone
import kotlinx.coroutines.launch
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun StartScreen(app: AppState) {
    Column(Modifier.fillMaxSize()) {
        ScreenBar(Icons.Outlined.Home, "Tsukuri", "Start")
        if (LocalNarrow.current) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
                OpenSide(app, Modifier.fillMaxWidth())
                RunSide(app, Modifier.fillMaxWidth())
            }
        } else {
            Row(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                OpenSide(app, Modifier.weight(1f).widthIn(max = 560.dp))
                RunSide(app, Modifier.weight(1f).widthIn(max = 460.dp))
            }
        }
    }
}

// Opening, getting and making repositories, with the ones used before.
@Composable
private fun OpenSide(app: AppState, modifier: Modifier) {
    val prefs by PrefsStore.prefs.collectAsState()
    var making by remember { mutableStateOf(false) }
    var linking by remember { mutableStateOf(false) }
    Column(modifier) {
        Label("Open")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            KitButton("Repo folder", Icons.Outlined.Folder) { Files.pickFolder("Open a repository folder") { app.open(it) } }
            KitButton("Get from GitHub or a link", Icons.Outlined.Link) { linking = !linking; making = false }
            KitButton("One source file", Icons.Outlined.Description) { Files.pickFile("Open a source file", "js") { app.open(it) } }
            KitButton("New source", Icons.Outlined.Add) { making = !making; linking = false }
        }
        app.error?.let { Body(it, Modifier.padding(top = 8.dp), color = Ink.Bad) }
        if (making) NewSource(app) { making = false }
        if (linking) GetRepo(app) { linking = false }
        Spacer(Modifier.height(18.dp))
        Label("Recent")
        if (prefs.recent.isEmpty()) Body("Nothing opened yet. Open a repository folder or one index.js, or get a repository from GitHub or a link.", color = Ink.Text2)
        prefs.recent.forEach { path -> Recent(app, path) }
        if (Platform.phone) OnPhone(app, prefs.recent)
    }
}

// Every folder Tsukuri holds itself, so one taken off the list above can still be opened.
@Composable
private fun OnPhone(app: AppState, recent: List<String>) {
    val held by produceState(emptyList<File>(), recent) {
        value = withContext(Dispatchers.IO) {
            val folders = { at: File -> at.listFiles { f -> f.isDirectory }.orEmpty().toList() }
            val own = File(Platform.workspace, "sources")
            (folders(Platform.workspace) - own + folders(own)).filter { folder -> recent.none { File(it) == folder || File(it).parentFile == folder } }.sortedBy { it.name }
        }
    }
    if (held.isEmpty()) return
    Spacer(Modifier.height(18.dp))
    Label("On this phone")
    held.forEach { folder ->
        HLine()
        Row(Modifier.fillMaxWidth().clickable { app.open(folder) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Folder, null, Modifier.size(16.dp), tint = Ink.Text2)
            Body(folder.name, Modifier.weight(1f), maxLines = 1)
            Body("Share", Modifier.clickable { Files.show(folder) }.padding(horizontal = 6.dp), color = Ink.Accent)
        }
    }
}

// The last check and the next one.
@Composable
private fun RunSide(app: AppState, modifier: Modifier) {
    val prefs by PrefsStore.prefs.collectAsState()
    val next by app.schedule.nextRun.collectAsState()
    Column(modifier) {
        val repo = prefs.lastRepo
        val last = remember(repo, app.checks.run.collectAsState().value.finishedAt) { repo?.let { History.list(it).firstOrNull() } }
        Label("Last check of all sources")
        if (last == null) {
            Body("No run yet. Open a repository, then use Check all sources.", color = Ink.Text2)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat("Working", last.reports.count { it.outcome != Outcome.Fail }.toString(), Modifier.weight(1f))
                Stat("Broken", last.reports.count { it.outcome == Outcome.Fail }.toString(), Modifier.weight(1f), Ink.Bad)
            }
            Body("${File(last.repo).name}, ${ago(last.startedAt)}", Modifier.padding(top = 6.dp), color = Ink.Text3)
        }
        Spacer(Modifier.height(16.dp))
        Label("Next scheduled run")
        Panel(Modifier.fillMaxWidth().clickable { app.screen = Screen.Alerts }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Schedule, null, Modifier.size(16.dp), tint = Ink.Text2)
                Body(
                    when {
                        !prefs.scheduleOn -> "Off. Turn it on in Settings"
                        next == null -> "Waiting for a repository"
                        else -> "${clock(next!!)}, every ${prefs.scheduleHours} hours"
                    },
                )
            }
        }
        if (!Platform.phone) {
            Spacer(Modifier.height(16.dp))
            Label("From a terminal or an AI tool")
            Panel(Modifier.fillMaxWidth()) {
                Mono("tsukuri check-all <repo> --json")
                Mono("tsukuri run <repo> <source> browse")
                Mono("tsukuri mcp")
            }
        }
    }
}

@Composable
private fun Recent(app: AppState, path: String) {
    val file = File(path)
    val last = remember(path) { History.list(path).firstOrNull() }
    val origin = remember(path) { Workspaces.of(file)?.origin }
    Column {
        HLine()
        Row(
            Modifier.fillMaxWidth().clickable { app.open(file) }.padding(vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val icon = when {
                origin != null -> Icons.Outlined.Link
                file.isDirectory -> Icons.Outlined.Folder
                else -> Icons.Outlined.Description
            }
            Icon(icon, null, Modifier.size(16.dp), tint = Ink.Text2)
            Column(Modifier.weight(1f)) {
                val name = when {
                    file.name == "index.js" -> "${file.parentFile?.name}/index.js"
                    else -> file.name
                }
                Body(name, maxLines = 1)
                Mono(shown(path), color = Ink.Text3, maxLines = 1)
                origin?.let { Mono("from $it", color = Ink.Text3, maxLines = 1) }
            }
            if (!file.exists()) Pill("missing", Tone.Bad)
            if (last != null) {
                Pill("${last.reports.count { it.outcome != Outcome.Fail }} pass", Tone.Ok)
                val broken = last.reports.count { it.outcome == Outcome.Fail }
                if (broken > 0) Pill("$broken broke", Tone.Bad)
            }
            Icon(
                Icons.Outlined.Close,
                "Take off this list, the folder stays",
                Modifier.size(22.dp).clickable {
                    PrefsStore.update { p -> p.copy(recent = p.recent - path, lastRepo = p.lastRepo.takeIf { it != path }) }
                }.padding(3.dp),
                tint = Ink.Text3,
            )
        }
    }
}

@Composable
private fun GetRepo(app: AppState, done: () -> Unit) {
    val scope = rememberCoroutineScope()
    val prefs by PrefsStore.prefs.collectAsState()
    var url by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val origin = RepoFetch.originOf(url)
    Panel(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Label("Get a repository")
        Body(
            if (Platform.phone) {
                "Paste a GitHub page, owner/name, or a link to a folder with versioning.json. It is downloaded into Tsukuri, where you can edit it."
            } else {
                "A GitHub page or owner/name is cloned with git, so you can commit and push. Any other link to a folder with versioning.json is downloaded file by file. Either way it becomes a normal folder you can edit."
            },
            color = Ink.Text3,
        )
        Field(url, { url = it }, Modifier.fillMaxWidth().padding(top = 8.dp), placeholder = "https://github.com/owner/repo", mono = true)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Folder, null, Modifier.size(15.dp), tint = Ink.Text2)
            Mono(shown(origin?.let { java.io.File(prefs.repoFolder, it.name).path } ?: prefs.repoFolder.path), Modifier.weight(1f), color = Ink.Text2, maxLines = 1)
            if (!Platform.phone) KitButton("Change folder") { Files.pickFolder("Where should repositories go?") { f -> PrefsStore.update { it.copy(workspaceRoot = f.absolutePath) } } }
            KitButton(if (busy) "Getting" else "Get", Icons.Outlined.Link, primary = true, enabled = !busy && origin != null) {
                busy = true
                scope.launch {
                    val result = app.getRepo(url, prefs.repoFolder) { status = it }
                    busy = false
                    status = result
                    if (app.screen == Screen.Sources) done()
                }
            }
        }
        val how = when {
            origin is com.notakari.tsukuri.core.Origin.GitHub && Git.installed -> "git clone of ${origin.owner}/${origin.repo}"
            origin is com.notakari.tsukuri.core.Origin.GitHub -> "zip of ${origin.owner}/${origin.repo}" + if (Platform.phone) "" else ", git is not installed"
            origin != null -> "download of every source listed in versioning.json"
            else -> null
        }
        (status ?: how)?.let { Body(it, Modifier.padding(top = 6.dp), color = Ink.Text2) }
    }
}

@Composable
private fun NewSource(app: AppState, done: () -> Unit) {
    var id by remember { mutableStateOf("") }
    var site by remember { mutableStateOf("https://") }
    var problem by remember { mutableStateOf<String?>(null) }
    Panel(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Label("New source from a starting file")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(id, { id = it }, Modifier.weight(1f), placeholder = "id, such as mysite")
            Field(site, { site = it }, Modifier.weight(2f), placeholder = "https://the-site.com")
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            KitButton(if (Platform.phone) "Create" else "Pick a folder and create", primary = true, enabled = id.isNotBlank()) {
                val create = { parent: File ->
                    runCatching { Template.create(parent, id, site) }
                        .onSuccess { app.open(it, Screen.Playground); done() }
                        .onFailure { problem = it.message }
                    Unit
                }
                if (Platform.phone) create(File(Platform.workspace, "sources")) else Files.pickFolder("Where should the source folder go?", create)
            }
            problem?.let { Body(it, color = Ink.Bad) }
        }
    }
}

fun ago(at: Long): String {
    val minutes = (System.currentTimeMillis() - at) / 60_000
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 48 * 60 -> "${minutes / 60} h ago"
        else -> "${minutes / 1440} days ago"
    }
}

fun clock(at: Long): String = java.time.format.DateTimeFormatter.ofPattern("EEE HH:mm")
    .format(java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()))

// A phone keeps everything in one far away folder, so only the part below it says something.
private fun shown(path: String): String =
    if (Platform.phone) "Tsukuri/" + (File(path).relativeToOrNull(Platform.workspace)?.path ?: File(path).name) else path
