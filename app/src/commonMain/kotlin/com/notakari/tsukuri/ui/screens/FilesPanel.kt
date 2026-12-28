package com.notakari.tsukuri.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.notakari.hashiri.files.*
import com.notakari.tsukuri.core.Found
import com.notakari.tsukuri.core.Kept
import com.notakari.tsukuri.core.Kind
import com.notakari.tsukuri.core.Platform
import com.notakari.tsukuri.core.PrefsStore
import com.notakari.tsukuri.core.Shelves
import com.notakari.tsukuri.system.Background
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Files
import com.notakari.tsukuri.ui.HLine
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Label
import com.notakari.tsukuri.ui.Mono
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// How many of a folder are shown at first, and how many more each time that is asked for.
private const val Short = 30
private const val Further = 100

// Everything in the Tsukuri folder by the folder it lies in, with ways to move it.
@Composable
fun FilesPanel(app: AppState) {
    val scope = rememberCoroutineScope()
    val prefs by PrefsStore.prefs.collectAsState()
    var turn by remember { mutableIntStateOf(0) }
    val found by produceState<Found?>(null, prefs.recent, prefs.workspaceRoot, app.stranger, app.notice, app.shop.turn, turn) { value = withContext(Background) { runCatching { Shelves.look() }.getOrDefault(Found()) } }
    var naming by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var moving by remember { mutableStateOf<File?>(null) }
    var most by remember { mutableStateOf(emptyMap<String, Int>()) }
    var said by remember { mutableStateOf<String?>(null) }

    fun move(things: List<File>, done: () -> String, work: () -> Map<File, File>) {
        scope.launch {
            app.notice = null
            said = if (app.moveFiles(things, work)) done() else app.notice.also { app.notice = null }
            moving = null
            turn++
        }
    }

    val now = found ?: return
    val loose = now.items.filter { it.loose }
    Label("Your files")
    Mono(if (Platform.phone) "Tsukuri" else Shelves.root.path, Modifier.padding(bottom = 6.dp), color = Ink.Text3, maxLines = 1)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        KitButton("New folder", Icons.Outlined.CreateNewFolder) { naming = !naming }
        if (loose.isNotEmpty()) {
            KitButton("Tidy up ${loose.size}", Icons.Outlined.AutoFixHigh) {
                var stuck = emptyList<String>()
                move(loose.map { it.file }, { if (stuck.isEmpty()) "Everything loose is in a folder now" else "Still in use, so not moved: ${stuck.joinToString()}" }) { Shelves.tidy(loose).also { stuck = it.stuck }.files }
            }
        }
        KitButton(if (Platform.phone) "Share all" else "Show", Icons.Outlined.FolderOpen) { Files.show(Shelves.root.apply { mkdirs() }) }
        KitButton("Look again", Icons.Outlined.Refresh) { turn++ }
    }
    if (naming) {
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(name, { name = it }, Modifier.weight(1f), placeholder = "Name, or Work/Old for one inside another")
            KitButton("Make", primary = true, enabled = name.isNotBlank()) {
                said = runCatching { Shelves.newFolder(name) }.fold({ naming = false; name = ""; turn++; "Made $it" }, { it.message })
            }
        }
    }
    said?.let { Body(it, Modifier.padding(top = 6.dp), color = Ink.Text2) }
    if (now.items.isEmpty() && now.folders.isEmpty()) {
        Body("Nothing here yet. What you get or make goes into folders by itself. You can also put your own files in, at any place.", Modifier.padding(top = 8.dp), color = Ink.Text2)
        return
    }
    (listOf("") + now.folders).forEach { place ->
        val here = now.items.filter { it.place == place }
        val empty = place in now.empty
        if (here.isEmpty() && !empty) return@forEach
        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Folder, null, Modifier.size(15.dp), tint = Ink.Text3)
            Body(place.ifEmpty { "Not in a folder" }, Modifier.weight(1f), color = Ink.Text2, maxLines = 1)
            if (empty) Act("Remove") { said = runCatching { Shelves.removeFolder(place) }.fold({ null }, { it.message }); turn++ }
            else Body(here.size.toString(), color = Ink.Text3)
        }
        val limit = most[place] ?: Short
        here.take(limit).forEach { kept ->
            Item(app, kept, moving == kept.file, { moving = kept.file.takeIf { moving != it } })
            if (moving == kept.file) {
                val places = (Kind.entries.map { it.folder } + now.folders + "").distinctBy { it.lowercase() }.filter { !it.equals(place, ignoreCase = true) }
                FlowRow(Modifier.padding(start = 24.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    places.forEach { to ->
                        Choice(to.ifEmpty { "No folder" }, false) { move(listOf(kept.file), { "Moved ${kept.file.name}" }) { mapOf(kept.file to Shelves.move(kept, to)) } }
                    }
                }
            }
        }
        if (here.size > limit) Act("Show ${minOf(Further, here.size - limit)} more of ${here.size}") { most = most + (place to limit + Further) }
    }
}

@Composable
private fun Item(app: AppState, kept: Kept, moving: Boolean, move: () -> Unit) {
    val icon = when (kept.kind) {
        Kind.Repository -> Icons.Outlined.Inventory2
        Kind.Source -> Icons.Outlined.Description
        Kind.Extension -> Icons.Outlined.Extension
    }
    Column {
        HLine()
        Row(Modifier.fillMaxWidth().clickable { app.open(kept.file) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, Modifier.size(16.dp), tint = Ink.Text2)
            Body(if (kept.kind == Kind.Extension) shortName(kept.file.name) else kept.file.name, Modifier.weight(1f), maxLines = 1)
            if (Platform.phone && kept.file.isDirectory) Act("Share") { Files.show(kept.file) }
            Act(if (moving) "Cancel" else "Move", move)
        }
    }
}

@Composable
private fun Act(text: String, onClick: () -> Unit) = Body(text, Modifier.clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 4.dp), color = Ink.Accent)

// Extensions are called after a long package, of which only the end tells them apart.
private fun shortName(file: String): String = file.substringAfter(".extension.")
