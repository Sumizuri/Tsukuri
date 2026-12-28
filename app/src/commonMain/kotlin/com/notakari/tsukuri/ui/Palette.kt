package com.notakari.tsukuri.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.notakari.hashiri.files.*
import com.notakari.tsukuri.core.PrefsStore
import com.notakari.tsukuri.system.*
import kotlinx.coroutines.launch

// One thing the palette can do.
private class Command(val title: String, val group: String, val icon: ImageVector, val hint: String = "", val run: () -> Unit)

private fun commands(app: AppState): List<Command> {
    val opened = app.opened.value
    val list = mutableListOf<Command>()
    (RailGroups.flatten() + Screen.Alerts).forEach { s -> list += Command(s.title, "Screen", s.icon) { app.screen = s } }
    list += Command("New source from a site", "Action", Icons.Outlined.AddCircleOutline, "Blocks") { app.makeSource = true; app.screen = Screen.Blocks }
    list += Command("Open a folder", "Action", Icons.Outlined.FolderOpen) { Files.pickFolder("Open a repository or source folder") { app.open(it) } }
    if (opened?.isRepo == true) {
        list += Command("Check all sources", "Action", Icons.Outlined.TaskAlt, "${opened.sources.size} sources") {
            app.checks.start(opened.path.absolutePath, opened.sources)
            app.screen = Screen.CheckAll
        }
        list += Command("Update the repository", "Action", Icons.Outlined.Sync) { app.scope.launch { app.notice = app.updateRepo() } }
    }
    opened?.sources?.forEach { s ->
        val name = s.entry.name.ifBlank { s.entry.id }
        list += Command(name, "Run", Icons.Outlined.Science, s.entry.id) { app.select(s); app.screen = Screen.Playground }
        if (s.isJar) return@forEach
        s.file?.let { f -> list += Command(name, "Edit", Icons.Outlined.Code, f.name) { app.select(s); app.edit(f) } }
        list += Command(name, "Blocks", Icons.Outlined.Widgets, s.entry.id) { app.select(s); app.screen = Screen.Blocks }
    }
    PrefsStore.now.recent.filter { it != opened?.path?.absolutePath }.forEach { path ->
        list += Command(File(path).name, "Recent", Icons.Outlined.History, path) { app.open(File(path)) }
    }
    return list
}

private fun ranked(all: List<Command>, query: String): List<Command> {
    val words = query.lowercase().split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return all.filter { it.group == "Screen" || it.group == "Action" }
    return all.mapNotNull { c ->
        val text = "${c.group} ${c.title} ${c.hint}".lowercase()
        if (!words.all { it in text }) return@mapNotNull null
        val score = (if (c.title.lowercase().startsWith(words.first())) 0 else 1) * 10 + c.title.length / 20
        c to score
    }.sortedBy { it.second }.map { it.first }.take(80)
}

// Ctrl K: type to find any screen, source or action, then Enter.
@Composable
fun Palette(app: AppState) {
    val field = rememberTextFieldState()
    val focus = remember { FocusRequester() }
    val opened by app.opened.collectAsState()
    val all = remember(opened) { commands(app) }
    val query = field.text.toString()
    val found = remember(all, query) { ranked(all, query) }
    var picked by remember(query) { mutableIntStateOf(0) }
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(picked) { if (found.isNotEmpty()) list.animateScrollToItem((picked - 4).coerceAtLeast(0)) }
    fun run(c: Command?) {
        app.palette = false
        c?.run?.invoke()
    }
    Box(
        Modifier.fillMaxSize().background(Color(0x99000000)).clickable(MutableInteractionSource(), null) { app.palette = false },
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier.padding(top = if (LocalNarrow.current) 12.dp else 70.dp, start = 12.dp, end = 12.dp).widthIn(max = 620.dp).fillMaxWidth().clip(Corner).background(Ink.Surface).border(1.dp, Ink.Line2, Corner)
                .clickable(MutableInteractionSource(), null) {},
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Search, null, Modifier.size(18.dp), tint = Ink.Text3)
                Box(Modifier.weight(1f).padding(start = 10.dp)) {
                    if (query.isEmpty()) Text("Go to a screen, source or action", style = Ink.body.copy(color = Ink.Text3))
                    BasicTextField(
                        state = field,
                        modifier = Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (e.key) {
                                Key.DirectionDown -> picked = (picked + 1).coerceAtMost(found.lastIndex.coerceAtLeast(0))
                                Key.DirectionUp -> picked = (picked - 1).coerceAtLeast(0)
                                Key.Enter, Key.NumPadEnter -> run(found.getOrNull(picked))
                                Key.Escape -> app.palette = false
                                else -> return@onPreviewKeyEvent false
                            }
                            true
                        },
                        textStyle = Ink.body,
                        cursorBrush = SolidColor(Ink.Accent),
                        lineLimits = TextFieldLineLimits.SingleLine,
                    )
                }
                Text("Esc", style = Ink.label)
            }
            HLine()
            if (found.isEmpty()) Body("Nothing matches.", Modifier.padding(14.dp), color = Ink.Text3)
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp).padding(vertical = 4.dp), state = list) {
                itemsIndexed(found) { i, c ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 6.dp).clip(Corner).background(if (i == picked) Ink.Picked else Color.Transparent)
                            .clickable { run(c) }.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(c.icon, null, Modifier.size(16.dp), tint = if (i == picked) Ink.Accent else Ink.Text3)
                        Text(c.title, Modifier.weight(1f), style = Ink.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (c.hint.isNotBlank()) Text(c.hint, Modifier.weight(0.6f, fill = false), style = Ink.small.copy(color = Ink.Text3), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(c.group, style = Ink.label)
                    }
                }
            }
        }
    }
}
