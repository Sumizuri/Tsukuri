package com.notakari.tsukuri.ui.blocks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.notakari.tsukuri.core.blocks.Arrange
import com.notakari.tsukuri.core.blocks.Block
import com.notakari.tsukuri.core.blocks.BlockCode
import com.notakari.tsukuri.core.blocks.BlockWords
import com.notakari.tsukuri.core.blocks.Choose
import com.notakari.tsukuri.core.blocks.Combine
import com.notakari.tsukuri.core.blocks.Dig
import com.notakari.tsukuri.core.blocks.Given
import com.notakari.tsukuri.core.blocks.Kind
import com.notakari.tsukuri.core.blocks.Method
import com.notakari.tsukuri.core.blocks.Pick
import com.notakari.tsukuri.core.blocks.Prose
import com.notakari.tsukuri.core.blocks.Save
import com.notakari.tsukuri.core.blocks.StepView
import com.notakari.tsukuri.core.blocks.Streams
import com.notakari.tsukuri.core.blocks.Unscramble
import com.notakari.tsukuri.core.blocks.Visit
import com.notakari.tsukuri.core.blocks.fresh
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.Label
import com.notakari.tsukuri.ui.sideScroll

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(all: List<Pair<String, String>>, picked: String, pick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) { all.forEach { (id, title) -> Choice(title, picked == id) { pick(id) } } }
}

