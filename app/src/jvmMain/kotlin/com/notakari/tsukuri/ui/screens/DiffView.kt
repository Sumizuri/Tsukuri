package com.notakari.tsukuri.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.Mono
import com.notakari.tsukuri.ui.Pill
import com.notakari.tsukuri.ui.Tone
import com.notakari.tsukuri.ui.editor.Highlight

// One line of a diff with its old and new line numbers, a hunk header when sign is @.
private class DiffLine(val old: Int?, val new: Int?, val sign: Char, val text: String)

private val hunk = Regex("^@@ -(\\d+)(?:,\\d+)? \\+(\\d+)(?:,\\d+)? @@(.*)")

private fun parse(diff: String): List<DiffLine> {
    val out = ArrayList<DiffLine>()
    var old = 1
    var new = 1
    var started = false
    for (line in diff.lines()) {
        val head = hunk.find(line)
        when {
            head != null -> {
                old = head.groupValues[1].toInt()
                new = head.groupValues[2].toInt()
                started = true
                out += DiffLine(null, null, '@', head.groupValues[3].trim().ifEmpty { "line $new" })
            }
            // A new file has no header, only added lines.
            !started && line.startsWith("+") && !line.startsWith("+++") -> {
                started = true
                out += DiffLine(null, new++, '+', line.drop(1))
            }
            !started -> Unit
            line.startsWith("+") -> out += DiffLine(null, new++, '+', line.drop(1))
            line.startsWith("-") -> out += DiffLine(old++, null, '-', line.drop(1))
            line.startsWith("\\") -> Unit
            else -> out += DiffLine(old++, new++, ' ', line.drop(1))
        }
    }
    return out
}

private fun colored(text: String, code: Boolean): AnnotatedString = buildAnnotatedString {
    append(text)
    if (code) Highlight.tokens(text, json = false).forEach { addStyle(SpanStyle(color = it.kind.color), it.start, it.end) }
}

// A diff with line numbers on both sides, soft color for added and removed lines, and code colors kept.
@Composable
fun DiffView(diff: String, path: String) {
    val code = path.endsWith(".js") || path.endsWith(".json") || path.endsWith(".ts")
    val lines = remember(diff) { parse(diff).take(20_000) }
    val added = remember(lines) { lines.count { it.sign == '+' } }
    val removed = remember(lines) { lines.count { it.sign == '-' } }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill("+$added", Tone.Ok)
            Pill("-$removed", Tone.Bad)
            if (lines.isEmpty()) Mono("No text changes, such as a mode or a binary file", color = Ink.Text3)
        }
        SelectionContainer {
            LazyColumn(Modifier.fillMaxSize()) {
                items(lines.size) { i ->
                    val line = lines[i]
                    if (line.sign == '@') {
                        Text("  ${line.text}", Modifier.fillMaxWidth().padding(vertical = 2.dp).background(Ink.Accent.copy(alpha = 0.08f)).padding(vertical = 2.dp), style = Ink.code.copy(color = Ink.Accent))
                        return@items
                    }
                    val (signColor, bg) = when (line.sign) {
                        '+' -> Ink.Ok to Ink.Ok.copy(alpha = 0.07f)
                        '-' -> Ink.Bad to Ink.Bad.copy(alpha = 0.08f)
                        else -> Ink.Text3 to Color.Transparent
                    }
                    Row(Modifier.fillMaxWidth().background(bg)) {
                        val number = Ink.code.copy(color = Ink.Text3, textAlign = TextAlign.End)
                        Text(line.old?.toString().orEmpty(), Modifier.width(44.dp), style = number)
                        Text(line.new?.toString().orEmpty(), Modifier.width(44.dp), style = number)
                        Text(line.sign.toString(), Modifier.width(22.dp).padding(start = 8.dp), style = Ink.code.copy(color = signColor))
                        Text(
                            remember(line) { colored(line.text.ifEmpty { " " }, code && line.sign != '-') },
                            Modifier.weight(1f),
                            style = Ink.code.copy(color = if (line.sign == '-') Ink.Text2 else Ink.Text1),
                        )
                    }
                }
            }
        }
    }
}
