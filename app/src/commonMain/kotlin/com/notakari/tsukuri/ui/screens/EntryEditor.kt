package com.notakari.tsukuri.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.Save
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.notakari.hashiri.files.*
import com.notakari.hashiri.repo.IndexEdit
import com.notakari.hashiri.repo.LocalSource
import com.notakari.hashiri.repo.RepoFolder
import com.notakari.tsukuri.core.RepoTools
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Label
import com.notakari.tsukuri.ui.Mono
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

// A form for one source's entry in versioning.json. Keys it has no field for are kept as they are.
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntryEditor(app: AppState, repo: RepoFolder, source: LocalSource, close: () -> Unit) {
    val entry = remember(source) { RepoTools.entry(repo, source.entry.id) }
    if (entry == null) {
        Body("versioning.json has no entry for ${source.entry.id}.", color = Ink.Bad)
        return
    }
    fun text(key: String) = (entry[key] as? JsonPrimitive)?.content.orEmpty()
    var name by remember { mutableStateOf(text("name")) }
    var version by remember { mutableStateOf(text("version")) }
    var medium by remember { mutableStateOf(text("medium").ifEmpty { "comics" }) }
    var language by remember { mutableStateOf(text("language")) }
    var website by remember { mutableStateOf(text("website")) }
    var icon by remember { mutableStateOf(text("iconUrl")) }
    var description by remember { mutableStateOf(text("description")) }
    var adult by remember { mutableStateOf(text("contentRating") == "adult") }
    var caps by remember { mutableStateOf(RepoTools.texts(entry["capabilities"]).toSet()) }
    var listHosts by remember { mutableStateOf(entry["hosts"] != null) }
    var hosts by remember { mutableStateOf(RepoTools.texts(entry["hosts"]).joinToString(", ")) }
    var status by remember { mutableStateOf(text("status")) }
    var statusNote by remember { mutableStateOf(text("statusNote")) }
    var problem by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(Corner).background(Ink.Raised).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Label("Entry in versioning.json")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Labeled("Name", Modifier.weight(2f)) { Field(name, { name = it }, Modifier.fillMaxWidth()) }
            Labeled("Version", Modifier.weight(1.4f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Field(version, { version = it }, Modifier.width(80.dp), mono = true)
                    Choice("+fix", false) { version = RepoTools.bump(version, 2) }
                    Choice("+minor", false) { version = RepoTools.bump(version, 1) }
                    Choice("+major", false) { version = RepoTools.bump(version, 0) }
                }
            }
            Labeled("Language", Modifier.weight(0.6f)) { Field(language, { language = it }, Modifier.fillMaxWidth(), mono = true) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Labeled("Website", Modifier.weight(1f)) { Field(website, { website = it }, Modifier.fillMaxWidth(), mono = true) }
            Labeled("Icon address", Modifier.weight(1f)) { Field(icon, { icon = it }, Modifier.fillMaxWidth(), mono = true) }
        }
        Labeled("Description") { Field(description, { description = it }, Modifier.fillMaxWidth().heightIn(min = 54.dp), singleLine = false) }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Labeled("Kind") { Row { RepoTools.mediums.forEach { m -> Choice(m, medium == m) { medium = m } } } }
            Labeled("Rating") { Row { Choice("safe", !adult) { adult = false }; Choice("adult", adult) { adult = true } } }
        }
        Labeled("Features") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                (RepoTools.capabilities + (caps - RepoTools.capabilities.toSet())).forEach { c -> Choice(c, c in caps) { caps = if (c in caps) caps - c else caps + c } }
            }
        }
        Labeled("Hosts") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Choice("Only these", listHosts) { listHosts = true }
                Choice("Any host", !listHosts) { listHosts = false }
                if (listHosts) Field(hosts, { hosts = it }, Modifier.weight(1f), placeholder = "site.com, *.cdn.com", mono = true)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Labeled("Status", Modifier.weight(1f)) { Field(status, { status = it }, Modifier.fillMaxWidth(), placeholder = "empty, or broken, partial", mono = true) }
            Labeled("Status note", Modifier.weight(2f)) { Field(statusNote, { statusNote = it }, Modifier.fillMaxWidth()) }
        }
        Body("Settings, tags and every other key stay as they are. Use Edit as JSON for those.", color = Ink.Text3)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KitButton("Save entry", Icons.Outlined.Save, primary = true) {
                fun opt(value: String): JsonElement? = value.trim().ifEmpty { null }?.let(::JsonPrimitive)
                val changes = mapOf(
                    "name" to opt(name), "version" to opt(version), "medium" to opt(medium), "language" to opt(language),
                    "website" to opt(website), "iconUrl" to opt(icon), "description" to JsonPrimitive(description),
                    "contentRating" to JsonPrimitive(if (adult) "adult" else "safe"),
                    "capabilities" to RepoTools.list(RepoTools.capabilities.filter { it in caps } + (caps - RepoTools.capabilities.toSet())),
                    "hosts" to if (listHosts) RepoTools.list(hosts.split(',').map { it.trim() }.filter { it.isNotEmpty() }) else null,
                    "status" to opt(status), "statusNote" to opt(statusNote),
                )
                problem = runCatching { RepoTools.update(repo, source.entry.id, changes) }.exceptionOrNull()?.message
                if (problem == null) { app.notice = "Saved the entry of ${source.entry.id}"; close(); app.refresh() }
            }
            KitButton("Edit as JSON", Icons.Outlined.DataObject) {
                app.edit(repo.indexFile, IndexEdit.lineOf(repo.indexFile.readText(), source.entry.id))
            }
            KitButton("Cancel") { close() }
            problem?.let { Body(it, color = Ink.Bad) }
        }
    }
}