// The selectors tried after the first one gave nothing, one to a line.
@Composable
fun Fallbacks(or: List<String>, change: (List<String>) -> Unit) {
    if (or.isEmpty()) return
    or.forEachIndexed { i, css ->
        Row(Modifier.sideScroll(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Label("or")
            Field(css, { new -> change(or.toMutableList().also { it[i] = new }) }, Modifier.weight(1f), placeholder = "tried when the one above finds nothing", mono = true)
            Choice("×", false) { change(or.filterIndexed { at, _ -> at != i }) }
        }
    }
}

@Composable
fun ProseEditor(b: Prose, change: (Block?) -> Unit) {
    Field(b.css, { change(b.copy(css = it)) }, Modifier.fillMaxWidth(), placeholder = "selector of the part with the text", mono = true)
    Fallbacks(b.or) { change(b.copy(or = it)) }
    Field(b.drop, { change(b.copy(drop = it)) }, Modifier.fillMaxWidth(), placeholder = "parts to leave out, like .ads, .share (optional)", mono = true)
}

@Composable
fun DigEditor(b: Dig, change: (Block?) -> Unit) {
    Choices(BlockWords.dig, b.kind) { change(b.copy(kind = it)) }
    Field(b.mark, { change(b.copy(mark = it)) }, Modifier.fillMaxWidth(), placeholder = if (b.kind == "json") "the text right before the JSON, like var images =" else "text every address has, like cdn.", mono = true)
    Field(b.path, { change(b.copy(path = it)) }, Modifier.fillMaxWidth(), placeholder = if (b.kind == "json") "path inside the JSON, like data.pages (optional)" else "regex the address must match (optional)", mono = true)
}

@Composable
fun VisitEditor(b: Visit, method: Method, change: (Block?) -> Unit) {
    Label("address to open for each item, where {value.id} is the id of the item")
    Field(b.url, { change(b.copy(url = it)) }, Modifier.fillMaxWidth(), mono = true)
    Row(Modifier.sideScroll(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        listOf("html" to "HTML page", "json" to "JSON").forEach { (id, title) -> Choice(title, b.read == id) { change(b.copy(read = id)) } }
        Label("at most", Modifier.padding(start = 10.dp, end = 4.dp))
        listOf(10, 20, 50, 100).forEach { n -> Choice("$n", b.limit == n) { change(b.copy(limit = n)) } }
    }
    FieldsEditor(b.fields, b.read == "html", method) { change(b.copy(fields = it)) }
}

@Composable
fun ArrangeEditor(b: Arrange, change: (Block?) -> Unit) {
    Choices(BlockWords.arrange, b.how) { change(b.copy(how = it)) }
    if (b.how != "reverse") Field(b.field, { change(b.copy(field = it)) }, Modifier.width(220.dp), placeholder = "field, like number", mono = true)
}

@Composable
fun SaveEditor(b: Save, change: (Block?) -> Unit) {
    Row(Modifier.sideScroll(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Field(b.name, { change(b.copy(name = it)) }, Modifier.width(180.dp), placeholder = "name", mono = true)
        Choice("then go back to the page", b.back) { change(b.copy(back = !b.back)) }
    }
}

@Composable
fun CombineEditor(b: Combine, change: (Block?) -> Unit) {
    Row(Modifier.sideScroll(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Field(b.name, { change(b.copy(name = it)) }, Modifier.width(140.dp), placeholder = "remembered name", mono = true)
        Choices(BlockWords.combine, b.how) { change(b.copy(how = it)) }
    }
    if (b.how == "add") Field(b.key, { change(b.copy(key = it)) }, Modifier.width(260.dp), placeholder = "keep one of each, by this field (optional)", mono = true)
}

@Composable
fun UnscrambleEditor(b: Unscramble, change: (Block?) -> Unit) {
    Row(Modifier.sideScroll(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Label("tiles across")
        Field("${b.cols}", { t -> t.toIntOrNull()?.let { change(b.copy(cols = it)) } }, Modifier.width(60.dp), mono = true)
        Label("down")
        Field("${b.rows}", { t -> t.toIntOrNull()?.let { change(b.copy(rows = it)) } }, Modifier.width(60.dp), mono = true)
    }
    Field(b.order, { change(b.copy(order = it)) }, Modifier.fillMaxWidth(), placeholder = "which tile goes in each place, like 3, 0, 2, 1", mono = true)
}

// Each choice on its own line, with the id the site knows it by.
@Composable
fun GivenEditor(b: Given, change: (Block?) -> Unit) {
    b.picks.forEachIndexed { i, pick ->
        val set = { new: Pick -> change(b.copy(picks = b.picks.toMutableList().also { it[i] = new })) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Field(pick.label, { set(pick.copy(label = it)) }, Modifier.weight(1f), placeholder = "name people see")
            Field(pick.id, { set(pick.copy(id = it)) }, Modifier.weight(1f), placeholder = "id in the address", mono = true)
            Choice("×", false) { change(b.copy(picks = b.picks.filterIndexed { at, _ -> at != i })) }
        }
    }
    Choice("+ choice", false) { change(b.copy(picks = b.picks + Pick("", ""))) }
}

@Composable
fun StreamsEditor(b: Streams, change: (Block?) -> Unit) {
    Body("Looks in the page, its scripts and the players in it.", color = Ink.Text3)
    Field(b.css, { change(b.copy(css = it)) }, Modifier.fillMaxWidth(), placeholder = "selector of the server buttons, when the site has them (optional)", mono = true)
    Row(Modifier.sideScroll(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Label("players inside players", Modifier.padding(end = 4.dp))
        listOf(0, 1, 2, 3).forEach { n -> Choice("$n", b.depth == n) { change(b.copy(depth = n)) } }
        Choice("Give the player when no video is found", b.embeds) { change(b.copy(embeds = !b.embeds)) }
        Choice("Press play in the hidden browser", b.press) { change(b.copy(press = !b.press)) }
    }
}

// The two chains of an If block, each with its own blocks and their live data.
@Composable
fun ChooseEditor(b: Choose, at: Int, input: Kind, method: Method, steps: Map<Int, StepView>, referer: String?, change: (Block?) -> Unit) {
    Choices(BlockWords.tests, b.test) { change(b.copy(test = it)) }
    if (b.test == "has" || b.test == "contains") Field(b.value, { change(b.copy(value = it)) }, Modifier.fillMaxWidth(), placeholder = if (b.test == "has") "selector" else "text", mono = true)
    Branch("then", b.then, input, { BlockCode.inner(at, false, it) }, method, steps, referer) { change(b.copy(then = it)) }
    Branch("or else", b.other, input, { BlockCode.inner(at, true, it) }, method, steps, referer) { change(b.copy(other = it)) }
}

@Composable
private fun Branch(name: String, chain: List<Block>, start: Kind, number: (Int) -> Int, method: Method, steps: Map<Int, StepView>, referer: String?, change: (List<Block>) -> Unit) {
    val kinds = BlockCode.kinds(chain, start)
    Column(Modifier.fillMaxWidth().clip(Corner).border(1.dp, Ink.Line2, Corner).background(Ink.Surface).padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Label(name, Modifier.weight(1f))
            if (chain.isEmpty()) Body("keeps the value as it is", color = Ink.Text3)
        }
        chain.forEachIndexed { i, block ->
            BlockCard(
                index = i,
                block = block,
                input = kinds.getOrNull(i - 1) ?: start,
                page = BlockCode.readsPage(chain, i, start),
                method = method,
                step = steps[number(i)],
                failed = null,
                running = false,
                focused = false,
                target = false,
                canTarget = false,
                referer = referer,
                steps = emptyMap(),
                change = { new -> change(if (new == null) chain.filterIndexed { x, _ -> x != i } else chain.toMutableList().also { it[i] = new }) },
                copy = { change(chain.toMutableList().also { it.add(i + 1, block.fresh()) }) },
                move = { by ->
                    val to = (i + by).coerceIn(0, chain.lastIndex)
                    if (to != i) change(chain.toMutableList().also { list -> list.add(to, list.removeAt(i)) })
                },
                onPage = {},
                onTarget = {},
            )
        }
        AddBlock(BlockCode.readsPage(chain, chain.size, start)) { made -> change(chain + made) }
    }
}
