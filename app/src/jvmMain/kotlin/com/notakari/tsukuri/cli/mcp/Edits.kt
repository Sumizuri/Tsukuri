package com.notakari.tsukuri.cli.mcp

import com.notakari.hashiri.repo.RepoFolder
import com.notakari.hashiri.runtime.SyntaxCheck
import com.notakari.tsukuri.core.SourceFiles
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import java.io.File

// File changes made by AI apps: exact replacements, a copy of every old file, undo, and what to check after.
object Edits {
    private val undo: File get() = File(SourceFiles.backups, "ai").apply { mkdirs() }
    private const val Keep = 200

    // One replacement asked for.
    class Change(val old: String, val new: String, val all: Boolean)

    fun changes(a: Args): List<Change> {
        val many = a.anyList("edits").mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            Change(
                (o["old"] as? JsonPrimitive)?.contentOrNull ?: throw IllegalArgumentException("Each edit needs old"),
                (o["new"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                (o["all"] as? JsonPrimitive)?.booleanOrNull == true,
            )
        }
        if (many.isNotEmpty()) return many
        return listOf(Change(a.text("old"), a.optional("new").orEmpty(), a.bool("all")))
    }

    // Applies every change to the text, or none: the first one that does not fit stops it with a reason.
    fun apply(name: String, before: String, changes: List<Change>): Pair<String, List<Int>> {
        val crlf = "\r\n" in before
        var text = before
        val lines = ArrayList<Int>()
        changes.forEachIndexed { i, c ->
            val old = if (crlf) c.old.replace("\r\n", "\n").replace("\n", "\r\n") else c.old
            val new = if (crlf) c.new.replace("\r\n", "\n").replace("\n", "\r\n") else c.new
            val which = if (changes.size > 1) "Edit ${i + 1}: " else ""
            require(old.isNotEmpty()) { "${which}old is empty" }
            val count = count(text, old)
            require(count > 0) { "${which}the old text is not in $name. Read the file again and copy the text exactly, with its spaces." + near(text, old) }
            require(count == 1 || c.all) { "${which}the old text is in $name $count times. Add lines around it so it is found once, or set all." }
            lines += text.substring(0, text.indexOf(old)).count { it == '\n' } + 1
            text = text.replace(old, new)
        }
        return text to lines
    }

    // Keeps the old file so undo_change can put it back.
    fun write(file: File, text: String) {
        val stamp = System.currentTimeMillis()
        val tag = Integer.toHexString(file.canonicalPath.lowercase().hashCode())
        if (file.isFile) file.copyTo(File(undo, "$tag-$stamp-${file.name}"), overwrite = true) else File(undo, "$tag-$stamp-${file.name}.new").writeText(file.canonicalPath)
        undo.listFiles()?.sortedByDescending { it.name.split('-').getOrNull(1) }?.drop(Keep)?.forEach { it.delete() }
        file.parentFile.mkdirs()
        file.writeText(text)
    }

    // Puts back the file as it was before the last change made through MCP.
    fun undo(file: File): String {
        val tag = Integer.toHexString(file.canonicalPath.lowercase().hashCode())
        val last = undo.listFiles { f -> f.name.startsWith("$tag-") }?.maxByOrNull { it.name.split('-')[1].toLong() }
            ?: return "No change to ${file.name} to undo"
        if (last.name.endsWith(".new")) file.delete() else last.copyTo(file, overwrite = true)
        last.delete()
        return if (last.name.endsWith(".new")) "Removed ${file.path}, which the last change made" else "Put back ${file.path} as it was before the last change"
    }

    // What the person should know after a change: syntax and a sha256 that no longer matches.
    suspend fun after(file: File): String = buildList {
        when {
            file.name.endsWith(".js") -> add(SyntaxCheck.javascript(file.readText(), file.name)?.let { "Syntax error at line ${it.line}: ${it.message}" } ?: "The JavaScript parses.")
            file.name.endsWith(".json") -> add(runCatching { Json.parseToJsonElement(file.readText()) }.fold({ "The JSON parses." }, { "The JSON does not parse: ${it.message}" }))
        }
        if (file.name == "index.js") {
            val root = runCatching { Inside.rootOf(file) }.getOrNull()
            val source = root?.let { r -> runCatching { RepoFolder(r).sources.firstOrNull { it.file?.canonicalFile == file.canonicalFile } }.getOrNull() }
            if (source?.hashMatches() == false) add("Its sha256 in versioning.json no longer matches. bump_version raises the version and fixes it.")
        }
    }.joinToString(" ")

    private fun count(text: String, part: String): Int {
        var n = 0
        var at = text.indexOf(part)
        while (at >= 0) {
            n++
            at = text.indexOf(part, at + part.length)
        }
        return n
    }

    // When old text is not found, the line that looks most like its first line helps the AI app try again.
    private fun near(text: String, old: String): String {
        val first = old.lines().firstOrNull { it.isNotBlank() }?.trim() ?: return ""
        val hit = text.lines().withIndex().firstOrNull { it.value.trim() == first } ?: text.lines().withIndex().firstOrNull { first.take(24) in it.value }
        return hit?.let { " Line ${it.index + 1} looks close: ${it.value.trim().take(160)}" }.orEmpty()
    }
}
