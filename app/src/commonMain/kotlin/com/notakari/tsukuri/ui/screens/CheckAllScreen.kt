package com.notakari.tsukuri.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.notakari.hashiri.check.Outcome
import com.notakari.hashiri.files.*
import com.notakari.tsukuri.core.Change
import com.notakari.tsukuri.core.History
import com.notakari.tsukuri.core.PrefsStore
import com.notakari.tsukuri.core.Report
import com.notakari.tsukuri.core.RowStatus
import com.notakari.tsukuri.core.RunRow
import com.notakari.tsukuri.core.SourceFilter
import com.notakari.tsukuri.system.oneDecimal
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Corner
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
import com.notakari.tsukuri.ui.sideScroll

private val filters = listOf("All", "Broken", "Newly broken", "Fixed", "Flaky", "Warnings", "Working")

@Composable
fun CheckAllScreen(app: AppState) {
    val opened by app.opened.collectAsState()
    val run by app.checks.run.collectAsState()
    val prefs by PrefsStore.prefs.collectAsState()
    var filter by remember { mutableStateOf("All") }
    var find by remember { mutableStateOf("") }
    var place by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<String?>(null) }
    var showRuns by remember { mutableStateOf(false) }
    val repo = opened?.takeIf { it.isRepo }
    Column(Modifier.fillMaxSize()) {
        ScreenBar(
            Icons.Outlined.TaskAlt, "Check all sources", repo?.let { "${it.title}, ${it.sources.size} sources" } ?: "open a repository first",
            main = {
                if (run.running) {
                    KitButton("Stop", Icons.Outlined.Stop) { app.checks.stop() }
                } else {
                    KitButton("Check all", Icons.Outlined.PlayArrow, primary = true, enabled = repo != null) {
                        repo?.let { app.checks.start(it.path.absolutePath, it.sources) }
                    }
                }
            },
        ) {
            listOf(4, 8, 16).forEach { n -> Choice("$n at once", prefs.parallel == n) { PrefsStore.update { it.copy(parallel = n) } } }
            Choice(if (prefs.fullCheckAll) "Full" else "Quick", true) { PrefsStore.update { it.copy(fullCheckAll = !it.fullCheckAll) } }
            KitButton("Runs", Icons.Outlined.History) { showRuns = !showRuns }
        }
        if (showRuns && repo != null) Runs(app, repo.path.absolutePath) { showRuns = false }
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            val rows = run.rows
            val done = rows.filter { it.status == RowStatus.Done }
            val narrow = LocalNarrow.current
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = if (narrow) 3 else 6) {
                Stat("Passed", done.count { it.report?.outcome != Outcome.Fail }.toString(), Modifier.weight(1f))
                Stat("Newly broken", rows.count { it.change == Change.NewlyBroken }.toString(), Modifier.weight(1f), Ink.Bad)
                Stat("Broken", rows.count { it.report?.outcome == Outcome.Fail }.toString(), Modifier.weight(1f), Ink.Bad)
                Stat("Fixed", rows.count { it.change == Change.Fixed }.toString(), Modifier.weight(1f), Ink.Ok)
                Stat(if (run.running) if (narrow) "Running" else "Running, ${prefs.parallel} at once" else "Time", if (run.running) rows.count { it.status == RowStatus.Running }.toString() else seconds(run), Modifier.weight(1f))
                Stat("Waiting", rows.count { it.status == RowStatus.Waiting }.toString(), Modifier.weight(1f))
            }
            if (rows.isNotEmpty()) {
                Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(4.dp).clip(Corner).background(Ink.Neutral)) {
                    Box(Modifier.fillMaxWidth(done.size.toFloat() / rows.size).height(4.dp).clip(Corner).background(Ink.Accent))
                }
            }
            if (narrow) Field(find, { find = it }, Modifier.fillMaxWidth().padding(vertical = 8.dp), placeholder = "Find a source")
            Row(Modifier.sideScroll().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                filters.forEach { f -> Choice(f, filter == f) { filter = f } }
                if (!narrow) {
                    Box(Modifier.weight(1f))
                    Field(find, { find = it }, Modifier.width(220.dp), placeholder = "Find a source")
                }
            }
            val places = remember(repo) { repo?.sources.orEmpty().associate { it.entry.id to SourceFilter.categoryOf(it) } }
            val placeNames = places.values.distinct().sorted()
            if (placeNames.size > 1) {
                Row(Modifier.sideScroll().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Choice("Every category", place == null) { place = null }
                    placeNames.forEach { p -> Choice(p, place == p) { place = if (place == p) null else p } }
                }
            }
            val shown = rows.filter { matches(it, filter) && (place == null || places[it.entry.id] == place) && (find.isBlank() || find.lowercase() in "${it.entry.id} ${it.entry.name}".lowercase()) }
                .sortedWith(compareBy({ order(it) }, { it.entry.id }))
            if (!narrow) Row(Modifier.padding(vertical = 4.dp)) {
                Label("Source", Modifier.width(220.dp))
                Label("Status", Modifier.width(130.dp))
                Label("First problem", Modifier.weight(1f))
                Label("Time", Modifier.width(60.dp))
            }
            LazyColumn(Modifier.weight(1f)) {
                items(shown, key = { it.entry.id }) { row ->
                    HLine()
                    RowLine(row) { open = if (open == row.entry.id) null else row.entry.id }
                    if (open == row.entry.id) Steps(app, row)
                }
                if (rows.isEmpty()) item { Body(if (repo == null) "Open a repository on Start." else "No run yet. Press Check all to check every source at once.", Modifier.padding(top = 12.dp), color = Ink.Text3) }
            }
            Footer(app, run.running, rows)
        }
    }
}

