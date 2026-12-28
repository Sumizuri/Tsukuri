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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.notakari.hashiri.files.*
import com.notakari.hashiri.net.HostRules
import com.notakari.hashiri.net.HttpRequest
import com.notakari.hashiri.net.SourceHttp
import com.notakari.tsukuri.core.Engine
import com.notakari.tsukuri.core.blocks.Feed
import com.notakari.tsukuri.core.blocks.Templates
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Label
import com.notakari.tsukuri.ui.Panel
import kotlinx.coroutines.launch

private fun siteOf(state: BlocksState): String {
    val e = state.source.entry
    e.website?.takeIf { it.startsWith("http") }?.let { return it.trimEnd('/') }
    return e.hosts?.firstOrNull { !it.startsWith("*") }?.let { "https://$it" }.orEmpty()
}

// Shown when the source has no blocks yet: the site, a template, and a way to tell which template fits.
@Composable
fun StartPanel(state: BlocksState) {
    val scope = rememberCoroutineScope()
    var base by remember { mutableStateOf(siteOf(state)) }
    var picked by remember { mutableStateOf("plain") }
    var chosen by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.Widgets, null, Modifier.size(22.dp), tint = Ink.Accent)
                Text("Make ${state.source.entry.name} with blocks", style = Ink.body.copy(fontWeight = FontWeight.Medium))
            }
            Body(com.notakari.tsukuri.core.Hands.say("Each method becomes a chain of blocks: fetch a page, make a list, read fields. Every block shows what it gives right away. Click parts of the site to get blocks for them. Saving writes a plain index.js that runs in every app, so nothing of Tsukuri is needed later."), color = Ink.Text2)
            if (state.index.isFile) Body("This source has an index.js. Saving blocks replaces it, and Tsukuri keeps the old one in its backups folder.", color = Ink.Warn)
            Label("site")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(base, { base = it }, Modifier.weight(1f), placeholder = "https://site.com", mono = true)
                KitButton("Tell me the template", Icons.Outlined.TravelExplore, enabled = base.startsWith("http")) {
                    scope.launch {
                        note = "Looking at $base"
                        val transport = Engine.transport()
                        note = try {
                            val html = SourceHttp("blocks", transport, HostRules(null)).send(HttpRequest(base)).data
                            picked = Templates.detect(html)
                            chosen = true
                            "Looks like ${Templates.all.first { it.id == picked }.title}"
                        } catch (error: Exception) {
                            "Could not load the site: ${error.message}"
                        } finally {
                            transport.close()
                        }
                    }
                }
            }
            note?.let { Body(it, color = Ink.Text2) }
            KitButton(if (busy) "Looking at the site…" else "Make it", Icons.Outlined.Widgets, primary = true, enabled = !busy && base.startsWith("http")) {
                scope.launch {
                    busy = true
                    val (blocks, _) = com.notakari.tsukuri.core.blocks.NewFromSite.blocks(base.trimEnd('/'), picked.takeIf { chosen })
                    busy = false
                    state.start(blocks)
                }
            }
            Label("or pick the template yourself, then press Make it")
            Templates.all.forEach { t ->
                Column(
                    Modifier.fillMaxWidth().clip(Corner).border(1.dp, if (chosen && picked == t.id) Ink.Accent else Ink.Line, Corner)
                        .background(if (chosen && picked == t.id) Ink.Raised else Ink.Surface).clickable { picked = t.id; chosen = true }.padding(10.dp),
                ) {
                    Text(t.title, style = Ink.body)
                    Body(t.about, color = Ink.Text3)
                }
            }
        }
    }
}

// The site address, how fast to ask it, and the feeds of the browse page.
@Composable
fun SitePanel(state: BlocksState) {
    val doc = state.doc ?: return
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Panel(Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
            Label("site, written as {base} in addresses")
            Field(doc.base, { v -> state.editSource { it.copy(base = v.trimEnd('/')) } }, Modifier.fillMaxWidth(), mono = true)
            Label("requests a second", Modifier.padding(top = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                listOf(1, 2, 4, 6, 10).forEach { n -> Choice("$n", doc.rate == n) { state.editSource { it.copy(rate = n) } } }
            }
        }
        Panel(Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
            Label("feeds on the browse page. The path goes where {feed} is written")
            doc.feeds.forEachIndexed { i, f ->
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val put = { new: Feed -> state.editSource { s -> s.copy(feeds = s.feeds.toMutableList().also { it[i] = new }) } }
                    Field(f.id, { put(f.copy(id = it)) }, Modifier.width(120.dp), placeholder = "id", mono = true)
                    Field(f.name, { put(f.copy(name = it)) }, Modifier.width(160.dp), placeholder = "name")
                    Field(f.path, { put(f.copy(path = it)) }, Modifier.weight(1f), placeholder = "path, the id when empty", mono = true)
                    Icon(Icons.Outlined.Close, "Remove", Modifier.size(16.dp).clickable { state.editSource { s -> s.copy(feeds = s.feeds.filterIndexed { at, _ -> at != i }) } }, tint = Ink.Text3)
                }
            }
            Row(Modifier.padding(top = 6.dp)) {
                KitButton("Add a feed") { state.editSource { it.copy(feeds = it.feeds + Feed("feed${it.feeds.size + 1}", "New feed")) } }
            }
        }
        Panel(Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
            Label("start over from a template, keeping the site")
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Templates.all.forEach { t -> KitButton(t.title) { state.start(t.make(doc.base).copy(codeHash = doc.codeHash)) } }
            }
            Body("This replaces every block. Nothing is written until you save.", Modifier.padding(top = 4.dp), color = Ink.Text3)
        }
    }
}
