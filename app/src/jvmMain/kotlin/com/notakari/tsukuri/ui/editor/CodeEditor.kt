package com.notakari.tsukuri.ui.editor

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import com.notakari.tsukuri.core.PrefsStore
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.notakari.tsukuri.ui.Appearance
import com.notakari.tsukuri.ui.Ink
import kotlinx.coroutines.launch

val CodeStyle: TextStyle get() = Ink.code.copy(color = Ink.Text1, fontSize = Appearance.codeSize.sp, lineHeight = (Appearance.codeSize * 1.55f).sp)

// What the editor asks the screen around it to do.
class EditorActions(
    val save: () -> Unit,
    val find: (replace: Boolean) -> Unit,
    val goToLine: () -> Unit,
    val findNext: (back: Boolean) -> Unit,
    val closeBars: () -> Unit,
)

// Colors code and marks find matches, drawn over the text without changing it.
private class Painter(private val file: OpenFile, private val find: FindState) : OutputTransformation {
    override fun TextFieldBuffer.transformOutput() {
        val text = asCharSequence()
        if ((file.isScript || file.isJson) && text.length < 600_000) {
            Highlight.tokens(text, file.isJson).forEach { addStyle(SpanStyle(color = it.kind.color), it.start, it.end) }
        }
        if (find.open) find.matches(text).take(5000).forEach { addStyle(SpanStyle(background = Ink.Mark), it.first, it.last + 1) }
    }
}

// A code editor: line numbers, colors, find marks and the keys people expect from one.
@Composable
fun CodeEditor(file: OpenFile, find: FindState, actions: EditorActions, focus: FocusRequester, modifier: Modifier = Modifier) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    var layout by remember(file) { mutableStateOf<(() -> TextLayoutResult?)?>(null) }
    val painter = remember(file, find) { Painter(file, find) }
    val completer = remember(file) { Completer() }
    val typing = remember(completer) { TypingHelp(completer) }
    LaunchedEffect(file, completer) {
        var lastText = file.state.text.toString()
        snapshotFlow { file.state.text.toString() to file.state.selection }.collect { (text, selection) ->
            val changed = text != lastText
            lastText = text
            when {
                completer.typed && selection.collapsed && PrefsStore.now.autocomplete && (file.isScript || file.isJson) -> {
                    completer.typed = false
                    completer.refresh(text, selection.start)
                }
                completer.open && changed && selection.collapsed -> completer.refresh(text, selection.start, force = selection.start > completer.start)
                completer.open -> completer.close()
            }
            completer.typed = false
        }
    }
    fun reveal(start: Int, end: Int = start) {
        file.state.edit { selection = TextRange(start.coerceIn(0, length), end.coerceIn(0, length)) }
        val result = layout?.invoke() ?: return
        val top = result.getLineTop(result.getLineForOffset(start.coerceIn(0, result.layoutInput.text.length)))
        if (top < scroll.value || top > scroll.value + scroll.viewportSize - 60) scope.launch { scroll.animateScrollTo((top - 140).toInt().coerceAtLeast(0)) }
    }
    LaunchedEffect(file, file.goTo) {
        val line = file.goTo ?: return@LaunchedEffect
        file.goTo = null
        reveal(Edits.offsetOfLine(file.state.text, line))
        focus.requestFocus()
    }
    LaunchedEffect(find.reveal) { find.reveal?.let { reveal(it.first, it.last + 1) } }
    val density = LocalDensity.current
    Box(modifier.background(Ink.Bg)) {
    Row(Modifier.fillMaxHeight()) {
        Gutter(file, scroll, layout, Modifier.width(58.dp).fillMaxHeight())
        BasicTextField(
            state = file.state,
            modifier = Modifier.weight(1f).fillMaxHeight().padding(start = 10.dp, end = 6.dp).focusRequester(focus)
                .onPreviewKeyEvent { completeKeys(it, file, completer) || keys(it, file, actions) },
            inputTransformation = typing,
            textStyle = CodeStyle,
            cursorBrush = SolidColor(Ink.Accent),
            lineLimits = TextFieldLineLimits.MultiLine(),
            scrollState = scroll,
            onTextLayout = { getResult -> layout = getResult },
            outputTransformation = painter,
        )
    }
        if (completer.open) {
            val result = layout?.invoke()
            val at = completer.start.coerceIn(0, file.state.text.length)
            if (result != null && result.layoutInput.text.length == file.state.text.length) {
                val rect = result.getCursorRect(at)
                val x = with(density) { (68.dp).roundToPx() } + rect.left.toInt()
                val y = (rect.bottom - scroll.value).toInt() + with(density) { 2.dp.roundToPx() }
                CompleteList(completer, { item -> completer.accept(file.state, item); focus.requestFocus() }, Modifier.offset { IntOffset(x, y) })
            }
        }
    }
}

// Keys the open suggestion list takes before the editor sees them.
private fun completeKeys(event: KeyEvent, file: OpenFile, completer: Completer): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val ctrl = event.isCtrlPressed || event.isMetaPressed
    if (ctrl && event.key == Key.Spacebar) {
        completer.refresh(file.state.text, file.state.selection.start, force = true)
        return true
    }
    if (!completer.open) return false
    when (event.key) {
        Key.DirectionDown -> completer.move(1)
        Key.DirectionUp -> completer.move(-1)
        Key.PageDown -> completer.move(8)
        Key.PageUp -> completer.move(-8)
        Key.Enter, Key.NumPadEnter, Key.Tab -> completer.accept(file.state)
        Key.Escape -> completer.close()
        Key.DirectionLeft, Key.DirectionRight, Key.MoveHome, Key.MoveEnd -> {
            completer.close()
            return false
        }
        else -> return false
    }
    return true
}

