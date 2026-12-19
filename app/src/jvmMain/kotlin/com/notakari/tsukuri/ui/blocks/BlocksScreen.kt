package com.notakari.tsukuri.ui.blocks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.notakari.tsukuri.core.blocks.BlockCode
import com.notakari.tsukuri.core.blocks.Method
import com.notakari.tsukuri.core.blocks.Sample
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Label
import com.notakari.tsukuri.ui.Pill
import com.notakari.tsukuri.ui.ScreenBar
import com.notakari.tsukuri.ui.Tone
import androidx.compose.ui.draw.clip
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
    if (source == null || making) {
        Column(Modifier.fillMaxSize()) {
            ScreenBar(Icons.Outlined.Widgets, "Blocks", "new source")
            NewSourcePanel(app, if (source != null) ({ making = false }) else null)
        }
        return
    }
    val state = remember(source.entry.id, source.file) { app.blocksFor(source) }
    var converting by remember(state) { mutableStateOf(false) }
    var site by remember { mutableStateOf(false) }
    var asking by remember(state) { mutableStateOf(false) }
    LaunchedEffect(asking) {
        if (asking) {
            delay(4000)
            asking = false
        }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenBar(Icons.Outlined.Widgets, "Blocks", source.entry.name) {
            state.message?.let { Body(it, color = Ink.Text2, maxLines = 1) }
            KitButton("New source", Icons.Outlined.AddCircleOutline) { making = true }
            if (state.doc != null) {
                if (state.handEdited) Pill("index.js was edited by hand", Tone.Warn)
                KitButton(if (asking) "Click again to clear all blocks" else "Start over", Icons.Outlined.DeleteSweep) {
                    if (asking) {
                        asking = false
                        site = false
                        state.startOver()
                    } else {
                        asking = true
                    }
                }
                KitButton("Fetch again", Icons.Outlined.Refresh) { state.refetch() }
                KitButton(if (state.dirty) "Save" else "Saved", Icons.Outlined.Save, primary = state.dirty, enabled = state.dirty || state.handEdited) { state.save() }
            }
        }
        if (state.doc == null) {
            if (converting) StartPanel(state) else ChoosePanel(state, newSource = { making = true }, convert = { converting = true })
            return
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            Method.entries.forEach { m ->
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
        if (site) {
            SitePanel(state)
            return
        }
        Row(Modifier.weight(1f).padding(start = 12.dp, end = 12.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Chain(app, state, Modifier.weight(1.15f))
            PagePanel(state, Modifier.weight(if (state.tab == PanelTab.Page) 1.45f else 1f))
        }
    }
}

@Composable
private fun Chain(app: AppState, state: BlocksState, modifier: Modifier) {
    val chain = state.chain()
    val kinds = BlockCode.kinds(chain)
    val out = state.outcomes[state.method]
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { Guide(state) }
        item { SampleRow(app, state) }
        item { AddBlock(false) { b -> state.edit(listOf(b) + chain) } }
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
                    change = { new -> state.edit(if (new == null) chain.filterIndexed { at, _ -> at != i } else chain.toMutableList().also { it[i] = new }) },
                    move = { by ->
                        val to = (i + by).coerceIn(0, chain.lastIndex)
                        if (to != i) state.edit(chain.toMutableList().also { list -> list.add(to, list.removeAt(i)) })
                    },
                    onPage = { state.focus = i },
                    onTarget = { state.activate(i) },
                )
                AddBlock(BlockCode.readsPage(chain, i + 1)) { b ->
                    state.edit(chain.toMutableList().also { it.add(i + 1, b) })
                    if (com.notakari.tsukuri.core.blocks.IntoBlock.canTake(b)) state.activate(i + 1)
                }
            }
        }
        item { ResultCard(state) }
    }
}

@Composable
private fun SampleRow(app: AppState, state: BlocksState) {
    val m = state.method
    val sample = state.sample(m)
    val set = { s: Sample -> state.samples[m] = s; state.schedule(600) }
    Row(Modifier.fillMaxWidth().clip(Corner).background(Ink.Bg).padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Label("try with")
        when (m) {
            Method.Search -> {
                Field(sample.query, { set(sample.copy(query = it)) }, Modifier.weight(1f), placeholder = "search words, empty to browse")
                state.doc?.feeds?.forEach { f -> Choice(f.name, sample.feed.ifBlank { state.doc?.feeds?.firstOrNull()?.id.orEmpty() } == f.id) { set(sample.copy(feed = f.id)) } }
            }
            Method.Details, Method.Chapters -> Field(sample.id, { set(sample.copy(id = it)) }, Modifier.weight(1f), placeholder = "mangaId, the first search result when empty", mono = true)
            Method.Pages -> {
                Field(sample.id, { set(sample.copy(id = it)) }, Modifier.weight(1f), placeholder = "mangaId", mono = true)
                Field(sample.chapter, { set(sample.copy(chapter = it)) }, Modifier.weight(1f), placeholder = "chapter id, the first chapter when empty", mono = true)
            }
        }
        KitButton(if (state.running == m) "Running" else "Run", Icons.Outlined.PlayArrow, enabled = state.running == null) { app.scope.launch { state.run(m) } }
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
        Row(Modifier.padding(top = 2.dp)) { Body("The made index.js runs with no Tsukuri. See it under Code.", Modifier.width(420.dp), color = Ink.Text3) }
    }
}
