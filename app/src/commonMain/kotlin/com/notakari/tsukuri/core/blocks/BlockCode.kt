package com.notakari.tsukuri.core.blocks

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// Turns blocks into a plain index.js that any app reading the format runs, with no Tsukuri needed.
object BlockCode {
    private val line = Json

    const val Header: String = "// Made with Tsukuri blocks from blocks.json. Change the blocks in Tsukuri, or edit this file by hand and stop using blocks."

    fun write(source: BlockSource): String = buildString {
        appendLine(Header)
        appendLine("const BASE = ${quote(source.base.trimEnd('/'))};")
        appendLine("const FEEDS = ${line.encodeToString(ListSerializer(Feed.serializer()), source.feeds)};")
        if (source.bigCover.isNotBlank()) appendLine("const BIG = ${quote(source.bigCover)};")
        appendLine("const requests = App.createRequestManager({ rateLimit: { requestsPerSecond: ${source.rate.coerceIn(1, 20)} } });")
        appendLine(HelpersJs.trim())
        appendLine(FieldHelpersJs.trim())
        if (Method.entries.any { m -> deep(source.chain(m)).any { it is Streams && it.on } }) appendLine(VideoHelpersJs.trim())
        appendLine()
        appendLine("class Source {")
        appendLine("  getSourceFeeds() {")
        appendLine("    return FEEDS.map((f) => ({ id: f.id, name: f.name }));")
        appendLine("  }")
        Method.entries.filter { m -> !m.optional || source.chain(m).any { it.on } }.forEach { method ->
            appendLine()
            append(method(method, source.chain(method), source.referer))
        }
        appendLine("}")
        appendLine()
        appendLine("module.exports = { Source };")
    }

