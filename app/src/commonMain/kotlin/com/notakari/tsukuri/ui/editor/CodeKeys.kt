package com.notakari.tsukuri.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.notakari.tsukuri.ui.HLine
import com.notakari.tsukuri.ui.Ink

private val Signs = listOf("Tab" to "  ", "( )" to "()", "{ }" to "{}", "[ ]" to "[]", "' '" to "''", "` `" to "``", "$" to "$", "." to ".", ";" to ";", "=" to "=", "=>" to " => ", "\"" to "\"", "<" to "<", ">" to ">", "/" to "/", "_" to "_", "|" to "|", "&" to "&", "!" to "!", "?" to "?", ":" to ":")

// The signs of code in one row above the keyboard, where a phone hides them behind two taps.
@Composable
fun CodeKeys(file: OpenFile) {
    HLine()
    Row(Modifier.fillMaxWidth().background(Ink.Surface).horizontalScroll(rememberScrollState())) {
        Signs.forEach { (name, text) ->
            Text(name, Modifier.clickable { file.state.put(text) }.padding(horizontal = 14.dp, vertical = 11.dp), style = Ink.code)
        }
    }
}

// Writes at the cursor. A pair goes around the marked text, or leaves the cursor in its middle.
private fun TextFieldState.put(text: String) = edit {
    val from = selection.min
    val to = selection.max
    val pair = text.length == 2 && text.isNotBlank()
    if (pair) {
        replace(to, to, text.drop(1))
        replace(from, from, text.take(1))
        selection = TextRange(from + 1, to + 1)
    } else {
        replace(from, to, text)
        selection = TextRange(from + text.length)
    }
}
