package com.notakari.tsukuri.core.auto

import com.notakari.tsukuri.core.blocks.Block
import com.notakari.tsukuri.core.blocks.Fetch
import com.notakari.tsukuri.core.blocks.FieldRead
import com.notakari.tsukuri.core.blocks.Fix
import com.notakari.tsukuri.core.blocks.Keep
import com.notakari.tsukuri.core.blocks.MakeList
import com.notakari.tsukuri.core.blocks.MakeObject
import com.notakari.tsukuri.system.formEncoded
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// Finds the chapters a site loads by a call of its own, by watching what its page asks for.
class ChapterCalls(private val web: SiteWeb) {
    private val open = Calls(web)

    // The chapters of one answer: the blocks that read them, and the addresses they make.
    private class Got(val list: ChapterList, val json: Boolean, val root: JsonElement?)

    // How the address of a chapter was made out of the data last, for reading its next pages the same way.
    private var made: ((Map<String, String>) -> String?)? = null

    // The chapters of a further page, which has none that were known before.
    private suspend fun further(url: String, body: String?, first: Got, title: Title, shape: String): List<String> {
        val page = web.tryPage(url, false, body) ?: return emptyList()
        if (!first.json) return if (page.json) emptyList() else ChapterLists.find(page, null, shape).firstOrNull()?.hrefs.orEmpty()
        val make = made ?: return emptyList()
        val origin = first.list.hrefs.first().let { it.substringBefore("://") + "://" + it.substringAfter("://").substringBefore('/') }
        return JsonLook.parse(page.text)?.let { JsonLook.arrays(it) }?.firstOrNull { it.first == first.list.css }?.second.orEmpty()
            .mapNotNull { (it as? JsonObject)?.let { o -> make(JsonLook.flat(o)) } }.map { if (it.startsWith("http")) it else origin + it }
    }

    // known are chapters the page itself showed, whose addresses tell how the ones in the data are made.
    suspend fun find(title: Title, page: SitePage, second: Pair<Title, SitePage>?, known: ChapterList?, shape: String): Chapters? {
        // What the page asked for when it was opened before counts too, for sites that lead a waiting visitor away.
        val before = page.calls.filter { Links.sameSite(it, title.href) && !Regex("(?i)\\.(js|css|png|jpe?g|webp|avif|gif|svg|ico|woff2?)(\\?|$)").containsMatchIn(it) }.map { Call(it, null) }
        val opening = open.of(title.href)?.let { Opening((it.calls + before).distinctBy { c -> c.url + c.body }, it.go) } ?: Opening(before, "")
        val hrefs = known?.hrefs.orEmpty().ifEmpty { listOfNotNull(opening.go.takeIf { it.isNotEmpty() && Links.clean(it) != title.url }) }
        val names = known?.names.orEmpty()
        val likely = opening.calls.sortedByDescending { c -> (if (Regex("(?i)chap|episod|toc|capitul").containsMatchIn(c.url + c.body)) 3 else 0) + (if (Regex("(?i)list|archive|ajax|api").containsMatchIn(c.url)) 1 else 0) }.take(8)
        val best = likely.mapNotNull { call -> read(call.url, call.body, title, hrefs, names, shape)?.let { call to it } }
            .maxByOrNull { (_, got) -> got.list.hrefs.size } ?: return null
        val (call, first) = best
        val asked = longer(call, first, title, hrefs, names, shape)
        val way = Addresses.way(asked.call, "id", title.href, page, second?.second) ?: return null
        if (second != null && !fitsOther(way, second, title, hrefs, names, shape, first)) return null
        val path = asked.path
        val fetch = Fetch(url = way.url, post = way.body != null, body = way.body.orEmpty(), read = if (first.json) "json" else "html", next = asked.next, all = asked.all, limit = 200)
        val front = if (way.fields.isEmpty()) emptyList() else listOf<Block>(Fetch(url = "{id}"), MakeObject(fields = way.fields))
        val blocks = first.list.blocks.map { if (asked.all && first.json && it is MakeList) it.copy(css = if (path.isEmpty()) "*" else "*.$path") else it }
        val list = asked.got.list
        val made = ChapterList(blocks + listOfNotNull(Keep(field = "id", test = "unique").takeIf { asked.all }), list.hrefs, list.names, list.score, list.rising, list.css)
        return Chapters(front + fetch, made, emptyList(), asked.all)
    }

    private class Asked(val call: Call, val got: Got, val all: Boolean, val next: String, val path: String)

