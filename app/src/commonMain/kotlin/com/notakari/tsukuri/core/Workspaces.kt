package com.notakari.tsukuri.core

import com.notakari.hashiri.files.*
import com.notakari.hashiri.sha256Hex
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// How a local repository folder came to be, so it can be brought up to date from where it came from.
@Serializable
data class Workspace(
    val path: String,
    val origin: String,
    val kind: String,
    val addedAt: Long,
    val updatedAt: Long = addedAt,
    val baseline: Map<String, String> = emptyMap(),
) {
    val isGit: Boolean get() = kind == "git"
}

// The repositories Tsukuri downloaded, kept in Tsukuri's own data and never inside the folder itself.
object Workspaces {
    private val json = Json { ignoreUnknownKeys = true }
    private val file: File get() = File(AppPaths.root, "workspaces.json")

    fun all(): List<Workspace> = runCatching { json.decodeFromString<List<Workspace>>(file.readText()) }.getOrDefault(emptyList())

    fun of(folder: File): Workspace? = all().firstOrNull { File(it.path).absoluteFile == folder.absoluteFile }

    fun save(workspace: Workspace) {
        val list = all().filter { File(it.path).absoluteFile != File(workspace.path).absoluteFile } + workspace
        file.writeText(json.encodeToString(list))
    }

    // Tells every entry where its folder is now.
    fun follow(now: (String) -> String) {
        if (file.isFile) file.writeText(json.encodeToString(all().map { it.copy(path = now(it.path)) }))
    }

    fun forget(folder: File) {
        file.writeText(json.encodeToString(all().filter { File(it.path).absoluteFile != folder.absoluteFile }))
    }

    // The hash of every file under a folder by its path inside it, for telling local edits apart from new downloads.
    fun hashes(folder: File): Map<String, String> = folder.walkTopDown { it.name != ".git" && it.name != "node_modules" }
        .filter { it.isFile }
        .associate { it.relativeTo(folder).invariantSeparatorsPath to hash(it.readBytes()) }

    fun hash(bytes: ByteArray): String = sha256Hex(bytes)
}
