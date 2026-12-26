package com.notakari.tsukuri.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.notakari.tsukuri.core.PrefsStore
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.Ink

// The suggestion list under the cursor: what was typed, what fits, and which one is picked.
class Completer {
    var items by mutableStateOf(emptyList<Item>())
        private set
    var picked by mutableIntStateOf(0)
    var start = 0
        private set
    var typed = false
    val open: Boolean get() = items.isNotEmpty()

    private val wordChar = { c: Char -> c.isLetterOrDigit() || c == '_' || c == '$' }

    fun close() {
        items = emptyList()
    }

    fun move(by: Int) {
        if (items.isNotEmpty()) picked = (picked + by).mod(items.size)
    }

    // Works out the word being typed and what fits it. Forced opens even with nothing typed yet.
    fun refresh(text: CharSequence, cursor: Int, force: Boolean = false) {
        if (cursor > text.length) return close()
        var i = cursor
        while (i > 0 && wordChar(text[i - 1])) i--
        val prefix = text.substring(i, cursor)
        val dotted = i > 0 && text[i - 1] == '.'
        if (!force && prefix.isEmpty() && !dotted) return close()
        if (!force && !dotted && prefix.length < 2) return close()
        if (inStringOrComment(text, i)) return close()
        start = i
        val pool = if (dotted) Catalog.after(ownerBefore(text, i - 1)) else general(text, i, prefix)
        val found = rank(pool, prefix)
        items = if (found.size == 1 && found[0].label == prefix && found[0].insert == prefix) emptyList() else found
        picked = 0
    }

    // Puts the picked suggestion in place of the typed word, with the cursor where the | was.
    fun accept(state: TextFieldState, choice: Item? = items.getOrNull(picked)) {
        val item = choice ?: return close()
        val text = state.text
        val cursor = state.selection.start
        var end = cursor
        while (end < text.length && wordChar(text[end])) end++
        val indent = Edits.lineStart(text, start).let { s -> text.substring(s, start).takeWhile { it == ' ' || it == '\t' } }
        val body = item.insert.replace("\n", "\n$indent")
        val at = body.indexOf('|')
        val clean = body.replace("|", "")
        val cut = if (end < text.length && text[end] == '(' && clean.contains('(')) clean.substringBefore('(') else clean
        val from = start
        state.edit {
            replace(from, end, cut)
            val place = if (at >= 0 && at <= cut.length) from + at else from + cut.length
            selection = TextRange(place)
        }
        close()
    }

    private fun general(text: CharSequence, at: Int, prefix: String): List<Item> {
        val inClass = classDepth(text, at)
        val words = if (PrefsStore.now.fileWords) fileWords(text, prefix) else emptyList()
        val base = Catalog.globals + Catalog.keywords + words
        return if (inClass) Catalog.methods + base else base + Catalog.methods.filter { it.label in setOf("try catch", "for of", "page helper") }
    }

    private fun rank(pool: List<Item>, prefix: String): List<Item> {
        if (prefix.isEmpty()) return pool.distinctBy { it.label }.take(60)
        val low = prefix.lowercase()
        val close = pool.count { it.label.lowercase().contains(low) }
        return pool.asSequence().mapNotNull { item ->
            val name = item.label.lowercase()
            val score = when {
                name.startsWith(low) -> 0
                name.contains(low) -> 1
                close < 5 && low.length > 1 && name.firstOrNull() == low.first() && fuzzy(name, low) -> 2
                else -> null
            } ?: return@mapNotNull null
            Triple(item, score, item.kind.ordinal)
        }.sortedWith(compareBy({ it.second }, { it.third }, { it.first.label.length })).map { it.first }.distinctBy { it.label }.take(40).toList()
    }

    private fun fuzzy(name: String, low: String): Boolean {
        var j = 0
        for (c in name) if (j < low.length && c == low[j]) j++
        return j == low.length
    }