    // Asks for more at once where the call has a size, and finds how its next pages are asked for.
    private suspend fun longer(call: Call, first: Got, title: Title, hrefs: List<String>, names: List<String>, shape: String): Asked {
        var now = call
        var got = first
        val path = first.list.css
        size.find(call.url)?.let { m ->
            for (most in listOf(1000, 200, 100)) {
                if (most <= (m.groupValues[2].toIntOrNull() ?: 0)) break
                val url = call.url.replaceRange(m.range, "${m.groupValues[1]}=$most")
                val more = read(url, call.body, title, hrefs, names, shape) ?: continue
                if (more.list.hrefs.size <= got.list.hrefs.size) continue
                now = Call(url, call.body)
                got = more
                break
            }
        }
        turned(now, got, title, hrefs, names, shape)?.let { return it }
        // All chapters of this title fit on one page, so a small page is asked for to see how the next one is written.
        val many = size.find(now.url)?.takeIf { got.json && got.list.hrefs.size > 10 && (it.groupValues[2].toIntOrNull() ?: 0) >= got.list.hrefs.size } ?: return Asked(now, got, false, "", path)
        val small = Call(now.url.replaceRange(many.range, "${many.groupValues[1]}=10"), now.body)
        val few = read(small.url, small.body, title, hrefs, emptyList(), shape)?.takeIf { it.list.hrefs.size == 10 } ?: return Asked(now, got, false, "", path)
        val way = turned(small, few, title, hrefs, emptyList(), shape) ?: return Asked(now, got, false, "", path)
        return Asked(Call(way.call.url.replaceFirst("${many.groupValues[1]}=10", many.value).replace("{skip.10}", "{skip.${many.groupValues[2]}}"), way.call.body), got, true, way.next, path)
    }

    private val size = Regex("(?i)(?<=[?&])(limit|size|per_?page|page_?size|count|take)=(\\d+)")

    // How the next pages of a call are asked for, when it has any.
    private suspend fun turned(now: Call, got: Got, title: Title, hrefs: List<String>, names: List<String>, shape: String): Asked? {
        val path = got.list.css
        val cursor = (got.root as? JsonObject)?.let { JsonLook.flat(it) }?.entries?.firstOrNull { Regex("(?i)(cursor|next|after|token)\\w*$").containsMatchIn(it.key) && it.value.length > 3 && it.value != "true" && !it.value.startsWith("http") }
        if (cursor != null && Regex("[?&]\\w*cursor").containsMatchIn(cursor.key + now.url).not()) {
            val name = if (cursor.key.contains("cursor", true)) "cursor" else cursor.key.substringAfterLast('.').removePrefix("next").replaceFirstChar(Char::lowercase)
            val url = now.url + (if ('?' in now.url) "&" else "?") + "$name=" + formEncoded(cursor.value)
            if (further(url, now.body, got, title, shape).any { it !in got.list.hrefs }) return Asked(now, got, true, "$name=${cursor.key}", path)
        }
        // A title with few chapters shows no second page, but the answer itself says when there can be more.
        val says = (got.root as? JsonObject)?.let { JsonLook.flat(it) }?.keys?.any { Regex("(?i)(has_?(more|next)\\w*|total(_?pages?|_?count)?|last_?page|page_?count)$").containsMatchIn(it) } == true
        val many = size.find(now.url)?.groupValues?.get(2)?.toIntOrNull()
        val offset = Regex("(?i)(?<=[?&])(offset|skip|start)=0(?=&|$)").find(now.url)
        if (offset != null && many != null && got.json) {
            val url = { n: Int -> now.url.replaceRange(offset.range, "${offset.groupValues[1]}=${(n - 1) * many}") }
            if (got.list.hrefs.size < many && says || further(url(2), now.body, got, title, shape).any { it !in got.list.hrefs })
                return Asked(Call(now.url.replaceRange(offset.range, "${offset.groupValues[1]}={skip.$many}"), now.body), got, true, "", path)
        }
        val paged = Addresses.paged(now.url)?.let { Call(it, now.body) } ?: now.body?.let(Addresses::paged)?.let { Call(now.url, it) } ?: if (now.body == null) Call(now.url + (if ('?' in now.url) "&" else "?") + "page={n}", null) else return null
        val at = { n: Int -> Call(paged.url.replace("{n}", "$n"), paged.body?.replace("{n}", "$n")) }
        val one = at(1).let { read(it.url, it.body, title, hrefs, names, shape) }
        val two = if (one == null) emptyList() else at(2).let { further(it.url, it.body, one, title, shape) }
        val have = one?.list?.hrefs.orEmpty().toSet()
        if (one != null && two.isNotEmpty() && two.count { it !in have } > two.size / 2 || one != null && one.json && two.isEmpty() && says && Addresses.paged(now.url) != null) return Asked(paged, one, true, "", path)
        return null
    }

