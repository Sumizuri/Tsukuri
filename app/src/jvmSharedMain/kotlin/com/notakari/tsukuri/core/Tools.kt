package com.notakari.tsukuri.core

import com.notakari.hashiri.net.Exchange
import com.notakari.hashiri.net.ExchangeListener
import com.notakari.hashiri.net.HostRules
import com.notakari.hashiri.net.HttpRequest
import com.notakari.hashiri.net.SourceHttp
import com.notakari.hashiri.repo.LocalSource
import com.notakari.hashiri.runtime.CallResult
import com.notakari.hashiri.runtime.SourceLoadException
import com.notakari.hashiri.runtime.SourceRuntime
import com.notakari.hashiri.shape.Issue
import com.notakari.hashiri.shape.ShapeCheck
import com.notakari.tsukuri.core.ConsoleLog
import com.notakari.tsukuri.core.Engine
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File
import java.util.Collections

// What a tool gave back, as text for people and as JSON for programs.
data class Answer(val ok: Boolean, val text: String, val json: String)

// One match of a selector.
@Serializable
data class Match(val i: Int, val text: String, val attr: String? = null, val html: String)

// What a selector found on a page.
@Serializable
data class SelectResult(val url: String, val status: Int, val count: Int, val matches: List<Match>, val error: String? = null, val bytes: Int = 0)

// The work behind the command line and MCP, done the same way the window does it.
object Tools {
    private val pretty = Json { prettyPrint = true }
    private val compact = Json { encodeDefaults = true }

    fun source(path: String, id: String): LocalSource {
        val opened = Engine.open(File(path))
        return opened.sources.firstOrNull { it.entry.id == id } ?: opened.sources.singleOrNull()?.takeIf { !opened.isRepo }
            ?: throw IllegalArgumentException("No source $id in ${opened.title}")
    }

    suspend fun callMethod(source: LocalSource, verb: String, rest: List<String>): Answer {
        val (method, args) = when (verb) {
            "browse" -> "getSearchResults" to listOf(buildJsonObject { put("feed", rest.firstOrNull() ?: "recent") })
            "search" -> "getSearchResults" to listOf(buildJsonObject { put("title", rest.joinToString(" ")); put("feed", "recent") })
            "details" -> "getMangaDetails" to listOf(JsonPrimitive(rest.need(0, "a mangaId")))
            "chapters" -> "getChapters" to listOf(JsonPrimitive(rest.need(0, "a mangaId")))
            "dates" -> "getChapterDates" to listOf(JsonPrimitive(rest.need(0, "a mangaId")))
            "pages" -> "getChapterDetails" to listOf(JsonPrimitive(rest.need(0, "a mangaId")), JsonPrimitive(rest.need(1, "a chapterId")))
            "videos" -> "getVideos" to listOf(JsonPrimitive(rest.need(0, "a mangaId")), JsonPrimitive(rest.need(1, "a chapterId")))
            "genres" -> "getSearchTags" to emptyList()
            "feeds" -> "getSourceFeeds" to emptyList()
            "call" -> rest.need(0, "a method name") to (Json.parseToJsonElement(rest.getOrNull(1) ?: "[]") as JsonArray).toList()
            else -> throw IllegalArgumentException("Unknown method $verb. Use browse, search, details, chapters, pages, videos, genres, feeds, dates or call.")
        }
        return call(source, method, args)
    }

    suspend fun call(source: LocalSource, method: String, args: List<JsonElement>): Answer = withSource(source) { js, logs, traffic ->
        val result = js.call(method, args)
        val issues = (result as? CallResult.Value)?.let { shapeOf(method, it, source.entry.isProse) }.orEmpty()
        val body = buildJsonObject {
            put("source", source.entry.id)
            put("method", method)
            when (result) {
                is CallResult.Value -> {
                    put("ok", true)
                    put("millis", result.millis)
                    put("value", result.value)
                }
                is CallResult.Failure -> {
                    put("ok", false)
                    put("error", result.message)
                    result.stack?.let { put("stack", it) }
                }
                is CallResult.Missing -> {
                    put("ok", false)
                    put("error", "the source has no $method")
                }
            }
            putJsonArray("issues") { issues.forEach { add(buildJsonObject { put("severity", it.severity.name); put("path", it.path); put("message", it.message) }) } }
            putJsonArray("console") { logs.forEach { add("${it.level.name.lowercase()}: ${it.text}") } }
            put("requests", traffic(this@withSource))
        }
        val text = buildString {
            when (result) {
                is CallResult.Value -> appendLine(pretty.encodeToString(JsonElement.serializer(), result.value))
                is CallResult.Failure -> appendLine("Error: ${result.message}")
                is CallResult.Missing -> appendLine("The source has no $method")
            }
            issues.forEach { appendLine("${it.severity.name.lowercase()}: ${it.path.ifEmpty { "result" }} ${it.message}") }
            logs.forEach { appendLine("console ${it.level.name.lowercase()}: ${it.text}") }
        }.trimEnd()
        Answer(result is CallResult.Value && issues.none { it.severity == com.notakari.hashiri.shape.Severity.Fail }, text, pretty.encodeToString(JsonObject.serializer(), body))
    }

    suspend fun eval(source: LocalSource, code: String): Answer = withSource(source) { js, logs, _ ->
        js.evaluate("globalThis.source = __hs_source")
        val result = js.evaluate(code)
        val text = (logs.map { "console ${it.level.name.lowercase()}: ${it.text}" } + result.text).joinToString("\n")
        val body = buildJsonObject {
            put("ok", result.ok)
            put("value", result.text)
            result.stack?.let { put("stack", it) }
            putJsonArray("console") { logs.forEach { add("${it.level.name.lowercase()}: ${it.text}") } }
        }
        Answer(result.ok, text, pretty.encodeToString(JsonObject.serializer(), body))
    }

