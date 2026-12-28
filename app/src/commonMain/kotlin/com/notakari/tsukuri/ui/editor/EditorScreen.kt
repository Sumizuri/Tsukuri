package com.notakari.tsukuri.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.notakari.hashiri.files.*
import com.notakari.hashiri.runtime.SyntaxCheck
import com.notakari.hashiri.runtime.SyntaxProblem
import com.notakari.tsukuri.core.Platform
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.HLine
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.LocalNarrow
import com.notakari.tsukuri.ui.Mono
import com.notakari.tsukuri.ui.Screen
import com.notakari.tsukuri.ui.ScreenBar
import com.notakari.tsukuri.ui.Sides
import com.notakari.tsukuri.ui.sideScroll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.serialization.json.Json

// The code editor screen: the folder as a tree, open files as tabs, and the editor with its bars.
@Composable
fun EditorScreen(app: AppState) {
    val opened by app.opened.collectAsState()
    val root = opened?.path?.let { if (it.isDirectory) it else it.parentFile }
    val file = app.currentFile
    val find = remember { FindState() }
    val focus = remember { FocusRequester() }
    var goTo by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var treeStamp by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            app.openFiles.forEach { if (it.reloadIfChanged()) note = "${it.name} changed on disk and was read again" }
        }
    }
    file?.let { f -> LaunchedEffect(f) { watchSyntax(f) } }
    val autoSave = com.notakari.tsukuri.core.PrefsStore.prefs.collectAsState().value.autoSaveSeconds
    file?.let { f ->
        LaunchedEffect(f, autoSave) {
            if (autoSave <= 0) return@LaunchedEffect
            androidx.compose.runtime.snapshotFlow { f.state.text.toString() }.collectLatest {
                delay(autoSave * 1000L)
                if (f.dirty) runCatching { f.save() }.onSuccess { note = "Saved ${f.name} by itself"; app.refreshIfIndex(f.file) }
            }
        }
    }
    fun save() {
        val f = file ?: return
        runCatching { f.save() }.onSuccess { note = "Saved ${f.name}"; treeStamp++; app.refreshIfIndex(f.file) }.onFailure { note = it.message }
    }
    val actions = EditorActions(
        save = ::save,
        find = { replacing -> find.open = true; find.replacing = replacing; goTo = null },
        goToLine = { goTo = ""; find.open = false },
        findNext = { back -> file?.let { find.next(it, back) } },
        closeBars = { find.open = false; goTo = null; focus.requestFocus() },
    )
    Column(Modifier.fillMaxSize()) {
        ScreenBar(
            Icons.Outlined.Edit, "Editor", file?.file?.let { f -> root?.let { f.relativeToOrNull(it)?.path } ?: f.path } ?: "no file open",
            main = { if (file != null) KitButton("Save", Icons.Outlined.Save, primary = true, enabled = file.dirty) { save() } },
        ) {
            note?.let { Body(it, if (LocalNarrow.current) Modifier else Modifier.weight(1f, fill = false), color = Ink.Text2, maxLines = 1) }
            if (file != null) {
                KitButton("Find", Icons.Outlined.Search) { actions.find(false) }
                if (file.isJson) KitButton("Format", Icons.Outlined.DataObject) { note = file.formatJson() ?: "Formatted" }
                if (file.dirty) KitButton("Revert", Icons.AutoMirrored.Outlined.Undo) { file.revert(); note = "Read ${file.name} again from disk" }
                if (file.name == "index.js") KitButton("Run in Playground", Icons.Outlined.Science) { save(); app.runFile(file.file) }
            }
        }
        if (root == null) {
            com.notakari.tsukuri.ui.EmptyState(androidx.compose.material.icons.Icons.Outlined.Edit, "Nothing open", "Open a repository folder or a source file on Start, then pick a file here.") {
                KitButton("Go to Start", primary = true) { app.screen = com.notakari.tsukuri.ui.Screen.Start }
            }
            return@Column
        }
        var at by remember { mutableIntStateOf(if (file == null) 0 else 1) }
        LaunchedEffect(file?.file) { if (file != null) at = 1 }
        Sides("Files", file?.name ?: "Code", at, { at = it }, firstWidth = 250.dp, firstSide = { side ->
            FileTree(
                root, file?.file, treeStamp, app.expanded,
                onToggle = { f -> app.expanded = if (f.path in app.expanded) app.expanded - f.path else app.expanded + f.path },
                onOpen = { app.edit(it); at = 1 },
                modifier = side,
            )
        }) { side ->
            Column(side) {
                Tabs(app)
                if (file == null) {
                    Body(if (Platform.phone) "Pick a file under Files." else com.notakari.tsukuri.ui.Keys.say("Pick a file on the left. Ctrl+S saves, Ctrl+F finds, Ctrl+H replaces, Ctrl+G goes to a line, Ctrl+/ comments, Ctrl+D copies a line, Alt+Up and Down move lines."), Modifier.padding(16.dp), color = Ink.Text3)
                    return@Column
                }
                if (find.open) FindBar(find, file, focus) { note = it }
                goTo?.let { typed -> GoToBar(typed, { goTo = it }, onGo = { line -> file.goTo = line; goTo = null }) }
                CodeEditor(file, find, actions, focus, Modifier.weight(1f).fillMaxWidth())
                if (Platform.phone) CodeKeys(file)
                StatusBar(file)
            }
        }
    }
}

