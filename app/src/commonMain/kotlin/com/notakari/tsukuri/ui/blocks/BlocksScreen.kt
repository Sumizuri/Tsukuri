package com.notakari.tsukuri.ui.blocks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Healing
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.notakari.tsukuri.core.Hands
import com.notakari.tsukuri.core.blocks.BlockCode
import com.notakari.tsukuri.core.blocks.Got
import com.notakari.tsukuri.core.blocks.Method
import com.notakari.tsukuri.core.blocks.Pick
import com.notakari.tsukuri.core.blocks.Sample
import com.notakari.tsukuri.core.blocks.fresh
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Label
import com.notakari.tsukuri.ui.LocalNarrow
import com.notakari.tsukuri.ui.Pill
import com.notakari.tsukuri.ui.ScreenBar
import com.notakari.tsukuri.ui.Sides
import com.notakari.tsukuri.ui.Tone
import com.notakari.tsukuri.ui.sideScroll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Visual scripting: each method is a chain of blocks with live data under every block, saved as a plain index.js.
@Composable
fun BlocksScreen(app: AppState) {
    val session by app.session.collectAsState()
    val source = session?.source
    var making by remember { mutableStateOf(app.makeSource) }
    androidx.compose.runtime.LaunchedEffect(app.makeSource) {
        if (app.makeSource) {
            making = true
            app.makeSource = false
        }
    }
    // Blocks are saved into the file of a source, which would destroy an extension.
    if (source == null || making || source.isJar) {
        Column(Modifier.fillMaxSize()) {
            ScreenBar(Icons.Outlined.Widgets, "Blocks", "new source")
            NewSourcePanel(app, back = source != null && !source.isJar) { making = false }
        }
        return
    }
    val state = remember(source.entry.id, source.file) { app.blocksFor(source) }
    var converting by remember(state) { mutableStateOf(false) }
    var site by remember { mutableStateOf(false) }
    var asking by remember(state) { mutableStateOf(false) }
    // The menus of the search need the genres and orders, so they are read once for a source that has them.
    LaunchedEffect(state, state.doc?.genres, state.doc?.sorts) {
        listOf(Method.Genres, Method.Sorts).forEach { m -> if (state.doc?.chain(m).orEmpty().any { it.on } && m != state.method) state.run(m) }
    }
    LaunchedEffect(asking) {
        if (asking) {
            delay(4000)
            asking = false
        }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenBar(
            Icons.Outlined.Widgets, "Blocks", source.entry.name,
            main = {
                if (state.doc != null) KitButton(if (state.dirty) "Save" else "Saved", Icons.Outlined.Save, primary = state.dirty, enabled = state.dirty || state.handEdited) { state.save() }
            },
        ) {
            state.message?.let { Body(it, color = Ink.Text2, maxLines = 1) }
            KitButton("New source", Icons.Outlined.AddCircleOutline) { making = true }
            if (state.doc != null) {
                if (state.handEdited) Pill("index.js was edited by hand", Tone.Warn)
                KitButton(if (asking) Hands.say("Click again to clear all blocks") else "Start over", Icons.Outlined.DeleteSweep) {
                    if (asking) {
                        asking = false
                        site = false
                        state.startOver()
                    } else {
                        asking = true
                    }
                }
                if (state.past.canUndo) KitButton("Undo", Icons.AutoMirrored.Outlined.Undo) { state.undo() }
                if (state.past.canRedo) KitButton("Redo", Icons.AutoMirrored.Outlined.Redo) { state.redo() }
                KitButton("Figure it out", Icons.Outlined.AutoFixHigh, enabled = !state.auto.running) { state.figureOut(state.doc?.base.orEmpty()) }
                KitButton("Repair", Icons.Outlined.Healing, enabled = !state.auto.running) { state.mend() }
                KitButton("Fetch again", Icons.Outlined.Refresh) { state.refetch() }
            }
        }
        if (state.doc == null) {
            if (converting) StartPanel(state) else ChoosePanel(state, newSource = { making = true }, convert = { converting = true })
            return
        }
        Row(Modifier.fillMaxWidth().sideScroll().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            (Method.main + listOf(Method.Videos, Method.Genres, Method.Sorts)).filter { it == state.method || !(it == Method.Pages && Method.Videos in state.doc?.needed().orEmpty()) }.forEach { m ->
                val mark = when (stepWorks(state.outcomes[m], m)) {
                    null -> ""
                    false -> "  ✕"
                    true -> "  ✓"
                }
                Choice(m.title + mark, !site && state.method == m) {
                    site = false
                    state.method = m
                    if (state.outcomes[m] == null) state.schedule(0)
                }
            }
            Choice("Site and feeds", site) { site = true }
        }
        if (state.auto.running || state.auto.notes.isNotEmpty()) {
            AutoResult(state)
            return
        }
        if (site) {
            SitePanel(state)
            return
        }
        Sides(
            "Blocks", "Page and parts", state.side, { state.side = it },
            Modifier.weight(1f).padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
            firstWeight = 1.15f,
            secondWeight = if (state.tab == PanelTab.Page) 1.45f else 1f,
            gap = 12.dp,
            firstSide = { Chain(app, state, it) { state.side = 1 } },
        ) { PagePanel(state, it) }
    }
}

