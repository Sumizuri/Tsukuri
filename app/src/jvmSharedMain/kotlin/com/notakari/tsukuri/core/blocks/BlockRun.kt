package com.notakari.tsukuri.core.blocks

import com.notakari.hashiri.runtime.CallResult
import com.notakari.hashiri.runtime.SourceLoadException
import com.notakari.hashiri.runtime.SourceRuntime
import com.notakari.hashiri.shape.Issue
import com.notakari.hashiri.shape.ShapeCheck
import com.notakari.tsukuri.core.ConsoleLog
import com.notakari.tsukuri.core.Engine
import com.notakari.tsukuri.core.NetworkLog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

// What a method is run with in the preview.
data class Sample(val query: String = "", val feed: String = "", val id: String = "", val chapter: String = "", val page: Int = 1, val genres: List<Pick> = emptyList(), val sort: String = "")

// A page one block fetched.
data class PageView(val url: String, val status: Int, val size: Int, val title: String, val html: String)

// What came out of one block.
data class StepView(val page: PageView?, val value: JsonElement?, val count: Int?)

// How one preview run of a method went.
data class RunOutcome(
    val steps: Map<Int, StepView>,
    val result: JsonElement?,
    val error: String?,
    val failedAt: Int?,
    val issues: List<Issue>,
    val millis: Long,
)

// Runs the made code of one method and keeps what each block gave. Pages are kept between runs, so changing a block does not fetch again.
class BlockRunner(private val console: ConsoleLog?, private val network: NetworkLog?) {
    private val cache = object : LinkedHashMap<String, JsonElement>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, JsonElement>?): Boolean = size > 60
    }

    fun forget() = synchronized(cache) { cache.clear() }

    suspend fun run(source: BlockSource, hosts: List<String>?, method: Method, sample: Sample): RunOutcome {
        val started = System.currentTimeMillis()
        val transport = Engine.transport()
        val runtime = try {
            SourceRuntime.load("blocks", BlockCode.write(source), allowed(source, hosts), Engine.options(transport, console, network))
        } catch (error: SourceLoadException) {
            transport.close()
            return RunOutcome(emptyMap(), null, "The made code did not load: ${error.message}", null, emptyList(), 0)
        }
        try {
            val kept = synchronized(cache) { JsonObject(LinkedHashMap(cache)) }
            runtime.evaluate("globalThis.__tsTrace = []")
            runtime.evaluate("globalThis.__tsFresh = {}")
            runtime.evaluate("globalThis.__tsCache = JSON.parse(${JsonPrimitive(kept.toString())})")
            val call = runtime.call(method.js, args(method, sample))
            val out = runtime.evaluate("JSON.stringify({ trace: globalThis.__tsTrace, fresh: globalThis.__tsFresh })")
            val got = runCatching { Json.parseToJsonElement(out.text).jsonObject }.getOrNull()
            (got?.get("fresh") as? JsonObject)?.let { fresh -> synchronized(cache) { cache.putAll(fresh) } }
            val steps = (got?.get("trace") as? JsonArray).orEmpty().mapNotNull { step(it) }.toMap()
            val chain = source.chain(method)
            val millis = System.currentTimeMillis() - started
            return when (call) {
                is CallResult.Value -> RunOutcome(steps, call.value, null, null, shape(method, call.value), millis)
                is CallResult.Failure -> {
                    val last = steps.keys.filter { it < 1000 }.maxOrNull() ?: -1
                    val at = chain.indices.firstOrNull { it > last && chain[it].on }
                    RunOutcome(steps, null, call.message, at, emptyList(), millis)
                }
                is CallResult.Missing -> RunOutcome(steps, null, "${method.js} is missing", null, emptyList(), millis)
            }
        } finally {
            runtime.close()
            transport.close()
        }
    }

    private fun step(element: JsonElement): Pair<Int, StepView>? {
        val o = element as? JsonObject ?: return null
        val i = (o["i"] as? JsonPrimitive)?.intOrNull ?: return null
        val v = o["v"] as? JsonObject ?: return null
        val page = (v["page"] as? JsonObject)?.let { p ->
            PageView(
                url = text(p, "url"),
                status = (p["status"] as? JsonPrimitive)?.intOrNull ?: 0,
                size = (p["size"] as? JsonPrimitive)?.intOrNull ?: 0,
                title = text(p, "title"),
                html = text(p, "html"),
            )
        }
        return i to StepView(page, v["value"]?.takeIf { it !is JsonNull }, (v["count"] as? JsonPrimitive)?.intOrNull)
    }

    private fun text(o: JsonObject, key: String) = (o[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun shape(method: Method, value: JsonElement): List<Issue> = when (method) {
        Method.Search -> ShapeCheck.searchResults(value)
        Method.Details -> ShapeCheck.details(value)
        Method.Chapters -> ShapeCheck.chapters(value)
        Method.Pages -> ShapeCheck.chapterDetails(value, prose = (value as? JsonObject)?.containsKey("text") == true)
        Method.Genres, Method.Sorts -> ShapeCheck.tags(value)
        Method.Videos -> ShapeCheck.videos(value)
    }

    // Puts a page that was already loaded into the kept pages, so a run does not ask the site again.
    fun seed(url: String, status: Int, data: String, browser: Boolean) = synchronized(cache) {
        cache["GET " + url + if (browser) " browser" else ""] = buildJsonObject {
            put("status", status)
            put("data", data)
        }
    }

    companion object {
        fun args(method: Method, sample: Sample): List<JsonElement> = when (method) {
            Method.Search -> listOfNotNull(
                buildJsonObject {
                    if (sample.query.isNotBlank()) put("title", sample.query)
                    put("feed", sample.feed.ifBlank { "recent" })
                    if (sample.genres.isNotEmpty()) put("includedTags", JsonArray(sample.genres.map { g -> buildJsonObject { put("id", g.id); put("label", g.label) } }))
                    if (sample.sort.isNotBlank()) put("sortId", sample.sort)
                },
                if (sample.page > 1) buildJsonObject { put("page", sample.page) } else null,
            )
            Method.Details, Method.Chapters -> listOf(JsonPrimitive(sample.id))
            Method.Pages, Method.Videos -> listOf(JsonPrimitive(sample.id), JsonPrimitive(sample.chapter))
            Method.Genres, Method.Sorts -> emptyList()
        }

        // The site's own host and its subdomains, on top of what the entry lists. No list at all lets every host through.
        fun allowed(source: BlockSource, hosts: List<String>?): List<String>? {
            if (hosts.isNullOrEmpty()) return null
            val host = runCatching { java.net.URI(source.base).host }.getOrNull()?.removePrefix("www.") ?: return hosts
            return (hosts + listOf(host, "*.$host")).distinct()
        }
    }
}
