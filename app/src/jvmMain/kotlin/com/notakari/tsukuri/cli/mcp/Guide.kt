package com.notakari.tsukuri.cli.mcp

import com.notakari.tsukuri.core.Tools
import com.notakari.tsukuri.core.History
import com.notakari.tsukuri.core.PrefsStore
import com.notakari.tsukuri.ui.editor.Catalog
import com.notakari.tsukuri.ui.editor.Item
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File

// What an AI tool should know before it writes a source, as guide topics, MCP resources and prompts.
object Guide {
    val topics = linkedMapOf(
        "format" to "The source format: methods, result shapes, versioning.json",
        "api" to "The App API, the request manager, cheerio and CryptoJS",
        "checks" to "What a check does and how to fix a broken source",
        "blocks" to "Block sources: blocks.json and its blocks",
        "example" to "A whole working source file to start from",
        "workflow" to "Which tools to call, in order, for each job",
    )

    fun topic(name: String): String = when (name) {
        "api" -> api()
        "example" -> "# A whole source\n\nThis is the file new_source writes. Every required method is in place. Change BASE and the selectors to fit a site.\n\n```js\n" + com.notakari.tsukuri.core.Template.example().trimEnd() + "\n```"
        in topics -> javaClass.getResource("/guide/$name.md")?.readText() ?: "The $name guide is missing from this build"
        else -> throw IllegalArgumentException("No guide $name. Topics: ${topics.keys.joinToString()}")
    }

    // Written from the same list the editor suggests from, so the two never differ.
    private fun api(): String = buildString {
        appendLine("# The App API")
        appendLine()
        fun group(title: String, prefix: String, items: List<Item>) {
            appendLine("## $title")
            appendLine()
            items.filter { !it.insert.endsWith(".") }.forEach { appendLine("- `$prefix${it.insert.replace("|", "...").lines().first()}`: ${it.about}") }
            appendLine()
        }
        group("App", "App.", Catalog.app)
        group("Request manager", "requests.", Catalog.requests)
        group("Response", "response.", Catalog.response)
        group("Saved values", "state.", Catalog.state)
        group("cheerio", "\$(el).", Catalog.cheerio)
        group("CryptoJS", "CryptoJS.", Catalog.crypto)
        group("Other globals", "", Catalog.globals)
        appendLine("## Source methods")
        appendLine()
        Catalog.methods.filter { it.label.startsWith("get") }.forEach { appendLine("- `${it.label}`: ${it.about}") }
    }.trimEnd()

    val tool: McpTool = tool("guide", "Read the guide", "How sources are written and checked. Read format and api before writing a source. Topics: ${topics.keys.joinToString()}.", args = {
        pick("topic", topics.entries.joinToString("; ") { "${it.key}: ${it.value}" }, topics.keys.toList())
    }) { a -> okText(topic(a.text("topic"))) }

    // Resources the AI app can attach: each guide, and the last run of the open repository.
    fun resources(): JsonObject = buildJsonObject {
        putJsonArray("resources") {
            topics.forEach { (name, about) ->
                add(buildJsonObject { put("uri", "tsukuri://guide/$name"); put("name", "Guide: $name"); put("description", about); put("mimeType", "text/markdown") })
            }
            PrefsStore.now.lastRepo?.let { repo ->
                add(buildJsonObject { put("uri", "tsukuri://run/last"); put("name", "Last check run of ${File(repo).name}"); put("mimeType", "application/json") })
            }
        }
    }

    fun templates(): JsonObject = buildJsonObject {
        putJsonArray("resourceTemplates") {
            add(buildJsonObject { put("uriTemplate", "tsukuri://source/{id}"); put("name", "Source code"); put("description", "index.js of a source in the open repository"); put("mimeType", "text/javascript") })
            add(buildJsonObject { put("uriTemplate", "tsukuri://guide/{topic}"); put("name", "Guide"); put("mimeType", "text/markdown") })
        }
    }

    fun read(uri: String): JsonObject {
        val (mime, text) = when {
            uri.startsWith("tsukuri://guide/") -> "text/markdown" to topic(uri.removePrefix("tsukuri://guide/"))
            uri == "tsukuri://run/last" -> {
                val repo = PrefsStore.now.lastRepo ?: throw IllegalArgumentException("No repository was opened in Tsukuri yet")
                val run = History.last(repo) ?: throw IllegalArgumentException("No run saved for $repo yet")
                "application/json" to RunTools.summary(run.reports, run.startedAt).toString()
            }
            uri.startsWith("tsukuri://source/") -> {
                val repo = PrefsStore.now.lastRepo ?: throw IllegalArgumentException("No repository was opened in Tsukuri yet")
                val id = uri.removePrefix("tsukuri://source/")
                val source = com.notakari.tsukuri.core.Tools.source(repo, id)
                "text/javascript" to (source.code ?: throw IllegalArgumentException("$id has no index.js"))
            }
            else -> throw IllegalArgumentException("Unknown resource $uri")
        }
        return buildJsonObject { putJsonArray("contents") { add(buildJsonObject { put("uri", uri); put("mimeType", mime); put("text", text) }) } }
    }

