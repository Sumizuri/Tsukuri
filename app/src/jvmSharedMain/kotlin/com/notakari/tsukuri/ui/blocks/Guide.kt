package com.notakari.tsukuri.ui.blocks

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.notakari.tsukuri.core.Hands
import com.notakari.tsukuri.core.blocks.Fetch
import com.notakari.tsukuri.core.blocks.Filters
import com.notakari.tsukuri.core.blocks.Got
import com.notakari.tsukuri.core.blocks.Streams
import com.notakari.tsukuri.core.blocks.Method
import com.notakari.tsukuri.core.blocks.RunOutcome
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.LocalNarrow
import kotlinx.serialization.json.JsonObject

// What to do next, worked out from the last run: one plain sentence and the one button that does it.
private class Next(val text: String, val button: String? = null, val act: (() -> Unit)? = null)

private enum class Mark { Todo, Ok, Bad }

private fun mark(out: RunOutcome?, method: Method): Mark = when {
    out == null -> Mark.Todo
    out.error != null || out.issues.any { it.severity.name == "Fail" } -> Mark.Bad
    method == Method.Search && results(out).none { has(it, "title") } -> Mark.Bad
    method == Method.Details && !has(info(out), "title") -> Mark.Bad
    method == Method.Chapters && results(out).isEmpty() -> Mark.Bad
    method == Method.Pages && pages(out) == 0 -> Mark.Bad
    method.optional && results(out).isEmpty() -> Mark.Bad
    else -> Mark.Ok
}

// True when a step gives real data, false when it does not, null before it ran.
fun stepWorks(out: RunOutcome?, method: Method): Boolean? = when (mark(out, method)) {
    Mark.Todo -> null
    Mark.Ok -> true
    Mark.Bad -> false
}

private fun results(out: RunOutcome) = Got.results(out)

private fun info(out: RunOutcome) = Got.info(out)

private fun pages(out: RunOutcome) = Got.pages(out)

private fun has(o: JsonObject?, key: String) = Got.has(o, key)

// The four steps along the top, and under them the next thing to do.
@Composable
fun Guide(state: BlocksState) {
    val next = next(state)
    Column(Modifier.fillMaxWidth().clip(Corner).border(1.dp, Ink.Accent.copy(alpha = 0.35f), Corner).background(Ink.Raised).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val needed = state.doc?.needed() ?: Method.main
            needed.forEachIndexed { i, m ->
                val mk = mark(state.outcomes[m], m)
                Row(Modifier.clip(Corner).clickable { state.method = m; if (state.outcomes[m] == null) state.schedule(0) }.padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(20.dp).clip(CircleShape).background(
                            when (mk) {
                                Mark.Ok -> Ink.Ok
                                Mark.Bad -> Ink.Bad
                                Mark.Todo -> if (state.method == m) Ink.Accent else Ink.Neutral
                            },
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (mk == Mark.Ok) "✓" else "${i + 1}", style = Ink.label.copy(color = if (mk == Mark.Todo && state.method != m) Ink.Text2 else Ink.Bg, fontSize = 11.sp, fontWeight = FontWeight.Bold))
                    }
                    Text(m.title.substringBefore(" and"), Modifier.padding(start = 6.dp), style = Ink.small.copy(color = if (state.method == m) Ink.Text1 else Ink.Text2, fontWeight = if (state.method == m) FontWeight.Medium else FontWeight.Normal))
                }
                Box(Modifier.width(if (LocalNarrow.current) 8.dp else 18.dp).height(1.dp).background(if (i < 3) Ink.Line2 else Color.Transparent))
            }
            val allOk = needed.all { mark(state.outcomes[it], it) == Mark.Ok }
            if (!LocalNarrow.current) Text("Save", Modifier.padding(start = 4.dp), style = Ink.small.copy(color = if (allOk) Ink.Ok else Ink.Text3))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Lightbulb, null, Modifier.size(16.dp), tint = Ink.Warn)
            Text(Hands.say(next.text), Modifier.weight(1f), style = Ink.body)
            if (next.button != null && next.act != null) KitButton(next.button, primary = true, onClick = next.act)
        }
    }
}

// The first step that did not work yet, when the last one does.
private fun left(state: BlocksState, said: String, go: (Method) -> (() -> Unit)): Next {
    val step = state.doc?.needed().orEmpty().firstOrNull { mark(state.outcomes[it], it) != Mark.Ok } ?: return Next(said)
    return Next("$said ${step.title} still has to work.", "Go to ${step.title.substringBefore(" and")}", go(step))
}

