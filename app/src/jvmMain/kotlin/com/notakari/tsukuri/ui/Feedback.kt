package com.notakari.tsukuri.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

// A hover state for anything clickable, with the fill it should take.
class Hover {
    val source = MutableInteractionSource()

    @Composable
    fun fill(rest: Color, hovered: Color): Color {
        val on by source.collectIsHoveredAsState()
        return animateColorAsState(if (on) hovered else rest, tween(110), label = "hover").value
    }

    @Composable
    fun isOn(): Boolean = source.collectIsHoveredAsState().value
}

@Composable
fun rememberHover(): Hover = remember { Hover() }

// The small dark label shown when the mouse rests on something.
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Tip(text: String, below: Boolean = false, content: @Composable () -> Unit) {
    TooltipArea(
        tooltip = {
            Text(
                text,
                Modifier.shadow(6.dp, Corner).clip(Corner).background(Ink.Neutral).border(1.dp, Ink.Line2, Corner).padding(horizontal = 8.dp, vertical = 4.dp),
                style = Ink.small.copy(color = Ink.Text1),
            )
        },
        delayMillis = 350,
        tooltipPlacement = TooltipPlacement.CursorPoint(offset = if (below) DpOffset(0.dp, 18.dp) else DpOffset(16.dp, 0.dp)),
        content = content,
    )
}

// A square icon button with a hover fill and a tip.
@Composable
fun IconAction(icon: ImageVector, label: String, tint: Color = Ink.Text2, enabled: Boolean = true, size: Int = 28, onClick: () -> Unit) {
    val hover = rememberHover()
    Tip(label, below = true) {
        Box(
            Modifier.size(size.dp).clip(Corner).background(hover.fill(Color.Transparent, if (enabled) Ink.Neutral else Color.Transparent))
                .hoverable(hover.source).clickable(enabled = enabled, onClickLabel = label, onClick = onClick).pointerHoverIcon(PointerIcon.Hand),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, Modifier.size((size * 0.57f).dp), tint = if (enabled) tint else Ink.Line2)
        }
    }
}

// What a screen or a pane shows while it has nothing: an icon, a line saying so and what to do next.
@Composable
fun EmptyState(icon: ImageVector, title: String, hint: String, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 440.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(44.dp).clip(Corner).background(Ink.Accent.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(22.dp), tint = Ink.Accent)
            }
            Text(title, Modifier.padding(top = 6.dp), style = Ink.body.copy(fontWeight = FontWeight.Medium))
            Text(hint, style = Ink.small.copy(color = Ink.Text3, textAlign = TextAlign.Center))
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
        }
    }
}

// The notice of the app, shown over any screen and gone after a while.
@Composable
fun BoxScope.Toast(app: AppState) {
    var shown by remember { mutableStateOf("") }
    val text = app.notice
    if (text != null) shown = text
    LaunchedEffect(text) {
        if (text != null) {
            delay(if (text.length > 80) 9000 else 6000)
            if (app.notice == text) app.notice = null
        }
    }
    val bad = shown.startsWith("Could not") || shown.contains("failed", ignoreCase = true)
    AnimatedVisibility(
        text != null,
        Modifier.align(Alignment.BottomEnd).padding(16.dp),
        enter = fadeIn(tween(140)) + slideInVertically(tween(180)) { it / 2 },
        exit = fadeOut(tween(160)) + slideOutVertically(tween(160)) { it / 2 },
    ) {
        Row(
            Modifier.widthIn(max = 460.dp).shadow(12.dp, Corner).clip(Corner).background(Ink.Raised)
                .border(1.dp, if (bad) Ink.Bad.copy(alpha = 0.5f) else Ink.Line2, Corner).padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(if (bad) Icons.Outlined.ErrorOutline else Icons.Outlined.Info, null, Modifier.size(16.dp), tint = if (bad) Ink.Bad else Ink.Accent)
            Text(shown, Modifier.weight(1f, fill = false).padding(vertical = 6.dp), style = Ink.body, maxLines = 4)
            IconAction(Icons.Outlined.Close, "Close", Ink.Text3) { app.notice = null }
        }
    }
}
