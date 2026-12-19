package com.notakari.tsukuri.cli

import com.notakari.hashiri.check.Outcome
import com.notakari.hashiri.check.SourceReport
import com.notakari.hashiri.repo.LocalSource
import com.notakari.hashiri.repo.RepoFolder
import com.notakari.hashiri.repo.RepoIndex
import com.notakari.hashiri.runtime.SyntaxCheck
import com.notakari.tsukuri.core.CheckAll
import com.notakari.tsukuri.core.Git
import com.notakari.tsukuri.core.RowStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

// tsukuri ci: file checks and source checks for a repository, with output GitHub Actions and test reports read.
object CiCli {
    private val mediums = setOf("comics", "novel", "anime", "both", "manga", "video")

    // One thing found, tied to a source and a file when there is one.
    private data class Finding(val source: String?, val file: String?, val error: Boolean, val text: String)

    val help = """
        |  tsukuri ci <repo> [--changed <git base>] [--quick] [--files-only] [--parallel 8]
        |                    [--format text|github|json] [--junit <file>] [--fail-on warn]   checks for pull requests and timers
        |  tsukuri ci init <repo>                    write a GitHub workflow that runs tsukuri ci
    """.trimMargin()

    fun run(args: List<String>): Int {
        if (args.firstOrNull() == "init") return init(File(args.getOrNull(1) ?: "."))
        val words = ArrayList<String>()
        val values = HashMap<String, String>()
        val flags = HashSet<String>()
        var i = 0
        while (i < args.size) {
            val a = args[i]
            when {
                a in setOf("--changed", "--parallel", "--format", "--junit", "--fail-on") -> { values[a.removePrefix("--")] = args.getOrNull(i + 1) ?: throw IllegalArgumentException("$a needs a value"); i++ }
                a.startsWith("--") -> flags += a.removePrefix("--")
                else -> words += a
            }
            i++
        }
        val root = File(words.firstOrNull() ?: ".").canonicalFile
        require(RepoFolder.isRepo(root)) { "${root.path} has no versioning.json" }
        val format = values["format"] ?: if (System.getenv("GITHUB_ACTIONS") == "true") "github" else "text"
        return runBlocking { ci(root, values["changed"], flags, values["parallel"]?.toIntOrNull(), format, values["junit"]?.let(::File), values["fail-on"] == "warn") }
    }

    private suspend fun ci(root: File, base: String?, flags: Set<String>, parallel: Int?, format: String, junit: File?, strict: Boolean): Int {
        val findings = ArrayList<Finding>()
        val repo = try {
            RepoFolder(root)
        } catch (error: Exception) {
            findings += Finding(null, "versioning.json", true, "versioning.json does not parse: ${error.message}")
            return finish(root, findings, emptyList(), format, junit, strict)
        }
        val changed = base?.let { changedSources(root, repo, it, findings) }
        val picked = repo.sources.filter { changed == null || it.entry.id in changed }
        if (changed != null) say(format, "${picked.size} changed sources since $base")
        fileChecks(root, repo, picked, findings)
        val reports = if ("files-only" in flags || picked.isEmpty() || findings.any { it.error && it.source == null }) {
            emptyList()
        } else {
            sourceChecks(root, picked.filter { s -> findings.none { it.error && it.source == s.entry.id } }, parallel, "quick" !in flags, format)
        }
        reports.filter { it.outcome != Outcome.Pass }.forEach { r ->
            val file = repo.source(r.sourceId)?.file?.relativeTo(root)?.invariantSeparatorsPath
            findings += Finding(r.sourceId, file, r.outcome == Outcome.Fail, r.summary)
        }
        return finish(root, findings, reports, format, junit, strict)
    }

