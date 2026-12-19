package com.notakari.tsukuri.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.notakari.tsukuri.core.Alerts
import com.notakari.hashiri.browser.webHelperName
import com.notakari.tsukuri.core.Browser
import com.notakari.tsukuri.core.PrefsStore
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Mono
import com.notakari.tsukuri.ui.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val StartScreens = listOf(Screen.Start, Screen.Sources, Screen.Editor, Screen.Blocks, Screen.Playground, Screen.CheckAll)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StartSettings() {
    val p by PrefsStore.prefs.collectAsState()
    Setting("Open on", "The screen Tsukuri shows first, with the last repository open.", wide = true) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            StartScreens.forEach { s -> Choice(s.title, p.startScreen == s.name) { PrefsStore.update { it.copy(startScreen = s.name) } } }
        }
    }
}

private val EditorKeys = listOf(
    "Ctrl Space" to "Show suggestions", "Enter or Tab" to "Put the picked suggestion in", "Ctrl S" to "Save", "Ctrl F" to "Find",
    "Ctrl H" to "Find and replace", "F3, Shift F3" to "Next and last match", "Ctrl G" to "Go to a line", "Ctrl /" to "Comment lines",
    "Ctrl D" to "Copy the line below", "Alt Up, Alt Down" to "Move lines", "Tab, Shift Tab" to "Indent and unindent", "Ctrl K" to "Command palette, anywhere",
)

@Composable
fun EditorSettings() {
    val p by PrefsStore.prefs.collectAsState()
    Group("Typing help")
    Toggle("Suggestions while typing", com.notakari.tsukuri.ui.Keys.say("App, cheerio, CryptoJS, source methods and JavaScript words. Ctrl Space shows them any time."), p.autocomplete) { on -> PrefsStore.update { it.copy(autocomplete = on) } }
    Toggle("Suggest words from the file", "Names already used in the open file join the list.", p.fileWords) { on -> PrefsStore.update { it.copy(fileWords = on) } }
    Toggle("Close brackets and quotes", "Typing ( [ { or a quote adds the closing one.", p.autoClose) { on -> PrefsStore.update { it.copy(autoClose = on) } }
    Setting("Indent", "Spaces for one step of Tab and new lines.") {
        listOf(2, 4).forEach { n -> Choice("$n spaces", p.tabSize == n) { PrefsStore.update { it.copy(tabSize = n) } } }
    }
    Group("Saving and running")
    Setting("Save by itself", "Saves the file after you stop typing.") {
        listOf(0 to "Off", 1 to "1 s", 3 to "3 s", 10 to "10 s").forEach { (s, name) -> Choice(name, p.autoSaveSeconds == s) { PrefsStore.update { it.copy(autoSaveSeconds = s) } } }
    }
    Toggle("Run again when the file changes", "The Playground runs the method again after every save.", p.watchFile) { on -> PrefsStore.update { it.copy(watchFile = on) } }
    Group("Keys")
    EditorKeys.forEach { (rawKey, what) ->
        val key = com.notakari.tsukuri.ui.Keys.say(rawKey)
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Mono(key, Modifier.width(170.dp), color = Ink.Accent)
            Body(what, color = Ink.Text2)
        }
    }
}

@Composable
fun ScheduleSettings() {
    val p by PrefsStore.prefs.collectAsState()
    Toggle("Check all sources on a timer", "Uses the last opened repository: ${p.lastRepo ?: "none yet"}", p.scheduleOn) { on -> PrefsStore.update { it.copy(scheduleOn = on) } }
    Setting("Every") { listOf(1, 3, 6, 12, 24).forEach { h -> Choice("$h h", p.scheduleHours == h) { PrefsStore.update { it.copy(scheduleHours = h) } } } }
    Setting("Sources at once", "More is faster but sends more requests together.") {
        listOf(2, 4, 8, 16, 24).forEach { n -> Choice("$n", p.parallel == n) { PrefsStore.update { it.copy(parallel = n) } } }
    }
    Toggle("Full check", "Every method, feed and setting, not only search.", p.fullCheckAll) { on -> PrefsStore.update { it.copy(fullCheckAll = on) } }
    Toggle("Try a failed source once more", "Before calling it broken, so one slow answer does not count.", p.retryFailed) { on -> PrefsStore.update { it.copy(retryFailed = on) } }
    Toggle("Keep running in the tray", "When the window closes and the timer is on.", p.keepInTray) { on -> PrefsStore.update { it.copy(keepInTray = on) } }
}

