package com.notakari.tsukuri.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.notakari.hashiri.source.Answer
import com.notakari.hashiri.source.Chapter
import com.notakari.hashiri.source.Content
import com.notakari.hashiri.source.Page
import com.notakari.hashiri.source.Picture
import com.notakari.hashiri.source.Status
import com.notakari.hashiri.source.TagGroup
import com.notakari.hashiri.source.Title
import com.notakari.hashiri.source.TitlePage
import com.notakari.hashiri.source.Track
import com.notakari.hashiri.source.Video
import com.notakari.tsukuri.system.timeText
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

// A number the way people write it, so chapter 5 is not 5.0.
private fun short(number: Double): String = if (number % 1.0 == 0.0) number.toLong().toString() else number.toString()

private fun dated(time: Long): String = timeText(time, "yyyy-MM-dd")

@Composable
fun TitleGrid(page: TitlePage, onNext: () -> Unit, onPick: (String) -> Unit) {
    LazyVerticalGrid(GridCells.Adaptive(120.dp), Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(page.titles) { title -> Cover(title.cover, title.name) { onPick(title.id) } }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (page.next != null) KitButton("Next page", Icons.AutoMirrored.Outlined.ArrowForward, onClick = onNext)
                Body(if (page.next != null) "metadata says there is another page" else "metadata is empty, so this is the last page", color = Ink.Text3)
            }
        }
    }
}

@Composable
fun GenreList(groups: List<TagGroup>, onPick: (String) -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        groups.forEach { group ->
            if (group.name.isNotEmpty()) {
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Label(group.name)
                    if (group.single) Pill("pick one", Tone.Off)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                group.tags.forEach { tag -> Choice(tag.label, false) { onPick(tag.id) } }
            }
        }
    }
}

@Composable
fun DetailsView(title: Title, onChapters: () -> Unit, onVolumes: (String) -> Unit) {
    Row(Modifier.verticalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        SourceImage(title.cover, Modifier.width(170.dp).aspectRatio(2f / 3f).clip(Corner))
        Column(Modifier.weight(1f)) {
            Body(title.name)
            if (title.otherNames.isNotEmpty()) Body(title.otherNames.joinToString(", ") { it.name }, color = Ink.Text3, maxLines = 2)
            Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (title.status != Status.Unknown) Pill(title.status.name.lowercase(), Tone.Off)
                title.rating?.let { Pill("rating ${short(it)}", Tone.Off) }
                title.age?.let { Pill("age $it", Tone.Off) }
                title.medium?.let { Pill(it.key, Tone.Off) }
            }
            title.author?.let { Body(it, color = Ink.Text2) }
            FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                title.tags.forEach { Pill(it.label, Tone.Accent) }
            }
            SelectionContainer { Body(title.about ?: "(no description)", color = Ink.Text2) }
            if (title.cast.isNotEmpty()) Body("Cast: " + title.cast.joinToString(", ") { it.name }, Modifier.padding(top = 6.dp), color = Ink.Text3, maxLines = 3)
            if (title.related.isNotEmpty()) Body("Related: " + title.related.joinToString(", ") { it.name }, Modifier.padding(top = 6.dp), color = Ink.Text3, maxLines = 3)
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KitButton("Chapters", Icons.AutoMirrored.Outlined.ArrowForward, primary = true, onClick = onChapters)
                title.volumesId?.let { v -> KitButton("Volumes") { onVolumes(v) } }
            }
        }
    }
}

@Composable
fun ChapterList(chapters: List<Chapter>, onPick: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(chapters) { i, chapter ->
            if (i > 0) HLine()
            Row(
                Modifier.fillMaxWidth().clickable { onPick(chapter.id) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Body(chapter.name.ifEmpty { "(no name)" }, Modifier.weight(1f), maxLines = 1)
                if (chapter.locked) Pill(chapter.opensAt?.let { "opens ${dated(it)}" } ?: "locked", Tone.Warn)
                (chapter.seasonName ?: chapter.season)?.let { Body(it, color = Ink.Text3, maxLines = 1) }
                chapter.group?.let { Body(it, color = Ink.Text3, maxLines = 1) }
                chapter.language?.let { Mono(it, color = Ink.Text3) }
                chapter.number?.let { Mono("#${short(it)}", color = Ink.Text2) }
                chapter.time?.let { Mono(dated(it), color = Ink.Text3) }
            }
        }
    }
}

// What a chapter holds. A page the source hands out alone is asked for when it comes on screen, as an app does.
@Composable
fun ContentView(content: Content, ask: suspend (Page) -> Answer<Picture>?) {
    when (content) {
        is Content.Prose -> SelectionContainer {
            Column(Modifier.verticalScroll(rememberScrollState()).widthIn(max = 760.dp)) { content.parts.forEach { Body(it) } }
        }
        is Content.Book -> Panel(Modifier.fillMaxWidth()) {
            Pill("one book file", Tone.Accent)
            SelectionContainer { Mono(content.url, Modifier.padding(top = 6.dp)) }
        }
        is Content.Pages -> LazyColumn(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (content.pages.isEmpty()) item { Body("(no pages and no text)", color = Ink.Bad) }
            itemsIndexed(content.pages) { i, page ->
                Column(Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                    val got by produceState(page.picture?.let { Answer.Ok(it) as Answer<Picture> }, page) { if (value == null) value = ask(page) }
                    val picture = (got as? Answer.Ok)?.value
                    val line = picture?.url?.let { if (it.startsWith("data:")) "from getPageData, ${it.substringAfter(':').substringBefore(';')}" else it.take(300) } ?: (got as? Answer.Problem)?.message ?: "asking getPageData"
                    Mono("${i + 1}  $line", color = if (got is Answer.Problem) Ink.Bad else Ink.Text3, maxLines = 1)
                    if (page.descramble != null) Body("The pieces of this page are mixed up. An app puts them back in order.", color = Ink.Text3)
                    if (picture != null) SourceImage(picture, Modifier.fillMaxWidth(), crop = false)
                }
            }
        }
    }
}

@Composable
fun VideosView(videos: List<Video>) {
    SelectionContainer {
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (videos.isEmpty()) item { Body("(no videos)", color = Ink.Bad) }
            itemsIndexed(videos) { _, video ->
                Panel(Modifier.fillMaxWidth()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Pill(video.quality ?: "no quality", Tone.Accent)
                        video.server?.let { Pill(it, Tone.Off) }
                        if (video.isPlayerPage) Pill("player page", Tone.Off)
                        if (video.hlsKey != null) Pill("hlsKey", Tone.Off)
                        if (video.intro != null) Pill("intro", Tone.Off)
                        if (video.outro != null) Pill("outro", Tone.Off)
                    }
                    Mono(video.url, Modifier.padding(top = 6.dp))
                    video.headers.forEach { (name, value) -> Mono("$name: $value", color = Ink.Text2) }
                    video.subtitles.forEach { TrackLine("subtitle", it) }
                    video.audio.forEach { TrackLine("audio", it) }
                }
            }
        }
    }
}

@Composable
private fun TrackLine(kind: String, track: Track) = Mono("$kind ${track.language ?: "?"} ${track.label}  ${track.url}", color = Ink.Text2, maxLines = 1)