// Checks the file for syntax errors a moment after typing stops.
private suspend fun watchSyntax(file: OpenFile) {
    snapshotFlow { file.state.text.toString() }.collectLatest { text ->
        delay(400)
        file.problem = when {
            file.isScript -> SyntaxCheck.javascript(text, file.name)
            file.isJson -> runCatching { Json.parseToJsonElement(text) }.fold({ null }) { error ->
                val at = Regex("offset (\\d+)").find(error.message.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
                SyntaxProblem(at?.let { Edits.lineOf(text, it) }, null, error.message?.lines()?.first() ?: "Not valid JSON")
            }
            else -> null
        }
    }
}

@Composable
private fun Tabs(app: AppState) {
    Row(Modifier.fillMaxWidth().height(34.dp).background(Ink.Surface).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        app.openFiles.forEach { f ->
            val on = f == app.currentFile
            var asking by remember(f) { mutableStateOf(false) }
            Row(
                Modifier.fillMaxHeight().background(if (on) Ink.Bg else Color.Transparent).clickable { app.currentFile = f }.padding(start = 12.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val same = app.openFiles.count { it.name == f.name } > 1
                Text(if (same) "${f.file.parentFile?.name}/${f.name}" else f.name, style = Ink.small.copy(color = if (on) Ink.Text1 else Ink.Text2), maxLines = 1)
                if (f.problem != null) Box(Modifier.size(6.dp).clip(Corner).background(Ink.Bad))
                if (asking) {
                    Choice("Save", false) { f.save(); app.closeFile(f) }
                    Choice("Drop edits", false) { app.closeFile(f) }
                    Choice("Cancel", false) { asking = false }
                } else {
                    val closeIcon = if (f.dirty) "●" else "×"
                    Text(
                        closeIcon,
                        Modifier.size(20.dp).clip(Corner).clickable { if (f.dirty) asking = true else app.closeFile(f) }.padding(top = 1.dp),
                        style = Ink.small.copy(color = if (f.dirty) Ink.Warn else Ink.Text3),
                    )
                }
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(Ink.Line))
        }
    }
    HLine()
}

@Composable
private fun FindBar(find: FindState, file: OpenFile, focus: FocusRequester, say: (String) -> Unit) {
    val count = remember(find.query, find.matchCase, find.regex, file.state.text) { find.matches(file.state.text).size }
    Column(Modifier.fillMaxWidth().background(Ink.Surface).padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.sideScroll(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Field(find.query, { find.query = it }, Modifier.width(if (LocalNarrow.current) 200.dp else 320.dp), placeholder = "Find", mono = true, onDone = { find.next(file, false) })
            Choice("Aa", find.matchCase) { find.matchCase = !find.matchCase }
            Choice(".*", find.regex) { find.regex = !find.regex }
            Mono(if (find.query.isEmpty()) "" else if (find.regex && find.pattern() == null) "bad pattern" else "$count found", color = Ink.Text3)
            KitButton("Previous") { find.next(file, true) }
            KitButton("Next") { find.next(file, false) }
            Choice(if (find.replacing) "Hide replace" else "Replace", false) { find.replacing = !find.replacing }
            if (!LocalNarrow.current) Box(Modifier.weight(1f))
            Icon(Icons.Outlined.Close, "Close", Modifier.size(22.dp).clip(Corner).clickable { find.open = false; focus.requestFocus() }.padding(3.dp), tint = Ink.Text3)
        }
        if (find.replacing) {
            Row(Modifier.sideScroll(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Field(find.replacement, { find.replacement = it }, Modifier.width(if (LocalNarrow.current) 200.dp else 320.dp), placeholder = if (find.regex) "Replace, \$1 for groups" else "Replace", mono = true)
                KitButton("Replace") { find.replaceOne(file) }
                KitButton("Replace all") { say("Replaced ${find.replaceAll(file)}") }
            }
        }
    }
    HLine()
}

@Composable
private fun GoToBar(typed: String, onType: (String) -> Unit, onGo: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().background(Ink.Surface).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Body("Go to line", color = Ink.Text2)
        Field(typed, onType, Modifier.width(120.dp), placeholder = "123", mono = true, onDone = { typed.toIntOrNull()?.let(onGo) })
        KitButton("Go", enabled = typed.toIntOrNull() != null) { typed.toIntOrNull()?.let(onGo) }
    }
    HLine()
}

@Composable
private fun StatusBar(file: OpenFile) {
    val text = file.state.text
    val at = file.state.selection.start
    val line = remember(text, at) { Edits.lineOf(text, at) }
    val column = at - Edits.lineStart(text, at) + 1
    val lines = remember(text) { text.count { it == '\n' } + 1 }
    HLine()
    Row(Modifier.fillMaxWidth().background(Ink.Surface).padding(horizontal = 10.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Mono("Ln $line, Col $column", color = Ink.Text3)
        if (!LocalNarrow.current) {
            Mono("$lines lines", color = Ink.Text3)
            Mono(if (file.isJson) "JSON" else if (file.isScript) "JavaScript" else file.file.extension.ifEmpty { "text" }, color = Ink.Text3)
        }
        val problem = file.problem
        if (problem != null) {
            Text(
                "Line ${problem.line ?: "?"}: ${problem.message}",
                Modifier.weight(1f).clickable { problem.line?.let { file.goTo = it } },
                style = Ink.small.copy(color = Ink.Bad),
                maxLines = 1,
            )
        } else {
            Mono(if (file.isScript || file.isJson) "No syntax errors" else "", Modifier.weight(1f), color = Ink.Ok, maxLines = 1)
        }
        Mono(if (file.dirty) "Not saved" else "Saved", color = if (file.dirty) Ink.Warn else Ink.Text3)
    }
}