private fun next(state: BlocksState): Next {
    val m = state.method
    val out = state.outcomes[m]
    val chain = state.chain()
    val find = { state.show(PanelTab.Find) }
    val go = { to: Method -> { state.method = to; if (state.outcomes[to] == null) state.schedule(0) } }
    if (state.running == m) return Next("Running ${m.title.lowercase()}…")
    if (m.optional && chain.isEmpty() && m != Method.Videos) return Next("This part is optional. Figure it out finds it on most sites, or add blocks below.")
    if (out == null) return Next("Press Run to try ${m.title.lowercase()}.", "Run") { state.schedule(0) }
    val searchOk = mark(state.outcomes[Method.Search], Method.Search) == Mark.Ok
    if (m != Method.Search && !searchOk && state.samples[m]?.id.isNullOrBlank()) {
        return Next("Search has to work first, it gives the title to try here.", "Go to Search", go(Method.Search))
    }
    state.ask()?.takeUnless { out.error != null && chain.getOrNull(out.failedAt ?: -1) is Fetch }?.let { a ->
        val page = { state.show(PanelTab.Page) }
        return if (state.tab == PanelTab.Page) Next("${a.prompt} Do it in the page on the right.", "Skip") { state.skipAsk() } else Next("${a.prompt} Do it in the page on the right.", "Show the page", page)
    }
    out.error?.let { error ->
        val at = out.failedAt
        val block = at?.let { chain.getOrNull(it) }
        val blocked = block is Fetch && Regex("HTTP (403|429|503)|Just a moment|challenge", RegexOption.IGNORE_CASE).containsMatchIn(error)
        if (blocked && block.browser) {
            return Next("The site still blocks it inside the browser. Open Pick on the site or wait a minute, then press Run.")
        }
        if (blocked) {
            return if (com.notakari.tsukuri.core.BrowserSystem.hasWindow) {
                Next("The site has a bot check, so plain requests are refused. Turn on the browser for every page of this source.", "Use the browser") { state.useBrowserEverywhere() }
            } else {
                Next("The site has a bot check, so it needs the browser helper. Pick a helper file in Settings, then restart Tsukuri.")
            }
        }
        return if (block is Fetch) Next("Block ${at + 1} could not load the page: $error. Check its address, or turn on Use the browser.")
        else Next("Block ${(at ?: 0) + 1} failed: $error")
    }
    val fail = out.issues.firstOrNull { it.severity.name == "Fail" }
    return when (m) {
        Method.Search -> {
            val items = results(out)
            when {
                items.isEmpty() -> Next("No titles yet. On the right, type a title you see on the site into Find text, click it, then press Use on \"Make a list\".", "Open Find text", find)
                items.none { has(it, "title") } -> Next("Titles were found but have no name. Find a title on the right, click it, then Use \"Add the text as title\".", "Open Find text", find)
                items.none { has(it, "image") } -> Next("${items.size} titles, but no covers. Click a cover in Parts or on the site, then Use \"Add the picture as image\". Or skip it.", "Next: Details", go(Method.Details))
                else -> Next("${items.size} titles found. Next, the details page of one title.", "Next: Details", go(Method.Details))
            }
        }
        Method.Details -> {
            val i = info(out)
            when {
                fail != null -> Next("${fail.path} ${fail.message}")
                !has(i, "title") -> Next("Find the title of this page on the right, click it, then Use \"Use as title\".", "Open Find text", find)
                !has(i, "image") -> Next("Now the cover: click it in Parts or on the site, then Use \"Use as the cover\".", "Open Parts") { state.show(PanelTab.Parts) }
                !has(i, "desc") -> Next("Now the description: find a few words of it, click it, then Use \"Use as desc\". Or skip it.", "Next: Chapters", go(Method.Chapters))
                else -> Next("Details work. Next, the chapter list.", "Next: Chapters", go(Method.Chapters))
            }
        }
        Method.Chapters -> {
            val items = results(out)
            when {
                items.isEmpty() -> Next("No chapters yet. Find a chapter name on the right (like Chapter 1), click it, then Use \"Make a list\".", "Open Find text", find)
                fail != null -> Next("${fail.path} ${fail.message}")
                else -> if (Method.Videos in state.doc?.needed().orEmpty()) Next("${items.size} episodes found. Next, the videos of one.", "Next: Videos", go(Method.Videos))
                else Next("${items.size} chapters found. Next, the pictures of one chapter.", "Next: Pages", go(Method.Pages))
            }
        }
        Method.Pages -> when {
            pages(out) == 0 -> Next("No pages yet. Click one page picture in Parts or on the site, then Use \"Use these pictures as the pages\". If there are no pictures in Parts, turn on Use the browser in block 1.", "Open Parts") { state.show(PanelTab.Parts) }
            fail != null -> Next("${fail.path} ${fail.message}")
            Method.main.all { mark(state.outcomes[it], it) == Mark.Ok } -> Next("All four work. Save to write index.js, then Check this source on the Sources page.", if (state.dirty || state.handEdited) "Save" else null) { state.save() }
            else -> left(state, "${pages(out)} pages found.", go)
        }
        Method.Genres, Method.Sorts -> {
            val what = if (m == Method.Genres) "genre" else "sort"
            when {
                results(out).isEmpty() -> Next(if (m == Method.Genres) "No genres yet. Fetch the page that lists them and make a list, or write them by hand." else "No orders yet. Write the ones the site has by hand. The id is what stands in its address.")
                !Filters.uses(state.doc?.search.orEmpty(), what) -> Next("${results(out).size} found. Now the search has to use the pick: give the fetch block of Search a $what address with {$what} in it.".replace("sort address", "order address"), "Go to Search", go(Method.Search))
                else -> Next("${results(out).size} found, and the search uses them. Pick one in the Search step to try it.", "Go to Search", go(Method.Search))
            }
        }
        Method.Videos -> when {
            chain.isEmpty() -> Next("Only for sites with episodes. Tsukuri can load the episode and look for its videos.", "Add the blocks") { state.edit(listOf(Fetch(url = "{chapter}"), Streams())) }
            results(out).isEmpty() -> Next("No video was found. Add the selector of the server buttons, or turn on Use the browser in block 1.")
            state.doc?.needed().orEmpty().all { mark(state.outcomes[it], it) == Mark.Ok } -> Next("Everything works. Save to write index.js, then Check this source on the Sources page.", if (state.dirty || state.handEdited) "Save" else null) { state.save() }
            else -> left(state, "${results(out).size} videos found.", go)
        }
    }
}
