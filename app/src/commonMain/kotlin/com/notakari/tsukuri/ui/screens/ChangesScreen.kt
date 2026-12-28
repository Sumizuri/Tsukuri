package com.notakari.tsukuri.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Commit
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.notakari.hashiri.files.*
import com.notakari.tsukuri.core.Git
import com.notakari.tsukuri.core.GitChange
import com.notakari.tsukuri.core.GitResult
import com.notakari.tsukuri.system.*
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.HLine
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Label
import com.notakari.tsukuri.ui.Mono
import com.notakari.tsukuri.ui.Pill
import com.notakari.tsukuri.ui.Screen
import com.notakari.tsukuri.ui.ScreenBar
import com.notakari.tsukuri.ui.Sides
import com.notakari.tsukuri.ui.Tone
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// What git knows about the open folder, read in one go off the main thread.
private data class GitView(val branch: String, val remote: String?, val changes: List<GitChange>, val aheadBehind: Pair<Int, Int>?, val log: List<String>)

// The git side of a repository: changed files with their diff, commit, pull and push.
@Composable
fun ChangesScreen(app: AppState) {
    val opened by app.opened.collectAsState()
    val folder = opened?.path?.takeIf { it.isDirectory }
    val scope = rememberCoroutineScope()
    var stamp by remember { mutableIntStateOf(0) }
    var view by remember { mutableStateOf<GitView?>(null) }
    var picked by remember { mutableStateOf<GitChange?>(null) }
    var diff by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var output by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val isRepo = folder != null && Git.installed && Git.isRepo(folder)
    LaunchedEffect(folder, stamp) {
        if (folder == null || !isRepo) return@LaunchedEffect
        view = withContext(Background) {
            GitView(Git.branch(folder), Git.remote(folder), Git.changes(folder), Git.aheadBehind(folder), Git.log(folder))
        }
        picked = view?.changes?.firstOrNull { it.path == picked?.path } ?: view?.changes?.firstOrNull()
    }
    LaunchedEffect(picked, stamp) {
        val change = picked
        diff = if (folder == null || change == null) "" else withContext(Background) { Git.diff(folder, change) }
    }
    fun act(label: String, job: (File) -> GitResult) {
        val f = folder ?: return
        busy = true
        output = "$label..."
        scope.launch {
            val result = withContext(Background) { job(f) }
            output = result.out.lines().lastOrNull { it.isNotBlank() }?.let { if (result.ok) it else "Failed: $it" } ?: if (result.ok) "$label done" else "$label failed"
            busy = false
            stamp++
            app.refresh()
        }
    }
    val v = view
    var side by remember { mutableIntStateOf(0) }
    val sync = v?.aheadBehind?.let { (ahead, behind) -> ", $ahead to push, $behind to pull" }.orEmpty()
    Column(Modifier.fillMaxSize()) {
        ScreenBar(Icons.Outlined.Commit, "Changes", if (v != null) "branch ${v.branch}$sync" else opened?.title ?: "open a repository first") {
            output?.let { Body(it, Modifier.weight(1f, fill = false), color = Ink.Text2, maxLines = 1) }
            if (isRepo) {
                KitButton("Fetch", Icons.Outlined.Refresh, enabled = !busy) { act("Fetch", Git::fetch) }
                KitButton("Pull", Icons.Outlined.CloudDownload, enabled = !busy) { act("Pull", Git::pull) }
                KitButton("Push", Icons.Outlined.CloudUpload, enabled = !busy && v?.remote != null) { act("Push", Git::push) }
            }
        }
        when {
            folder == null -> com.notakari.tsukuri.ui.EmptyState(Icons.Outlined.Commit, "No repository open", "Open a repository folder to see what changed, commit it and push.")
            !Git.installed -> Body("Git is not installed on this computer. Install it from git-scm.com to commit, pull and push here.", Modifier.padding(16.dp), color = Ink.Text3)
            !isRepo -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Body("This folder has no git history yet.", color = Ink.Text2)
                KitButton("Start git here", Icons.Outlined.Commit, primary = true, enabled = !busy) {
                    act("Start git") { f -> Git.run(f, "init").takeIf { !it.ok } ?: Git.commitAll(f, "First version") }
                }
            }
            v == null -> Body("Reading git...", Modifier.padding(16.dp), color = Ink.Text3)
            else -> Sides("Files", "Change", side, { side = it }, firstWidth = 340.dp, firstSide = { place ->
                Column(place.padding(12.dp)) {
                    Label("${v.changes.size} changed files")
                    LazyColumn(Modifier.weight(1f)) {
                        items(v.changes, key = { it.path }) { change ->
                            val on = change.path == picked?.path
                            Row(
                                Modifier.fillMaxWidth().clip(Corner).background(if (on) Ink.Picked else Color.Transparent)
                                    .clickable { picked = change; side = 1 }.padding(horizontal = 6.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Pill(change.label, if (change.label == "deleted") Tone.Bad else if (change.label == "new") Tone.Ok else Tone.Warn)
                                Mono(change.path, Modifier.weight(1f), maxLines = 1)
                            }
                        }
                        if (v.changes.isEmpty()) item { Body("Nothing changed since the last commit.", color = Ink.Text3) }
                    }
                    Field(message, { message = it }, Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(top = 8.dp), placeholder = "What changed, such as Fix: Covers load again", singleLine = false)
                    KitButton("Commit all", Icons.Outlined.Commit, Modifier.padding(top = 6.dp), primary = true, enabled = !busy && message.isNotBlank() && v.changes.isNotEmpty()) {
                        val text = message
                        act("Commit") { f -> Git.commitAll(f, text).also { if (it.ok) message = "" } }
                    }
                    Label("Recent commits", Modifier.padding(top = 14.dp))
                    if (v.log.isEmpty()) Body("No commits yet. The first one starts the history.", color = Ink.Text3)
                    v.log.take(8).forEach { Mono(it, color = Ink.Text2, maxLines = 1) }
                }
            }) { place ->
                Column(place.padding(12.dp)) {
                    val change = picked
                    if (change != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Mono(change.path, Modifier.weight(1f), maxLines = 1)
                            val file = File(folder, change.path)
                            if (file.isFile) KitButton("Edit", Icons.Outlined.Edit) { app.edit(file) }
                            Discard(busy) { act("Discard") { f -> Git.discard(f, change) } }
                        }
                        HLine(Modifier.padding(vertical = 8.dp))
                        DiffView(diff, change.path)
                    } else {
                        Body("Pick a file to see what changed.", color = Ink.Text3)
                    }
                }
            }
        }
    }
}

@Composable
private fun Discard(busy: Boolean, discard: () -> Unit) {
    var sure by remember { mutableStateOf(false) }
    if (sure) {
        KitButton("Throw away my edits", Icons.AutoMirrored.Outlined.Undo, primary = true, enabled = !busy) { sure = false; discard() }
        KitButton("Keep") { sure = false }
    } else {
        KitButton("Discard", Icons.AutoMirrored.Outlined.Undo, enabled = !busy) { sure = true }
    }
}
