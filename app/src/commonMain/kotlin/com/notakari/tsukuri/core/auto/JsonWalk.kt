package com.notakari.tsukuri.core.auto

import com.notakari.tsukuri.core.blocks.Arrange
import com.notakari.tsukuri.core.blocks.Block
import com.notakari.tsukuri.core.blocks.BlockSource
import com.notakari.tsukuri.core.blocks.Choose
import com.notakari.tsukuri.core.blocks.Fetch
import com.notakari.tsukuri.core.blocks.FieldRead
import com.notakari.tsukuri.core.blocks.Fix
import com.notakari.tsukuri.core.blocks.MakeList
import com.notakari.tsukuri.core.blocks.MakeObject
import com.notakari.tsukuri.core.blocks.MakeValues
import com.notakari.tsukuri.system.formDecoded
import com.notakari.tsukuri.system.formEncoded
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// What the walk already read from the pages themselves. The JSON of the site has to say the same.
class Known(
    val base: String,
    val list: SitePage,
    val titles: List<Title>,
    val openedTitles: List<Title>,
    val opened: List<SitePage>,
    val chapterNames: List<String>,
    val chapterHrefs: List<String>,
    val reads: List<SitePage>,
    val pictures: List<String>,
    val search: SitePage?,
    val word: String,
)

// Finds the addresses a site loads its data from, by looking in them for what the pages showed, and builds a source that asks them directly.
class JsonWalk(private val web: SiteWeb) {
    // One answer of the site with the address it came from.
    private class Answer(val url: String, val root: JsonElement)

    // A list inside an answer, its rows, and the parts of them that hold what was looked for.
    private class Rows(val from: Answer, val path: String, val rows: List<Map<String, String>>)

    // What was missing when nothing came out.
    var missing = ""
        private set

    private fun without(what: String): Nothing? {
        missing = what
        return null
    }

    private val held = HashMap<String, Answer?>()