    // Suggestions while a person fills in a prompt or a resource address: source ids, topics and repositories.
    fun complete(params: JsonObject): JsonObject {
        val arg = params["argument"] as? JsonObject
        val name = (arg?.get("name") as? JsonPrimitive)?.contentOrNull.orEmpty()
        val typed = (arg?.get("value") as? JsonPrimitive)?.contentOrNull.orEmpty()
        val given = (params["context"] as? JsonObject)?.get("arguments") as? JsonObject
        val repo = (given?.get("repo") as? JsonPrimitive)?.contentOrNull ?: PrefsStore.now.lastRepo
        val all = when (name) {
            "source", "id" -> repo?.let { r -> runCatching { com.notakari.tsukuri.core.Engine.open(File(r)).sources.map { it.entry.id } }.getOrNull() }.orEmpty()
            "topic" -> topics.keys.toList()
            "repo" -> (listOfNotNull(PrefsStore.now.lastRepo) + PrefsStore.now.recent).distinct()
            else -> emptyList()
        }
        val hits = all.filter { it.contains(typed, ignoreCase = true) }.sortedBy { !it.startsWith(typed, ignoreCase = true) }
        return buildJsonObject {
            putJsonObject("completion") {
                put("values", buildJsonArray { hits.take(100).forEach { add(JsonPrimitive(it)) } })
                put("total", hits.size)
                put("hasMore", hits.size > 100)
            }
        }
    }

    // Prompts: ready made starts for the common jobs.
    private class Prompt(val name: String, val title: String, val about: String, val args: List<Pair<String, String>>, val text: (Map<String, String>) -> String)

    private val prompts = listOf(
        Prompt("fix_source", "Fix a broken source", "Find why a source fails and fix it", listOf("repo" to "The repository folder", "source" to "The source id")) { a ->
            "Fix the source ${a["source"]} in ${a["repo"]}. Read the guide topics format and checks first. Run check_source, find the first failing step, " +
                "run that method with run_method and look at the page with fetch_url or test_selector. Edit index.js with edit_file in the style of the file. " +
                "Run the method and check_source again until it passes, then bump_version with patch."
        },
        Prompt("new_source", "Make a new source", "Write a source for a site", listOf("repo" to "The repository folder", "site" to "The site address")) { a ->
            "Write a new source for ${a["site"]} in ${a["repo"]}. Read the guide topics format, api and example first. Use find_search to find the search address, " +
                "fetch_url and test_selector to find the parts of each page, then new_source and edit_file to write it. " +
                "Run each method with run_method as you go, and finish with check_source and syntax_check."
        },
        Prompt("review_source", "Review a source", "Look for problems in a source without changing it", listOf("repo" to "The repository folder", "source" to "The source id")) { a ->
            "Review the source ${a["source"]} in ${a["repo"]} without changing files. Read it with read_file, run check_source, and list real problems: " +
                "wrong result fields, missing hosts, seconds instead of milliseconds, empty lists where an Error is better, and requests that could be fewer."
        },
        Prompt("triage_run", "Triage a check run", "Sort the broken sources of the last run", listOf("repo" to "The repository folder")) { a ->
            "Look at the last check run of ${a["repo"]} with last_run. Group the broken sources by cause: site down, bot check, changed page, code error. " +
                "For each group say what to do, and start with the newly broken ones."
        },
        Prompt("blocks_source", "Make a block source", "Build a source from blocks", listOf("folder" to "The new source folder, inside a repository", "site" to "The site address")) { a ->
            "Make a block source for ${a["site"]} in ${a["folder"]}. Read the guide topic blocks first. Start with blocks_auto and look at what it is not sure of. Run each method with blocks_run, " +
                "fix blocks.json with edit_file, use blocks_suggest for selectors, and finish with blocks_write."
        },
    )

    fun promptList(): JsonObject = buildJsonObject {
        putJsonArray("prompts") {
            prompts.forEach { p ->
                add(buildJsonObject {
                    put("name", p.name)
                    put("title", p.title)
                    put("description", p.about)
                    putJsonArray("arguments") { p.args.forEach { (n, h) -> add(buildJsonObject { put("name", n); put("description", h); put("required", true) }) } }
                })
            }
        }
    }

    fun prompt(name: String, args: Map<String, String>): JsonObject {
        val p = prompts.firstOrNull { it.name == name } ?: throw IllegalArgumentException("Unknown prompt $name")
        return buildJsonObject {
            put("description", p.about)
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    putJsonObject("content") { put("type", "text"); put("text", p.text(args)) }
                })
            })
        }
    }
}
