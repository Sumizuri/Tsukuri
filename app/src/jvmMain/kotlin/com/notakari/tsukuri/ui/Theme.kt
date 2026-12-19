package com.notakari.tsukuri.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.platform.SystemFont
import androidx.compose.ui.unit.Density
import com.notakari.tsukuri.core.Prefs
import com.notakari.tsukuri.core.PrefsStore
import java.awt.GraphicsEnvironment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp

// The colors of the dark developer look from the mockups.
object Ink {
    val Bg = Color(0xFF111214)
    val Surface = Color(0xFF18191C)
    val Raised = Color(0xFF1D1F23)
    val Line = Color(0xFF2A2C31)
    val Line2 = Color(0xFF3A3D44)
    val Picked = Color(0xFF2A2C31)
    val Neutral = Color(0xFF202227)
    val Text1 = Color(0xFFECECEF)
    val Text2 = Color(0xFFA2A5AD)
    val Text3 = Color(0xFF73767E)
    val Accent = Color(0xFF6EA8FE)
    val AccentHover = Color(0xFF8DBBFF)
    val Ok = Color(0xFF5BD49A)
    val Bad = Color(0xFFFF7B7B)
    val Warn = Color(0xFFF2C14E)
    val Mark = Color(0x38F2C14E)

    // Read on every use, so a font picked in Appearance shows at once.
    val mono: FontFamily get() = Appearance.codeFamily
    val body: TextStyle get() = TextStyle(color = Text1, fontSize = 13.sp, lineHeight = 19.sp, fontFamily = Appearance.uiFamily)
    val small: TextStyle get() = TextStyle(color = Text2, fontSize = 12.sp, lineHeight = 17.sp, fontFamily = Appearance.uiFamily)
    val label: TextStyle get() = TextStyle(color = Text3, fontSize = 11.sp, lineHeight = 15.sp, fontFamily = Appearance.uiFamily)
    val code: TextStyle get() = TextStyle(color = Text1, fontSize = 12.sp, lineHeight = 18.sp, fontFamily = mono)
}

// The fonts and sizes picked in Appearance, kept as state so every text that reads them follows a change.
object Appearance {
    var uiFamily: FontFamily? by mutableStateOf(null)
        private set
    var codeFamily: FontFamily by mutableStateOf(FontFamily.Monospace)
        private set
    var codeSize: Int by mutableIntStateOf(13)
        private set

    // The font families on this computer, for the pickers.
    val installed: List<String> by lazy { GraphicsEnvironment.getLocalGraphicsEnvironment().availableFontFamilyNames.toList() }

    internal fun follow(prefs: Prefs) {
        uiFamily = familyOf(prefs.uiFont)
        codeFamily = familyOf(prefs.codeFont) ?: FontFamily.Monospace
        codeSize = prefs.codeSize.coerceIn(9, 28)
    }

    @OptIn(ExperimentalTextApi::class)
    private fun familyOf(name: String): FontFamily? =
        name.trim().takeIf { it.isNotEmpty() && it in installed }?.let { FontFamily(SystemFont(it)) }
}

@Composable
fun TsukuriTheme(content: @Composable () -> Unit) {
    val prefs by PrefsStore.prefs.collectAsState()
    SideEffect { Appearance.follow(prefs) }
    val base = LocalDensity.current
    val density = remember(base, prefs.uiScale, prefs.textScale) {
        Density(base.density * prefs.uiScale.coerceIn(75, 200) / 100f, base.fontScale * prefs.textScale.coerceIn(75, 200) / 100f)
    }
    val scheme = darkColorScheme(
        primary = Ink.Accent,
        onPrimary = Ink.Bg,
        background = Ink.Bg,
        surface = Ink.Surface,
        surfaceVariant = Ink.Raised,
        onSurface = Ink.Text1,
        onSurfaceVariant = Ink.Text2,
        outline = Ink.Line2,
        outlineVariant = Ink.Line,
        error = Ink.Bad,
        surfaceContainer = Ink.Raised,
        surfaceContainerHigh = Ink.Raised,
        surfaceContainerHighest = Ink.Neutral,
    )
    CompositionLocalProvider(LocalDensity provides density) { MaterialTheme(colorScheme = scheme, content = content) }
}