    suspend fun find(k: Known): BlockSource? {
        val lists = answers(k.list)
        val names = k.titles.map { it.name }
        val parts = k.titles.flatMapTo(HashSet()) { t -> parts(t.url) }
        val fit = { r: Rows -> maxOf(hits(r, names)?.second ?: 0, r.rows.count { row -> row.values.any { it in parts } }) }
        val list = lists.flatMap { rows(it) }.maxByOrNull(fit)?.takeIf { fit(it) >= minOf(4, names.size) } ?: return without("the list of titles")
        val title = hits(list, names)?.takeIf { it.second > list.rows.size / 3 }?.first ?: list.rows.first().keys.filter { Regex("(?i)(^|\\.)(title|name)(\\.\\*)?$").containsMatchIn(it) }.minByOrNull { it.length } ?: return without("the names of the titles")
        // The value that turns the address of one title's data into the address of another's.
        val first = answers(k.opened[0])
        val second = k.opened.getOrNull(1)?.let { answers(it) } ?: return without("a second title")
        val row = { t: Title -> list.rows.firstOrNull { Words.alike(it[title].orEmpty(), t.name) > 0.9 } ?: list.rows.firstOrNull { row -> row.values.any { it in parts(t.url) } } }
        val a = row(k.openedTitles[0]) ?: return without("the opened title in the list")
        val b = row(k.openedTitles[1]) ?: return without("the opened title in the list")
        val spot = first.firstNotNullOfOrNull { one -> thing(one.root, k.openedTitles[0])?.let { path -> key(one.url, a, b, second.map { it.url })?.let { Triple(one, path, it) } } } ?: return without("the details")
        val (about, path, id) = spot
        val address = { url: String, value: String -> put(url, value, "{id}") }
        val details = details(at(about.root, path) as? JsonObject ?: return null, k.openedTitles[0])
        val chapters = first.flatMap { rows(it) }.mapNotNull { r -> chapterRows(r, k) }.maxByOrNull { it.second }?.first ?: return without("the chapters")
        val chapterId = chapterKey(chapters, k) ?: return without("the name of a chapter in its address")
        val load = put(chapters.from.url, a.getValue(id), "{id}")
        if ("{id}" !in load) return without("the title in the address of the chapters")
        val pages = pages(k, chapters, chapterId, a.getValue(id)) ?: return without("the pages")
        val browse = listing(list, title) ?: return without("a list that is not made for this page only")
        val cover = image(list, k.titles, title)
        val block = MakeList(css = list.path, fields = listOfNotNull(FieldRead("mangaId", id), FieldRead("title", title), cover))
        val search = k.search?.let { s -> answers(s).flatMap { rows(it) }.firstOrNull { r -> r.rows.isNotEmpty() && r.rows.count { it[title].orEmpty().contains(k.word, true) } >= r.rows.size * 0.5 } }
        val looking = (search ?: guess(list, title, k.word, browse))?.let { r ->
            val to = Regex("(?i)(?<==|/)" + Regex.escape(formEncoded(k.word)) + "(?=&|/|\\?|$)").replace(r.from.url, "{query}")
            Fetch(url = short(paged(to, browse), k.base), read = "json").takeIf { "{query}" in to } to r.path
        }
        val open = Fetch(url = short(browse, k.base), read = "json")
        val find: List<Block> = when {
            looking?.first == null -> listOf(open, block)
            looking.second == list.path -> listOf(looking.first!!.copy(emptyUrl = open.url), block)
            else -> listOf(Choose(test = "query", then = listOf(looking.first!!, block.copy(css = looking.second)), other = listOf(open, block)))
        }
        val prefix = if (path.isEmpty()) "" else "$path."
        return BlockSource(
            base = k.base,
            rate = 3,
            feeds = listOf(com.notakari.tsukuri.core.blocks.Feed("home", "Home", "/")),
            search = find,
            details = listOf(Fetch(url = short(address(about.url, a.getValue(id)), k.base), read = "json"), MakeObject(fields = details.map { it.copy(css = prefix + it.css, or = it.or.map { o -> prefix + o }) })),
            chapters = listOf(Fetch(url = short(load, k.base), read = "json")) + JsonChapters.blocks(chapters.path, chapters.rows, FieldRead("id", chapterId), k.chapterNames),
            pages = pages,
        )
    }

    // The address of the list with its next pages. A list of given titles only asks for those, so that part is taken out.
    private suspend fun listing(list: Rows, title: String): String? {
        var url = list.from.url
        val values = list.rows.flatMap { it.values }.filter { it.length > 5 }.toSet()
        val given = url.substringAfter('?', "").split('&').filter { part -> formDecoded(part.substringAfter('=')).split(',').any { it in values } }
        if (given.isNotEmpty()) {
            url = url.substringBefore('?') + url.substringAfter('?').split('&').filter { it !in given }.joinToString("&").let { if (it.isEmpty()) "" else "?$it" }
            val again = ask(url) ?: return null
            if (rows(again).none { it.path == list.path && it.rows.count { r -> r[title] != null } >= 4 }) return null
        }
        val skip = Regex("(?i)(?<=[?&])(offset|skip|start)=\\d+")
        val root = (list.from.root as? JsonObject)?.let { JsonLook.flat(it) }.orEmpty()
        val each = Regex("(?i)[?&](limit|size|per_?page|count)=(\\d+)").find(url)?.groupValues?.get(2) ?: root.entries.firstOrNull { it.key.substringAfterLast('.') in setOf("limit", "per_page", "perPage", "pageSize") }?.value ?: "${list.rows.size}"
        if (skip.containsMatchIn(url)) return skip.replace(url) { "${it.groupValues[1]}={skip.$each}" }
        if (root.keys.any { it.substringAfterLast('.') == "offset" }) return url + (if ('?' in url) "&" else "?") + "offset={skip.$each}"
        return paged(url)
    }