    // The call made for the second title has to give chapters too, and other ones.
    private suspend fun fitsOther(way: Way, second: Pair<Title, SitePage>, title: Title, hrefs: List<String>, names: List<String>, shape: String, first: Got): Boolean {
        val (other, page) = second
        val fill = { text: String -> Addresses.fill(text, "id", other.href, page, way.fields).replace("{n}", "1").replace(Regex("\\{skip\\.\\d+\\}"), "0") }
        val url = fill(way.url)
        if (!url.startsWith("http")) return false
        val answer = web.tryPage(url, false, way.body?.let(fill)) ?: return false
        if (!first.json) return ChapterLists.find(answer, null, shape).firstOrNull()?.hrefs.orEmpty().let { it.isNotEmpty() && it.first() !in first.list.hrefs }
        val rows = JsonLook.parse(answer.text)?.let { JsonLook.arrays(it) }?.firstOrNull { it.first == first.list.css }?.second ?: return false
        val had = JsonLook.arrays(first.root ?: return false).firstOrNull { it.first == first.list.css }?.second
        return rows.isNotEmpty() && rows != had
    }

    private suspend fun read(url: String, body: String?, title: Title, hrefs: List<String>, names: List<String>, shape: String): Got? {
        val page = web.tryPage(url, false, body) ?: return null
        if (!page.json) {
            // The chapters of other titles beside them do not count.
            val list = ChapterLists.find(page, null, shape).firstOrNull { it.score > 1.9 } ?: return null
            if (hrefs.isNotEmpty() && list.hrefs.none { h -> hrefs.any { alike(h, it) } }) return null
            return Got(list, false, null)
        }
        val root = JsonLook.parse(page.text) ?: return null
        return JsonLook.arrays(root).mapNotNull { (path, all) ->
            val rows = all.mapNotNull { (it as? JsonObject)?.let { o -> JsonLook.flat(o) } }
            if (rows.isEmpty() || rows.size != all.size) null else chapters(path, rows, title, hrefs, names)
        }.maxByOrNull { it.hrefs.size }?.let { Got(it, true, root) }
    }

    // Two addresses of chapters of the same title are the same up to their last part.
    private fun alike(a: String, b: String) = Links.path(a).substringBeforeLast('/').trimEnd('/') == Links.path(b).substringBeforeLast('/').trimEnd('/') || Links.path(a).take(12) == Links.path(b).take(12)

    // Rows are chapters when the known address of one can be made from them.
    private fun chapters(path: String, rows: List<Map<String, String>>, title: Title, hrefs: List<String>, names: List<String>): ChapterList? {
        val near = (rows.take(40) + rows.takeLast(40)).distinct()
        val tries = listOfNotNull(hrefs.firstOrNull(), hrefs.getOrNull(hrefs.size / 2), hrefs.lastOrNull()).distinct()
        for (href in tries) {
            for (row in near) {
                val (key, fixes) = own(JsonFit.address(row, href) ?: continue, title, row)
                val make = { r: Map<String, String> -> JsonFit.made(r, key, fixes)?.let { filled(it, title) } }
                val all = rows.mapNotNull(make)
                if (all.toSet().size < rows.size * 0.95) continue
                // Any other known chapter has to come out of these rows as well.
                val paths = all.mapTo(HashSet()) { it.trimEnd('/') }
                if (tries.size > 1 && tries.count { Links.path(it).trimEnd('/') in paths } < 2 && rows.size >= hrefs.size) continue
                made = make
                val origin = href.substringBefore("://") + "://" + href.substringAfter("://").substringBefore('/')
                val blocks = JsonChapters.blocks(path, rows, FieldRead("id", key, fixes = fixes), names)
                val name = (blocks.first() as MakeList).fields.firstOrNull { it.name == "name" }?.css
                return ChapterList(blocks, all.map { if (it.startsWith("http")) it else origin + it }, rows.map { it[name].orEmpty() }, 4.0, blocks.size > 1, path)
            }
        }
        return null
    }

    // The part of the address that belongs to the title is taken from the title that was asked for.
    private fun own(from: Pair<String, List<Fix>>, title: Title, row: Map<String, String>): Pair<String, List<Fix>> {
        val fix = from.second.firstOrNull()?.takeIf { it.kind == "fill" } ?: return from
        val at = Links.path(title.href)
        val last = at.trimEnd('/').substringAfterLast('/')
        val text = when {
            fix.a.startsWith(at) -> "{@id}" + fix.a.removePrefix(at)
            last.length > 1 && "/$last/" in fix.a + "/" -> fix.a.replace(Regex("/" + Regex.escape(last) + "(?=/|$)"), "/{@id.last}")
            else -> fix.a
        }
        return from.first to listOf(fix.copy(a = text))
    }

    private fun filled(made: String, title: Title) = made.replace("{@id}", Links.path(title.href)).replace("{@id.last}", Links.path(title.href).trimEnd('/').substringAfterLast('/'))
}
