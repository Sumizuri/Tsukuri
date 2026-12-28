package com.notakari.tsukuri.ui.blocks

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdsClick
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.fleeksoft.ksoup.nodes.Element
import com.notakari.tsukuri.core.BrowserSystem
import com.notakari.tsukuri.core.Hands
import com.notakari.tsukuri.core.Platform
import com.notakari.tsukuri.core.blocks.BlockCode
import com.notakari.tsukuri.core.blocks.IntoBlock
import com.notakari.tsukuri.core.blocks.PagePick
import com.notakari.tsukuri.core.blocks.Suggest
import com.notakari.tsukuri.core.blocks.Suggestion
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Label
import com.notakari.tsukuri.ui.LocalNarrow
import com.notakari.tsukuri.ui.Mono
import com.notakari.tsukuri.ui.Panel
import com.notakari.tsukuri.ui.SitePane
import com.notakari.tsukuri.ui.editor.CodeStyle
import com.notakari.tsukuri.ui.sideScroll

enum class PanelTab(val title: String) { Page("Page"), Suggest("Suggestions"), Parts("Parts"), Find("Find text"), Code("Code") }

// The page a fetch block got: pick a part of it, by list, by text or in the real site, and get blocks for it.
@Composable
fun PagePanel(state: BlocksState, modifier: Modifier) {
    val view = state.page()
    val doc = remember(view?.second?.html) { state.document() }
    val choose = { e: Element -> state.pick(e) }
    val narrow = LocalNarrow.current
    val buttons: @Composable () -> Unit = {
        KitButton("Open in my browser", Icons.Outlined.OpenInBrowser, enabled = view != null) { state.live.start(PickMode.Browser) }
        if (BrowserSystem.hasWindow) KitButton("Site window", Icons.Outlined.AdsClick, enabled = view != null) { state.live.start(PickMode.Site) }
        if (state.live.open && state.live.mode != PickMode.Inside) KitButton("Stop", Icons.Outlined.Close) { state.live.close() }
    }
    Panel(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.weight(1f)) {
                Label(view?.let { "page of block ${BlockCode.spoken(it.first)}" } ?: "no page yet")
                Body(view?.second?.url ?: "Run a fetch block to pick parts of its page.", color = Ink.Text2, maxLines = 1)
            }
            if (!narrow) buttons()
        }
        if (state.ask() == null && state.tab != PanelTab.Page) Row(
            Modifier.fillMaxWidth().padding(top = 6.dp).clip(Corner).background(Ink.Accent.copy(alpha = 0.10f)).padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("➜", style = Ink.small.copy(color = Ink.Accent))
            Body(Hands.say(IntoBlock.about(state.chain(), state.target())), Modifier.weight(1f), color = Ink.Text1)
        }
        if (state.live.mode == PickMode.Browser) state.live.address?.let { address ->
            SelectionContainer { Body("Also open in your browser at $address", color = Ink.Text3) }
        }
        LaunchedEffect(state.tab, view?.second?.url) {
            if (state.tab == PanelTab.Page && view != null && !state.live.open) state.live.start(PickMode.Inside)
        }
        val ask = state.ask()
        LaunchedEffect(state.method, ask?.id, state.live.open) { state.live.pushAsk() }
        Row(Modifier.sideScroll().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (narrow && !Platform.phone) buttons()
            PanelTab.entries.forEach { t -> Choice(if (t == PanelTab.Suggest && state.suggestions.isNotEmpty()) "${t.title} ${state.suggestions.size}" else t.title, state.tab == t) { state.tab = t } }
        }
        when (state.tab) {
            PanelTab.Page -> if (view == null) {
                Body("Run a fetch block first. Its page shows here, and clicking a part of it puts it into the block marked clicks go here.", color = Ink.Text3)
            } else if (state.live.mode == PickMode.Site) {
                Body("Picking happens in the site window now. Press Stop to pick here again.", color = Ink.Text3)
            } else {
                AskBar(state, ask)
                SitePane(state.live.address, Modifier.fillMaxWidth().weight(1f).padding(top = 4.dp).clip(Corner))
            }
            PanelTab.Suggest -> Suggestions(state)
            PanelTab.Parts -> if (doc == null) Body("No page yet", color = Ink.Text3) else Parts(state, doc, choose)
            PanelTab.Find -> if (doc == null) Body("No page yet", color = Ink.Text3) else Finder(doc, state, choose)
            PanelTab.Code -> CodeView(state)
        }
    }
}

@Composable
private fun Suggestions(state: BlocksState) {
    val e = state.picked
    if (e == null) {
        Body(Hands.say("Click a part under Page, Parts or Find text. Tsukuri then offers blocks for it here and on the page."), color = Ink.Text3)
        return
    }
    val doc = state.document()
    Column(Modifier.fillMaxWidth().clip(Corner).background(Ink.Bg).padding(8.dp)) {
        Label("picked <${e.tagName()}>")
        Mono(doc?.let { PagePick.first(it, e) } ?: e.cssSelector(), color = Ink.Accent, maxLines = 2)
        Body(e.text().take(160).ifBlank { PagePick.take(e, "image") ?: "(no text)" }, color = Ink.Text2, maxLines = 3)
    }
    LazyColumn(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(state.suggestions) { s -> SuggestionCard(s) { state.apply(s) } }
        if (state.suggestions.isEmpty()) item { Body("Nothing fits this part for ${state.method.title}.", color = Ink.Text3) }
    }
}