@Composable
private fun RowLine(row: RunRow, onClick: () -> Unit) {
    val said = if (row.status == RowStatus.Running) "${row.step}..." else row.report?.summary.orEmpty()
    if (LocalNarrow.current) {
        Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Body(row.entry.name, Modifier.weight(1f), maxLines = 1)
                row.report?.let { Mono("${oneDecimal(it.millis / 1000.0)} s", color = Ink.Text3) }
                StatusPill(row)
            }
            if (said.isNotEmpty()) Body(said, color = Ink.Text2, maxLines = 2)
        }
        return
    }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(220.dp)) {
            Body(row.entry.name, maxLines = 1)
            Mono(row.entry.id, color = Ink.Text3, maxLines = 1)
        }
        Box(Modifier.width(130.dp)) { StatusPill(row) }
        val report = row.report
        Body(
            said,
            Modifier.weight(1f),
            color = if (report?.outcome == Outcome.Fail) Ink.Text1 else Ink.Text2,
            maxLines = 1,
        )
        Mono(report?.let { "${oneDecimal(it.millis / 1000.0)} s" } ?: "", Modifier.width(60.dp), color = Ink.Text2)
    }
}

@Composable
private fun StatusPill(row: RunRow) {
    when {
        row.status == RowStatus.Waiting -> Pill("waiting", Tone.Off)
        row.status == RowStatus.Running -> Pill("running", Tone.Accent)
        else -> when (row.change) {
            Change.NewlyBroken -> Pill("newly broken", Tone.Bad)
            Change.StillBroken -> Pill("still broken", Tone.Bad)
            Change.New -> Pill("broken", Tone.Bad)
            Change.Fixed -> Pill("fixed", Tone.Ok)
            Change.Flaky -> Pill("flaky", Tone.Warn)
            Change.Warn -> Pill("warning", Tone.Warn)
            else -> Pill("working", Tone.Ok)
        }
    }
}

@Composable
private fun Steps(app: AppState, row: RunRow) {
    val report = row.report ?: return
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, bottom = 10.dp)) {
        report.steps.forEach { step ->
            Row(Modifier.padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Pill(step.outcome.name.lowercase(), when (step.outcome) {
                    Outcome.Fail -> Tone.Bad
                    Outcome.Warn -> Tone.Warn
                    Outcome.Pass -> Tone.Ok
                    Outcome.Skip -> Tone.Off
                })
                Mono(step.name, Modifier.width(if (LocalNarrow.current) 90.dp else 150.dp), color = Ink.Text2, maxLines = 1)
                Body(step.detail, Modifier.weight(1f), maxLines = 2)
                if (step.millis > 0) Mono("${step.millis} ms", color = Ink.Text3)
            }
        }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Body("${report.requests} requests, try ${report.attempts}", color = Ink.Text3)
            Body("Open in Playground", Modifier.clickable {
                app.opened.value?.sources?.firstOrNull { it.entry.id == row.entry.id }?.let { app.select(it) }
                app.screen = Screen.Playground
            }, color = Ink.Accent)
        }
    }
}