    private fun fileWords(text: CharSequence, prefix: String): List<Item> {
        val seen = LinkedHashSet<String>()
        Regex("[A-Za-z_$][A-Za-z0-9_$]{2,}").findAll(text.take(400_000)).forEach { if (it.value != prefix) seen += it.value }
        return seen.take(3000).map { Item(it, it, Kind.Word) }
    }

    private fun ownerBefore(text: CharSequence, dot: Int): String {
        var i = dot
        if (i > 0 && text[i - 1] == ')') return ""
        while (i > 0 && wordChar(text[i - 1])) i--
        return text.substring(i, dot)
    }

    // True when the cursor sits inside the class body but not inside a method.
    private fun classDepth(text: CharSequence, at: Int): Boolean {
        val head = text.subSequence(0, at)
        val cls = Regex("\\bclass\\s+\\w+[^{]*\\{").findAll(head).lastOrNull() ?: return false
        var depth = 0
        for (i in cls.range.last until at) {
            when (head[i]) {
                '{' -> depth++
                '}' -> depth--
            }
        }
        return depth == 1
    }

    private fun inStringOrComment(text: CharSequence, at: Int): Boolean {
        val line = text.subSequence(Edits.lineStart(text, at), at)
        if (line.contains("//")) return true
        var quote: Char? = null
        for (c in line) {
            if (quote == null && (c == '\'' || c == '"' || c == '`')) quote = c else if (c == quote) quote = null
        }
        return quote != null
    }
}

private val Pairs = mapOf('(' to ')', '[' to ']', '{' to '}', '\'' to '\'', '"' to '"', '`' to '`')

// Closes brackets and quotes as they are typed, steps over a closing one, and tells the completer a letter came in.
class TypingHelp(private val completer: Completer) : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        if (changes.changeCount != 1) return
        val range = changes.getRange(0)
        val old = changes.getOriginalRange(0)
        if (range.length != 1 || old.length != 0) return
        val c = asCharSequence()[range.start]
        completer.typed = c.isLetterOrDigit() || c == '_' || c == '$' || c == '.'
        if (!PrefsStore.now.autoClose) return
        val after = asCharSequence().getOrNull(range.end)
        val closing = c in Pairs.values
        if (closing && after == c) {
            replace(range.end, range.end + 1, "")
            return
        }
        val pair = Pairs[c] ?: return
        val before = asCharSequence().getOrNull(range.start - 1)
        val quote = c == '\'' || c == '"' || c == '`'
        if (quote && (before?.isLetterOrDigit() == true || before == '\\')) return
        if (after != null && (after.isLetterOrDigit() || after == '_' || after == '$')) return
        replace(range.end, range.end, pair.toString())
        selection = TextRange(range.end)
    }
}

// The list itself, drawn under the cursor. Clicking a row puts it in.
@Composable
fun CompleteList(completer: Completer, pick: (Item) -> Unit, modifier: Modifier = Modifier) {
    val list = rememberLazyListState()
    LaunchedEffect(completer.picked, completer.items) {
        val i = completer.picked
        val shown = list.layoutInfo.visibleItemsInfo
        if (shown.isNotEmpty() && (i < shown.first().index || i > shown.last().index - 1)) list.scrollToItem((i - 3).coerceAtLeast(0))
    }
    Column(modifier.width(380.dp).clip(Corner).background(Ink.Raised).border(1.dp, Ink.Line2, Corner)) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 260.dp), state = list) {
            itemsIndexed(completer.items) { i, item ->
                Row(
                    Modifier.fillMaxWidth().background(if (i == completer.picked) Ink.Picked else Ink.Raised).clickable { pick(item) }.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(item.kind.mark, Modifier.width(24.dp), style = Ink.label.copy(color = item.kind.color))
                    Text(item.label, Modifier.weight(1f), style = CodeStyle.copy(color = if (i == completer.picked) Ink.Text1 else Ink.Text2), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        completer.items.getOrNull(completer.picked)?.about?.takeIf { it.isNotBlank() }?.let { about ->
            Text(about, Modifier.fillMaxWidth().background(Ink.Neutral).padding(horizontal = 8.dp, vertical = 5.dp), style = Ink.small, maxLines = 3)
        }
    }
}
