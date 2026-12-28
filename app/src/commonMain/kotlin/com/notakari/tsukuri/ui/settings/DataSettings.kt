package com.notakari.tsukuri.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.notakari.hashiri.files.*
import com.notakari.tsukuri.core.AppPaths
import com.notakari.tsukuri.core.BrowserSystem
import com.notakari.tsukuri.core.Platform
import com.notakari.tsukuri.core.Prefs
import com.notakari.tsukuri.core.PrefsStore
import com.notakari.tsukuri.core.repoFolder
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Files
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Mono
import com.notakari.tsukuri.ui.Pill
import com.notakari.tsukuri.ui.Tone
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

private val Lenient = Json { ignoreUnknownKeys = true }

private fun show(folder: File) {
    folder.mkdirs()
    Files.show(folder)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DataSettings() {
    val p by PrefsStore.prefs.collectAsState()
    var said by remember { mutableStateOf<String?>(null) }
    var resetAsked by remember { mutableStateOf(false) }
    LaunchedEffect(resetAsked) { if (resetAsked) { delay(4000); resetAsked = false } }
    Setting("Tsukuri folder", "Holds your repositories, sources and extensions. Anything you put in here yourself is found too.", wide = true) {
        Mono(p.repoFolder.path, Modifier.weight(1f))
        if (!Platform.phone) KitButton("Change", Icons.Outlined.FolderOpen) { Files.pickFolder("Pick the Tsukuri folder") { f -> PrefsStore.update { it.copy(workspaceRoot = f.absolutePath) } } }
        if (p.workspaceRoot.isNotBlank()) KitButton("Default", modifier = Modifier.padding(start = 6.dp)) { PrefsStore.update { it.copy(workspaceRoot = "") } }
    }
    Toggle("Sort new things into folders", "Repositories, Sources and Extensions each get a folder. Off puts new things straight into the Tsukuri folder.", p.sortFiles) { on -> PrefsStore.update { it.copy(sortFiles = on) } }
    Setting("Tsukuri's own data", "Settings, runs, source data, backups of blocks and the browser profile.", wide = true) {
        Mono(AppPaths.root.path, Modifier.weight(1f))
    }
    FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        KitButton(if (Platform.phone) "Share the folder" else "Open the folder", Icons.Outlined.FolderOpen) { show(p.repoFolder) }
        KitButton(if (Platform.phone) "Share data" else "Open data", Icons.Outlined.FolderOpen) { show(AppPaths.root) }
        KitButton(if (Platform.phone) "Share block backups" else "Open block backups", Icons.Outlined.FolderOpen) { show(File(AppPaths.root, "backups")) }
    }
    Group("Settings file")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        KitButton("Save settings to a file", Icons.Outlined.FileDownload) {
            Files.saveText("Save Tsukuri settings", "tsukuri-settings.json", AppPaths.prefs.takeIf { it.isFile }?.readText() ?: "{}") { said = it }
        }
        KitButton("Load settings from a file", Icons.Outlined.FileUpload) {
            Files.pickFile("Load Tsukuri settings", "json") { f ->
                said = runCatching {
                    val loaded = Lenient.decodeFromString(Prefs.serializer(), f.readText())
                    PrefsStore.update { now -> loaded.copy(recent = now.recent, lastRepo = now.lastRepo, lastSource = now.lastSource, checkSigners = now.checkSigners, trustedSigners = now.trustedSigners) }
                }.fold({ "Loaded. Some changes need a restart." }, { "Not a Tsukuri settings file: ${it.message}" })
            }
        }
        KitButton(if (resetAsked) if (Platform.phone) "Tap again to reset" else "Click again to reset" else "Reset all settings", Icons.Outlined.RestartAlt) {
            if (!resetAsked) {
                resetAsked = true
            } else {
                PrefsStore.update { now -> Prefs(recent = now.recent, lastRepo = now.lastRepo, lastSource = now.lastSource, workspaceRoot = now.workspaceRoot) }
                resetAsked = false
                said = "Settings are back to the defaults. Your repositories and folders stay."
            }
        }
    }
    said?.let { Body(it, Modifier.padding(top = 8.dp), color = Ink.Text2) }
}

@Composable
fun AboutSettings() {
    val rows = listOf(
        "Tsukuri" to Platform.version,
        "System" to Platform.system,
        "Data" to AppPaths.root.path,
        "Hidden browser" to (BrowserSystem.about ?: "none"),
        "License" to "MIT",
    )
    rows.forEach { (name, value) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Body(name, Modifier.width(150.dp), color = Ink.Text3)
            Mono(value, maxLines = 2)
        }
    }
}
