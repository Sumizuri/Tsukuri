package com.notakari.tsukuri.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import com.notakari.hashiri.repo.LocalSource
import com.notakari.tsukuri.core.SourceFilter

// The id of a source. An extension has long numbers there, so its name and language say more.
private fun shortName(s: LocalSource): String = if (s.isJar) listOfNotNull(s.entry.name, s.entry.language).joinToString(" ") else s.entry.id

// The button in a screen bar that shows the picked source and opens a searchable list of all of them.
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourcePicker(app: AppState) {
    val opened by app.opened.collectAsState()
    val session by app.session.collectAsState()
    var open by remember { mutableStateOf(false) }
    val sources = opened?.sources.orEmpty()
    Box {
        Row(
            Modifier.clip(Corner).border(1.dp, Ink.Line2, Corner).clickable(enabled = sources.size > 1) { open = true }.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Mono(session?.source?.let(::shortName) ?: "no source", maxLines = 1)
            if (sources.size > 1) Icon(Icons.Outlined.ExpandMore, null, Modifier.size(15.dp), tint = Ink.Text2)
        }
        if (open) {
            var filter by remember { mutableStateOf("") }
            var place by remember { mutableStateOf<String?>(null) }
            val focus = remember { FocusRequester() }
            Popup(offset = IntOffset(0, 34), onDismissRequest = { open = false }, properties = PopupProperties(focusable = true)) {
                Column(Modifier.width(360.dp).height(440.dp).clip(Corner).background(Ink.Raised).border(1.dp, Ink.Line2, Corner).padding(8.dp)) {
                    Field(filter, { filter = it }, Modifier.fillMaxWidth().focusRequester(focus), placeholder = "Find a source by name, id, medium or language")
                    LaunchedEffect(Unit) { focus.requestFocus() }
                    val places = sources.map { SourceFilter.categoryOf(it) }.distinct().sorted()
                    if (places.size > 1) {
                        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            Choice("All", place == null) { place = null }
                            places.forEach { p -> Choice(p, place == p) { place = if (place == p) null else p } }
                        }
                    }
                    val words = filter.lowercase().split(' ').filter { it.isNotBlank() }
                    val shown = sources.filter { s ->
                        val hay = "${s.entry.id} ${s.entry.name} ${s.entry.medium} ${s.entry.language.orEmpty()}".lowercase()
                        words.all { it in hay } && (place == null || SourceFilter.categoryOf(s) == place)
                    }
                    LazyColumn(Modifier.padding(top = 6.dp)) {
                        items(shown, key = { it.entry.id }) { s ->
                            Row(
                                Modifier.fillMaxWidth().clip(Corner).clickable { app.select(s); open = false }.padding(horizontal = 6.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Body(s.entry.name, maxLines = 1)
                                    Mono(shortName(s), color = Ink.Text3, maxLines = 1)
                                }
                                if (s.file == null) Pill("no file", Tone.Bad)
                                Pill(SourceFilter.placeOf(s), Tone.Off)
                            }
                        }
                    }
                }
            }
        }
    }
}