    suspend fun select(url: String, selector: String, attr: String?, repo: String?, sourceId: String?): Answer {
        val hosts = if (repo != null && sourceId != null) source(repo, sourceId).entry.hosts else null
        val result = selectOn(url, selector, attr, hosts)
        val text = result.error ?: buildString {
            appendLine("${result.count} matches on ${result.url} (HTTP ${result.status})")
            result.matches.take(50).forEach { m -> appendLine("${m.i + 1}  ${m.attr?.let { "$it  " }.orEmpty()}${m.text.take(120)}") }
        }.trimEnd()
        return Answer(result.error == null, text, pretty.encodeToString(SelectResult.serializer(), result))
    }

    // Fetches a page the way a source would and runs a selector on it with the same cheerio.
    suspend fun selectOn(url: String, selector: String, attr: String?, hosts: List<String>?, html: String? = null): SelectResult {
        val transport = Engine.transport()
        try {
            val page = if (html != null) {
                com.notakari.hashiri.net.HttpResponse(200, emptyMap(), html, url)
            } else {
                SourceHttp("selector", transport, HostRules(hosts)).send(HttpRequest(url))
            }
            val js = SourceRuntime.load("selector", "class Source {}\nmodule.exports = { Source };", null, Engine.options(transport))
            try {
                val q = { s: String? -> if (s == null) "null" else JsonPrimitive(s).toString() }
                val code = """
                    (() => {
                      const ${'$'} = cheerio.load(${q(page.data)});
                      const found = ${'$'}(${q(selector)});
                      const out = [];
                      found.each((i, el) => {
                        if (out.length >= 500) return false;
                        const a = ${q(attr)};
                        out.push({ i, text: ${'$'}(el).text().trim().replace(/\s+/g, ' ').slice(0, 400), attr: a ? (${'$'}(el).attr(a) ?? null) : null, html: (${'$'}.html(el) || '').slice(0, 600) });
                      });
                      return JSON.stringify({ count: found.length, matches: out });
                    })()
                """.trimIndent()
                val result = js.evaluate(code)
                if (!result.ok) return SelectResult(url, page.status, 0, emptyList(), "The selector failed: ${result.text}", page.data.length)
                val parsed = Json.parseToJsonElement(result.text) as JsonObject
                val matches = compact.decodeFromJsonElement(kotlinx.serialization.builtins.ListSerializer(Match.serializer()), parsed["matches"]!!)
                return SelectResult(page.url, page.status, (parsed["count"] as JsonPrimitive).content.toInt(), matches, null, page.data.length)
            } finally {
                js.close()
            }
        } catch (error: Exception) {
            return SelectResult(url, 0, 0, emptyList(), error.message ?: error.toString())
        } finally {
            transport.close()
        }
    }

    private suspend fun withSource(
        source: LocalSource,
        work: suspend Requests.(SourceRuntime, List<com.notakari.hashiri.runtime.LogLine>, Requests.() -> JsonArray) -> Answer,
    ): Answer {
        val console = ConsoleLog()
        val requests = Requests()
        val transport = Engine.transport()
        val js = try {
            SourceRuntime.load(source.entry.id, source.code ?: return Answer(false, "index.js is missing", "{\"ok\":false,\"error\":\"index.js is missing\"}"), source.entry.hosts, Engine.options(transport, console, requests))
        } catch (error: SourceLoadException) {
            transport.close()
            val body = buildJsonObject { put("ok", false); put("error", "the file did not load: ${error.message}"); error.stack?.let { put("stack", it) } }
            return Answer(false, "The file did not load: ${error.message}", pretty.encodeToString(JsonObject.serializer(), body))
        }
        try {
            val logs = LazyLogs(console)
            return requests.work(js, logs) { summary() }
        } finally {
            js.close()
            transport.close()
        }
    }

    private fun shapeOf(method: String, value: CallResult.Value, prose: Boolean): List<Issue> = when (method) {
        "getSearchResults" -> ShapeCheck.searchResults(value.value)
        "getMangaDetails" -> ShapeCheck.details(value.value)
        "getChapters" -> ShapeCheck.chapters(value.value)
        "getChapterDetails" -> ShapeCheck.chapterDetails(value.value, prose)
        "getVideos" -> ShapeCheck.videos(value.value)
        "getSearchTags" -> ShapeCheck.tags(value.value)
        "getSourceFeeds" -> ShapeCheck.feeds(value.value, value.promised)
        else -> emptyList()
    }

    private fun List<String>.need(index: Int, what: String) = getOrNull(index) ?: throw IllegalArgumentException("Missing $what")

    // Collects the requests of one tool call.
    class Requests : ExchangeListener {
        val all: MutableList<Exchange> = Collections.synchronizedList(mutableListOf())

        override fun onExchange(exchange: Exchange) {
            all += exchange
        }

        fun summary(): JsonArray = buildJsonArray {
            synchronized(all) { all.toList() }.forEach { e ->
                add(buildJsonObject {
                    put("method", e.request.method)
                    put("url", e.request.url)
                    put("kind", e.kind.name)
                    e.status?.let { put("status", it) }
                    put("millis", e.millis)
                    e.note?.let { put("note", it) }
                })
            }
        }
    }

    // A live view of the console lines that reads them when the tool is done.
    private class LazyLogs(private val console: ConsoleLog) : AbstractList<com.notakari.hashiri.runtime.LogLine>() {
        override val size: Int get() = console.lines.value.size

        override fun get(index: Int) = console.lines.value[index]
    }
}