    // The sources whose files changed since base, and a version check for each changed index.js.
    private fun changedSources(root: File, repo: RepoFolder, base: String, findings: MutableList<Finding>): Set<String> {
        val diff = Git.run(root, "diff", "--name-only", "$base...HEAD")
        require(diff.ok) { "git diff against $base failed: ${diff.out.lines().firstOrNull().orEmpty()}. In GitHub Actions, check out with fetch-depth: 0 so the base is there." }
        val files = diff.out.lines().filter { it.isNotBlank() } + Git.changes(root).map { it.path }
        val folders = repo.sources.associateBy { s -> s.file?.parentFile?.relativeTo(root)?.invariantSeparatorsPath.orEmpty() }
        val ids = files.mapNotNull { path -> folders.entries.firstOrNull { (folder, _) -> folder.isNotEmpty() && path.startsWith("$folder/") }?.value?.entry?.id }.toMutableSet()
        val old = Git.run(root, "show", "$base:versioning.json").takeIf { it.ok }?.out?.let { runCatching { RepoIndex.parse(it) }.getOrNull() }
        if ("versioning.json" in files && old != null) {
            repo.sources.forEach { s -> if (old.sources.firstOrNull { it.id == s.entry.id } != s.entry) ids += s.entry.id }
        }
        ids.forEach { id ->
            val now = repo.source(id) ?: return@forEach
            val before = old?.sources?.firstOrNull { it.id == id } ?: return@forEach
            val code = now.file?.relativeTo(root)?.invariantSeparatorsPath
            if (code != null && code in files && before.version == now.entry.version) {
                findings += Finding(id, "versioning.json", true, "index.js changed but the version is still ${now.entry.version}")
            }
        }
        return ids
    }

    private suspend fun fileChecks(root: File, repo: RepoFolder, sources: List<LocalSource>, findings: MutableList<Finding>) {
        repo.sources.groupBy { it.entry.id }.filter { it.value.size > 1 }.keys.forEach { findings += Finding(it, "versioning.json", true, "The id $it is used ${repo.sources.count { s -> s.entry.id == it }} times") }
        sources.forEach { s ->
            val e = s.entry
            val file = s.file
            val path = file?.relativeTo(root)?.invariantSeparatorsPath
            if (file == null || !file.isFile) {
                findings += Finding(e.id, "versioning.json", true, "No index.js for ${e.id}")
                return@forEach
            }
            SyntaxCheck.javascript(file.readText())?.let { findings += Finding(e.id, path + (it.line?.let { l -> ":$l" } ?: ""), true, "Syntax error: ${it.message}") }
            if (e.version.isBlank()) findings += Finding(e.id, "versioning.json", true, "No version")
            if (e.name.isBlank()) findings += Finding(e.id, "versioning.json", true, "No name")
            if (e.medium !in mediums) findings += Finding(e.id, "versioning.json", false, "Unknown medium ${e.medium}")
            when (s.hashMatches()) {
                false -> findings += Finding(e.id, "versioning.json", true, "sha256 does not match index.js. Run tsukuri hashes --fix.")
                null -> findings += Finding(e.id, "versioning.json", false, "No sha256")
                true -> Unit
            }
            if (e.hosts?.isEmpty() == true) findings += Finding(e.id, "versioning.json", true, "The hosts list is empty, so every request is refused")
        }
    }

    private suspend fun sourceChecks(root: File, sources: List<LocalSource>, parallel: Int?, full: Boolean, format: String): List<SourceReport> {
        val checks = CheckAll()
        val job = checks.start(root.path, sources, alerts = false, partial = true, parallel = parallel, full = full) ?: return emptyList()
        val printed = HashSet<String>()
        while (true) {
            val active = job.isActive
            checks.run.value.rows.filter { it.status == RowStatus.Done && it.entry.id !in printed }.forEach { row ->
                printed += row.entry.id
                row.report?.let { say(format, "${Cli.mark(it.outcome)} ${row.entry.id.padEnd(28)} ${it.summary}") }
            }
            if (!active) break
            delay(300)
        }
        return checks.run.value.rows.mapNotNull { it.report }
    }

    private fun say(format: String, line: String) {
        if (format == "json") System.err.println(line) else println(line)
    }

