package com.notakari.tsukuri.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.notakari.hashiri.repo.SettingField
import com.notakari.hashiri.runtime.LogLevel
import com.notakari.tsukuri.core.SourceSession
import com.notakari.tsukuri.core.SourceStore
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Label
import com.notakari.tsukuri.ui.Mono
import com.notakari.tsukuri.ui.Panel
import com.notakari.tsukuri.ui.ScreenBar
import com.notakari.tsukuri.ui.Sides
import com.notakari.tsukuri.ui.SourcePicker
import com.notakari.tsukuri.ui.Switch
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray

@Composable
fun ConsoleScreen(app: AppState) {
    val session by app.session.collectAsState()
    val current = session
    Column(Modifier.fillMaxSize()) {
        ScreenBar(Icons.Outlined.Terminal, "JS console", "inside the source, with App, cheerio and CryptoJS. source is the Source instance") {
            SourcePicker(app)
            KitButton("Clear") { app.transcript.clear() }
        }
        if (current == null) {
            Body("Open a source first.", Modifier.padding(12.dp), color = Ink.Text3)
            return@Column
        }
        var at by remember { mutableIntStateOf(0) }
        Sides("Console", "Settings", at, { at = it }, firstWeight = 1.3f, firstSide = { Transcript(app, current, it) }) { Settings(current, it) }
    }
}

@Composable
private fun Transcript(app: AppState, session: SourceSession, modifier: Modifier) {
    var line by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val logs by app.console.lines.collectAsState()
    val list = rememberLazyListState()
    LaunchedEffect(app.transcript.size) { if (app.transcript.isNotEmpty()) list.animateScrollToItem(app.transcript.lastIndex) }
    val run = {
        val code = line.trim()
        if (code.isNotEmpty() && !busy) {
            busy = true
            line = ""
            app.scope.launch {
                val before = app.console.lines.value.size
                val result = session.evaluate(code)
                val printed = app.console.lines.value.drop(before).filter { it.sourceId == session.source.entry.id }
                val shown = if (printed.isEmpty()) result else result.copy(text = (printed.map { "${it.level.name.lowercase()}: ${it.text}" } + result.text).joinToString("\n"))
                app.transcript += code to shown
                busy = false
            }
        }
    }
    Column(modifier.padding(10.dp)) {
        SelectionContainer(Modifier.weight(1f)) {
            LazyColumn(state = list) {
                items(app.transcript.size) { i ->
                    val (code, result) = app.transcript[i]
                    Column(Modifier.padding(bottom = 6.dp)) {
                        Mono("> $code", color = Ink.Text2)
                        Mono(result.text, color = if (result.ok) Ink.Ok else Ink.Bad)
                        if (!result.ok) result.stack?.takeIf { it.isNotBlank() }?.let { Mono(it, color = Ink.Text3) }
                    }
                }
                if (app.transcript.isEmpty()) {
                    item {
                        Column {
                            Body("Try one of these:", color = Ink.Text3)
                            listOf(
                                "(await source.getChapters('…')).length",
                                "cheerio.load('<p class=a>hi</p>')('.a').text()",
                                "CryptoJS.MD5('hello').toString()",
                                "App.getSourceSetting('language')",
                            ).forEach { sample -> Mono(sample, Modifier.clickable { line = sample }.padding(vertical = 2.dp), color = Ink.Accent) }
                        }
                    }
                }
            }
        }
        val latest = logs.lastOrNull { it.sourceId == session.source.entry.id && it.level == LogLevel.Error }
        latest?.let { Mono("last console error: ${it.text}", maxLines = 1, color = Ink.Bad) }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Field(line, { line = it }, Modifier.weight(1f), placeholder = "await source.getMangaDetails('…')", mono = true, onDone = run)
            KitButton(if (busy) "Running" else "Run", primary = true, enabled = !busy, onClick = run)
        }
    }
}

@Composable
private fun Settings(session: SourceSession, modifier: Modifier) {
    val id = session.source.entry.id
    val values by SourceStore.settingsOf(id).collectAsState()
    val state by SourceStore.stateOf(id).collectAsState()
    Column(modifier.verticalScroll(rememberScrollState()).padding(10.dp)) {
        Label("Source settings, from settingsSchema")
        val schema = session.source.entry.settingsSchema
        if (schema.isEmpty()) Body("This source has no settings.", color = Ink.Text3)
        schema.forEach { field -> SettingRow(id, field, values[field.key]) }
        Body("A setting nobody set reads as undefined, like in the apps.", Modifier.padding(top = 6.dp), color = Ink.Text3)
        Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Label("Saved by the source", Modifier.weight(1f))
            if (state.isNotEmpty()) Body("Clear", Modifier.clickable { SourceStore.clearState(id) }, color = Ink.Accent)
        }
        Panel(Modifier.fillMaxWidth()) {
            if (state.isEmpty()) Body("Nothing saved yet", color = Ink.Text3)
            state.forEach { (k, v) -> Mono("$k: ${v.take(160)}", maxLines = 2) }
        }
    }
}

@Composable
private fun SettingRow(id: String, field: SettingField, value: String?) {
    val key = field.key
    if (field.type == "section" || key == null) {
        Label(field.label, Modifier.padding(top = 10.dp))
        return
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Body(field.label.ifBlank { key }, Modifier.weight(1f))
            if (value != null) Body("unset", Modifier.clickable { SourceStore.setSetting(id, key, null) }, color = Ink.Text3)
        }
        when (field.type) {
            "select" -> FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                field.options.forEach { o -> Choice(o.label, value == o.value || (value == null && field.default == JsonPrimitive(o.value))) { SourceStore.setSetting(id, key, o.value) } }
            }
            "multiSelect" -> {
                val picked = value?.let { runCatching { (Json.parseToJsonElement(it) as JsonArray).map { e -> (e as JsonPrimitive).content } }.getOrNull() } ?: emptyList()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    field.options.forEach { o ->
                        Choice(o.label, o.value in picked) {
                            val next = if (o.value in picked) picked - o.value else picked + o.value
                            SourceStore.setSetting(id, key, buildJsonArray { next.forEach { add(JsonPrimitive(it)) } }.toString())
                        }
                    }
                }
            }
            "toggle" -> Switch(if (value == null) "not set" else "", value == "true") { SourceStore.setSetting(id, key, it.toString()) }
            else -> Field(value.orEmpty(), { SourceStore.setSetting(id, key, it.ifEmpty { null }) }, Modifier.fillMaxWidth(), placeholder = field.placeholder.orEmpty())
        }
    }
}