private fun keys(event: KeyEvent, file: OpenFile, actions: EditorActions): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val ctrl = event.isCtrlPressed || event.isMetaPressed
    val state = file.state
    when {
        ctrl && event.key == Key.S -> actions.save()
        ctrl && event.key == Key.F -> actions.find(false)
        ctrl && event.key == Key.H -> actions.find(true)
        ctrl && event.key == Key.G -> actions.goToLine()
        ctrl && event.key == Key.Slash -> Edits.toggleComment(state)
        ctrl && event.key == Key.D -> Edits.duplicateLine(state)
        event.isAltPressed && event.key == Key.DirectionUp -> Edits.moveLines(state, down = false)
        event.isAltPressed && event.key == Key.DirectionDown -> Edits.moveLines(state, down = true)
        event.key == Key.F3 -> actions.findNext(event.isShiftPressed)
        event.key == Key.Escape -> actions.closeBars()
        event.key == Key.Tab && !ctrl -> Edits.indent(state, out = event.isShiftPressed)
        event.key == Key.Enter && !ctrl && !event.isShiftPressed && !event.isAltPressed -> Edits.newLine(state)
        else -> return false
    }
    return true
}

// Line numbers beside the text, the line with the cursor brighter and a syntax problem in red.
@Composable
private fun Gutter(file: OpenFile, scroll: ScrollState, layout: (() -> TextLayoutResult?)?, modifier: Modifier) {
    val measurer = rememberTextMeasurer(cacheSize = 256)
    Box(
        modifier.background(Ink.Surface).drawBehind {
            val result = layout?.invoke() ?: return@drawBehind
            val text = file.state.text
            if (result.layoutInput.text.length != text.length) return@drawBehind
            val top = scroll.value.toFloat()
            val first = result.getLineForVerticalPosition(top)
            val last = result.getLineForVerticalPosition(top + size.height)
            var number = 1
            val firstStart = result.getLineStart(first)
            for (i in 0 until firstStart) if (text[i] == '\n') number++
            val cursorLine = Edits.lineOf(text, file.state.selection.start)
            val problemLine = file.problem?.line
            for (visual in first..last) {
                val start = result.getLineStart(visual)
                if (visual > first && text.getOrNull(start - 1) == '\n') number++
                if (visual != first && text.getOrNull(start - 1) != '\n') continue
                val color = when (number) {
                    problemLine -> Ink.Bad
                    cursorLine -> Ink.Text1
                    else -> Ink.Text3
                }
                val label = measurer.measure(number.toString(), CodeStyle.copy(color = color, fontSize = (Appearance.codeSize - 1).sp))
                val y = result.getLineTop(visual) - top + (result.getLineBottom(visual) - result.getLineTop(visual) - label.size.height) / 2
                drawText(label, topLeft = Offset(size.width - label.size.width - 10.dp.toPx(), y))
                if (number == problemLine) drawCircle(Ink.Bad, 3.dp.toPx(), Offset(8.dp.toPx(), y + label.size.height / 2))
            }
        },
    )
}

// The find and replace bar: what to look for, how, and which match is picked.
class FindState {
    var open by mutableStateOf(false)
    var replacing by mutableStateOf(false)
    var query by mutableStateOf("")
    var replacement by mutableStateOf("")
    var matchCase by mutableStateOf(false)
    var regex by mutableStateOf(false)
    var reveal by mutableStateOf<IntRange?>(null)

    fun pattern(): Regex? {
        if (query.isEmpty()) return null
        val options = if (matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE)
        return runCatching { Regex(if (regex) query else Regex.escape(query), options) }.getOrNull()
    }

    fun matches(text: CharSequence): List<IntRange> =
        pattern()?.findAll(text)?.map { it.range }?.filter { !it.isEmpty() }?.take(20_000)?.toList().orEmpty()

    fun next(file: OpenFile, back: Boolean) {
        val all = matches(file.state.text)
        if (all.isEmpty()) return
        val at = file.state.selection.min
        reveal = if (back) all.lastOrNull { it.first < at } ?: all.last() else all.firstOrNull { it.first > at } ?: all.first()
    }

    fun replaceOne(file: OpenFile) {
        val hit = matches(file.state.text).firstOrNull { it.first == file.state.selection.min && it.last + 1 == file.state.selection.max }
        if (hit == null) return next(file, back = false)
        val pattern = pattern() ?: return
        val text = file.state.text.substring(hit.first, hit.last + 1)
        val with = if (regex) pattern.replace(text, replacement) else replacement
        file.state.edit { replace(hit.first, hit.last + 1, with) }
        next(file, back = false)
    }

    fun replaceAll(file: OpenFile): Int {
        val pattern = pattern() ?: return 0
        val text = file.state.text.toString()
        val count = pattern.findAll(text).count()
        if (count == 0) return 0
        val changed = if (regex) pattern.replace(text, replacement) else pattern.replace(text) { replacement }
        file.state.edit { replace(0, length, changed) }
        return count
    }
}
