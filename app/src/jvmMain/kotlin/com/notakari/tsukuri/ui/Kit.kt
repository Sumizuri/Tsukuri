package com.notakari.tsukuri.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// The tones a pill can take.
enum class Tone(val fg: Color, val bg: Color) {
    Ok(Ink.Ok, Ink.Ok.copy(alpha = 0.13f)),
    Bad(Ink.Bad, Ink.Bad.copy(alpha = 0.13f)),
    Warn(Ink.Warn, Ink.Warn.copy(alpha = 0.14f)),
    Accent(Ink.Accent, Ink.Accent.copy(alpha = 0.14f)),
    Off(Ink.Text2, Ink.Neutral),
}

val Corner = RoundedCornerShape(8.dp)

@Composable
fun Pill(text: String, tone: Tone, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.clip(Corner).background(tone.bg).padding(horizontal = 8.dp, vertical = 2.dp),
        style = Ink.label.copy(color = tone.fg),
        maxLines = 1,
    )
}

@Composable
fun Label(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(bottom = 6.dp), style = Ink.label)
}

@Composable
fun Mono(text: String, modifier: Modifier = Modifier, color: Color = Ink.Text1, maxLines: Int = Int.MAX_VALUE) {
    Text(text, modifier, style = Ink.code.copy(color = color), maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Body(text: String, modifier: Modifier = Modifier, color: Color = Ink.Text1, maxLines: Int = Int.MAX_VALUE) {
    Text(text, modifier, style = Ink.body.copy(color = color), maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Panel(modifier: Modifier = Modifier, padding: Dp = 10.dp, border: Color = Ink.Line, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.clip(Corner).border(1.dp, border, Corner).padding(padding), content = content)
}

@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier, color: Color = Ink.Text1) {
    Column(modifier.clip(Corner).background(Ink.Neutral).padding(10.dp)) {
        Text(label, style = Ink.label)
        Text(value, style = TextStyle(color = color, fontSize = 22.sp, fontWeight = FontWeight.Medium))
    }
}

@Composable
fun KitButton(
    text: String,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val fg = if (!enabled) Ink.Text3 else if (primary) Ink.Bg else Ink.Text1
    val hover = rememberHover()
    val fill = when {
        primary && enabled -> hover.fill(Ink.Accent, Ink.AccentHover)
        primary -> Ink.Neutral
        enabled -> hover.fill(Color.Transparent, Ink.Neutral)
        else -> Color.Transparent
    }
    Row(
        modifier
            .clip(Corner)
            .background(fill)
            .then(if (primary) Modifier else Modifier.border(1.dp, if (enabled && hover.isOn()) Ink.Text3 else Ink.Line2, Corner))
            .hoverable(hover.source)
            .clickable(enabled = enabled, onClick = onClick)
            .pointerHoverIcon(PointerIcon.Hand)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(15.dp), tint = fg)
        Text(text, style = Ink.small.copy(color = fg), maxLines = 1)
    }
}


@Composable
fun Switch(label: String, checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Row(modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Body(label, Modifier.weight(1f))
        Pill(if (checked) "on" else "off", if (checked) Tone.Accent else Tone.Off)
    }
}

@Composable
fun ScreenBar(icon: ImageVector, title: String, subtitle: String = "", trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, Modifier.size(16.dp), tint = Ink.Text2)
        Text(title, style = Ink.body.copy(fontWeight = FontWeight.Medium))
        if (subtitle.isNotEmpty()) Text(subtitle, style = Ink.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Box(Modifier.weight(1f))
        trailing()
    }
    HLine()
}

@Composable
fun HLine(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Ink.Line))
}

@Composable
fun Choice(text: String, picked: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val hover = rememberHover()
    Text(
        text,
        modifier
            .clip(Corner)
            .background(if (picked) Ink.Picked else hover.fill(Color.Transparent, Ink.Neutral))
            .hoverable(hover.source)
            .clickable(onClick = onClick)
            .padding(PaddingValues(horizontal = 8.dp, vertical = 5.dp)),
        style = Ink.small.copy(color = if (picked) Ink.Text1 else Ink.Text2),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    mono: Boolean = false,
    singleLine: Boolean = true,
    onDone: (() -> Unit)? = null,
) {
    val style = if (mono) Ink.code else Ink.body
    val state = rememberTextFieldState(value)
    val latest by rememberUpdatedState(onChange)
    LaunchedEffect(value) { if (state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value) }
    LaunchedEffect(state) { snapshotFlow { state.text.toString() }.collect { latest(it) } }
    BasicTextField(
        state = state,
        modifier = modifier,
        textStyle = style,
        cursorBrush = SolidColor(Ink.Accent),
        lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(),
        keyboardOptions = KeyboardOptions(imeAction = if (onDone != null) ImeAction.Done else ImeAction.Default),
        onKeyboardAction = { onDone?.invoke() },
        decorator = { inner ->
            Box(Modifier.clip(Corner).background(Ink.Raised).border(1.dp, Ink.Line2, Corner).padding(horizontal = 8.dp, vertical = 6.dp)) {
                if (state.text.isEmpty()) Text(placeholder, style = style.copy(color = Ink.Text3), maxLines = 1)
                inner()
            }
        },
    )
}
