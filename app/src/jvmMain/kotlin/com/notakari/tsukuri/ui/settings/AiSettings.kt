package com.notakari.tsukuri.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.notakari.tsukuri.cli.mcp.Mcp
import com.notakari.tsukuri.core.Access
import com.notakari.tsukuri.core.AiClient
import com.notakari.tsukuri.core.AiSetup
import com.notakari.tsukuri.core.AppPaths
import com.notakari.tsukuri.core.PrefsStore
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Files
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Mono
import com.notakari.tsukuri.ui.Pill
import com.notakari.tsukuri.ui.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// What one AI app looks like on this computer.
private data class ClientState(val client: AiClient, val installed: Boolean, val added: Boolean, val current: Boolean)

@OptIn(ExperimentalLayoutApi::class)
@Composable
actual fun AccessSettings() {
    val p by PrefsStore.prefs.collectAsState()
    val scope = rememberCoroutineScope()
    var uses by remember { mutableStateOf(emptyList<String>()) }
    var clients by remember { mutableStateOf(emptyList<ClientState>()) }
    var said by remember { mutableStateOf<String?>(null) }
    var round by remember { mutableStateOf(0) }
    LaunchedEffect(round) {
        clients = withContext(Dispatchers.IO) { AiClient.entries.map { ClientState(it, it.installed(), runCatching { it.added() }.getOrDefault(false), runCatching { it.current() }.getOrDefault(false)) } }
    }
    LaunchedEffect(Unit) {
        while (true) {
            uses = withContext(Dispatchers.IO) { runCatching { AppPaths.toolUse.readLines().takeLast(14).reversed() }.getOrDefault(emptyList()) }
            delay(3000)
        }
    }
    fun work(job: () -> String) {
        said = "Working..."
        scope.launch {
            said = withContext(Dispatchers.IO) { runCatching(job).getOrElse { it.message ?: it.toString() } }
            round++
        }
    }
    Setting("MCP server", "The AI app starts it itself and talks over stdin and stdout. No network port opens.") { Pill("on this computer only", Tone.Ok) }
    Mono(Access.shortCommand("mcp"), Modifier.padding(vertical = 4.dp), maxLines = 2)
    FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        KitButton("Test MCP", Icons.Outlined.PlayArrow) { work { AiSetup.test() } }
        KitButton("Copy MCP config", Icons.Outlined.ContentCopy) { Files.copy(Access.mcpConfig()) }
        KitButton("Copy Claude Code command", Icons.Outlined.ContentCopy) { Files.copy(Access.claudeCode()) }
    }
    said?.let { Body(it, Modifier.padding(top = 8.dp), color = Ink.Text2) }
    Group("AI apps")
    Body("Adds Tsukuri to the app's own MCP list. The old file is kept beside it as .bak. Restart the app after.", color = Ink.Text3)
    val (here, missing) = clients.partition { it.installed || it.added }
    here.forEach { c ->
        Setting(c.client.title, c.client.file?.path ?: "Set through the claude command") {
            when {
                c.added && !c.current -> {
                    Pill("old path", Tone.Warn)
                    KitButton("Update", Icons.Outlined.Add, Modifier.padding(start = 6.dp)) { work { c.client.add() } }
                }
                c.added -> {
                    Pill("added", Tone.Ok)
                    KitButton("Remove", Icons.Outlined.Remove, Modifier.padding(start = 6.dp)) { work { c.client.remove() } }
                }
                else -> KitButton("Add", Icons.Outlined.Add) { work { c.client.add() } }
            }
        }
    }
    if (missing.isNotEmpty()) Body("Not found on this computer: ${missing.joinToString { it.client.title }}", Modifier.padding(top = 4.dp), color = Ink.Text3)
    Group("What AI apps may do")
    Body("Reading files, running sources and checks are always allowed. Tools that are off are hidden from the AI app.", color = Ink.Text3)
    Toggle("Change files", "Write and edit files, make and copy sources, raise versions and fix hashes.", p.mcpWrite) { on -> PrefsStore.update { it.copy(mcpWrite = on) } }
    Toggle("Use git", "Commit, pull and push in a repository.", p.mcpGit) { on -> PrefsStore.update { it.copy(mcpGit = on) } }
    Toggle("Delete sources", "Move a source to the trash. The AI app must still confirm each one.", p.mcpDelete) { on -> PrefsStore.update { it.copy(mcpDelete = on) } }
    Body("${Mcp.tools.count { it.need.allowed }} of ${Mcp.tools.size} tools are on.", Modifier.padding(top = 4.dp), color = Ink.Text3)
    Group("Command line")
    Mono(Access.shortCommand("check-all <repo> --json"), maxLines = 2)
    Mono(Access.shortCommand("ci <repo> --changed origin/main"), maxLines = 2)
    Mono(Access.shortCommand("ai add claudedesktop"), maxLines = 2)
    Mono(Access.shortCommand("help"), maxLines = 2)
    KitButton("Copy the command", Icons.Outlined.ContentCopy, Modifier.padding(top = 8.dp)) { Files.copy(Access.fullCommand()) }
    Group("Recent tool use")
    if (uses.isEmpty()) Body("No AI app has used Tsukuri yet.", color = Ink.Text3)
    uses.forEach { Mono(shortUse(it), maxLines = 1) }
}

// A tool use line with the date left out and folders cut to their last name.
private fun shortUse(line: String): String =
    line.substringAfter(' ').replace(Regex("""(?<==)(?![a-z]+://)\S*[/\\]([^/\\\s]+)"""), "$1")
