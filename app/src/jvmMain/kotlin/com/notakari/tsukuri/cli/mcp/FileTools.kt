package com.notakari.tsukuri.cli.mcp

import com.notakari.hashiri.repo.RepoFolder
import com.notakari.hashiri.runtime.SyntaxCheck
import com.notakari.tsukuri.core.Tools
import com.notakari.tsukuri.core.RepoTools
import com.notakari.tsukuri.core.SourceFiles
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

// Tools that read and change the files and the versioning.json of a repository.
object FileTools {
    private const val MaxMatches = 200
    private val skipped = setOf(".git", "node_modules", "build", ".idea")

    val all: List<McpTool> = listOf(
        tool("list_files", "List files", "The files of a repository or of one source folder, with sizes. Skips .git and node_modules.", args = {
            repo()
            text("source", "Only this source's folder", required = false)
            big()
        }) { a ->
            val repo = a.repo()
            val base = a.optional("source")?.let { Tools.source(repo.path, it).file?.parentFile } ?: repo
            ok(buildJsonArray {
                base.walkTopDown().onEnter { it.name !in skipped }.filter { it.isFile }.take(5000).forEach { f ->
                    add(buildJsonObject { put("path", f.relativeTo(repo).invariantSeparatorsPath); put("bytes", f.length()) })
                }
            })
        },
        tool("read_file", "Read a file", "Reads a text file inside a repository, with line numbers. offset and limit pick lines. Very long lines are cut.", args = {
            text("path", "The file, absolute or relative to repo")
            repo()
            int("offset", "The first line, from 1", 1)
            int("limit", "How many lines", 2000)
        }) { a ->
            val file = Inside.file(a.text("path"), a.optional("repo")?.let(::File))
            require(file.isFile) { "No file ${file.path}" }
            require(file.length() < 20_000_000) { "${file.name} is ${file.length() / 1_000_000} MB, too big to read" }
            val lines = file.readLines()
            val from = (a.int("offset") ?: 1).coerceIn(1, lines.size.coerceAtLeast(1))
            val shown = lines.drop(from - 1).take((a.int("limit") ?: 2000).coerceAtLeast(1))
            val end = from + shown.size - 1
            okText(buildString {
                appendLine("${file.path}  lines $from to $end of ${lines.size}")
                shown.forEachIndexed { i, line -> appendLine("${(from + i).toString().padStart(5)}  ${if (line.length > 2000) line.take(2000) + " ... cut, ${line.length} characters" else line}") }
                if (end < lines.size) append("More from offset ${end + 1}")
            }.trimEnd())
        },
        tool("write_file", "Write a file", "Writes a whole text file inside a repository, making folders as needed. Prefer edit_file for changes. JavaScript and JSON are checked after, and undo_change puts the old file back.", Need.Write, args = {
            text("path", "The file, absolute or relative to repo")
            text("content", "The whole new content")
            repo()
        }) { a ->
            val file = Inside.file(a.text("path"), a.optional("repo")?.let(::File))
            val existed = file.isFile
            val content = a.raw["content"]?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content } ?: throw IllegalArgumentException("Missing the argument content")
            Edits.write(file, content)
            okText("${if (existed) "Wrote" else "Made"} ${file.path}, ${content.lines().size - (if (content.endsWith("\n")) 1 else 0)} lines. ${Edits.after(file)}")
        },
        tool(
            "edit_file", "Edit a file",
            "Replaces exact text in a file inside a repository. Give old and new, or edits for many changes at once, which all apply or none do. " +
                "old must be found once unless all is set. Copy old exactly, with its spaces. JavaScript and JSON are checked after, and undo_change puts the old file back.",
            Need.Write,
            args = {
                text("path", "The file, absolute or relative to repo")
                text("old", "The exact text to replace", required = false)
                text("new", "The text to put in its place", required = false)
                bool("all", "Replace every match of old")
                anyList("edits", "Many changes at once, in order: a list of {old, new, all}")
                repo()
            },
        ) { a ->
            val file = Inside.file(a.text("path"), a.optional("repo")?.let(::File))
            require(file.isFile) { "No file ${file.path}. Use write_file to make it." }
            val changes = Edits.changes(a)
            val (text, lines) = try {
                Edits.apply(file.name, file.readText(), changes)
            } catch (error: IllegalArgumentException) {
                return@tool fail((error.message ?: "The edit did not fit").replaceFirstChar { it.uppercase() })
            }
            Edits.write(file, text)
            val at = lines.distinct().sorted().joinToString(", ")
            okText("Changed ${file.path} at line${if (lines.size > 1) "s" else ""} $at. ${Edits.after(file)}")
        },
        tool("undo_change", "Undo a change", "Puts a file back as it was before the last write_file or edit_file on it. Each call goes one change further back.", Need.Write, args = {
            text("path", "The file, absolute or relative to repo")
            repo()
        }) { a ->
            val file = Inside.file(a.text("path"), a.optional("repo")?.let(::File))
            okText(Edits.undo(file))
        },
        tool("search_code", "Search code", "Finds text or a regular expression in the files of a repository. Gives file, line and the line.", args = {
            repo()
            text("pattern", "The text to find")
            bool("regex", "pattern is a regular expression")
            text("glob", "Only files whose name ends like this, such as .js", required = false)
            text("source", "Only this source's folder", required = false)
            int("context", "Lines to show before and after each match", 0)
        }) { a ->
            val repo = a.repo()
            val base = a.optional("source")?.let { Tools.source(repo.path, it).file?.parentFile } ?: repo
            val around = (a.int("context") ?: 0).coerceIn(0, 10)
            val pattern = a.text("pattern").let { if (a.bool("regex")) Regex(it) else Regex(Regex.escape(it), RegexOption.IGNORE_CASE) }
            val ending = a.optional("glob")?.removePrefix("*")
            var found = 0
            okText(buildString {
                base.walkTopDown().onEnter { it.name !in skipped }.filter { it.isFile && it.length() < 2_000_000 && (ending == null || it.name.endsWith(ending)) }.forEach { f ->
                    if (found >= MaxMatches) return@forEach
                    val lines = f.readLines()
                    val name = f.relativeTo(repo).invariantSeparatorsPath
                    lines.forEachIndexed { i, line ->
                        if (found < MaxMatches && pattern.containsMatchIn(line)) {
                            found++
                            if (around == 0) {
                                appendLine("$name:${i + 1}: ${line.trim().take(240)}")
                            } else {
                                (i - around..i + around).filter { it in lines.indices }.forEach { j -> appendLine("$name:${j + 1}${if (j == i) ":" else "-"} ${lines[j].take(240)}") }
                                appendLine("--")
                            }
                        }
                    }
                }
                if (found == 0) append("No match") else if (found >= MaxMatches) append("Stopped at $MaxMatches matches")
            }.trimEnd())
        },
        tool("syntax_check", "Check syntax", "Parses index.js files without running them, and versioning.json. One source, or every source of the repository.", args = {
            repo()
            text("source", "Only this source", required = false)
        }) { a ->
            val repo = RepoFolder(a.repo())
            val only = a.optional("source")
            val problems = buildJsonArray {
                runCatching { Json.parseToJsonElement(repo.indexFile.readText()) }.onFailure { add(buildJsonObject { put("file", "versioning.json"); put("problem", it.message) }) }
                repo.sources.filter { only == null || it.entry.id == only }.forEach { s ->
                    val file = s.file ?: run { add(buildJsonObject { put("source", s.entry.id); put("problem", "index.js is missing") }); return@forEach }
                    SyntaxCheck.javascript(file.readText())?.let { p ->
                        add(buildJsonObject { put("source", s.entry.id); put("line", p.line); put("column", p.column); put("problem", p.message) })
                    }
                }
            }
            ok(buildJsonObject { put("ok", problems.isEmpty()); put("problems", problems) })
        },
        tool("get_entry", "Read an entry", "The versioning.json entry of a source exactly as written, with every key.", args = { repo(); source() }) { a ->
            ok(RepoTools.entry(RepoFolder(a.repo()), a.text("source")) ?: return@tool fail("No entry ${a.text("source")} in versioning.json"))
        },
        tool("update_entry", "Change an entry", "Changes keys of a source's versioning.json entry and keeps the rest of the file as it is. A null value takes the key out.", Need.Write, args = {
            repo(); source()
            obj("changes", "The keys to set, such as {\"version\": \"1.2.0\", \"hosts\": [\"example.org\"]}")
        }) { a ->
            val changes = a.obj("changes").mapValues { (_, v) -> v.takeUnless { it is JsonNull } }
            RepoTools.update(RepoFolder(a.repo()), a.text("source"), changes)
            okText("Changed ${changes.keys.joinToString()} of ${a.text("source")}")
        },
        tool("bump_version", "Raise the version", "Raises a source's version: patch for fixes, minor for new parts, major for big changes. Also fixes its sha256.", Need.Write, args = {
            repo(); source()
            pick("part", "patch for fixes, minor for new parts, major for big changes", listOf("patch", "minor", "major"), default = "patch")
        }) { a ->
            val repo = RepoFolder(a.repo())
            val id = a.text("source")
            val source = repo.sources.firstOrNull { it.entry.id == id } ?: return@tool fail("No source $id")
            val next = RepoTools.bump(source.entry.version, when (a.optional("part")) { "major" -> 0; "minor" -> 1; else -> 2 })
            RepoTools.update(repo, id, mapOf("version" to kotlinx.serialization.json.JsonPrimitive(next)))
            RepoTools.fixHashes(RepoFolder(repo.root), RepoFolder(repo.root).sources.filter { it.entry.id == id })
            okText("$id is now $next, and its sha256 matches the file")
        },
        tool("hashes", "Check hashes", "Lists sources whose sha256 in versioning.json does not match index.js.", args = { repo() }) { a ->
            val stale = RepoTools.staleHashes(RepoFolder(a.repo())).map { it.entry.id }
            ok(buildJsonObject { put("stale", buildJsonArray { stale.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }) })
        },
        tool("fix_hashes", "Fix hashes", "Writes the right sha256 into versioning.json for every source whose index.js changed.", Need.Write, args = { repo() }) { a ->
            okText("Fixed ${RepoTools.fixHashes(RepoFolder(a.repo()))} hashes")
        },
        tool("new_source", "Make a source", "Makes a new source: a starting index.js and an entry at the end of versioning.json.", Need.Write, args = {
            repo()
            text("id", "The new id, also the folder name")
            text("name", "The shown name")
            text("site", "The site address")
            text("category", "The category folder, such as en", required = false)
            pick("medium", "What the source shows", listOf("comics", "novel", "anime", "both"), default = "comics")
            text("language", "A language code such as en", required = false)
        }) { a ->
            val file = RepoTools.create(
                RepoFolder(a.repo()), a.text("id"), a.text("name"), a.text("site"),
                a.optional("category").orEmpty(), a.optional("medium") ?: "comics", a.optional("language") ?: "en",
            )
            okText("Made ${file.path}")
        },
        tool("copy_source", "Copy a source", "Copies a source to a new id, with its own entry.", Need.Write, args = {
            repo(); source()
            text("id", "The new id")
            text("name", "The new shown name")
        }) { a ->
            val repo = RepoFolder(a.repo())
            val from = repo.sources.firstOrNull { it.entry.id == a.text("source") } ?: return@tool fail("No source ${a.text("source")}")
            okText("Made ${RepoTools.duplicate(repo, from, a.text("id"), a.text("name")).path}")
        },
        tool("delete_source", "Delete a source", "Moves a source folder to the trash and takes it out of versioning.json. Needs confirm set to true.", Need.Delete, destructive = true, args = {
            repo(); source()
            bool("confirm", "Must be true")
        }) { a ->
            if (!a.bool("confirm")) return@tool fail("Set confirm to true to delete ${a.text("source")}")
            val repo = RepoFolder(a.repo())
            val source = repo.sources.firstOrNull { it.entry.id == a.text("source") } ?: return@tool fail("No source ${a.text("source")}")
            okText(SourceFiles.delete(repo, source))
        },
    )
}