    private fun finish(root: File, all: List<Finding>, reports: List<SourceReport>, format: String, junit: File?, strict: Boolean): Int {
        // One list, by source, errors first, with versioning.json notes moved to the line of that entry.
        val entryLines = entryLines(root)
        val findings = all.distinct()
            .map { f -> if (f.file == "versioning.json" && f.source != null) f.copy(file = entryLines[f.source]?.let { "versioning.json:$it" } ?: f.file) else f }
            .sortedWith(compareBy<Finding>({ it.source.orEmpty() }, { !it.error }))
        val errors = findings.count { it.error }
        val warnings = findings.size - errors
        when (format) {
            "github" -> findings.forEach { f ->
                val (name, line) = f.file?.split(':')?.let { it[0] to it.getOrNull(1) } ?: (null to null)
                val props = listOfNotNull(name?.let { "file=${property(it)}" }, line?.let { "line=$it" }, "title=${property("Tsukuri: " + (f.source ?: "repository"))}")
                println("::${if (f.error) "error" else "warning"} ${props.joinToString(",")}::${data(f.text)}")
            }
            "json" -> println(buildJsonObject {
                put("ok", errors == 0 && (!strict || warnings == 0))
                put("errors", errors)
                put("warnings", warnings)
                put("checked", reports.size)
                put("findings", buildJsonArray { findings.forEach { f -> add(buildJsonObject { put("source", f.source); put("file", f.file); put("error", f.error); put("text", f.text) }) } })
            })
            else -> findings.groupBy { it.source ?: "repository" }.forEach { (source, list) ->
                println(source)
                list.forEach { println("  ${if (it.error) "error" else "warn "}  ${it.text}${it.file?.let { f -> "  ($f)" }.orEmpty()}") }
            }
        }
        if (format != "json") println("$errors errors, $warnings warnings, ${reports.size} sources run")
        System.getenv("GITHUB_STEP_SUMMARY")?.takeIf { it.isNotBlank() }?.let { runCatching { File(it).appendText(summary(findings, reports)) } }
        junit?.let { runCatching { it.absoluteFile.parentFile.mkdirs(); it.writeText(junit(root, findings, reports)) } }
        return if (errors > 0 || (strict && warnings > 0)) 1 else 0
    }

    // GitHub reads % and line ends in a note as codes, and also : and , in its fields.
    private fun data(s: String) = s.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")

    private fun property(s: String) = data(s).replace(":", "%3A").replace(",", "%2C")

    private fun entryLines(root: File): Map<String, Int> = runCatching {
        val found = HashMap<String, Int>()
        val pattern = Regex("\"id\"\\s*:\\s*\"([^\"]+)\"")
        File(root, "versioning.json").readLines().forEachIndexed { i, line -> pattern.find(line)?.let { found.putIfAbsent(it.groupValues[1], i + 1) } }
        found
    }.getOrDefault(emptyMap())

    private fun summary(findings: List<Finding>, reports: List<SourceReport>): String = buildString {
        val errors = findings.count { it.error }
        val passed = reports.count { r -> findings.none { it.source == r.sourceId } }
        appendLine("## Tsukuri")
        appendLine()
        appendLine("${if (errors == 0) "No errors" else "**$errors errors**"}, ${findings.size - errors} warnings. ${reports.size} sources run, $passed with no problem.")
        if (findings.isNotEmpty()) {
            appendLine()
            appendLine("| Source | Problems |")
            appendLine("| --- | --- |")
            findings.groupBy { it.source ?: "repository" }.entries.take(200).forEach { (source, list) ->
                val text = list.joinToString("<br>") { (if (it.error) "error: " else "warn: ") + it.text.replace("|", "\\|").replace("\n", " ") }
                appendLine("| `$source` | $text |")
            }
        }
        appendLine()
    }

    private fun junit(root: File, findings: List<Finding>, reports: List<SourceReport>): String = buildString {
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        val ids = (reports.map { it.sourceId } + findings.mapNotNull { it.source }).distinct()
        val failed = ids.count { id -> findings.any { it.source == id && it.error } }
        appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        appendLine("""<testsuite name="${esc(root.name)}" tests="${ids.size}" failures="$failed">""")
        ids.forEach { id ->
            val time = reports.firstOrNull { it.sourceId == id }?.millis?.let { it / 1000.0 } ?: 0.0
            val bad = findings.filter { it.source == id && it.error }
            append("""  <testcase classname="${esc(root.name)}" name="${esc(id)}" time="$time"""")
            if (bad.isEmpty()) appendLine("/>") else {
                appendLine(">")
                appendLine("""    <failure message="${esc(bad.first().text)}">${esc(bad.joinToString("\n") { it.text })}</failure>""")
                appendLine("  </testcase>")
            }
        }
        findings.filter { it.source == null && it.error }.forEach { appendLine("""  <testcase name="repository"><failure message="${esc(it.text)}"/></testcase>""") }
        appendLine("</testsuite>")
    }

    private fun init(root: File): Int {
        require(RepoFolder.isRepo(root)) { "${root.absolutePath} has no versioning.json" }
        val file = File(root, ".github/workflows/tsukuri.yml")
        if (file.isFile) {
            System.err.println("${file.path} is already there. Delete it first to write a new one.")
            return 2
        }
        file.parentFile.mkdirs()
        file.writeText(javaClass.getResource("/ci/tsukuri.yml")!!.readText())
        println("Wrote ${file.path}. Pull requests check the changed sources, and every source is checked each day.")
        return 0
    }
}