    // Without a known search, the usual names for it are tried on the address of the list.
    private suspend fun guess(list: Rows, title: String, word: String, browse: String): Rows? {
        val url = browse.replace(Regex("[?&]\\w+=\\{(page|skip\\.\\d+)\\}"), "").let { if ('?' in it || '&' !in it) it else it.replaceFirst('&', '?') }
        val text = formEncoded(word)
        return listOf("title", "search", "q", "query", "keyword", "name").firstNotNullOfOrNull { name ->
            val answer = ask(url + (if ('?' in url) "&" else "?") + "$name=$text") ?: return@firstNotNullOfOrNull null
            rows(answer).firstOrNull { r -> r.path == list.path && r.rows.count { row -> row.values.any { it.contains(word, true) } } >= maxOf(1.0, r.rows.size * 0.6) }
        }
    }

    private suspend fun ask(url: String): Answer? {
        if (url !in held) held[url] = web.tryPage(url, render = false)?.takeIf { it.json }?.let { p -> JsonLook.parse(p.text)?.let { Answer(url, it) } }
        return held[url]
    }

    // The data a page asked for while the browser had it open.
    private suspend fun answers(page: SitePage): List<Answer> {
        val calls = page.calls.map { it.substringBefore('#') }.distinct().filter { url ->
            url.startsWith("http") && !Regex("(?i)\\.(js|mjs|css|png|jpe?g|webp|avif|gif|svg|ico|woff2?|ttf|mp4|webmanifest)(\\?|$)").containsMatchIn(url) &&
                !Regex("(?i)google|analytics|facebook|cloudflare|doubleclick|sentry|/cdn-cgi/|disqus|recaptcha|gtag|/ads?/").containsMatchIn(url) && Links.clean(url) != Links.clean(page.url)
        }
        // The addresses most like a call for data come first, since only a few are asked again.
        return calls.sortedByDescending { (if (Regex("(?i)/api|//api\\.|/v\\d|graphql|\\.json|ajax").containsMatchIn(it)) 2 else 0) + (if (Links.sameSite(it, page.url)) 1 else 0) }.take(8).mapNotNull { ask(it) }
    }

    private fun rows(answer: Answer): List<Rows> = JsonLook.arrays(answer.root).mapNotNull { (path, list) ->
        val rows = list.mapNotNull { (it as? JsonObject)?.let { o -> JsonLook.flat(o) } }
        if (rows.isEmpty() || rows.size != list.size) null else Rows(answer, path, rows)
    }

    // The field of a list that has the names that were seen, and how many of them.
    private fun hits(r: Rows, names: List<String>): Pair<String, Int>? {
        val wanted = names.mapTo(HashSet(), ::plain)
        // The name in the address has the same words, so the exact same text wins.
        val exact = names.toSet()
        return r.rows.take(3).flatMap { it.keys }.distinct().map { key -> Triple(key, r.rows.count { row -> row[key]?.let { plain(it) in wanted } == true }, r.rows.count { it[key] in exact }) }
            .maxWithOrNull(compareBy({ it.second }, { it.third }))?.takeIf { it.second > 0 }?.let { it.first to it.second }
    }

    private fun plain(text: String) = Words.words(text).joinToString(" ")

    // The parts of an address that can be the id or the short name of a title.
    private fun parts(url: String): List<String> = Links.path(url).split('/', '?', '=', '&').filter { it.length > 5 && it.any { c -> c.isDigit() || c == '-' } }

    // The object that says the most about this title.
    private fun thing(root: JsonElement, title: Title): String? {
        val parts = parts(title.url)
        var best: Pair<String, Int>? = null
        fun look(e: JsonElement, path: String, depth: Int) {
            if (e !is JsonObject || depth > 5) return
            val own = e.values.count { it is JsonPrimitive || it is JsonArray }
            val flat = JsonLook.flat(e)
            if (own >= 3 && flat.size >= (best?.second ?: 0) && flat.size > 4 && flat.values.any { it in parts || plain(it) == plain(title.name) }) best = path to flat.size
            e.forEach { (key, v) -> if ('.' !in key) look(v, if (path.isEmpty()) key else "$path.$key", depth + 1) }
        }
        look(root, "", 0)
        return best?.first
    }

