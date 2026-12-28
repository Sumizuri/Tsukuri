package com.notakari.tsukuri.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.notakari.tsukuri.core.Platform
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.HLine
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.LocalNarrow
import com.notakari.tsukuri.ui.Panel
import com.notakari.tsukuri.ui.Pill
import com.notakari.tsukuri.ui.ScreenBar
import com.notakari.tsukuri.ui.Tone
import com.notakari.tsukuri.ui.screens.CodeLookSettings
import com.notakari.tsukuri.ui.screens.LookSettings

// One page of settings. Words lists every setting on it, so search finds the page by any of them.
private class Section(val title: String, val icon: ImageVector, val about: String, val words: String, val content: @Composable ColumnScope.(AppState) -> Unit)

private val Sections = listOfNotNull(
    Section("Appearance", Icons.Outlined.Palette, "Sizes, fonts and the screen Tsukuri opens on.", "size scale zoom text font start screen open on") { LookSettings(); StartSettings() },
    Section("Editor", Icons.Outlined.Code, "Typing help, indent, saving and the code font.", "autocomplete suggestions complete words brackets quotes close tab indent spaces auto save run again file changes font size keys shortcuts") {
        CodeLookSettings()
        EditorSettings()
    },
    Section("Checks and schedule", Icons.Outlined.Schedule, "Checking every source, by hand or on a timer.", "timer schedule hours parallel at once full check retry tray") { ScheduleSettings() },
    Section("Alerts", Icons.Outlined.NotificationsActive, "Who hears about a source that breaks or works again.", "notice notification broken fixed ntfy discord webhook test") { AlertSettings(it) },
    Section("Engine", Icons.Outlined.Memory, "How sources run: which app to act like, time limits, requests and extensions.", "act like sumizuri boundless timeout call source user agent requests network log keep extension jar signer signature trust key check") { EngineSettings() },
    Section("Browser", Icons.Outlined.Language, "The hidden browser for bot checks and executeInWebView.", "browser helper hashiri-web sumizuri-web webview bot check cloudflare edge") { BrowserSettings() },
    Section("Files and data", Icons.Outlined.Folder, "Where your files and Tsukuri's own data live.", "folder workspace repositories sources extensions sort tidy organize data backups settings file reset export import save load") { DataSettings() },
    Section("AI and command line", Icons.Outlined.SmartToy, "Local access for AI tools and scripts, on this computer only.", "mcp ai claude command line cli tools scripts") { AccessSettings() }.takeIf { !Platform.phone },
    Section("About", Icons.Outlined.Info, "Versions and paths.", "version java about paths license") { AboutSettings() },
)

@Composable
fun SettingsScreen(app: AppState) {
    var picked by rememberSaveable { mutableStateOf(Sections.first().title) }
    var query by rememberSaveable { mutableStateOf("") }
    val words = query.lowercase().split(' ').filter { it.isNotBlank() }
    val found = if (words.isEmpty()) Sections else Sections.filter { s -> "${s.title} ${s.about} ${s.words}".lowercase().let { all -> words.all { it in all } } }
    Column(Modifier.fillMaxSize()) {
        ScreenBar(Icons.Outlined.Settings, "Settings", "every option, saved as you change it") {
            Field(query, { query = it }, Modifier.width(280.dp), placeholder = "Search settings")
        }
        val narrow = LocalNarrow.current
        if (narrow) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Sections.forEach { s -> Choice(s.title, if (words.isEmpty()) s.title == picked else s in found) { picked = s.title; query = "" } }
            }
            HLine()
        }
        Row(Modifier.fillMaxSize()) {
            if (!narrow) {
                Column(Modifier.width(220.dp).fillMaxHeight().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Sections.forEach { s ->
                        val on = s in found
                        val current = words.isEmpty() && s.title == picked
                        Row(
                            Modifier.fillMaxWidth().clip(Corner).background(if (current) Ink.Picked else Color.Transparent)
                                .clickable { picked = s.title; query = "" }.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(s.icon, null, Modifier.size(17.dp), tint = if (current) Ink.Accent else if (on) Ink.Text2 else Ink.Line2)
                            Text(s.title, style = Ink.body.copy(color = if (current) Ink.Text1 else if (on) Ink.Text2 else Ink.Text3))
                        }
                    }
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(Ink.Line))
            }
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = if (narrow) 14.dp else 22.dp, vertical = 16.dp)) {
                val shown = if (words.isEmpty()) Sections.filter { it.title == picked } else found
                if (shown.isEmpty()) Body("No setting matches \"$query\".", color = Ink.Text3)
                shown.forEach { s ->
                    Column(Modifier.widthIn(max = 860.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(s.icon, null, Modifier.size(20.dp), tint = Ink.Accent)
                            Text(s.title, style = Ink.body.copy(fontSize = Ink.body.fontSize * 1.35f))
                            if (words.isNotEmpty()) Pill("matches", Tone.Accent)
                        }
                        Body(s.about, Modifier.padding(top = 2.dp, bottom = 10.dp), color = Ink.Text2)
                        Panel(Modifier.fillMaxWidth(), padding = 14.dp) { s.content(this, app) }
                        Spacer(Modifier.height(22.dp))
                    }
                }
            }
        }
    }
}

// One setting: its name and what it does on the left, the control on the right. Wide puts the control under it.
@Composable
fun Setting(title: String, about: String = "", wide: Boolean = false, beside: Boolean = false, control: @Composable RowScope.() -> Unit) {
    if (!wide && !beside && LocalNarrow.current) {
        Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
            Body(title)
            if (about.isNotBlank()) Body(about, color = Ink.Text3)
            FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { control() }
        }
    } else if (wide) {
        Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
            Body(title)
            if (about.isNotBlank()) Body(about, color = Ink.Text3)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), content = control)
        }
    } else {
        Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Body(title)
                if (about.isNotBlank()) Body(about, color = Ink.Text3)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp), content = control)
        }
    }
}

// An on or off setting. The whole row is the switch.
@Composable
fun Toggle(title: String, about: String = "", checked: Boolean, onChange: (Boolean) -> Unit) {
    Box(Modifier.fillMaxWidth().clip(Corner).clickable { onChange(!checked) }) {
        Setting(title, about, beside = true) { Pill(if (checked) "on" else "off", if (checked) Tone.Accent else Tone.Off) }
    }
}

// A thin line between groups inside one page, with a small heading.
@Composable
fun Group(title: String) {
    HLine(Modifier.padding(top = 10.dp, bottom = 8.dp))
    Text(title.uppercase(), style = Ink.label.copy(color = Ink.Text3))
}
