package com.notakari.tsukuri.cli.mcp

import com.notakari.tsukuri.core.Answer
import com.notakari.tsukuri.cli.BlocksCli
import com.notakari.tsukuri.core.Git
import com.notakari.tsukuri.core.GitResult
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream

// Git and block source tools.
object WorkTools {
    private const val BlocksHelp = "A source folder that has or gets blocks.json beside index.js"

    val git: List<McpTool> = listOf(
        tool("git_status", "Git status", "The branch, how far it is from its remote, and every changed file.", args = { repo() }) { a ->
            val repo = a.repo()
            if (!Git.isRepo(repo)) return@tool fail("${repo.path} is not a git folder")
            val ahead = Git.aheadBehind(repo)
            ok(buildJsonObject {
                put("branch", Git.branch(repo))
                put("remote", Git.remote(repo))
                put("ahead", ahead?.first)
                put("behind", ahead?.second)
                put("changes", buildJsonArray { Git.changes(repo).forEach { c -> add(buildJsonObject { put("path", c.path); put("change", c.label) }) } })
            })
        },
        tool("git_diff", "Git diff", "The diff of the changed files, or of one file.", args = {
            repo()
            text("path", "One file, relative to repo", required = false)
        }) { a ->
            val repo = a.repo()
            val only = a.optional("path")
            val changes = Git.changes(repo).filter { only == null || it.path == only }
            if (changes.isEmpty()) return@tool okText("No changes")
            okText(changes.joinToString("\n") { Git.diff(repo, it) }.take(200_000))
        },
        tool("git_log", "Git log", "The latest commits.", args = { repo(); int("count", "How many commits", 20) }) { a ->
            okText(Git.log(a.repo(), a.int("count") ?: 20).joinToString("\n").ifEmpty { "No commits yet" })
        },
        tool("git_commit", "Commit", "Commits every change in the repository with a message.", Need.Git, args = {
            repo()
            text("message", "The commit message")
        }) { a -> result(Git.commitAll(a.repo(), a.text("message")), "Committed") },
        tool("git_pull", "Pull", "Pulls from the remote, only when it fits without a merge.", Need.Git, openWorld = true, args = { repo() }) { a ->
            result(Git.pull(a.repo()), "Pulled")
        },
        tool("git_push", "Push", "Pushes the branch to its remote.", Need.Git, openWorld = true, args = { repo() }) { a -> result(Git.push(a.repo()), "Pushed") },
    )