@Composable
private fun Footer(app: AppState, running: Boolean, rows: List<RunRow>) {
    val broke = rows.filter { it.change == Change.NewlyBroken }
    val failed = rows.filter { it.report?.outcome == Outcome.Fail }
    if (rows.isEmpty()) return
    val buttons: @Composable () -> Unit = {
        KitButton("Retry failed", Icons.Outlined.Replay, enabled = !running && failed.isNotEmpty()) {
            val opened = app.opened.value ?: return@KitButton
            val ids = failed.map { it.entry.id }.toSet()
            app.checks.start(opened.path.absolutePath, opened.sources.filter { it.entry.id in ids }, alerts = false, partial = true)
        }
        KitButton("Export", Icons.Outlined.FileDownload, enabled = !running) {
            Files.saveText("Save the report", "source-check.md", Report.markdown(app.checks.run.value)) { app.notice = it }
        }
    }
    Panel(Modifier.fillMaxWidth().padding(top = 8.dp), border = if (broke.isNotEmpty()) Ink.Bad.copy(alpha = 0.45f) else Ink.Line) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.NotificationsActive, null, Modifier.width(16.dp), tint = if (broke.isNotEmpty()) Ink.Bad else Ink.Text3)
            Body(
                when {
                    running -> "Checking. Each source runs in its own engine, so one stuck source cannot stop the rest."
                    broke.isNotEmpty() -> "${broke.size} sources broke since the last run. Alerts go out as set in Settings."
                    else -> "Nothing newly broken since the last run."
                },
                Modifier.weight(1f),
            )
            if (!LocalNarrow.current) buttons()
        }
        if (LocalNarrow.current) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { buttons() }
    }
}

@Composable
private fun Runs(app: AppState, repo: String, close: () -> Unit) {
    val runs = remember(repo) { History.list(repo).take(20) }
    Panel(Modifier.fillMaxWidth().padding(12.dp)) {
        Label("Saved runs of this repository")
        if (runs.isEmpty()) Body("None yet", color = Ink.Text3)
        runs.forEach { r ->
            val broken = r.reports.count { it.outcome == Outcome.Fail }
            Row(Modifier.fillMaxWidth().clickable { app.checks.show(r); close() }.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Body(clock(r.startedAt), Modifier.width(110.dp))
                Pill("${r.reports.size - broken} working", Tone.Ok)
                if (broken > 0) Pill("$broken broken", Tone.Bad)
                if (r.partial) Pill("only some", Tone.Off)
                if (r.stopped) Pill("stopped", Tone.Off)
                Body(ago(r.startedAt), color = Ink.Text3)
            }
        }
    }
}

private fun matches(row: RunRow, filter: String): Boolean {
    val fail = row.report?.outcome == Outcome.Fail
    return when (filter) {
        "Broken" -> fail
        "Newly broken" -> row.change == Change.NewlyBroken
        "Fixed" -> row.change == Change.Fixed
        "Flaky" -> row.change == Change.Flaky
        "Warnings" -> row.report?.outcome == Outcome.Warn
        "Working" -> row.report != null && !fail
        else -> true
    }
}

private fun order(row: RunRow): Int = when {
    row.status == RowStatus.Running -> 0
    row.change == Change.NewlyBroken -> 1
    row.report?.outcome == Outcome.Fail -> 2
    row.change == Change.Fixed -> 3
    row.change == Change.Flaky -> 4
    row.report?.outcome == Outcome.Warn -> 5
    row.status == RowStatus.Waiting -> 7
    else -> 6
}

private fun seconds(run: com.notakari.tsukuri.core.RunState): String =
    if (run.finishedAt > run.startedAt) "${(run.finishedAt - run.startedAt) / 1000} s" else "-"