    private fun at(root: JsonElement, path: String): JsonElement? = path.split('.').filter { it.isNotEmpty() }.fold(root as JsonElement?) { e, part ->
        when (e) {
            is JsonObject -> e[part]
            is JsonArray -> part.toIntOrNull()?.let(e::getOrNull)
            else -> null
        }
    }

    private fun key(url: String, a: Map<String, String>, b: Map<String, String>, others: List<String>): String? =
        a.keys.filter { a.getValue(it).length < 120 && b[it] != null && b[it] != a[it] }.sortedBy { it.count { c -> c == '.' } }
            .firstOrNull { k -> put(url, a.getValue(k), "{id}").let { "{id}" in it && it.replace("{id}", b.getValue(k)) in others } }

    // Puts a name in the place of a whole part of the address.
    private fun put(url: String, value: String, name: String): String {
        val whole = Regex("(?<=[/=,:])" + Regex.escape(value) + "(?=[/?&.,:]|$)")
        val from = url.indexOf('/', url.indexOf("://") + 3).takeIf { it > 0 } ?: return url
        return url.take(from) + whole.replace(url.drop(from)) { name }
    }

    private fun short(url: String, base: String) = if (url.startsWith(base)) "{base}" + url.removePrefix(base) else url

    private val pageName = Regex("(?i)(?<=[?&])(page|p|pg|pageNumber|page_no|pageIndex)=(\\d+)")

    // Turns the page number into {page}. like gives the name of the number when this address has none.
    private fun paged(url: String, like: String = ""): String {
        if ("{page}" in url) return url
        if (pageName.containsMatchIn(url)) return pageName.replace(url) { "${it.groupValues[1]}={page}" }
        val name = Regex("[?&]([\\w]+)=\\{page\\}").find(like)?.groupValues?.get(1) ?: return url
        return url + (if ('?' in url) "&" else "?") + "$name={page}"
    }

    // The cover, as the site gives it, or with the folder in front when only the file name is given.
    private fun image(r: Rows, titles: List<Title>, title: String): FieldRead? {
        val pairs = r.rows.mapNotNull { row -> titles.firstOrNull { plain(it.name) == plain(row[title].orEmpty()) }?.image?.let { row to it } }
        return JsonFit.picture(pairs)?.let { (key, fixes) -> FieldRead("image", key, fixes = fixes) }
    }