    // What each block gives to the next one, in order.
    fun kinds(chain: List<Block>, start: Kind = Kind.Nothing): List<Kind> {
        var now = start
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
                    is Prose -> Kind.Text
                    is Dig -> if (block.kind == "json") Kind.Json else Kind.Values
                    is Visit, is Arrange, is Unscramble -> now
                    is Save -> if (block.back) Kind.Page else now
                    is Combine -> if (block.how == "add") Kind.Items else Kind.Thing
                    is Given, is Streams -> Kind.Items
                    is Choose -> listOf(block.then, block.other).map { kinds(it, now).lastOrNull() ?: now }.distinct().singleOrNull() ?: Kind.Any
                }
            }
            now
        }
    }

    // A block reads the page with selectors when a page comes right before it, and the value before it with JSON paths otherwise.
    fun readsPage(chain: List<Block>, index: Int, start: Kind = Kind.Nothing): Boolean = (kinds(chain, start).take(index).lastOrNull() ?: start) == Kind.Page

    // The number a block inside a Choose block goes by in a run, so what it gave can be shown under it.
    fun inner(parent: Int, other: Boolean, index: Int): Int = (parent + 1) * 1000 + (if (other) 500 else 0) + index

    // That number as a person reads it: block 2 in block 1 is 1.2.
    fun spoken(step: Int): String = if (step < 1000) "${step + 1}" else "${spoken(step / 1000 - 1)}.${step % 500 + 1}"

    private fun method(method: Method, chain: List<Block>, referer: Boolean): String = buildString {
        val signature = when (method) {
            Method.Search -> "async getSearchResults(request, metadata)"
            Method.Details -> "async getMangaDetails(mangaId)"
            Method.Chapters -> "async getChapters(mangaId)"
            Method.Pages -> "async getChapterDetails(mangaId, chapterId)"
            Method.Genres, Method.Sorts -> "async ${method.js}()"
            Method.Videos -> "async getVideos(mangaId, chapterId)"
        }
        val input = when (method) {
            Method.Search -> "T.asked(request || {}, metadata)"
            Method.Details, Method.Chapters -> "{ id: mangaId }"
            Method.Pages, Method.Videos -> "{ id: mangaId, chapter: chapterId }"
            Method.Genres, Method.Sorts -> "{}"
        }
        appendLine("  $signature {")
        appendLine("    const input = $input;")
        appendLine("    let v;")
        appendLine("    let ${'$'};")
        if (chain.any { it is Save || it is Choose }) appendLine("    input.saved = {};")
        if (method == Method.Search) appendLine("    let more = false;")
        append(steps(chain, Kind.Nothing, method, "    ") { it })
        appendLine("    " + finish(method, chain, referer))
        appendLine("  }")
    }

    private fun steps(chain: List<Block>, start: Kind, method: Method, pad: String, number: (Int) -> Int): String = buildString {
        chain.forEachIndexed { i, block ->
            if (!block.on) return@forEachIndexed
            val before = kinds(chain, start).take(i).lastOrNull() ?: start
            appendLine("$pad// ${title(block)}")
            if (block is Choose) {
                val at = number(i)
                appendLine("${pad}if (T.test(v, ${'$'}, input, ${quote(block.test)}, ${quote(block.value)})) {")
                append(steps(block.then, before, method, "$pad  ") { inner(at, false, it) })
                appendLine("$pad} else {")
                append(steps(block.other, before, method, "$pad  ") { inner(at, true, it) })
                appendLine("$pad}")
                appendLine("${pad}v = T.step($at, v);")
            } else {
                appendLine(pad + step(number(i), block, before == Kind.Page, method))
            }
        }
    }

    private fun step(i: Int, block: Block, page: Boolean, method: Method): String = when (block) {
        is Fetch -> {
            val spec = buildJsonObject {
                put("url", block.url)
                if (block.emptyUrl.isNotBlank()) put("empty", block.emptyUrl)
                if (block.genreUrl.isNotBlank()) put("genre", block.genreUrl)
                if (block.sortUrl.isNotBlank()) put("sort", block.sortUrl)
                if (block.post) put("post", true)
                if (block.body.isNotBlank()) put("body", block.body)
                if (block.headers.isNotBlank()) put("headers", block.headers)
                put("read", block.read)
                if (block.browser) put("browser", true)
                if (block.wait.isNotBlank()) put("wait", block.wait)
                if (block.all && method != Method.Search) {
                    put("all", block.limit.coerceIn(2, 200))
                    if (block.next.isNotBlank()) put("next", block.next)
                }
            }
            val load = "v = T.step($i, await T.fetch($spec, input, v));"
            val paging = when {
                method != Method.Search -> ""
                block.next.isNotBlank() && block.read == "html" -> " more = ${'$'}(${quote(block.next)}).length > 0;"
                pages(block) -> " more = true;"
                else -> ""
            }
            if (block.read == "html") "$load ${'$'} = v;$paging" else "$load$paging"
        }
        is MakeList -> {
            val fields = fields(block.fields)
            val or = if (block.or.isEmpty()) "" else ", " + block.or.joinToString(", ", "[", "]") { quote(it) }
            if (page) "v = T.step($i, T.list(${'$'}, ${quote(block.css)}, $fields$or));" else "v = T.step($i, T.jlist(v, ${quote(block.css)}, $fields, input));"
        }
        is MakeObject -> {
            val fields = fields(block.fields)
            if (page) "v = T.step($i, T.row((f) => T.take(${'$'}, null, f), $fields));" else "v = T.step($i, T.row((f) => T.jtake(v, f, input), $fields));"
        }
        is MakeValues -> {
            val read = line.encodeToString(FieldRead.serializer(), block.read.copy(many = true))
            if (page) "v = T.step($i, T.take(${'$'}, null, $read));" else "v = T.step($i, T.jtake(v, $read, input));"
        }
        is Keep -> "v = T.step($i, T.keep(v, ${quote(block.field)}, ${quote(block.test)}, ${quote(block.value)}${if (block.test == "search") ", input" else ""}));"
        is Script -> "v = T.step($i, await (async (v, ${'$'}, input) => {\n${block.code.prependIndent("      ")}\n    })(v, ${'$'}, input));"
        is Prose -> "v = T.step($i, T.prose(${'$'}, ${(listOf(block.css) + block.or).joinToString(", ", "[", "]") { quote(it) }}, ${quote(block.drop)}));"
        is Dig -> "v = T.step($i, T.dig(${'$'} && ${'$'}.__html || v, ${quote(block.kind)}, ${quote(block.mark)}, ${quote(block.path)}));"
        is Visit -> "v = T.step($i, await T.visit(v, { url: ${quote(block.url)}, read: ${quote(block.read)}, limit: ${block.limit.coerceIn(1, 500)} }, ${fields(block.fields)}, input));"
        is Arrange -> "v = T.step($i, T.arrange(v, ${quote(block.how)}, ${quote(block.field)}));"
        is Save -> "T.step($i, v); input.saved[${quote(block.name)}] = v;" + if (block.back) " v = ${'$'};" else ""
        is Combine -> "v = T.step($i, T.combine(input.saved[${quote(block.name)}], v, ${quote(block.how)}, ${quote(block.key)}));"
        is Unscramble -> "v = T.step($i, T.unscramble(v, ${block.cols.coerceIn(1, 50)}, ${block.rows.coerceIn(1, 50)}, ${quote(block.order)}));"
        is Given -> "v = T.step($i, ${line.encodeToString(ListSerializer(Pick.serializer()), block.picks)});"
        is Streams -> "v = T.step($i, await T.streams(v, { css: ${quote(block.css)}, depth: ${block.depth.coerceIn(0, 4)}, embeds: ${block.embeds}, press: ${block.press} }));"
        is Choose -> error("a Choose block writes its own lines")
    }

    private fun finish(method: Method, chain: List<Block>, referer: Boolean): String = when (method) {
        Method.Search -> {
            val paged = deep(chain).any { it is Fetch && it.on && (it.next.isNotBlank() || pages(it)) }
            val results = if (referer) "const results = T.results(v).map((x) => Object.assign({ referer: BASE + '/' }, x));" else "const results = T.results(v);"
            if (paged) "$results\n    return { results, metadata: results.length && more ? { page: input.page + 1 } : undefined };"
            else "$results\n    return { results, metadata: undefined };"
        }
        Method.Details -> "return { mangaInfo: Object.assign({ status: 'UNKNOWN'${if (referer) ", referer: BASE + '/'" else ""} }, T.title(v && typeof v === 'object' && !Array.isArray(v) ? v : {}, mangaId)) };"
        Method.Chapters -> "return T.chapters(v);"
        Method.Genres, Method.Sorts -> "return T.options(v);"
        Method.Videos -> "return T.videos(v);"
        Method.Pages -> if (chain.any(::givesText)) "return T.chapter(chapterId, mangaId, v);" else "return { id: chapterId, mangaId, pages: T.pages(v)${if (referer) ", referer: BASE + '/'" else ""} };"
    }

    private fun pages(f: Fetch): Boolean = (f.addresses().joinToString(" ") + f.body).let { "{page}" in it || "{skip." in it }

    // Every block of a chain, also the ones inside Choose blocks.
    fun deep(chain: List<Block>): List<Block> = chain.flatMap { if (it is Choose) listOf(it) + deep(it.then) + deep(it.other) else listOf(it) }

    // True when a chain can end in the text of a novel chapter.
    fun givesText(block: Block): Boolean = block.on && (block is Prose || block is Choose && (block.then + block.other).any(::givesText))

    private fun fields(list: List<FieldRead>): String = line.encodeToString(ListSerializer(FieldRead.serializer()), list)

    fun title(block: Block): String = when (block) {
        is Fetch -> if (block.browser) "Open in the browser" else "Fetch ${block.read}"
        is MakeList -> "Make a list"
        is MakeObject -> "Make an object"
        is MakeValues -> "Make a list of values"
        is Keep -> "Keep only"
        is Script -> "JavaScript"
        is Prose -> "Take the chapter text"
        is Dig -> "Dig in the scripts"
        is Visit -> "Open each item"
        is Arrange -> "Change the order"
        is Save -> "Remember"
        is Combine -> "Combine"
        is Choose -> "If"
        is Unscramble -> "Unscramble pages"
        is Given -> "Write the choices"
        is Streams -> "Find the videos"
    }

    private fun quote(text: String): String = JsonPrimitive(text).toString()
}