// The walk or the repair in place of the blocks, until its result is taken or left.
@Composable
private fun AutoResult(state: BlocksState) {
    val auto = state.auto
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            WalkNotes(auto)
            auto.failed?.let { Body(it, color = Ink.Bad) }
            auto.repair?.let { report -> RepairCard(report, keep = { state.take(report.source) }, drop = { auto.clear() }) }
            auto.report?.let { report ->
                SiteReportCard(auto, report, state::take)
                if (report.parts.any { it.works }) Body("Taking it puts these blocks in the place of the ones here. Undo brings the old ones back.", color = Ink.Text3)
            }
            if (!auto.running && auto.repair == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    auto.report?.takeIf { r -> r.parts.any { it.works } }?.let { report -> KitButton("Use these blocks", primary = true) { state.take(report.source) } }
                    KitButton("Keep my blocks") { auto.clear() }
                }
            }
        }
    }
}

@Composable
private fun Chain(app: AppState, state: BlocksState, modifier: Modifier, openPage: () -> Unit) {
    val chain = state.chain()
    val kinds = BlockCode.kinds(chain)
    val out = state.outcomes[state.method]
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { Guide(state) }
        item { SampleRow(app, state) }
        item { AddBlock(false) { made -> state.edit(made + chain) } }
        itemsIndexed(chain, key = { _, b -> b.id }) { i, block ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BlockCard(
                    index = i,
                    block = block,
                    input = kinds.getOrNull(i - 1) ?: com.notakari.tsukuri.core.blocks.Kind.Nothing,
                    page = BlockCode.readsPage(chain, i),
                    method = state.method,
                    step = out?.steps?.get(i),
                    failed = out?.error?.takeIf { out.failedAt == i },
                    running = state.running == state.method,
                    focused = state.page()?.first == i,
                    target = state.target() == i,
                    canTarget = com.notakari.tsukuri.core.blocks.IntoBlock.canTake(block),
                    referer = state.doc?.base?.let { "$it/" },
                    steps = out?.steps.orEmpty(),
                    copy = { state.edit(chain.toMutableList().also { it.add(i + 1, block.fresh()) }) },
                    change = { new -> state.edit(if (new == null) chain.filterIndexed { at, _ -> at != i } else chain.toMutableList().also { it[i] = new }) },
                    move = { by ->
                        val to = (i + by).coerceIn(0, chain.lastIndex)
                        if (to != i) state.edit(chain.toMutableList().also { list -> list.add(to, list.removeAt(i)) })
                    },
                    onPage = { state.focus = i; openPage() },
                    onTarget = { state.activate(i) },
                )
                AddBlock(BlockCode.readsPage(chain, i + 1)) { made ->
                    state.edit(chain.toMutableList().also { it.addAll(i + 1, made) })
                    if (com.notakari.tsukuri.core.blocks.IntoBlock.canTake(made.firstOrNull())) state.activate(i + 1)
                }
            }
        }
        item { KeepBlocks(chain) }
        item { ResultCard(state) }
    }
}

