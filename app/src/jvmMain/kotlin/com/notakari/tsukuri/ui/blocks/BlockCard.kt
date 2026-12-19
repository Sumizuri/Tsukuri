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
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.notakari.tsukuri.core.blocks.Block
import com.notakari.tsukuri.core.blocks.BlockCode
import com.notakari.tsukuri.core.blocks.Fetch
import com.notakari.tsukuri.core.blocks.Keep
import com.notakari.tsukuri.core.blocks.Kind
import com.notakari.tsukuri.core.blocks.MakeList
import com.notakari.tsukuri.core.blocks.MakeObject
import com.notakari.tsukuri.core.blocks.MakeValues
import com.notakari.tsukuri.core.blocks.Method
import com.notakari.tsukuri.core.blocks.Script
import com.notakari.tsukuri.core.blocks.StepView
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.Label

private fun icon(block: Block): ImageVector = when (block) {
    is Fetch -> Icons.Outlined.Language
    is MakeList -> Icons.AutoMirrored.Outlined.ViewList
    is MakeObject -> Icons.Outlined.DataObject
    is MakeValues -> Icons.AutoMirrored.Outlined.FormatListBulleted
    is Keep -> Icons.Outlined.FilterAlt
    is Script -> Icons.Outlined.Code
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
    change: (Block?) -> Unit,
    move: (Int) -> Unit,
    onPage: () -> Unit,
    onTarget: () -> Unit,
) {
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
            if (input != Kind.Nothing && block !is Fetch) Label("gets ${input.title}")
            Box(Modifier.weight(1f))
            if (target) {
                Text("clicks go here", Modifier.clip(Corner).background(Ink.Accent).padding(horizontal = 7.dp, vertical = 2.dp), style = Ink.label.copy(color = Ink.Bg))
            } else if (canTarget) {
                Text("click to put picks here", style = Ink.label.copy(color = Ink.Text3))
            }
            Choice(if (block.on) "on" else "off", block.on) { change(block.turned(!block.on)) }
            Tool(Icons.Outlined.ArrowUpward, "Move up") { move(-1) }
            Tool(Icons.Outlined.ArrowDownward, "Move down") { move(1) }
            Tool(Icons.Outlined.Delete, "Remove") { change(null) }
        }
        Column(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 9.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when (block) {
                is Fetch -> FetchEditor(block, method, change)
                is MakeList -> {
                    Field(block.css, { change(block.copy(css = it)) }, Modifier.fillMaxWidth(), placeholder = if (page) "selector of the part that repeats, like div.card" else "JSON path of the list, like data.items", mono = true)
                    FieldsEditor(block.fields, page, method) { change(block.copy(fields = it)) }
                }
                is MakeObject -> FieldsEditor(block.fields, page, method) { change(block.copy(fields = it)) }
                is MakeValues -> FieldLine(block.read, page, method, named = false, remove = null) { change(block.copy(read = it)) }
                is Keep -> KeepEditor(block, change)
                is Script -> {
                    Label("v is the value so far, \$ the last page, input has query, page, feed, id and chapter. Return the new value.")
                    Field(block.code, { change(block.copy(code = it)) }, Modifier.fillMaxWidth().heightIn(min = 60.dp), mono = true, singleLine = false)
                }
            }
        }
        StepStrip(step, failed, !block.on, running, referer, onPage)
    }
}

@Composable
private fun FetchEditor(block: Fetch, method: Method, change: (Block?) -> Unit) {
    Label("address, with ${method.inputs} {base} {value}")
    Field(block.url, { change(block.copy(url = it)) }, Modifier.fillMaxWidth(), placeholder = "{base}/search?q={query}", mono = true)
    if (method == Method.Search) {
        Field(block.emptyUrl, { change(block.copy(emptyUrl = it)) }, Modifier.fillMaxWidth(), placeholder = "address for browse, when there is no search text (optional)", mono = true)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        listOf("html" to "HTML page", "json" to "JSON", "text" to "Text").forEach { (id, title) -> Choice(title, block.read == id) { change(block.copy(read = id)) } }
        Box(Modifier.size(10.dp))
        Choice("POST", block.post) { change(block.copy(post = !block.post)) }
        Choice("Use the browser", block.browser) { change(block.copy(browser = !block.browser)) }
    }
    if (block.post) Field(block.body, { change(block.copy(body = it)) }, Modifier.fillMaxWidth(), placeholder = "form body, like action=search&q={query}", mono = true)
    if (block.browser) Field(block.wait, { change(block.copy(wait = it)) }, Modifier.fillMaxWidth(), placeholder = "wait for this selector before reading (optional)", mono = true)
    if (method == Method.Search && block.read == "html") {
        Field(block.next, { change(block.copy(next = it)) }, Modifier.fillMaxWidth(), placeholder = "next page link selector, so paging stops at the end (optional)", mono = true)
    }
}

@Composable
private fun KeepEditor(block: Keep, change: (Block?) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Field(block.field, { change(block.copy(field = it)) }, Modifier.weight(1f), placeholder = "field, like title", mono = true)
        listOf("filled" to "has a value", "contains" to "contains", "not" to "does not contain", "matches" to "matches", "unique" to "first of each").forEach { (id, title) ->
            Choice(title, block.test == id) { change(block.copy(test = id)) }
        }
    }
    if (block.test in setOf("contains", "not", "matches")) Field(block.value, { change(block.copy(value = it)) }, Modifier.fillMaxWidth(), placeholder = "text or regex", mono = true)
}

@Composable
private fun Tool(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(24.dp).clip(Corner).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(15.dp), tint = Ink.Text3)
    }
}

// The small button between blocks that puts a new one there.
@Composable
fun AddBlock(page: Boolean, add: (Block) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(Modifier.clip(Corner).clickable { open = true }.padding(horizontal = 10.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Add, null, Modifier.size(13.dp), tint = Ink.Text3)
            Body("block", color = Ink.Text3)
        }
        DropdownMenu(open, { open = false }) {
            val items: List<Pair<String, () -> Block>> = listOf(
                "Fetch a page" to { Fetch() },
                "Make a list" to { MakeList() },
                "Make an object" to { MakeObject() },
                "Make a list of values" to { MakeValues() },
                "Keep only" to { Keep(field = if (page) "title" else "") },
                "JavaScript" to { Script() },
            )
            items.forEach { (title, make) -> DropdownMenuItem({ Text(title, style = Ink.body) }, { add(make()); open = false }) }
        }
    }
}
