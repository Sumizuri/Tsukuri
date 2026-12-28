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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Commit
import androidx.compose.material.icons.outlined.FilterAltOff
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.notakari.hashiri.check.SourceReport
import com.notakari.hashiri.files.*
import com.notakari.hashiri.repo.LocalSource
import com.notakari.tsukuri.core.Facet
import com.notakari.tsukuri.core.Git
import com.notakari.tsukuri.core.Opened
import com.notakari.tsukuri.core.RepoTools
import com.notakari.tsukuri.core.SourceFilter
import com.notakari.tsukuri.core.Workspaces
import com.notakari.tsukuri.system.Background
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.HLine
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Label
import com.notakari.tsukuri.ui.Mono
import com.notakari.tsukuri.ui.Screen
import com.notakari.tsukuri.ui.ScreenBar
import com.notakari.tsukuri.ui.Sides
import com.notakari.tsukuri.ui.sideScroll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Every source of the open repository, with search, groups of filters, sorting and actions on each one.
@Composable
fun SourcesScreen(app: AppState) {
    val opened by app.opened.collectAsState()
    val run by app.checks.run.collectAsState()
    val repo = opened?.takeIf { it.isRepo }
    val path = repo?.path?.absolutePath
    // The saved reports are read off the window thread, and the list is only filtered again when what it hangs on changes.
    val reports by produceState(emptyMap(), path, run.finishedAt) {
        value = withContext(Background) { path?.let { SourceFilter.latestReports(it) }.orEmpty() }
    }
    val sources = repo?.sources.orEmpty()
    val f = app.sourceFilters
    val shown = remember(sources, reports, f) { SourceFilter.sort(SourceFilter.apply(sources, reports, f.find, f.picked), f.sort, reports) }
    Column(Modifier.fillMaxSize()) {
        ScreenBar(
            Icons.Outlined.Inventory2, "Sources", repo?.let { "${it.title}, ${shown.size} of ${sources.size} shown" } ?: "open a repository first",
            main = {
                KitButton("Check shown", Icons.Outlined.PlayArrow, primary = true, enabled = repo != null && shown.isNotEmpty() && !run.running) {
                    app.checks.start(path!!, shown, partial = shown.size < sources.size)
                    app.screen = Screen.CheckAll
                }
            },
        ) {
            Field(f.find, { text -> app.sourceFilters = f.copy(find = text) }, Modifier.width(260.dp), placeholder = "Find by name, id, site or description")
            repo?.repo?.let { folder ->
                val stale by produceState(emptyList(), folder, sources) { value = withContext(Background) { RepoTools.staleHashes(folder) } }
                if (stale.isNotEmpty()) {
                    KitButton("Fix ${stale.size} sha256", Icons.Outlined.Tag) {
                        app.notice = "Updated the sha256 of ${RepoTools.fixHashes(folder, stale)} sources"
                        app.refresh()
                    }
                }
                KitButton("New source", Icons.Outlined.Add) { app.newSource = !app.newSource }
            }
        }
        if (repo == null) {
            com.notakari.tsukuri.ui.EmptyState(Icons.Outlined.Inventory2, "No repository open", "Open a repository folder, or get one from GitHub or a link. Its sources show here with filters, checks and actions.") {
                KitButton("Go to Start", primary = true) { app.screen = Screen.Start }
            }
            return@Column
        }
        var at by remember { mutableIntStateOf(1) }
        Sides("Filters", "Sources", at, { at = it }, firstWidth = 240.dp, firstSide = { side -> Filters(app, repo, sources, reports, side) }) { side ->
            Column(side.padding(horizontal = 12.dp)) {
                Row(Modifier.sideScroll().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Label("Sort", Modifier.padding(end = 4.dp, top = 6.dp))
                    SourceFilter.sorts.forEach { s -> Choice(s, f.sort == s) { app.sourceFilters = f.copy(sort = s) } }
                }
                OriginLine(app, repo)
                if (app.newSource) repo.repo?.let { folder -> NewSourcePanel(app, folder, null) { app.newSource = false } }
                LazyColumn(Modifier.weight(1f)) {
                    items(shown, key = { it.entry.id }) { s ->
                        HLine()
                        SourceLine(app, repo, s, reports[s.entry.id])
                    }
                    if (shown.isEmpty()) item { Body("No source matches. Clear a filter.", Modifier.padding(top = 12.dp), color = Ink.Text3) }
                }
            }
        }
    }
}