@Composable
fun SuggestionCard(s: Suggestion, use: () -> Unit) {
    var done by remember(s) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clip(Corner).background(Ink.Raised).padding(8.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(s.title, style = Ink.body)
            Body(s.detail, color = Ink.Text3, maxLines = 2)
            s.sample.take(3).forEach { Mono(it, color = Ink.Text2, maxLines = 1) }
        }
        KitButton(if (done) "Done" else if (s.copy != null) "Copy" else "Use", if (done) Icons.Outlined.Check else if (s.copy != null) Icons.Outlined.ContentCopy else null, primary = !done && s.copy == null) {
            use()
            done = true
        }
    }
}

@Composable
private fun Parts(state: BlocksState, doc: com.fleeksoft.ksoup.nodes.Document, choose: (Element) -> Unit) {
    val parts = remember(doc) { PagePick.parts(doc) }
    val focus = state.page()?.first ?: -1
    val hints = remember(doc, state.chain()) { Suggest.hints(state.page()?.second?.html.orEmpty(), state.chain(), focus) }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items(hints) { s -> SuggestionCard(s) { state.apply(s) } }
        if (parts.isEmpty()) item { Body("Nothing on this page repeats or stands out. It may be built by scripts, try Use the browser.", color = Ink.Text3) }
        items(parts) { p ->
            Row(Modifier.fillMaxWidth().clip(Corner).clickable { choose(p.element) }.padding(horizontal = 6.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Mono(p.title, Modifier.weight(0.45f), color = Ink.Accent, maxLines = 1)
                Body(p.look, Modifier.weight(0.55f), color = Ink.Text2, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Finder(doc: com.fleeksoft.ksoup.nodes.Document, state: BlocksState, choose: (Element) -> Unit) {
    var text by remember { mutableStateOf("") }
    val found = remember(doc, text) { PagePick.find(doc, text, list = state.method != com.notakari.tsukuri.core.blocks.Method.Details) }
    Field(text, { text = it }, Modifier.fillMaxWidth(), placeholder = "type text you see on the site, like a title")
    LazyColumn(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        items(found) { e ->
            Column(Modifier.fillMaxWidth().clip(Corner).clickable { choose(e) }.padding(horizontal = 6.dp, vertical = 5.dp)) {
                Mono("<${e.tagName()}> ${PagePick.simple(e)}", color = Ink.Accent, maxLines = 1)
                Body(e.ownText().ifBlank { e.attr("alt").ifBlank { e.attr("title") } }.take(120), color = Ink.Text2, maxLines = 1)
            }
        }
        if (text.length >= 2 && found.isEmpty()) item { Body("No part of the fetched page has that text. If you see it on the site, the site's scripts make it.", color = Ink.Text3) }
    }
}

@Composable
private fun CodeView(state: BlocksState) {
    val code = remember(state.doc) { state.doc?.let(BlockCode::write).orEmpty() }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label("index.js as it will be saved, plain JavaScript any app can run", Modifier.weight(1f))
        KitButton("Copy", Icons.Outlined.ContentCopy) { com.notakari.tsukuri.ui.Files.copy(code) }
    }
    SelectionContainer {
        Text(code, Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 6.dp), style = CodeStyle.copy(color = Ink.Text2))
    }
}

// The one thing to click now, big, with Skip. After a click it says what was taken.
@Composable
private fun AskBar(state: BlocksState, ask: com.notakari.tsukuri.core.blocks.Ask?) {
    Column(Modifier.fillMaxWidth().padding(top = 4.dp).clip(Corner).background(if (ask != null) Ink.Accent.copy(alpha = 0.14f) else Ink.Raised).padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(Hands.say(ask?.prompt ?: "${state.method.title} has what it needs. Right-click any part to see every choice. ${IntoBlock.about(state.chain(), state.target())}"), Modifier.weight(1f), style = Ink.body.copy(color = Ink.Text1))
            if (ask != null) KitButton("Skip") { state.skipAsk() }
            KitButton("Show hidden parts") { state.live.reveal() }
        }
        state.said?.let { (text, ok) -> Body(Hands.say(text), color = if (ok) Ink.Ok else Ink.Bad, maxLines = 3) }
        if (state.method == com.notakari.tsukuri.core.blocks.Method.Search) {
            var pasted by remember { mutableStateOf("") }
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Field(pasted, { pasted = it }, Modifier.weight(1f), placeholder = if (Platform.phone) "address of search results, if search is wrong" else "Search not right? Click the site's search box, or paste a search results address here", mono = true)
                KitButton("Use", enabled = pasted.contains("://")) {
                    state.pasteResults(pasted)
                    pasted = ""
                }
            }
        }
    }
}
