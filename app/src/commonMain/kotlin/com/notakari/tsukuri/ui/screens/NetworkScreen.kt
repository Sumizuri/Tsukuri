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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.notakari.hashiri.check.BotCheck
import com.notakari.hashiri.net.Exchange
import com.notakari.hashiri.net.ExchangeKind
import com.notakari.hashiri.nowMillis
import com.notakari.tsukuri.core.Engine
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Files
import com.notakari.tsukuri.ui.HLine
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Label
import com.notakari.tsukuri.ui.Mono
import com.notakari.tsukuri.ui.Pill
import com.notakari.tsukuri.ui.Screen
import com.notakari.tsukuri.ui.ScreenBar
import com.notakari.tsukuri.ui.Sides
import com.notakari.tsukuri.ui.Tone
import com.notakari.tsukuri.ui.sideScroll
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

private val prettyJson = Json { prettyPrint = true }

@Composable
fun NetworkScreen(app: AppState) {
    val all by app.network.exchanges.collectAsState()
    val session by app.session.collectAsState()
    var find by remember { mutableStateOf("") }
    var onlyThis by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Long?>(null) }
    var at by remember { mutableIntStateOf(0) }
    val shown = all.asReversed().filter { e ->
        (!onlyThis || e.sourceId == session?.source?.entry?.id) &&
            (find.isBlank() || find.lowercase() in "${e.request.method} ${e.request.url} ${e.status ?: ""} ${e.note.orEmpty()}".lowercase())
    }
    Column(Modifier.fillMaxSize()) {
        ScreenBar(Icons.Outlined.Hub, "Network", "${all.size} requests from the Playground and console") {
            Field(find, { find = it }, Modifier.width(240.dp), placeholder = "Filter by address, status or note")
            Choice("This source only", onlyThis) { onlyThis = !onlyThis }
            KitButton("Clear", Icons.Outlined.DeleteSweep) { app.network.clear(); picked = null }
        }
        val list = rememberLazyListState()
        Sides("Requests", "Details", at, { at = it }, firstWeight = 1.1f, firstSide = { side ->
            LazyColumn(side, state = list) {
                items(shown, key = { it.id }) { e ->
                    Row(
                        Modifier.fillMaxWidth().background(if (picked == e.id) Ink.Raised else Ink.Surface).clickable { picked = e.id; at = 1 }.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatusOf(e)
                        Mono("${e.request.method} ${e.request.url.substringAfter("://")}", Modifier.weight(1f), maxLines = 1)
                        Mono(e.note?.take(28) ?: "${e.millis} ms", color = Ink.Text2, maxLines = 1)
                    }
                    HLine()
                }
                if (shown.isEmpty()) {
                    item {
                        com.notakari.tsukuri.ui.EmptyState(
                            androidx.compose.material.icons.Icons.Outlined.Hub,
                            if (all.isEmpty()) "No requests yet" else "No request matches",
                            if (all.isEmpty()) "Every request a source makes from the Playground or the console shows here, with headers, body and time." else "Try other words in the filter, or turn off This source only.",
                            Modifier.padding(top = 80.dp),
                        ) { if (all.isEmpty()) KitButton("Open the Playground") { app.screen = com.notakari.tsukuri.ui.Screen.Playground } }
                    }
                }
            }
        }) { side ->
            val exchange = all.firstOrNull { it.id == picked }
            Box(side.padding(10.dp)) {
                if (exchange == null) {
                    if (all.isNotEmpty()) Body("Pick a request to see its headers and body.", color = Ink.Text3)
                } else {
                    Detail(app, exchange)
                }
            }
        }
    }
}

@Composable
private fun StatusOf(e: Exchange) {
    val status = e.status
    when {
        e.kind == ExchangeKind.Blocked -> Pill("blocked", Tone.Bad)
        e.kind == ExchangeKind.Failed -> Pill("failed", Tone.Bad)
        e.kind == ExchangeKind.Cache -> Pill("cache", Tone.Ok)
        e.kind == ExchangeKind.Browser -> Pill("browser ${status ?: "?"}", if ((status ?: 0) in 200..399) Tone.Ok else Tone.Bad)
        BotCheck.kindOf(e) != null -> Pill("bot check", Tone.Bad)
        status == 429 -> Pill("429", Tone.Warn)
        status != null && status >= 400 -> Pill("$status", Tone.Bad)
        status != null && status >= 300 -> Pill("$status", Tone.Accent)
        else -> Pill("${status ?: "?"}", Tone.Ok)
    }
}

@Composable
private fun Detail(app: AppState, e: Exchange) {
    var replay by remember(e.id) { mutableStateOf<String?>(null) }
    val body = remember(e.id) { e.responseBody?.let { text -> runCatching { prettyJson.encodeToString(JsonElement.serializer(), Json.parseToJsonElement(text)) }.getOrDefault(text) }.orEmpty() }
    val lines = remember(body) { body.lines() }
    Column {
        Row(Modifier.sideScroll(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            KitButton("Copy as curl", Icons.Outlined.ContentCopy) { Files.copy(curl(e)) }
            KitButton("Copy body", Icons.Outlined.ContentCopy) { Files.copy(e.responseBody.orEmpty()) }
            KitButton("Replay", Icons.Outlined.Replay) {
                app.scope.launch {
                    replay = "sending"
                    replay = runCatching {
                        Engine.transport().use { t ->
                            val started = nowMillis()
                            val raw = t.send(e.request)
                            "HTTP ${raw.status}, ${raw.body.size} bytes, ${nowMillis() - started} ms"
                        }
                    }.getOrElse { "failed: ${it.message}" }
                }
            }
            KitButton("Selector tester", Icons.Outlined.TravelExplore) {
                app.selectorUrl = e.request.url
                app.selectorHtml = e.responseBody
                app.screen = Screen.Selector
            }
        }
        replay?.let { Body("Replay: $it", Modifier.padding(top = 6.dp), color = Ink.Accent) }
        SelectionContainer {
            LazyColumn(Modifier.padding(top = 8.dp)) {
                item {
                    Label("Request")
                    Mono("${e.request.method} ${e.request.url}")
                    e.request.headers.forEach { (k, v) -> Mono("$k: $v", color = Ink.Text2) }
                    e.request.body?.let { Mono(it, color = Ink.Text2) }
                    e.note?.let { Body(it, Modifier.padding(top = 6.dp), color = Ink.Warn) }
                    BotCheck.kindOf(e)?.let { Body("This answer is a $it page, not the real page.", Modifier.padding(top = 6.dp), color = Ink.Bad) }
                    e.redirectedTo?.let { Mono("redirect to $it", Modifier.padding(top = 6.dp), color = Ink.Accent) }
                    Label("Response headers, ${e.responseBytes} bytes, ${e.millis} ms, try ${e.attempt}", Modifier.padding(top = 10.dp))
                    e.responseHeaders.forEach { (k, v) -> Mono("$k: $v", color = Ink.Text2) }
                    Label("Body", Modifier.padding(top = 10.dp))
                }
                items(lines.size.coerceAtMost(4000)) { i -> Mono(lines[i], maxLines = 1) }
            }
        }
    }
}

private fun curl(e: Exchange): String = buildString {
    append("curl -X ${e.request.method} '${e.request.url}'")
    e.request.headers.forEach { (k, v) -> append(" -H '${k}: ${v.replace("'", "'\\''")}'") }
    e.request.body?.let { append(" --data-raw '${it.replace("'", "'\\''")}'") }
}
