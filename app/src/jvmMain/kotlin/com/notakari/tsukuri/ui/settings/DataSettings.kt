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
import com.notakari.tsukuri.core.Access
import com.notakari.tsukuri.core.AppPaths
import com.notakari.tsukuri.core.Browser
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

private val Lenient = Json { ignoreUnknownKeys = true }

private fun show(folder: File) {
    folder.mkdirs()
    runCatching { java.awt.Desktop.getDesktop().open(folder) }.onFailure { it.printStackTrace() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DataSettings() {
    val p by PrefsStore.prefs.collectAsState()
    var said by remember { mutableStateOf<String?>(null) }
    var resetAsked by remember { mutableStateOf(false) }
    LaunchedEffect(resetAsked) { if (resetAsked) { delay(4000); resetAsked = false } }
    Setting("Repositories folder", "Where downloaded repositories and new sources go.", wide = true) {
        Mono(p.repoFolder.path, Modifier.weight(1f))
        KitButton("Change", Icons.Outlined.FolderOpen) { Files.pickFolder("Where should repositories go?")?.let { f -> PrefsStore.update { it.copy(workspaceRoot = f.absolutePath) } } }
        if (p.workspaceRoot.isNotBlank()) KitButton("Default", modifier = Modifier.padding(start = 6.dp)) { PrefsStore.update { it.copy(workspaceRoot = "") } }
    }
    Setting("Tsukuri's own data", "Settings, runs, source data, backups of blocks and the browser profile.", wide = true) {
        Mono(AppPaths.root.path, Modifier.weight(1f))
    }
    FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        KitButton("Open repositories", Icons.Outlined.FolderOpen) { show(p.repoFolder) }
        KitButton("Open data", Icons.Outlined.FolderOpen) { show(AppPaths.root) }
        KitButton("Open block backups", Icons.Outlined.FolderOpen) { show(File(AppPaths.root, "backups")) }
    }
    Group("Settings file")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        KitButton("Save settings to a file", Icons.Outlined.FileDownload) {
            Files.saveAs("Save Tsukuri settings", "tsukuri-settings.json")?.let { f ->
                said = runCatching { AppPaths.prefs.copyTo(f, overwrite = true) }.fold({ "Saved to ${f.path}" }, { it.message })
            }
        }
        KitButton("Load settings from a file", Icons.Outlined.FileUpload) {
            Files.pickFile("Load Tsukuri settings", "json")?.let { f ->
                said = runCatching {
                    val loaded = Lenient.decodeFromString(Prefs.serializer(), f.readText())
                    PrefsStore.update { now -> loaded.copy(recent = now.recent, lastRepo = now.lastRepo, lastSource = now.lastSource) }
                }.fold({ "Loaded. Some changes need a restart." }, { "Not a Tsukuri settings file: ${it.message}" })
            }
        }
        KitButton(if (resetAsked) "Click again to reset" else "Reset all settings", Icons.Outlined.RestartAlt) {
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
        "Tsukuri" to ((System.getProperty("tsukuri.version") ?: System.getProperty("jpackage.app-version")) ?: "dev build"),
        "Java" to "${System.getProperty("java.version")} ${System.getProperty("java.vendor").orEmpty()}",
        "System" to "${System.getProperty("os.name")} ${System.getProperty("os.arch")}",
        "Data" to AppPaths.root.path,
        "Browser helper" to (Browser.program?.path ?: "none"),
        "License" to "MIT",
    )
    rows.forEach { (name, value) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Body(name, Modifier.width(150.dp), color = Ink.Text3)
            Mono(value, maxLines = 2)
        }
    }
}
