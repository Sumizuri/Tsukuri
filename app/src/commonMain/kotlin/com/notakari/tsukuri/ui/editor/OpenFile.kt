package com.notakari.tsukuri.ui.editor

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import com.notakari.hashiri.files.*
import com.notakari.hashiri.runtime.SyntaxProblem
import kotlinx.serialization.json.Json

private val pretty = Json { prettyPrint = true; prettyPrintIndent = "  " }

// One file open in the editor: its text, what is saved on disk and the last syntax problem.
class OpenFile(val file: File) {
    val state = TextFieldState(file.readText())
    var saved by mutableStateOf(state.text.toString())
        private set
    var stamp: Long = file.lastModified()
        private set
    var problem by mutableStateOf<SyntaxProblem?>(null)
    var goTo by mutableStateOf<Int?>(null)

    val dirty by derivedStateOf { !state.text.contentEquals(saved) }
    val isJson: Boolean get() = file.extension.equals("json", ignoreCase = true)
    val isScript: Boolean get() = file.extension.lowercase() in setOf("js", "mjs", "cjs")
    val name: String get() = file.name

    fun save() {
        val text = state.text.toString()
        file.writeText(text)
        saved = text
        stamp = file.lastModified()
    }

    fun revert() {
        state.setTextAndPlaceCursorAtEnd(file.readText())
        saved = state.text.toString()
        stamp = file.lastModified()
    }

    // Picks up a change made outside Tsukuri, unless there are edits here that would be lost.
    fun reloadIfChanged(): Boolean {
        if (!file.isFile || file.lastModified() == stamp) return false
        if (dirty) return false
        val text = file.readText()
        val keep = state.selection
        state.edit {
            replace(0, length, text)
            selection = TextRange(keep.start.coerceAtMost(text.length), keep.end.coerceAtMost(text.length))
        }
        saved = text
        stamp = file.lastModified()
        return true
    }

    fun formatJson(): String? {
        val parsed = runCatching { Json.parseToJsonElement(state.text.toString()) }.getOrElse { return it.message }
        val text = pretty.encodeToString(kotlinx.serialization.json.JsonElement.serializer(), parsed) + "\n"
        state.edit { replace(0, length, text) }
        return null
    }
}

// Line based edits that a code editor needs and a plain text field does not have.
object Edits {
    // One step of indent, as many spaces as Settings says.
    fun unit(): String = " ".repeat(com.notakari.tsukuri.core.PrefsStore.now.tabSize.coerceIn(1, 8))

    fun lineStart(text: CharSequence, at: Int): Int {
        var i = at.coerceIn(0, text.length)
        while (i > 0 && text[i - 1] != '\n') i--
        return i
    }

    fun lineEnd(text: CharSequence, at: Int): Int {
        var i = at.coerceIn(0, text.length)
        while (i < text.length && text[i] != '\n') i++
        return i
    }

    fun lineOf(text: CharSequence, at: Int): Int {
        var line = 1
        for (i in 0 until at.coerceAtMost(text.length)) if (text[i] == '\n') line++
        return line
    }

    fun offsetOfLine(text: CharSequence, line: Int): Int {
        if (line <= 1) return 0
        var seen = 1
        for (i in text.indices) if (text[i] == '\n' && ++seen == line) return i + 1
        return text.length
    }

    // A new line that keeps the indent of the line above, one step deeper after an opening bracket.
    fun newLine(state: TextFieldState) = state.edit {
        val text = asCharSequence()
        val at = selection.min
        val start = lineStart(text, at)
        val indent = text.substring(start, at).takeWhile { it == ' ' || it == '\t' }
        val before = text.getOrNull(at - 1)
        val after = text.getOrNull(selection.max)
        val opens = before == '{' || before == '[' || before == '('
        val closes = opens && (after == '}' || after == ']' || after == ')')
        val insert = "\n" + indent + (if (opens) unit() else "") + (if (closes) "\n$indent" else "")
        replace(selection.min, selection.max, insert)
        val cursor = at + 1 + indent.length + if (opens) 2 else 0
        selection = TextRange(cursor)
    }

    // Tab adds two spaces, or indents every picked line. With shift it takes indent away.
    fun indent(state: TextFieldState, out: Boolean) = state.edit {
        val text = asCharSequence()
        val sel = selection
        if (!out && sel.collapsed) {
            replace(sel.min, sel.max, unit())
            selection = TextRange(sel.min + 2)
            return@edit
        }
        val first = lineStart(text, sel.min)
        val last = lineEnd(text, if (sel.collapsed) sel.max else (sel.max - 1).coerceAtLeast(sel.min))
        val lines = text.substring(first, last).split('\n')
        val changed = lines.joinToString("\n") { line ->
            if (out) line.removePrefix(unit()).let { if (it.length == line.length) line.removePrefix(" ").removePrefix("\t") else it } else unit() + line
        }
        replace(first, last, changed)
        val firstShift = if (out) (lines.first().length - changed.substringBefore('\n').length) else 2
        selection = TextRange((sel.min - if (out) firstShift else -firstShift).coerceAtLeast(first), sel.max + changed.length - (last - first))
    }

    // Puts // in front of every picked line, or takes it away when they all have it.
    fun toggleComment(state: TextFieldState) = state.edit {
        val text = asCharSequence()
        val sel = selection
        val first = lineStart(text, sel.min)
        val last = lineEnd(text, sel.max)
        val lines = text.substring(first, last).split('\n')
        val all = lines.filter { it.isNotBlank() }.all { it.trimStart().startsWith("//") }
        val pad = lines.filter { it.isNotBlank() }.minOfOrNull { l -> l.takeWhile { it == ' ' }.length } ?: 0
        val changed = lines.joinToString("\n") { line ->
            when {
                line.isBlank() -> line
                all -> line.replaceFirst(Regex("^(\\s*)// ?"), "$1")
                else -> line.substring(0, pad) + "// " + line.substring(pad)
            }
        }
        replace(first, last, changed)
        selection = TextRange(first, first + changed.length)
    }

    fun duplicateLine(state: TextFieldState) = state.edit {
        val text = asCharSequence()
        val sel = selection
        val first = lineStart(text, sel.min)
        val last = lineEnd(text, sel.max)
        val copy = text.substring(first, last)
        replace(last, last, "\n$copy")
        selection = TextRange(sel.min + copy.length + 1, sel.max + copy.length + 1)
    }

    // Moves the picked lines one line up or down.
    fun moveLines(state: TextFieldState, down: Boolean) = state.edit {
        val text = asCharSequence()
        val sel = selection
        val first = lineStart(text, sel.min)
        val last = lineEnd(text, sel.max)
        if (!down && first == 0 || down && last >= text.length) return@edit
        val block = text.substring(first, last)
        if (down) {
            val nextEnd = lineEnd(text, last + 1)
            val next = text.substring(last + 1, nextEnd)
            replace(first, nextEnd, "$next\n$block")
            selection = TextRange(sel.min + next.length + 1, sel.max + next.length + 1)
        } else {
            val prevStart = lineStart(text, first - 1)
            val prev = text.substring(prevStart, first - 1)
            replace(prevStart, last, "$block\n$prev")
            selection = TextRange(sel.min - prev.length - 1, sel.max - prev.length - 1)
        }
    }
}
