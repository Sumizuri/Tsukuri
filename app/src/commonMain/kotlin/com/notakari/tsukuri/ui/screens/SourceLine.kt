package com.notakari.tsukuri.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.notakari.hashiri.check.Outcome
import com.notakari.hashiri.check.SourceReport
import com.notakari.hashiri.files.*
import com.notakari.hashiri.repo.IndexEdit
import com.notakari.hashiri.repo.LocalSource
import com.notakari.tsukuri.core.Opened
import com.notakari.tsukuri.core.SourceFiles
import com.notakari.tsukuri.core.SourceFilter
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.Files
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Label
import com.notakari.tsukuri.ui.LocalNarrow
import com.notakari.tsukuri.ui.Mono
import com.notakari.tsukuri.ui.Pill
import com.notakari.tsukuri.ui.Screen
import com.notakari.tsukuri.ui.Tone
import com.notakari.tsukuri.ui.sideScroll

// One source on the Sources page: a line that opens into its details, with its actions on the right.
@Composable
fun SourceLine(app: AppState, repo: Opened, s: LocalSource, report: SourceReport?) {
    var open by remember(s.entry.id) { mutableStateOf(false) }
    var asking by remember(s.entry.id) { mutableStateOf(false) }
    var editing by remember(s.entry.id) { mutableStateOf(false) }
    var copying by remember(s.entry.id) { mutableStateOf(false) }
    val e = s.entry
    val hover = remember { MutableInteractionSource() }
    val hasBlocks = remember(s) { s.folder?.let { File(it, "blocks.json").isFile } == true }
    val hovered by hover.collectIsHoveredAsState()
    val narrow = LocalNarrow.current
    val actions: @Composable () -> Unit = {
        val tint = if (hovered || open) Ink.Text1 else Ink.Text3
        Action(Icons.Outlined.Code, "Edit the code", tint, enabled = s.file != null) { s.file?.let { app.edit(it) } }
        Action(Icons.Outlined.Widgets, if (hasBlocks) "Edit with blocks" else "Make with blocks", tint, enabled = s.folder != null) {
            app.select(s)
            app.screen = Screen.Blocks
        }
        Action(Icons.Outlined.Science, "Open in Playground", tint, enabled = s.file != null) {
            app.select(s)
            app.screen = Screen.Playground
        }
        Action(Icons.Outlined.TaskAlt, "Check this source", tint, enabled = s.file != null) {
            app.checks.start(repo.path.absolutePath, listOf(s), partial = true)
            app.screen = Screen.CheckAll
        }
        Action(Icons.Outlined.FolderOpen, Files.showsAs, tint, enabled = s.folder != null) { s.folder?.let(Files::show) }
        Action(Icons.Outlined.DeleteOutline, "Delete", tint) { asking = true }
    }
    Row(
        Modifier.fillMaxWidth().clip(Corner).background(if (hovered || open) Ink.Raised else Color.Transparent)
            .hoverable(hover).clickable { open = !open }.padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (e.iconUrl.isNullOrBlank()) {
            Box(Modifier.size(28.dp).clip(Corner).background(Ink.Neutral))
        } else {
            SourceImage(e.iconUrl, null, Modifier.size(28.dp).clip(Corner))
        }
        Column(if (narrow) Modifier.weight(1f) else Modifier.width(230.dp)) {
            Body(e.name, maxLines = 1)
            Mono("${e.id}  ${e.version}", color = Ink.Text3, maxLines = 1)
        }
        if (!narrow) Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Pill(SourceFilter.placeOf(s), Tone.Off)
            e.language?.let { Pill(it, Tone.Off) }
            if (e.contentRating == "adult") Pill("adult", Tone.Warn)
            if (s.file == null) Pill("no index.js", Tone.Bad)
            e.status?.let { Pill(it, Tone.Warn) }
        }
        ResultPill(report)
        if (!narrow) actions()
    }
    if (narrow && open) Row(Modifier.fillMaxWidth().padding(start = 38.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { actions() }
    if (asking) Confirm(app, repo, s) { asking = false }
    val folder = repo.repo
    if (open) {
        Details(s, report)
        if (folder != null) {
            Row(Modifier.sideScroll().padding(start = if (narrow) 8.dp else 44.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KitButton("Edit entry", Icons.Outlined.EditNote) { editing = !editing; copying = false }
                KitButton("Edit as JSON", Icons.Outlined.DataObject) {
                    app.edit(folder.indexFile, IndexEdit.lineOf(folder.indexFile.readText(), s.entry.id))
                }
                KitButton("Copy as a new source", Icons.Outlined.ContentCopy, enabled = s.folder != null) { copying = !copying; editing = false }
            }
            if (editing) Box(Modifier.padding(start = if (narrow) 0.dp else 44.dp)) { EntryEditor(app, folder, s) { editing = false } }
            if (copying) Box(Modifier.padding(start = if (narrow) 0.dp else 44.dp)) { NewSourcePanel(app, folder, s) { copying = false } }
        }
    }
}

@Composable
private fun ResultPill(report: SourceReport?) {
    val text = SourceFilter.resultOf(report)
    val tone = when (report?.outcome) {
        null -> Tone.Off
        Outcome.Fail -> Tone.Bad
        Outcome.Warn -> Tone.Warn
        else -> Tone.Ok
    }
    Box(if (LocalNarrow.current) Modifier else Modifier.width(96.dp)) { if (report == null) Body(text, color = Ink.Text3) else Pill(text, tone) }
}

@Composable
private fun Action(icon: ImageVector, label: String, tint: Color, enabled: Boolean = true, onClick: () -> Unit) =
    com.notakari.tsukuri.ui.IconAction(icon, label, tint, enabled, onClick = onClick)

@Composable
private fun Confirm(app: AppState, repo: Opened, s: LocalSource, close: () -> Unit) {
    val folder = s.folder?.let { it.relativeToOrNull(repo.path)?.path ?: it.path }
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(Corner).background(Ink.Bad.copy(alpha = 0.08f)).padding(10.dp)) {
        Body("Delete ${s.entry.name}?")
        Body(
            buildString {
                if (folder != null) append("The folder $folder goes to the ${com.notakari.tsukuri.core.Trash.name}, so you can bring it back. ")
                append("Its entry leaves versioning.json, and a copy of the old file is kept in Tsukuri's backups folder.")
            },
            color = Ink.Text2,
        )
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KitButton("Delete", Icons.Outlined.DeleteOutline, primary = true) {
                val repoFolder = repo.repo ?: return@KitButton
                app.notice = runCatching { SourceFiles.delete(repoFolder, s) }.getOrElse { it.message ?: "Could not delete" }
                close()
                app.refresh()
            }
            KitButton("Keep it") { close() }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Details(s: LocalSource, report: SourceReport?) {
    val e = s.entry
    Column(Modifier.fillMaxWidth().padding(start = 44.dp, top = 4.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        e.description?.let { Body(it, color = Ink.Text2) }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f)) {
                Fact("Site", e.website ?: "none")
                Fact("Author", listOfNotNull(e.author, e.authorUrl).joinToString("  ").ifEmpty { "not given" })
                Fact("File", s.file?.path ?: "missing")
                Fact("sha256", when (s.hashMatches()) { true -> "matches"; false -> "does not match the file"; null -> "not listed" })
                e.statusNote?.let { Fact("Status note", it) }
            }
            Column(Modifier.weight(1f)) {
                Fact("Hosts", e.hosts?.joinToString(", ") ?: "no list, so every host is allowed")
                e.hostsNote?.let { Fact("Hosts note", it) }
                Fact("Settings", e.settingsSchema.filter { it.key != null }.joinToString(", ") { "${it.label.ifBlank { it.key!! }} (${it.type})" }.ifEmpty { "none" })
                Fact("Tags", e.tags.joinToString(", ").ifEmpty { "none" })
            }
        }
        if (e.capabilities.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                e.capabilities.forEach { Pill(it, Tone.Accent) }
            }
        }
        if (report != null) {
            Label("Last check, ${ago(report.startedAt)}, ${report.millis / 1000} s", Modifier.padding(top = 4.dp))
            report.steps.filter { it.outcome == Outcome.Fail || it.outcome == Outcome.Warn }.take(6).forEach { step ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(if (step.outcome == Outcome.Fail) "fail" else "warn", if (step.outcome == Outcome.Fail) Tone.Bad else Tone.Warn)
                    Body("${step.name}: ${step.detail}", maxLines = 2)
                }
            }
            if (report.firstProblem == null) Body(report.summary, color = Ink.Ok)
        }
    }
}

@Composable
private fun Fact(name: String, value: String) {
    Row(Modifier.padding(vertical = 1.dp)) {
        Mono(name, Modifier.width(96.dp), color = Ink.Text3)
        Body(value, Modifier.weight(1f), maxLines = 3)
    }
}