@Composable
fun AlertSettings(app: AppState) {
    val p by PrefsStore.prefs.collectAsState()
    var test by remember { mutableStateOf<String?>(null) }
    Toggle("A source newly breaks", checked = p.noticeBroken) { on -> PrefsStore.update { it.copy(noticeBroken = on) } }
    Toggle("A broken source works again", checked = p.noticeFixed) { on -> PrefsStore.update { it.copy(noticeFixed = on) } }
    Group("Also send to")
    Body("Desktop notices always go out. These are extra.", color = Ink.Text3)
    Field(p.ntfyUrl, { v -> PrefsStore.update { it.copy(ntfyUrl = v) } }, Modifier.fillMaxWidth().padding(top = 6.dp), placeholder = "ntfy topic address, such as https://ntfy.sh/my-topic", mono = true)
    Field(p.discordWebhook, { v -> PrefsStore.update { it.copy(discordWebhook = v) } }, Modifier.fillMaxWidth().padding(top = 6.dp), placeholder = "Discord webhook address", mono = true)
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        KitButton("Send a test notice", Icons.AutoMirrored.Outlined.Send) {
            app.scope.launch {
                val problems = withContext(Dispatchers.IO) { Alerts.send("Tsukuri test", "Alerts work. Broken sources will show like this.") }
                test = if (problems.isEmpty()) "Sent" else problems.joinToString()
            }
        }
        test?.let { Body(it, color = if (it == "Sent") Ink.Ok else Ink.Bad) }
    }
}

@Composable
fun EngineSettings() {
    val p by PrefsStore.prefs.collectAsState()
    Setting("Act like", if (p.actLike == "sumizuri") "No atob, and a multi select reaches the source as en,pl." else "atob is there, and a multi select reaches the source as [\"en\",\"pl\"].") {
        Choice("Sumizuri", p.actLike == "sumizuri") { PrefsStore.update { it.copy(actLike = "sumizuri") } }
        Choice("Boundless", p.actLike == "boundless") { PrefsStore.update { it.copy(actLike = "boundless") } }
    }
    Setting("One call may take") { listOf(30, 60, 120).forEach { s -> Choice("$s s", p.callTimeoutSeconds == s) { PrefsStore.update { it.copy(callTimeoutSeconds = s) } } } }
    Setting("One source check may take") { listOf(90, 180, 300).forEach { s -> Choice("$s s", p.sourceTimeoutSeconds == s) { PrefsStore.update { it.copy(sourceTimeoutSeconds = s) } } } }
    Setting("Requests kept in Network", "Older ones drop off the list.") {
        listOf(500, 1000, 3000, 10000).forEach { n -> Choice("$n", p.keepRequests == n) { PrefsStore.update { it.copy(keepRequests = n) } } }
    }
    Setting("User-Agent", "Empty sends the iPhone web view one, like the apps do.", wide = true) {
        Field(p.userAgent, { v -> PrefsStore.update { it.copy(userAgent = v) } }, Modifier.fillMaxWidth(), placeholder = "Leave empty for the default", mono = true)
    }
}

@Composable
fun BrowserSettings() {
    val p by PrefsStore.prefs.collectAsState()
    Toggle("Use the hidden browser", "For executeInWebView, bot checks and fetch blocks with Use the browser.", p.useBrowser) { on -> PrefsStore.update { it.copy(useBrowser = on) } }
    Setting("Helper", Browser.missing ?: "Ready", wide = true) { Mono(Browser.program?.path ?: "none found", color = if (Browser.missing == null) Ink.Ok else Ink.Warn) }
    Setting("Helper file", "Pick another helper, like ${webHelperName ?: "hashiri-web"}. Used after a restart.", wide = true) {
        Field(p.webHelper, { v -> PrefsStore.update { it.copy(webHelper = v.trim().trim('"')) } }, Modifier.weight(1f), placeholder = "Empty finds one by itself", mono = true)
        KitButton("Pick", Icons.Outlined.FolderOpen, Modifier.padding(start = 6.dp)) {
            com.notakari.tsukuri.ui.Files.pickFile("Pick the browser helper", webHelperName?.substringAfterLast('.', "")?.takeIf { it.isNotEmpty() })?.let { f -> PrefsStore.update { it.copy(webHelper = f.absolutePath) } }
        }
    }
    Body("Tsukuri looks in its own resources, then beside the project for hashiri/webhelper/target/release/${webHelperName ?: "hashiri-web"}.", Modifier.padding(top = 4.dp), color = Ink.Text3)
}
