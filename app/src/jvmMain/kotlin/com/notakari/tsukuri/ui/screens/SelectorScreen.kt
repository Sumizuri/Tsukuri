package com.notakari.tsukuri.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.TravelExplore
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
import com.notakari.hashiri.net.HostRules
import com.notakari.hashiri.net.HttpRequest
import com.notakari.hashiri.net.SourceHttp
import com.notakari.tsukuri.cli.SelectResult
import com.notakari.tsukuri.cli.Tools
import com.notakari.tsukuri.core.Engine
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Files
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Label
import com.notakari.tsukuri.ui.Mono
import com.notakari.tsukuri.ui.Panel
import com.notakari.tsukuri.ui.Pill
import com.notakari.tsukuri.ui.ScreenBar
import com.notakari.tsukuri.ui.Tone
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SelectorScreen(app: AppState) {
    val session by app.session.collectAsState()
    var url by remember { mutableStateOf(app.selectorUrl) }
    var selector by remember { mutableStateOf(app.selectorQuery) }
    var attr by remember { mutableStateOf("href") }
    var useHosts by remember { mutableStateOf(false) }
    var html by remember { mutableStateOf(app.selectorHtml) }
    var status by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<SelectResult?>(null) }
    LaunchedEffect(app.selectorUrl, app.selectorHtml) {
        if (app.selectorUrl.isNotEmpty()) url = app.selectorUrl
        if (app.selectorHtml != null) html = app.selectorHtml
    }
    LaunchedEffect(html, selector, attr) {
        val page = html ?: return@LaunchedEffect
        if (selector.isBlank()) return@LaunchedEffect
        delay(250)
        result = Tools.selectOn(url, selector, attr.ifBlank { null }, null, page)
    }
    Column(Modifier.fillMaxSize()) {
        ScreenBar(Icons.Outlined.TravelExplore, "Selector tester", "fetched the way the source would, matched with the same cheerio")
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(url, { url = it }, Modifier.weight(1f), placeholder = "https://site.com/page", mono = true)
                session?.source?.entry?.hosts?.let { Choice("Use ${session?.source?.entry?.id} hosts", useHosts) { useHosts = !useHosts } }
                KitButton("Fetch", Icons.Outlined.Download, primary = true, enabled = url.startsWith("http")) {
                    app.scope.launch {
                        status = "fetching"
                        val hosts = if (useHosts) session?.source?.entry?.hosts else null
                        val transport = Engine.transport()
                        status = try {
                            val page = SourceHttp("selector", transport, HostRules(hosts), listener = app.network).send(HttpRequest(url))
                            html = page.data
                            "HTTP ${page.status}, ${page.data.length} characters"
                        } catch (error: Exception) {
                            "failed: ${error.message}"
                        } finally {
                            transport.close()
                        }
                    }
                }
            }
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(selector, { selector = it }, Modifier.weight(1f), placeholder = "div.chapter-list a", mono = true)
                Field(attr, { attr = it }, Modifier.width(140.dp), placeholder = "attribute", mono = true)
                result?.let { r -> if (r.error != null) Pill("error", Tone.Bad) else Pill("${r.count} matches", if (r.count > 0) Tone.Ok else Tone.Warn) }
                status?.let { Body(it, color = Ink.Text2) }
            }
            result?.error?.let { Body(it, color = Ink.Bad) }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PageHtml(html, result, Modifier.weight(1f))
                Matches(selector, attr, result, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PageHtml(html: String?, result: SelectResult?, modifier: Modifier) {
    val lines = remember(html) { html?.lines().orEmpty() }
    val marks = remember(result) { result?.matches?.take(80)?.map { it.html.lineSequence().first().take(60) }?.filter { it.length > 6 }.orEmpty() }
    val scroll = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(marks) {
        val first = lines.indexOfFirst { line -> marks.any { it in line } }
        if (first >= 0) scroll.scrollToItem((first - 3).coerceAtLeast(0))
    }
    Panel(modifier.fillMaxSize()) {
        Label("page html, ${lines.size} lines")
        if (html == null) {
            com.notakari.tsukuri.ui.EmptyState(
                androidx.compose.material.icons.Icons.Outlined.TravelExplore,
                "No page yet",
                "Paste an address above and press Fetch, or send a page here from the Network screen. Matches light up as you type a selector.",
            )
        }
        SelectionContainer {
            LazyColumn(state = scroll) {
                items(lines.size.coerceAtMost(20000)) { i ->
                    val line = lines[i]
                    val hit = marks.any { it in line }
                    Mono(line, Modifier.fillMaxWidth().background(if (hit) Ink.Mark else Ink.Surface), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun Matches(selector: String, attr: String, result: SelectResult?, modifier: Modifier) {
    Panel(modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("matches, with .attr('${attr.ifBlank { "-" }}') and .text()", Modifier.weight(1f))
            KitButton("Copy as code", Icons.Outlined.ContentCopy) { Files.copy(code(selector, attr)) }
        }
        SelectionContainer {
            LazyColumn {
                val matches = result?.matches.orEmpty()
                items(matches.size) { i ->
                    val m = matches[i]
                    Column(Modifier.padding(vertical = 3.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Mono("${m.i + 1}", Modifier.width(36.dp), color = Ink.Text3)
                            m.attr?.let { Mono(it, Modifier.weight(1f), color = Ink.Accent, maxLines = 1) }
                        }
                        Mono(m.text.ifEmpty { "(no text)" }, Modifier.padding(start = 44.dp), maxLines = 2)
                    }
                }
                if ((result?.count ?: 0) > matches.size) item { Body("Showing the first ${matches.size} of ${result?.count}", color = Ink.Text3) }
            }
        }
    }
}

private fun code(selector: String, attr: String): String {
    val sel = selector.replace("'", "\\'")
    val read = if (attr.isBlank()) "" else ", ${attr.replace(Regex("[^A-Za-z0-9_]"), "_")}: \$(el).attr('${attr.replace("'", "\\'")}')"
    return "\$('$sel').map((_, el) => ({ text: \$(el).text().trim()$read })).get()"
}
