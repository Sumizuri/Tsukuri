package com.notakari.tsukuri.core.blocks

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// Turns blocks into a plain index.js that any app reading the format runs, with no Tsukuri needed.
object BlockCode {
    private val line = Json { encodeDefaults = true }

    const val Header: String = "// Made with Tsukuri blocks from blocks.json. Change the blocks in Tsukuri, or edit this file by hand and stop using blocks."

    fun write(source: BlockSource): String = buildString {
        appendLine(Header)
        appendLine("const BASE = ${quote(source.base.trimEnd('/'))};")
        appendLine("const FEEDS = ${line.encodeToString(ListSerializer(Feed.serializer()), source.feeds)};")
        appendLine("const requests = App.createRequestManager({ rateLimit: { requestsPerSecond: ${source.rate.coerceIn(1, 20)} } });")
        appendLine(HelpersJs.trim())
        appendLine()
        appendLine("class Source {")
        appendLine("  getSourceFeeds() {")
        appendLine("    return FEEDS.map((f) => ({ id: f.id, name: f.name }));")
        appendLine("  }")
        Method.entries.forEach { method ->
            appendLine()
            append(method(method, source.chain(method)))
        }
        appendLine("}")
        appendLine()
        appendLine("module.exports = { Source };")
    }

    // What each block gives to the next one, in order.
    fun kinds(chain: List<Block>): List<Kind> {
        var now = Kind.Nothing
        return chain.map { block ->
            if (block.on) {
                now = when (block) {
                    is Fetch -> when (block.read) {
                        "json" -> Kind.Json
                        "text" -> Kind.Text
                        else -> Kind.Page
                    }
                    is MakeList -> Kind.Items
                    is MakeObject -> Kind.Thing
                    is MakeValues -> Kind.Values
                    is Keep -> now
                    is Script -> Kind.Any
                }
            }
            now
        }
    }

    // A block reads the page with selectors when a page comes right before it, and the value before it with JSON paths otherwise.
    fun readsPage(chain: List<Block>, index: Int): Boolean = (kinds(chain).take(index).lastOrNull() ?: Kind.Nothing) == Kind.Page

    private fun method(method: Method, chain: List<Block>): String = buildString {
        val signature = when (method) {
            Method.Search -> "async getSearchResults(request, metadata)"
            Method.Details -> "async getMangaDetails(mangaId)"
            Method.Chapters -> "async getChapters(mangaId)"
            Method.Pages -> "async getChapterDetails(mangaId, chapterId)"
        }
        val input = when (method) {
            Method.Search -> "{ query: (request && request.title) || '', page: (metadata && metadata.page) || 1, feed: T.feed(request && request.feed) }"
            Method.Details, Method.Chapters -> "{ id: mangaId }"
            Method.Pages -> "{ id: mangaId, chapter: chapterId }"
        }
        appendLine("  $signature {")
        appendLine("    const input = $input;")
        appendLine("    let v;")
        appendLine("    let ${'$'};")
        if (method == Method.Search) appendLine("    let more = false;")
        chain.forEachIndexed { i, block ->
            if (!block.on) return@forEachIndexed
            appendLine("    // ${title(block)}")
            appendLine("    " + step(i, block, readsPage(chain, i), method))
        }
        appendLine("    " + finish(method, chain))
        appendLine("  }")
    }

    private fun step(i: Int, block: Block, page: Boolean, method: Method): String = when (block) {
        is Fetch -> {
            val spec = buildJsonObject {
                put("url", block.url)
                if (block.emptyUrl.isNotBlank()) put("empty", block.emptyUrl)
                if (block.post) put("post", true)
                if (block.body.isNotBlank()) put("body", block.body)
                put("read", block.read)
                if (block.browser) put("browser", true)
                if (block.wait.isNotBlank()) put("wait", block.wait)
            }
            val load = "v = T.step($i, await T.fetch($spec, input, v));"
            val paging = when {
                method != Method.Search -> ""
                block.next.isNotBlank() && block.read == "html" -> " more = ${'$'}(${quote(block.next)}).length > 0;"
                (block.url + block.emptyUrl + block.body).contains("{page}") -> " more = true;"
                else -> ""
            }
            if (block.read == "html") "$load ${'$'} = v;$paging" else "$load$paging"
        }
        is MakeList -> {
            val fields = fields(block.fields)
            if (page) "v = T.step($i, T.list(${'$'}, ${quote(block.css)}, $fields));" else "v = T.step($i, T.jlist(v, ${quote(block.css)}, $fields));"
        }
        is MakeObject -> {
            val fields = fields(block.fields)
            if (page) "v = T.step($i, T.row((f) => T.take(${'$'}, null, f), $fields));" else "v = T.step($i, T.row((f) => T.jtake(v, f), $fields));"
        }
        is MakeValues -> {
            val read = line.encodeToString(FieldRead.serializer(), block.read.copy(many = true))
            if (page) "v = T.step($i, T.take(${'$'}, null, $read));" else "v = T.step($i, T.jtake(v, $read));"
        }
        is Keep -> "v = T.step($i, T.keep(v, ${quote(block.field)}, ${quote(block.test)}, ${quote(block.value)}));"
        is Script -> "v = T.step($i, await (async (v, ${'$'}, input) => {\n${block.code.prependIndent("      ")}\n    })(v, ${'$'}, input));"
    }

    private fun finish(method: Method, chain: List<Block>): String = when (method) {
        Method.Search -> {
            val paged = chain.any { it is Fetch && it.on && (it.next.isNotBlank() || (it.url + it.emptyUrl + it.body).contains("{page}")) }
            val results = "const results = T.results(v);"
            if (paged) "$results\n    return { results, metadata: results.length && more ? { page: input.page + 1 } : undefined };"
            else "$results\n    return { results, metadata: undefined };"
        }
        Method.Details -> "return { mangaInfo: Object.assign({ status: 'UNKNOWN' }, v && typeof v === 'object' && !Array.isArray(v) ? v : {}) };"
        Method.Chapters -> "return T.chapters(v);"
        Method.Pages -> "return { id: chapterId, mangaId, pages: T.pages(v) };"
    }

    private fun fields(list: List<FieldRead>): String = line.encodeToString(ListSerializer(FieldRead.serializer()), list)

    fun title(block: Block): String = when (block) {
        is Fetch -> if (block.browser) "Open in the browser" else "Fetch ${block.read}"
        is MakeList -> "Make a list"
        is MakeObject -> "Make an object"
        is MakeValues -> "Make a list of values"
        is Keep -> "Keep only"
        is Script -> "JavaScript"
    }

    private fun quote(text: String): String = JsonPrimitive(text).toString()
}
