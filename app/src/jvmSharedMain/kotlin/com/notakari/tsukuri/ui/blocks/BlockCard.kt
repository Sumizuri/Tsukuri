package com.notakari.tsukuri.ui.blocks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.CallSplit
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.JoinFull
import androidx.compose.material.icons.outlined.ManageSearch
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.notakari.tsukuri.core.blocks.Arrange
import com.notakari.tsukuri.core.blocks.Block
import com.notakari.tsukuri.core.blocks.BlockCode
import com.notakari.tsukuri.core.blocks.Choose
import com.notakari.tsukuri.core.blocks.Combine
import com.notakari.tsukuri.core.blocks.Dig
import com.notakari.tsukuri.core.blocks.Fetch
import com.notakari.tsukuri.core.blocks.Keep
import com.notakari.tsukuri.core.blocks.Kind
import com.notakari.tsukuri.core.blocks.MakeList
import com.notakari.tsukuri.core.blocks.MakeObject
import com.notakari.tsukuri.core.blocks.MakeValues
import com.notakari.tsukuri.core.blocks.Method
import com.notakari.tsukuri.core.blocks.Prose
import com.notakari.tsukuri.core.blocks.Save
import com.notakari.tsukuri.core.blocks.Script
import com.notakari.tsukuri.core.blocks.StepView
import com.notakari.tsukuri.core.blocks.Given
import com.notakari.tsukuri.core.blocks.Streams
import com.notakari.tsukuri.core.blocks.Unscramble
import com.notakari.tsukuri.core.blocks.Visit
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.Label
import com.notakari.tsukuri.ui.LocalNarrow
import com.notakari.tsukuri.ui.WithButtons
import com.notakari.tsukuri.ui.sideScroll

private fun icon(block: Block): ImageVector = when (block) {
    is Fetch -> Icons.Outlined.Language
    is MakeList -> Icons.AutoMirrored.Outlined.ViewList
    is MakeObject -> Icons.Outlined.DataObject
    is MakeValues -> Icons.AutoMirrored.Outlined.FormatListBulleted
    is Keep -> Icons.Outlined.FilterAlt
    is Script -> Icons.Outlined.Code
    is Prose -> Icons.AutoMirrored.Outlined.Article
    is Dig -> Icons.Outlined.ManageSearch
    is Visit -> Icons.Outlined.TravelExplore
    is Arrange -> Icons.Outlined.SwapVert
    is Save -> Icons.Outlined.BookmarkBorder
    is Combine -> Icons.Outlined.JoinFull
    is Choose -> Icons.AutoMirrored.Outlined.CallSplit
    is Unscramble -> Icons.Outlined.Extension
    is Given -> Icons.Outlined.EditNote
    is Streams -> Icons.Outlined.PlayCircle
}

