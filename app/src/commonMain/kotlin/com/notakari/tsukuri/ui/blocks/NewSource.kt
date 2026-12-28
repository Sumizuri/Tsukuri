package com.notakari.tsukuri.ui.blocks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.notakari.hashiri.files.*
import com.notakari.tsukuri.core.auto.Memory
import com.notakari.tsukuri.core.auto.SiteReport
import com.notakari.tsukuri.core.blocks.BlockRunner
import com.notakari.tsukuri.core.blocks.NewFromSite
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Label
import com.notakari.tsukuri.ui.Screen
import com.notakari.tsukuri.ui.sideScroll
import kotlinx.coroutines.launch

// Step one of making a source with blocks: paste the site, press Make it. Everything else is guessed and can be changed after.
@Composable
fun NewSourcePanel(app: AppState, back: Boolean, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val opened by app.opened.collectAsState()
    val repo = opened?.repo
    var site by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    val categories = remember(repo) { repo?.sources?.mapNotNull { s -> s.folder?.parentFile?.takeIf { it != repo.root }?.name }?.distinct()?.sorted().orEmpty() }
    var category by remember(categories) { mutableStateOf(categories.firstOrNull { it == "comics" } ?: categories.firstOrNull().orEmpty()) }
    var medium by remember { mutableStateOf("comics") }
    val auto = remember { AutoState(scope) }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    var busy by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.AddCircleOutline, null, Modifier.size(22.dp), tint = Ink.Accent)
                Text("New source from a site", style = Ink.body.copy(fontWeight = FontWeight.Medium))
            }
            Body("Paste the address of the site and press Read the site. Tsukuri walks it by itself, from the list of titles to the pages of a chapter, and makes the blocks. You check what came out before anything is written.", color = Ink.Text2)
            Label("site address")
            Field(site, { site = it }, Modifier.fillMaxWidth(), placeholder = "https://site.com, or a page of it that lists titles", mono = true)
            if (site.isNotBlank()) Body("Name: ${name.ifBlank { NewFromSite.nameFor(NewFromSite.base(site)) }}", color = Ink.Text3)
            Label("name (optional)")
            Field(name, { name = it }, Modifier.fillMaxWidth(), placeholder = "made from the address when empty")
            Row(Modifier.sideScroll(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Label("kind", Modifier.padding(end = 6.dp))
                listOf("comics" to "Comics", "novel" to "Novels", "anime" to "Videos").forEach { (id, title) -> Choice(title, medium == id) { medium = id } }
            }
            if (categories.size > 1) {
                Row(Modifier.sideScroll(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Label("folder", Modifier.padding(end = 6.dp))
                    categories.forEach { c -> Choice(c, category == c) { category = c } }
                }
            }
            Body(
                if (repo != null) "It goes into ${opened?.title} with an entry in versioning.json." else "No repository is open, so it goes into a folder of its own in your Tsukuri folder.",
                color = Ink.Text3,
            )
            val make = { ready: SiteReport? ->
                scope.launch {
                    busy = "Making it…"
                    try {
                        val made = NewFromSite.make(site, name, category, medium, repo, ready = ready?.source, listing = ready?.listing)
                        ready?.known?.let { Memory.keep(made.index, it) }
                        if (repo != null) {
                            app.refresh()
                            app.opened.value?.sources?.firstOrNull { it.entry.id == made.id }?.let(app::select)
                            app.screen = Screen.Blocks
                        } else {
                            app.open(made.index, Screen.Blocks)
                        }
                        app.notice = "Made ${made.id}"
                        close()
                    } catch (error: Exception) {
                        app.notice = "Could not make it: ${error.message}"
                    } finally {
                        busy = null
                    }
                }
                Unit
            }
            WalkNotes(auto)
            auto.failed?.let { Body(it, color = Ink.Bad) }
            auto.report?.let { report ->
                SiteReportCard(auto, report) { method, option -> auto.report = report.with(method, option) }
            }
            Row(Modifier.sideScroll(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val ready = auto.report?.takeIf { r -> r.parts.any { it.works } }
                val able = busy == null && !auto.running && (site.contains('.') || "localhost" in site)
                if (ready != null) KitButton(busy ?: if (ready.works) "Make the source" else "Make it and finish by hand", Icons.Outlined.AutoFixHigh, primary = true, enabled = able) { make(auto.report) }
                KitButton(if (ready != null) "Read again" else "Read the site", Icons.Outlined.TravelExplore, primary = ready == null, enabled = able) {
                    focus.clearFocus()
                    auto.read(site, BlockRunner(null, null)) { report -> medium = report.listing?.medium ?: medium }
                }
                if (ready == null) KitButton(busy ?: "Start with empty blocks", enabled = able) { make(null) }
                if (back) KitButton("Back") { auto.stop(); close() }
            }
            app.notice?.takeIf { it.startsWith("Could not make") }?.let { Body(it, color = Ink.Bad) }
        }
    }
}

// Shown for a source that has no blocks: make a new source, or turn this one into blocks.
@Composable
fun ChoosePanel(state: BlocksState, newSource: () -> Unit, convert: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.Widgets, null, Modifier.size(22.dp), tint = Ink.Accent)
                Text("Blocks", style = Ink.body.copy(fontWeight = FontWeight.Medium))
            }
            Body("Blocks make a source without writing code. Pick what you want to do.", color = Ink.Text2)
            Card(Icons.Outlined.AddCircleOutline, "Make a new source from a site", "Paste a site address. Best for starting fresh.", primary = true, onClick = newSource)
            Card(Icons.Outlined.Widgets, "Turn ${state.source.entry.name} into blocks", "Replaces its index.js when you save. The old file is kept in Tsukuri's backups.", primary = false, onClick = convert)
        }
    }
}

@Composable
private fun Card(icon: ImageVector, title: String, about: String, primary: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(Corner).border(1.dp, if (primary) Ink.Accent else Ink.Line, Corner).background(Ink.Raised).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = if (primary) Ink.Accent else Ink.Text2)
        Column {
            Text(title, style = Ink.body)
            Body(about, color = Ink.Text3)
        }
    }
}