    val blocks: List<McpTool> = listOf(
        tool("blocks_new", "New block source", "Makes a block source folder from a site address. The template is found by itself unless given.", Need.Write, openWorld = true, args = {
            text("folder", "The new source folder")
            text("site", "The site address")
            pick("template", "The starting blocks, auto finds it from the page", listOf("auto", "plain", "madara", "themesia", "json"), default = "auto")
        }) { a -> blocks("new", a.text("folder"), a.text("site"), "--template", a.optional("template") ?: "auto") },
        tool("blocks_auto", "Read a site by itself", "Walks a site and works out its lists, search, genres, orders, details, chapters and pages or videos by clear rules, then runs the result and says how sure it is. Writes a block source when a folder is given. Takes one to three minutes.", Need.Write, openWorld = true, args = {
            text("site", "The address of the site, or of a page of it that lists titles")
            text("folder", "Where to write the source. Leave it out to only see the result", required = false)
            bool("add", "Add it to the repository instead, with its entry in versioning.json: language, rating, kind, icon and what it can do")
            repo()
            text("category", "The category folder in the repository, such as en", required = false)
        }) { a -> auto(a.text("site"), a.optional("folder"), if (a.bool("add")) a.repo() else null, a.optional("category").orEmpty()) },
        tool("blocks_repair", "Mend a block source", "Runs every part of a block source, finds what the site changed, and mends only that. Without apply it only says what it would change.", Need.Write, openWorld = true, args = {
            text("folder", BlocksHelp)
            bool("apply", "Write the mended source")
        }) { a -> if (a.bool("apply")) blocks("repair", a.text("folder"), "--apply") else blocks("repair", a.text("folder")) },
        tool("blocks_run", "Run blocks", "Runs one method of a block source and shows what each block gave.", openWorld = true, args = {
            text("folder", BlocksHelp)
            pick("method", "The method to run", listOf("browse", "search", "details", "chapters", "pages", "videos", "genres", "sorts", "genre", "sort"))
            list("args", "browse [feed], search [words], details [id], chapters [id], pages [id, chapter], videos [id, episode], genres, sorts, genre [id, feed] and sort [id, feed] to browse by one")
        }) { a -> blocks("run", a.text("folder"), a.text("method"), *a.list("args").toTypedArray()) },
        tool("blocks_code", "Show block code", "The index.js the blocks would write, without writing it.", args = { text("folder", BlocksHelp) }) { a ->
            blocks("code", a.text("folder"))
        },
        tool("blocks_write", "Write block code", "Writes index.js from blocks.json and fixes the sha256. The old index.js is kept in Tsukuri's backups.", Need.Write, args = {
            text("folder", BlocksHelp)
        }) { a -> blocks("write", a.text("folder")) },
        tool(
            "ci_check", "Check like CI",
            "The checks a pull request gets: versioning.json, ids, syntax, sha256, a new version for each changed index.js, then the sources run. With base, only sources changed since that git ref. files_only skips running.",
            openWorld = true,
            args = {
                repo()
                text("base", "A git ref such as origin/main. Only sources changed since it are checked.", required = false)
                bool("files_only", "Only the file checks, no network")
                bool("quick", "Only the main steps when sources run", true)
            },
        ) { a ->
            val words = buildList {
                add(a.repo().path)
                a.optional("base")?.let { add("--changed"); add(it) }
                if (a.bool("files_only")) add("--files-only")
                if (a.boolOrNull("quick") != false) add("--quick")
                add("--format"); add("json")
            }
            val (_, out, err) = capture { com.notakari.tsukuri.cli.CiCli.run(words) }
            val json = out.lines().lastOrNull { it.startsWith("{") } ?: return@tool fail(err.trim().ifEmpty { "ci gave nothing" })
            com.notakari.tsukuri.core.Answer(true, "", json)
        },
        tool("blocks_suggest", "Suggest selectors", "Finds selectors for text you can see on a page, for one method.", openWorld = true, args = {
            text("url", "The page address")
            pick("method", "The method the text belongs to", listOf("search", "details", "chapters", "pages", "genres", "videos"))
            text("text", "Text seen on the page, such as a title")
        }) { a -> blocks("suggest", a.text("url"), a.text("method"), a.text("text")) },
    )

    private fun result(r: GitResult, done: String): Answer = if (r.ok) okText("$done. ${r.out}".trim()) else fail(r.out.ifBlank { "git failed with code ${r.code}" })

    // Runs the blocks command and keeps what it printed, since the MCP answer is the only output.
    private fun blocks(vararg words: String): Answer {
        if (words.size > 1 && words[0] != "suggest") Inside.file(File(words[1], "index.js").path)
        val (code, out, err) = capture { BlocksCli.run(words.toList()) }
        val text = (out + "\n" + err).trim()
        return if (code == 0) okText(text) else fail(text.ifEmpty { "blocks failed" })
    }

    private fun auto(site: String, folder: String?, repo: File?, category: String): Answer {
        if (folder != null) Inside.file(File(folder, "index.js").path)
        val (code, out, err) = capture { com.notakari.tsukuri.cli.AutoCli.run(listOfNotNull(site, folder?.let { "--into" }, folder) + (repo?.let { listOf("--repo", it.path) + if (category.isBlank()) emptyList() else listOf("--category", category) } ?: emptyList())) }
        val text = (out + "\n" + err).trim()
        // A partly read site is still worth its answer, so only an empty one counts as failed.
        return if (code == 0 || "% sure" in text) okText(text) else fail(text.ifEmpty { "The site could not be read" })
    }

    // Runs a command and keeps what it printed, since the MCP answer is the only output.
    private fun capture(work: () -> Int): Triple<Int, String, String> {
        val outBuffer = ByteArrayOutputStream()
        val errBuffer = ByteArrayOutputStream()
        val (out, err) = System.out to System.err
        val code = synchronized(WorkTools) {
            try {
                System.setOut(PrintStream(outBuffer, true, Charsets.UTF_8))
                System.setErr(PrintStream(errBuffer, true, Charsets.UTF_8))
                work()
            } finally {
                System.setOut(out)
                System.setErr(err)
            }
        }
        return Triple(code, outBuffer.toString(Charsets.UTF_8), errBuffer.toString(Charsets.UTF_8))
    }
}