// A new source from a starting file, or a copy of one, with its entry added to versioning.json.
@Composable
fun NewSourcePanel(app: AppState, repo: RepoFolder, copyOf: LocalSource?, close: () -> Unit) {
    var id by remember { mutableStateOf(copyOf?.let { "${it.entry.id}2" } ?: "") }
    var name by remember { mutableStateOf(copyOf?.let { "${it.entry.name} 2" } ?: "") }
    var site by remember { mutableStateOf("https://") }
    var category by remember { mutableStateOf(copyOf?.category ?: repo.sources.mapNotNull { it.category }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: "") }
    var medium by remember { mutableStateOf("comics") }
    var language by remember { mutableStateOf("en") }
    var problem by remember { mutableStateOf<String?>(null) }
    val categories = repo.sources.mapNotNull { it.category }.distinct().sorted()
    Column(
        Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(Corner).background(Ink.Raised).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Label(if (copyOf != null) "Copy ${copyOf.entry.name} as a new source" else "New source")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Labeled("Id", Modifier.weight(1f)) { Field(id, { id = it.lowercase() }, Modifier.fillMaxWidth(), placeholder = "mysite", mono = true) }
            Labeled("Name", Modifier.weight(1f)) { Field(name, { name = it }, Modifier.fillMaxWidth(), placeholder = "My Site") }
            if (copyOf == null) Labeled("Website", Modifier.weight(2f)) { Field(site, { site = it }, Modifier.fillMaxWidth(), mono = true) }
        }
        if (copyOf == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Labeled("Folder") { Row { categories.forEach { c -> Choice(c, category == c) { category = c } } } }
                Labeled("Kind") { Row { RepoTools.mediums.forEach { m -> Choice(m, medium == m) { medium = m } } } }
                Labeled("Language") { Field(language, { language = it }, Modifier.width(70.dp), mono = true) }
            }
        }
        Mono(
            if (copyOf != null) "${copyOf.folder?.parentFile?.name ?: ""}/${id.ifBlank { "id" }}/index.js" else "${category.ifEmpty { "." }}/${id.ifBlank { "id" }}/index.js",
            color = Ink.Text3,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KitButton(if (copyOf != null) "Copy" else "Create", if (copyOf != null) Icons.Outlined.ContentCopy else Icons.Outlined.Add, primary = true, enabled = id.isNotBlank()) {
                val made = runCatching {
                    if (copyOf != null) RepoTools.duplicate(repo, copyOf, id.trim(), name) else RepoTools.create(repo, id.trim(), name, site, category, medium, language)
                }
                problem = made.exceptionOrNull()?.message
                made.getOrNull()?.let { file ->
                    close()
                    app.refresh()
                    app.edit(file)
                }
            }
            KitButton("Cancel") { close() }
            problem?.let { Body(it, color = Ink.Bad) }
        }
    }
}

@Composable
private fun Labeled(label: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier) {
        Label(label)
        content()
    }
}