    private fun details(o: JsonObject, title: Title): List<FieldRead> {
        val flat = JsonLook.flat(o)
        val out = ArrayList<FieldRead>()
        (flat.entries.firstOrNull { it.value == title.name } ?: flat.entries.firstOrNull { plain(title.name) !in flat.values.map(::plain) && Regex("(?i)(^|\\.)(title|name)(\\.\\*)?$").containsMatchIn(it.key) } ?: flat.entries.firstOrNull { plain(it.value) == plain(title.name) && ' ' in it.value } ?: flat.entries.firstOrNull { plain(it.value) == plain(title.name) })?.let { out += FieldRead("title", it.key) }
        val cover = title.image?.let { JsonFit.picture(listOf(flat to it)) } ?: flat.keys.firstOrNull { Regex("(?i)cover|thumb|poster|image").containsMatchIn(it) && flat.getValue(it).let { v -> v.startsWith("http") || v.startsWith("/") } }?.let { it to listOf(Fix("absolute")) }
        cover?.let { out += FieldRead("image", it.first, fixes = it.second) }
        val named = { hint: String -> flat.keys.filter { Regex("(?i)(^|\\.|=)($hint)(\\.attributes)?(\\.(name|title|label|value)|\\.0(\\.(name|title))?)?(\\.\\*)?$").containsMatchIn(it) }.minByOrNull { it.length } }
        (named("description|desc|summary|synopsis|overview|about|introduction") ?: flat.entries.filter { it.value.length > 120 && ' ' in it.value }.maxByOrNull { it.value.length }?.key)?.let { out += FieldRead("desc", it) }
        named("authors?|writers?|author_name|creators?")?.let { out += FieldRead("author", it) }
        named("artists?|illustrators?|artist_name")?.let { out += FieldRead("artist", it) }
        (named("status|state|publication_?status") ?: flat.entries.firstOrNull { Words.status.matches(it.value) }?.key)?.let { out += FieldRead("status", it, fixes = listOf(Fix("status"))) }
        JsonLook.arrays(o).firstOrNull { (key, v) -> Regex("(?i)(^|\\.)(genres?|tags?|categories|themes?)$").containsMatchIn(key) && v.isNotEmpty() }?.let { (key, v) ->
            val one = v.first()
            val name = if (one is JsonObject) JsonLook.flat(one).keys.firstOrNull { it.removeSuffix(".*").substringAfterLast('.') in setOf("name", "title", "label") } else ""
            if (name != null) out += FieldRead("tags", if (name.isEmpty()) key else "$key.*.$name", many = true)
        }
        val number = { key: String -> flat.getValue(key).toDoubleOrNull()?.let { it > 0 } == true }
        named("rating|score|average_?rating|rating_?(avg|average|value)|avg_?rating")?.takeIf(number)?.let { out += FieldRead("rating", it, fixes = listOf(Fix("count"))) }
        named("year|release_?year|published_?year|start_?year")?.takeIf(number)?.let { out += FieldRead("year", it) }
        named("views?|view_?count|total_?views|hits")?.takeIf(number)?.let { out += FieldRead("views", it, fixes = listOf(Fix("count"))) }
        named("content_?rating|age_?rating|is_?adult|is_?nsfw|adult|nsfw|mature")?.let { out += FieldRead("ageRating", it, fixes = listOf(Fix("age"))) }
        named("publishers?|studios?|serialization")?.let { out += FieldRead("publisher", it) }
        flat.keys.firstOrNull { Regex("(?i)(^|\\.)(banner|backdrop|cover_?wide|landscape|background)[\\w.]*$").containsMatchIn(it) && flat.getValue(it).let { v -> v.startsWith("http") || v.startsWith("/") } }?.let { out += FieldRead("banner", it, fixes = listOf(Fix("absolute"))) }
        JsonLook.arrays(o).firstOrNull { (key, v) -> Regex("(?i)(^|\\.)(alt(ernative)?_?(titles?|names?)|other_?(titles?|names?)|synonyms|aliases)$").containsMatchIn(key) && v.isNotEmpty() }?.let { (key, v) ->
            val one = v.first()
            val name = if (one is JsonObject) JsonLook.flat(one).keys.firstOrNull { it.removeSuffix(".*").substringAfterLast('.') in setOf("name", "title", "label") } ?: "*".takeIf { one.size == 1 && one.values.first() is JsonPrimitive } else ""
            if (name != null) out += FieldRead("altTitles", if (name.isEmpty()) key else "$key.*.$name", many = true)
        }
        return out
    }

    // How well a list fits the chapters that were read from the page.
    private fun chapterRows(r: Rows, k: Known): Pair<Rows, Double>? {
        val byName = hits(r, k.chapterNames)?.second ?: 0
        val byId = r.rows.first().keys.maxOfOrNull { key -> r.rows.count { row -> k.chapterHrefs.any { "/$it/".contains("/${row[key]}/") } } } ?: 0
        val fit = maxOf(byName, byId).toDouble() / k.chapterHrefs.size.coerceAtLeast(1)
        return if (fit < 0.8) null else r to fit + r.rows.first().size / 100.0
    }