@Composable
private fun SampleRow(app: AppState, state: BlocksState) {
    val m = state.method
    val sample = state.sample(m)
    val set = { s: Sample -> state.samples[m] = s; state.schedule(600) }
    Row(Modifier.fillMaxWidth().clip(Corner).background(Ink.Bg).padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!LocalNarrow.current) Label("try with")
        when (m) {
            Method.Search -> {
                Field(sample.query, { set(sample.copy(query = it)) }, Modifier.weight(1f), placeholder = "search words, empty to browse")
                PickMenu("genre", Got.options(state.outcomes[Method.Genres]), sample.genres.firstOrNull()?.id.orEmpty()) { set(sample.copy(genres = listOfNotNull(it))) }
                PickMenu("order", Got.options(state.outcomes[Method.Sorts]), sample.sort) { set(sample.copy(sort = it?.id.orEmpty())) }
                state.doc?.feeds?.forEach { f -> Choice(f.name, sample.feed.ifBlank { state.doc?.feeds?.firstOrNull()?.id.orEmpty() } == f.id) { set(sample.copy(feed = f.id)) } }
            }
            Method.Details, Method.Chapters -> Field(sample.id, { set(sample.copy(id = it)) }, Modifier.weight(1f), placeholder = "mangaId, the first search result when empty", mono = true)
            Method.Genres, Method.Sorts -> Body(if (m == Method.Genres) "The genres the site can filter by. Optional." else "The orders people can put the list in. Optional.", Modifier.weight(1f), color = Ink.Text2)
            Method.Pages, Method.Videos -> {
                Field(sample.id, { set(sample.copy(id = it)) }, Modifier.weight(1f), placeholder = "mangaId", mono = true)
                Field(sample.chapter, { set(sample.copy(chapter = it)) }, Modifier.weight(1f), placeholder = "chapter id, the first chapter when empty", mono = true)
            }
        }
        KitButton(if (state.running == m) "Running" else "Run", Icons.Outlined.PlayArrow, enabled = state.running == null) { app.scope.launch { state.run(m) } }
    }
}

// A menu to try the search with one genre or order. It is there once the source gives some.
@Composable
private fun PickMenu(name: String, all: List<Pick>, picked: String, pick: (Pick?) -> Unit) {
    if (all.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    Box {
        Choice((all.firstOrNull { it.id == picked }?.label ?: name) + " ▾", picked.isNotEmpty()) { open = true }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text("any $name", style = Ink.body) }, { pick(null); open = false })
            all.forEach { one -> DropdownMenuItem({ Text(one.label, style = Ink.body) }, { pick(one); open = false }) }
        }
    }
}

@Composable
private fun ResultCard(state: BlocksState) {
    val out = state.outcomes[state.method] ?: return
    Column(Modifier.fillMaxWidth().padding(top = 4.dp).clip(Corner).background(Ink.Raised).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("${state.method.js} gives back", Modifier.weight(1f))
            val fails = out.issues.count { it.severity.name == "Fail" }
            when {
                out.error != null -> Pill("failed", Tone.Bad)
                fails > 0 -> Pill("$fails problems", Tone.Bad)
                out.issues.isNotEmpty() -> Pill("${out.issues.size} notes", Tone.Warn)
                else -> Pill("the apps can read it", Tone.Ok)
            }
            Body("${out.millis} ms", color = Ink.Text3)
        }
        out.error?.let { Body(it, color = Ink.Bad) }
        out.issues.forEach { Body("${it.path.ifBlank { "result" }} ${it.message}", color = if (it.severity.name == "Fail") Ink.Bad else Ink.Warn) }
        out.result?.let { Body(com.notakari.tsukuri.ui.screens.describe(it), color = Ink.Text2) }
        Row(Modifier.padding(top = 2.dp)) { Body("The made index.js runs with no Tsukuri. See it under Code.", Modifier.widthIn(max = 420.dp), color = Ink.Text3) }
    }
}
