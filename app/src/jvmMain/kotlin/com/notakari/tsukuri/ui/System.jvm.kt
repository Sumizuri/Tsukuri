package com.notakari.tsukuri.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.SystemFont
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import java.awt.GraphicsEnvironment

actual fun installedFonts(): List<String> = GraphicsEnvironment.getLocalGraphicsEnvironment().availableFontFamilyNames.toList()

@OptIn(ExperimentalTextApi::class)
actual fun systemFont(name: String): FontFamily? = FontFamily(SystemFont(name))

@OptIn(ExperimentalFoundationApi::class)
@Composable
actual fun Tip(text: String, below: Boolean, content: @Composable () -> Unit) {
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
