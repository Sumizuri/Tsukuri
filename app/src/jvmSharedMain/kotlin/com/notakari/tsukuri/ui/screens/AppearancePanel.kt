package com.notakari.tsukuri.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.notakari.tsukuri.core.Platform
import com.notakari.tsukuri.core.PrefsStore
import com.notakari.tsukuri.ui.Appearance
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.settings.Setting

// Fonts of Windows, Mac and Linux. Only the ones this computer has are shown.
private val UiFonts = listOf(
    "Segoe UI", "Segoe UI Variable Text", "SF Pro Text", "Helvetica Neue", "Inter", "Roboto", "Noto Sans", "Ubuntu", "Cantarell", "DejaVu Sans", "Arial", "Verdana",
)
private val CodeFonts = listOf(
    "Cascadia Code", "Cascadia Mono", "SF Mono", "Menlo", "JetBrains Mono", "Fira Code", "Consolas", "Ubuntu Mono", "DejaVu Sans Mono", "Source Code Pro", "Courier New",
)

// Sizes and the app font. Every change shows at once.
@Composable
fun LookSettings() {
    val p by PrefsStore.prefs.collectAsState()
    Steps("Size of everything", "Buttons, spacing and text together.", p.uiScale, listOf(90, 100, 110, 125, 140, 160)) { v -> PrefsStore.update { it.copy(uiScale = v) } }
    Steps("Text size", "Only the text, on top of the size above.", p.textScale, listOf(90, 100, 110, 120, 135, 150)) { v -> PrefsStore.update { it.copy(textScale = v) } }
    FontPick("App font", p.uiFont, UiFonts, code = false) { v -> PrefsStore.update { it.copy(uiFont = v) } }
}

// The font and size of code, with a line to see them.
@Composable
fun CodeLookSettings() {
    val p by PrefsStore.prefs.collectAsState()
    FontPick("Editor font", p.codeFont, CodeFonts, code = true) { v -> PrefsStore.update { it.copy(codeFont = v) } }
    Setting("Editor text size") {
        listOf(11, 12, 13, 14, 15, 16, 18, 20).forEach { s -> Choice("$s", p.codeSize == s) { PrefsStore.update { it.copy(codeSize = s) } } }
    }
    Text("const title = \$('h1').first().text().trim();", style = Ink.code.copy(fontSize = Appearance.codeSize.sp), modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
private fun Steps(label: String, about: String, value: Int, steps: List<Int>, set: (Int) -> Unit) {
    Setting(label, about) { steps.forEach { s -> Choice("$s%", value == s) { set(s) } } }
}

// The fonts of the list that this computer has, the default, and a field for any other installed font.
@Composable
private fun FontPick(label: String, value: String, wanted: List<String>, code: Boolean, set: (String) -> Unit) {
    val have = if (Platform.phone) Appearance.installed else wanted.filter { it in Appearance.installed }
    Setting(label, if (Platform.phone) "Pick one of the families this phone has." else "Pick one, or type the name of any font this computer has.", wide = true) {
        Column(Modifier.fillMaxWidth()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Choice("Default", value.isBlank()) { set("") }
                have.forEach { name -> Choice(name, value == name) { set(name) } }
            }
            if (!Platform.phone) Field(value, set, Modifier.fillMaxWidth().padding(top = 4.dp), placeholder = "Any installed font name", mono = code)
            if (value.isNotBlank() && value !in Appearance.installed) {
                Body("There is no font named $value here", color = Ink.Warn)
            } else if (value.isNotBlank()) {
                Text("The quick brown fox, 0123456789", style = Ink.small.copy(fontFamily = com.notakari.tsukuri.ui.systemFont(value), color = Ink.Text1))
            }
        }
    }
}