    // The field that is in the address of the chapter that was opened, or in the address its pages come from.
    private suspend fun chapterKey(r: Rows, k: Known): String? {
        val calls = k.reads.map { p -> answers(p).map { it.url } }
        val keys = r.rows.first().keys.filter { key -> r.rows.mapNotNull { it[key] }.toSet().size == r.rows.size }
        return keys.sortedBy { it.length }.firstOrNull { key ->
            calls.isNotEmpty() && calls.withIndex().all { (i, urls) -> r.rows.any { row -> row[key]?.let { v -> urls.any { u -> "{x}" in put(u, v, "{x}") } && fits(k.reads[i], row, v, k) } == true } }
        }
    }

    // True when this row is the chapter that was opened, going by its address or its name.
    private fun fits(page: SitePage, row: Map<String, String>, value: String, k: Known): Boolean {
        val at = k.chapterHrefs.indexOfFirst { Links.clean(it) == Links.clean(page.asked) }
        return "{x}" in put(page.asked, value, "{x}") || at >= 0 && row.values.any { plain(it) == plain(k.chapterNames.getOrNull(at).orEmpty()) }
    }

    private suspend fun pages(k: Known, r: Rows, key: String, id: String): List<Block>? {
        val page = k.reads.firstOrNull() ?: return null
        val value = r.rows.firstOrNull { row -> fits(page, row, row[key].orEmpty(), k) }?.get(key) ?: return null
        val tails = k.pictures.mapTo(HashSet(), JsonFit::tail)
        if (tails.isEmpty()) return null
        return answers(page).firstNotNullOfOrNull { answer ->
            val url = put(put(answer.url, value, "{chapter}"), id, "{id}")
            if ("{chapter}" !in url) return@firstNotNullOfOrNull null
            JsonLook.arrays(answer.root).firstNotNullOfOrNull inner@{ (path, list) ->
                val rows = list.map { e -> (e as? JsonPrimitive)?.contentOrNull?.let { mapOf("" to it) } ?: (e as? JsonObject)?.let { JsonLook.flat(it) }.orEmpty() }
                if (rows.isEmpty() || rows.size < tails.size * 0.8) return@inner null
                val (field, fixes) = JsonFit.picture(rows.zip(k.pictures)) ?: return@inner built(answer, path, rows, k.pictures)?.let { listOf(Fetch(url = short(url, k.base), read = "json"), it) }
                // A folder in front that belongs to this one chapter would be wrong for the next.
                if (fixes.any { it.kind == "fill" }) built(answer, path, rows, k.pictures)?.let { return@inner listOf(Fetch(url = short(url, k.base), read = "json"), it) }
                if (fixes.any { it.kind == "fill" && value in it.a }) return@inner null
                listOf(Fetch(url = short(url, k.base), read = "json"), MakeValues(read = FieldRead("value", if (field.isEmpty()) path else "$path.*.$field", many = true, fixes = fixes)))
            }
        }
    }

    // Some sites give a server, a folder and only the names of the files.
    private fun built(answer: Answer, path: String, rows: List<Map<String, String>>, pictures: List<String>): MakeValues? {
        val url = pictures.first().substringBefore('?')
        val field = rows.first().entries.firstOrNull { it.value.length > 3 && url.endsWith("/" + it.value.trimStart('/')) } ?: return null
        val others = JsonLook.flat(answer.root as? JsonObject ?: return null).filterKeys { !it.startsWith(path) }
        val text = JsonFit.template(url, field.value, others)?.takeIf { Regex("\\{[^}]+\\}").containsMatchIn(it) } ?: return null
        return MakeValues(read = FieldRead("value", if (field.key.isEmpty()) path else "$path.*.${field.key}", many = true, fixes = listOf(Fix("fill", text))))
    }
}