// One block: what it is, its settings, and under it what it gave on the last run.
@Composable
fun BlockCard(
    index: Int,
    block: Block,
    input: Kind,
    page: Boolean,
    method: Method,
    step: StepView?,
    failed: String?,
    running: Boolean,
    focused: Boolean,
    target: Boolean,
    canTarget: Boolean,
    referer: String?,
    steps: Map<Int, StepView>,
    change: (Block?) -> Unit,
    copy: () -> Unit,
    move: (Int) -> Unit,
    onPage: () -> Unit,
    onTarget: () -> Unit,
) {
    val tools: @Composable () -> Unit = {
        Tool(Icons.Outlined.ArrowUpward, "Move up") { move(-1) }
        Tool(Icons.Outlined.ArrowDownward, "Move down") { move(1) }
        Tool(Icons.Outlined.ContentCopy, "Copy below", copy)
        Tool(Icons.Outlined.Delete, "Remove") { change(null) }
    }
    val edge = when {
        target -> Ink.Accent
        focused -> Ink.Accent.copy(alpha = 0.35f)
        else -> Ink.Line
    }
    Column(Modifier.fillMaxWidth().clip(Corner).border(if (target) 2.dp else 1.dp, edge, Corner).background(Ink.Raised)) {
        Row(Modifier.fillMaxWidth().clickable(enabled = canTarget, onClick = onTarget).padding(start = 10.dp, end = 6.dp, top = 7.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${index + 1}", style = Ink.label)
            Icon(icon(block), null, Modifier.size(15.dp), tint = if (block.on) Ink.Accent else Ink.Text3)
            Text(BlockCode.title(block), style = Ink.body.copy(fontWeight = FontWeight.Medium, color = if (block.on) Ink.Text1 else Ink.Text3))
            if (!LocalNarrow.current && input != Kind.Nothing && block !is Fetch) Label("gets ${input.title}")
            Box(Modifier.weight(1f))
            if (target) {
                Text(if (LocalNarrow.current) "picks" else "clicks go here", Modifier.clip(Corner).background(Ink.Accent).padding(horizontal = 7.dp, vertical = 2.dp), style = Ink.label.copy(color = Ink.Bg))
            } else if (canTarget && !LocalNarrow.current) {
                Text("click to put picks here", style = Ink.label.copy(color = Ink.Text3))
            }
            Choice(if (block.on) "on" else "off", block.on) { change(block.turned(!block.on)) }
            if (!LocalNarrow.current) tools()
        }
        if (LocalNarrow.current) Row(Modifier.padding(start = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { tools() }
        Column(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 9.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when (block) {
                is Fetch -> FetchEditor(block, method, change)
                is MakeList -> {
                    Field(block.css, { change(block.copy(css = it)) }, Modifier.fillMaxWidth(), placeholder = if (page) "selector of the part that repeats, like div.card" else "JSON path of the list, like data.items", mono = true)
                    Fallbacks(block.or) { change(block.copy(or = it)) }
                    FieldsEditor(block.fields, page, method) { change(block.copy(fields = it)) }
                }
                is MakeObject -> FieldsEditor(block.fields, page, method) { change(block.copy(fields = it)) }
                is MakeValues -> FieldLine(block.read, page, method, named = false, remove = null) { change(block.copy(read = it)) }
                is Keep -> KeepEditor(block, change)
                is Script -> {
                    Label("v is the value so far, \$ the last page, input has query, page, feed, genre, sort, id and chapter. Return the new value.")
                    Field(block.code, { change(block.copy(code = it)) }, Modifier.fillMaxWidth().heightIn(min = 60.dp), mono = true, singleLine = false)
                }
                is Prose -> ProseEditor(block, change)
                is Dig -> DigEditor(block, change)
                is Visit -> VisitEditor(block, method, change)
                is Arrange -> ArrangeEditor(block, change)
                is Save -> SaveEditor(block, change)
                is Combine -> CombineEditor(block, change)
                is Choose -> ChooseEditor(block, index, input, method, steps, referer, change)
                is Unscramble -> UnscrambleEditor(block, change)
                is Given -> GivenEditor(block, change)
                is Streams -> StreamsEditor(block, change)
            }
        }
        StepStrip(step, failed, !block.on, running, referer, onPage)
    }
}

@Composable
private fun FetchEditor(block: Fetch, method: Method, change: (Block?) -> Unit) {
    Label("address, with ${method.inputs} {base} {value}")
    if (method != Method.Search) Field(block.url, { change(block.copy(url = it)) }, Modifier.fillMaxWidth(), placeholder = "{base}/title/{id}", mono = true)
    if (method == Method.Search) {
        var genre by remember(block.id) { mutableStateOf(block.genreUrl.isNotEmpty()) }
        var sort by remember(block.id) { mutableStateOf(block.sortUrl.isNotEmpty()) }
        Address("search", block.url, "{base}/search?q={query}") { change(block.copy(url = it)) }
        Address("browse", block.emptyUrl, "the one above when empty") { change(block.copy(emptyUrl = it)) }
        if (genre || block.genreUrl.isNotEmpty()) Address("genre", block.genreUrl, "{base}/genre/{genre}?page={page}") { change(block.copy(genreUrl = it)) }
        if (sort || block.sortUrl.isNotEmpty()) Address("order", block.sortUrl, "{base}/list?sort={sort}") { change(block.copy(sortUrl = it)) }
        Row {
            if (!genre && block.genreUrl.isEmpty()) Choice("+ genre address", false) { genre = true }
            if (!sort && block.sortUrl.isEmpty()) Choice("+ order address", false) { sort = true }
        }
    }
    Row(Modifier.sideScroll(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        listOf("html" to "HTML page", "json" to "JSON", "text" to "Text").forEach { (id, title) -> Choice(title, block.read == id) { change(block.copy(read = id)) } }
        Box(Modifier.size(10.dp))
        Choice("POST", block.post) { change(block.copy(post = !block.post)) }
        Choice("Use the browser", block.browser) { change(block.copy(browser = !block.browser)) }
    }
    Field(block.headers, { change(block.copy(headers = it)) }, Modifier.fillMaxWidth(), placeholder = "headers, one on each line, like Referer: {base}/ (optional)", mono = true, singleLine = false)
    if (block.post) Field(block.body, { change(block.copy(body = it)) }, Modifier.fillMaxWidth(), placeholder = "form body, like action=search&q={query}, or JSON", mono = true, singleLine = false)
    if (block.browser) Field(block.wait, { change(block.copy(wait = it)) }, Modifier.fillMaxWidth(), placeholder = "wait for this selector before reading (optional)", mono = true)
    if (method != Method.Search && block.read == "html") {
        Row(Modifier.sideScroll(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Choice("Join all next pages", block.all) { change(block.copy(all = !block.all)) }
            if (block.all) {
                Label("at most", Modifier.padding(start = 8.dp, end = 4.dp))
                listOf(5, 20, 50, 150).forEach { n -> Choice("$n", block.limit == n) { change(block.copy(limit = n)) } }
                Label("write {n} in the address, or give the next link", Modifier.padding(start = 8.dp))
            }
        }
    }
    if ((method == Method.Search || block.all) && block.read == "html") {
        Field(block.next, { change(block.copy(next = it)) }, Modifier.fillMaxWidth(), placeholder = "next page link selector, so paging stops at the end (optional)", mono = true)
    }
}

// One of the addresses of a search, with the word that says when it is used.
@Composable
private fun Address(name: String, value: String, hint: String, change: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Label(name, Modifier.width(46.dp))
        Field(value, change, Modifier.weight(1f), placeholder = hint, mono = true)
    }
}

@Composable
private fun KeepEditor(block: Keep, change: (Block?) -> Unit) {
    WithButtons(field = { Field(block.field, { change(block.copy(field = it)) }, it, placeholder = "field, like title", mono = true) }) {
        listOf("filled" to "has a value", "contains" to "contains", "not" to "does not contain", "matches" to "matches", "unique" to "first of each", "search" to "has the search text").forEach { (id, title) ->
            Choice(title, block.test == id) { change(block.copy(test = id)) }
        }
    }
    if (block.test in setOf("contains", "not", "matches")) Field(block.value, { change(block.copy(value = it)) }, Modifier.fillMaxWidth(), placeholder = "text or regex", mono = true)
}

@Composable
private fun Tool(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(if (LocalNarrow.current) 38.dp else 24.dp).clip(Corner).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(15.dp), tint = Ink.Text3)
    }
}
