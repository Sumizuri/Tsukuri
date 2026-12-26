package com.notakari.tsukuri.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.HLine
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Label
import com.notakari.tsukuri.ui.Mono
import com.notakari.tsukuri.ui.Panel
import com.notakari.tsukuri.ui.Pill
import com.notakari.tsukuri.ui.Tone
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private fun JsonElement?.str(key: String): String? = ((this as? JsonObject)?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonElement?.raw(key: String): String? = ((this as? JsonObject)?.get(key) as? JsonPrimitive)?.content
private fun JsonElement?.list(key: String): List<JsonElement> = ((this as? JsonObject)?.get(key) as? JsonArray).orEmpty()
private val day = DateTimeFormatter.ofPattern("yyyy-MM-dd")

@Composable
fun TitleGrid(value: JsonElement, hasNext: Boolean, onNext: () -> Unit, onPick: (String) -> Unit) {
    val titles = value.list("results")
    LazyVerticalGrid(GridCells.Adaptive(120.dp), Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(titles) { item ->
            Cover(item.str("image") ?: item.str("coverURL"), item.str("title") ?: "(no title)", referer = item.str("referer")) { item.str("mangaId")?.let(onPick) }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (hasNext) KitButton("Next page", Icons.AutoMirrored.Outlined.ArrowForward, onClick = onNext)
                Body(if (hasNext) "metadata says there is another page" else "metadata is empty, so this is the last page", color = Ink.Text3)
            }
        }
    }
}

@Composable
fun GenreList(value: JsonElement, onPick: (String) -> Unit) {
    val groups = (value as? JsonArray).orEmpty()
    Column(Modifier.verticalScroll(rememberScrollState())) {
        val flat = groups.filter { it.list("tags").isEmpty() }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            flat.forEach { tag -> tag.str("id")?.let { id -> Choice(tag.str("label") ?: id, false) { onPick(id) } } }
        }
        groups.filter { it.list("tags").isNotEmpty() }.forEach { group ->
            Label(group.str("label") ?: group.str("id") ?: "section", Modifier.padding(top = 10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                group.list("tags").forEach { tag -> tag.str("id")?.let { id -> Choice(tag.str("label") ?: id, false) { onPick(id) } } }
            }
        }
    }
}

@Composable
fun DetailsView(value: JsonElement, onChapters: () -> Unit, onVolumes: (String) -> Unit) {
    val info = (value as? JsonObject)?.get("mangaInfo")
    Row(Modifier.verticalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        SourceImage(info.str("image"), null, Modifier.width(170.dp).aspectRatio(2f / 3f).clip(Corner))
        Column(Modifier.weight(1f)) {
            Body(info.str("title") ?: "(no title in details)")
            Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                info.str("status")?.let { Pill(it, Tone.Off) }
                info.raw("rating")?.let { Pill("rating $it", Tone.Off) }
                info.raw("ageRating")?.let { Pill("age $it", Tone.Off) }
                info.str("medium")?.let { Pill(it, Tone.Off) }
            }
            info.str("author")?.let { Body(it, color = Ink.Text2) }
            FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                info.list("tags").forEach { t -> Pill((t as? JsonPrimitive)?.content ?: t.str("label") ?: t.toString(), Tone.Accent) }
            }
            SelectionContainer { Body(info.str("desc") ?: info.str("summary") ?: "(no description)", color = Ink.Text2) }
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KitButton("Chapters", Icons.AutoMirrored.Outlined.ArrowForward, primary = true, onClick = onChapters)
                info.str("volumesId")?.let { v -> KitButton("Volumes") { onVolumes(v) } }
            }
        }
    }
}

@Composable
fun ChapterList(value: JsonElement, onPick: (String) -> Unit) {
    val chapters = (value as? JsonArray).orEmpty()
    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(chapters) { i, c ->
            if (i > 0) HLine()
            Row(
                Modifier.fillMaxWidth().clickable { c.str("id")?.let(onPick) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Body(c.str("name") ?: c.str("title") ?: "(no name)", Modifier.weight(1f), maxLines = 1)
                c.str("group")?.let { Body(it, color = Ink.Text3, maxLines = 1) }
                c.raw("number")?.let { Mono("#$it", color = Ink.Text2) }
                ((c as? JsonObject)?.get("time") as? JsonPrimitive)?.doubleOrNull?.let { t ->
                    Mono(day.format(Instant.ofEpochMilli(t.toLong()).atZone(ZoneId.systemDefault())), color = Ink.Text3)
                }
            }
        }
    }
}

@Composable
fun PagesView(value: JsonElement, referer: String?, prose: Boolean) {
    if (prose) {
        return SelectionContainer {
            Column(Modifier.verticalScroll(rememberScrollState()).widthIn(max = 760.dp)) { Body(value.str("text") ?: "(no text)") }
        }
    }
    val pages = value.list("pages").mapNotNull { (it as? JsonPrimitive)?.content ?: it.str("url") }
    LazyColumn(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        itemsIndexed(pages) { i, url ->
            Column(Modifier.widthIn(max = 720.dp)) {
                Mono("${i + 1}  $url", color = Ink.Text3, maxLines = 1)
                SourceImage(url, referer, Modifier.fillMaxWidth(), crop = false)
            }
        }
    }
}

@Composable
fun VideosView(value: JsonElement) {
    val videos = (value as? JsonArray).orEmpty()
    SelectionContainer {
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(videos) { _, v ->
                Panel(Modifier.fillMaxWidth()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Pill(v.str("quality") ?: "no quality", Tone.Accent)
                        v.str("server")?.let { Pill(it, Tone.Off) }
                        if (v.str("hlsKey") != null) Pill("hlsKey", Tone.Off)
                    }
                    Mono(v.str("url") ?: "(no url, the app drops this entry)", Modifier.padding(top = 6.dp), color = if (v.str("url") == null) Ink.Bad else Ink.Text1)
                    ((v as? JsonObject)?.get("headers") as? JsonObject)?.forEach { (k, h) -> Mono("$k: ${(h as? JsonPrimitive)?.content}", color = Ink.Text2) }
                    v.list("subtitles").forEach { s -> Mono("subtitle ${s.str("language") ?: "?"} ${s.str("label") ?: ""}  ${s.str("url") ?: "(no url)"}", color = Ink.Text2, maxLines = 1) }
                    v.list("audio").forEach { s -> Mono("audio ${s.str("language") ?: "?"}  ${s.str("url") ?: "(no url)"}", color = Ink.Text2, maxLines = 1) }
                }
            }
        }
    }
}
