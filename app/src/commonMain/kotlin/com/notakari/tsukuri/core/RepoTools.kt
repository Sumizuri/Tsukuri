package com.notakari.tsukuri.core

import com.notakari.hashiri.files.*
import com.notakari.hashiri.net.HostRules
import com.notakari.hashiri.nowMillis
import com.notakari.hashiri.repo.IndexEdit
import com.notakari.hashiri.repo.LocalSource
import com.notakari.hashiri.repo.RepoFolder
import com.notakari.tsukuri.core.auto.Listing
import com.notakari.tsukuri.system.*
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// Changes to a repository's versioning.json and source folders: entries, hashes, new and copied sources.
object RepoTools {
    val capabilities: List<String> = listOf("browse", "search", "genres", "details", "chapters", "reader", "videos", "locked", "login", "related", "volumes")
    val mediums: List<String> = listOf("comics", "novel", "both", "anime")
    val idPattern = Regex("[a-z0-9_-]+")

    fun entry(repo: RepoFolder, id: String): JsonObject? = IndexEdit.read(repo.indexFile.readText(), id)

    // Writes these keys into the entry, takes away keys set to null, and keeps every other key and its place.
    fun update(repo: RepoFolder, id: String, changes: Map<String, JsonElement?>) {
        val text = repo.indexFile.readText()
        val old = IndexEdit.read(text, id) ?: error("versioning.json has no entry for $id")
        val merged = LinkedHashMap<String, JsonElement>(old)
        changes.forEach { (key, value) -> if (value == null || value is JsonNull) merged.remove(key) else merged[key] = value }
        write(repo, IndexEdit.replace(text, id, JsonObject(merged)) ?: error("Could not write the entry for $id"), text)
    }

    // Sources whose file does not match the sha256 in versioning.json, or that list none.
    fun staleHashes(repo: RepoFolder): List<LocalSource> = repo.sources.filter { s ->
        val bytes = s.file?.takeIf { it.isFile }?.readBytes() ?: return@filter false
        s.entry.sha256?.equals(Workspaces.hash(bytes), ignoreCase = true) != true
    }

    // Sets the sha256 of every source whose file changed, the way the repository's build step does.
    fun fixHashes(repo: RepoFolder, only: List<LocalSource>? = null): Int {
        val stale = only ?: staleHashes(repo)
        var text = repo.indexFile.readText()
        val before = text
        var count = 0
        for (s in stale) {
            val hash = Workspaces.hash(s.file?.readBytes() ?: continue)
            val old = IndexEdit.read(text, s.entry.id) ?: continue
            text = IndexEdit.replace(text, s.entry.id, JsonObject(LinkedHashMap<String, JsonElement>(old).apply { put("sha256", JsonPrimitive(hash)) })) ?: continue
            count++
        }
        if (count > 0) write(repo, text, before)
        return count
    }

    fun bump(version: String, part: Int): String {
        val numbers = version.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }.let { it + List((3 - it.size).coerceAtLeast(0)) { 0 } }
        return when (part) {
            0 -> "${numbers[0] + 1}.0.0"
            1 -> "${numbers[0]}.${numbers[1] + 1}.0"
            else -> "${numbers[0]}.${numbers[1]}.${numbers[2] + 1}"
        }
    }

    // A new source: a starting index.js in its category folder and an entry at the end of versioning.json. Other sites it reads from go into its hosts.
    fun create(repo: RepoFolder, id: String, name: String, site: String, category: String, medium: String, language: String, reads: List<String> = emptyList(), more: Listing = Listing()): File {
        require(idPattern.matches(id)) { "The id can only have small letters, numbers, - and _" }
        require(repo.source(id) == null) { "A source with the id $id is already listed" }
        val parent = if (category.isBlank()) repo.root else File(repo.root, category)
        val file = Template.create(parent, id, site)
        val entry = buildJsonObject {
            put("id", id)
            put("name", name.ifBlank { id })
            put("version", "1.0.0")
            put("medium", medium)
            put("website", site.trim().trimEnd('/'))
            put("description", more.description)
            put("capabilities", buildJsonArray { more.capabilities.forEach { add(JsonPrimitive(it)) } })
            put("language", language.ifBlank { "en" })
            put("contentRating", more.rating)
            if (more.icon.startsWith("http")) put("iconUrl", more.icon)
            if (more.bigCovers) put("settingsSchema", buildJsonArray { add(coverQuality) })
            val names = (listOf(site) + reads).mapNotNull { HostRules.hostOf(it)?.removePrefix("www.") }.distinct()
            // A name below one that is listed already counts through its star.
            val hosts = names.filter { name -> names.none { name.endsWith(".$it") } }
            put("hosts", buildJsonArray { hosts.forEach { add(JsonPrimitive(it)); add(JsonPrimitive("*.$it")) } })
            put("sha256", Workspaces.hash(file.readBytes()))
        }
        val text = repo.indexFile.readText()
        write(repo, IndexEdit.append(text, entry) ?: error("versioning.json has no sources list"), text)
        return file
    }

    // The setting apps show for sites that have their covers in two sizes.
    private val coverQuality = buildJsonObject {
        put("type", "select")
        put("key", "coverQuality")
        put("label", "Cover quality")
        put("default", "standard")
        put("options", buildJsonArray { listOf("standard" to "Standard", "high" to "High").forEach { (value, label) -> add(buildJsonObject { put("value", value); put("label", label) }) } })
    }

    // Adds what the blocks of a source can do now to its entry. What a person wrote there stays.
    fun addAbilities(repo: RepoFolder, id: String, found: List<String>) {
        val have = texts(entry(repo, id)?.get("capabilities"))
        val missing = found.filter { it in setOf("genres", "videos") && it !in have }
        if (missing.isNotEmpty()) update(repo, id, mapOf("capabilities" to list(have + missing)))
    }

    // A copy of a source under a new id, folder and entry both, to start a similar site from.
    fun duplicate(repo: RepoFolder, source: LocalSource, id: String, name: String): File {
        require(idPattern.matches(id)) { "The id can only have small letters, numbers, - and _" }
        require(repo.source(id) == null) { "A source with the id $id is already listed" }
        val from = source.folder ?: error("${source.entry.id} has no folder to copy")
        val to = File(from.parentFile, id)
        require(!to.exists()) { "${to.path} already exists" }
        from.copyRecursively(to)
        val text = repo.indexFile.readText()
        val old = IndexEdit.read(text, source.entry.id) ?: error("versioning.json has no entry for ${source.entry.id}")
        val entry = LinkedHashMap<String, JsonElement>(old).apply {
            put("id", JsonPrimitive(id))
            put("name", JsonPrimitive(name.ifBlank { id }))
            put("version", JsonPrimitive("1.0.0"))
            File(to, "index.js").takeIf { it.isFile }?.let { put("sha256", JsonPrimitive(Workspaces.hash(it.readBytes()))) }
        }
        write(repo, IndexEdit.append(text, JsonObject(entry)) ?: error("versioning.json has no sources list"), text)
        return File(to, "index.js")
    }

    fun texts(element: JsonElement?): List<String> = (element as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }.orEmpty()

    fun list(values: List<String>): JsonArray = buildJsonArray { values.forEach { add(JsonPrimitive(it)) } }

    // Keeps a copy of the old index before every write, so a bad edit is never the only copy.
    private fun write(repo: RepoFolder, text: String, before: String) {
        File(SourceFiles.backups, "${repo.root.name}-${nowMillis()}-versioning.json").writeText(before)
        repo.indexFile.writeText(text)
    }
}