@Composable
private fun Filters(app: AppState, repo: Opened, sources: List<LocalSource>, reports: Map<String, SourceReport>, modifier: Modifier) {
    val f = app.sourceFilters
    Column(modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
        val index = repo.repo?.index
        Body(repo.title)
        index?.repositoryDescription?.let { Body(it, color = Ink.Text3, maxLines = 2) }
        Mono("${sources.size} sources in ${repo.path.name}", Modifier.padding(top = 4.dp), color = Ink.Text3, maxLines = 1)
        if (f.picked.values.any { it.isNotEmpty() } || f.find.isNotBlank()) {
            KitButton("Clear filters", Icons.Outlined.FilterAltOff, Modifier.padding(top = 8.dp)) { app.sourceFilters = f.copy(find = "", picked = emptyMap()) }
        }
        SourceFilter.facets.forEach { facet -> Group(app, facet, sources, reports) }
    }
}

@Composable
private fun Group(app: AppState, facet: Facet, sources: List<LocalSource>, reports: Map<String, SourceReport>) {
    val f = app.sourceFilters
    val picked = f.picked[facet.key].orEmpty()
    val everyone = sources.size
    val counts = SourceFilter.counts(facet, sources, reports, f.find, f.picked).filter { (value, _) ->
        value in picked || sources.count { s -> value in facet.valuesOf(s, reports[s.entry.id]) } < everyone
    }
    if (counts.size < 2 && picked.isEmpty()) return
    var more by remember(facet.key) { mutableStateOf(false) }
    Label(facet.title, Modifier.padding(top = 14.dp))
    val list = if (more || counts.size <= 8) counts else counts.take(6) + counts.drop(6).filter { it.first in picked }
    list.forEach { (value, count) ->
        val on = value in picked
        Row(
            Modifier.fillMaxWidth().clip(Corner).clickable {
                val next = if (on) picked - value else picked + value
                app.sourceFilters = f.copy(picked = f.picked + (facet.key to next))
            }.padding(horizontal = 4.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(if (on) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank, null, Modifier.size(15.dp), tint = if (on) Ink.Accent else Ink.Text3)
            Text(value, Modifier.weight(1f), style = Ink.small.copy(color = if (count == 0 && !on) Ink.Text3 else Ink.Text1), maxLines = 1)
            Mono(count.toString(), color = Ink.Text3)
        }
    }
    if (counts.size > 8) Choice(if (more) "Show fewer" else "Show all ${counts.size}", false) { more = !more }
}

// Where the repository came from, with a button that brings it up to date and keeps local edits.
@Composable
private fun OriginLine(app: AppState, repo: Opened) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    val info by produceState<Pair<String, String>?>(null, repo.path, busy) {
        value = withContext(Background) {
            val workspace = Workspaces.of(repo.path)
            val git = Git.installed && Git.isRepo(repo.path)
            when {
                git -> {
                    val changed = Git.changes(repo.path).size
                    val ahead = Git.aheadBehind(repo.path)?.let { (a, b) -> ", $a to push, $b to pull" }.orEmpty()
                    val first = if (Git.hasCommits(repo.path)) "" else ", no commit yet"
                    (Git.remote(repo.path) ?: "Local git folder, no remote") to "git, branch ${Git.branch(repo.path)}$first, $changed changed files$ahead"
                }
                workspace != null -> workspace.origin to "Downloaded ${ago(workspace.updatedAt)}. Updating keeps every file you edited."
                else -> null
            }
        }
    }
    val (origin, status) = info ?: return
    val git = status.startsWith("git")
    Row(
        Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(Corner).background(Ink.Neutral).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Outlined.Link, null, Modifier.size(15.dp), tint = Ink.Text2)
        Column(Modifier.weight(1f)) {
            Mono(origin, maxLines = 1)
            Body(busy ?: status, color = Ink.Text3, maxLines = 1)
        }
        if (git) KitButton("Changes", Icons.Outlined.Commit) { app.screen = Screen.Changes }
        KitButton(if (git) "Pull" else "Update", Icons.Outlined.Refresh, enabled = busy == null) {
            scope.launch {
                busy = "Starting"
                val result = app.updateRepo { busy = it }
                busy = null
                app.notice = result
            }
        }
    }
}
