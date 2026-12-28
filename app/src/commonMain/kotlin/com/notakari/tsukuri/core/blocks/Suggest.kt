package com.notakari.tsukuri.core.blocks

import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element

// One thing the picked part could become, with real values from the page and the change it makes to the blocks.
class Suggestion(val title: String, val detail: String, val sample: List<String>, val change: ((List<Block>) -> List<Block>)?, val copy: String? = null)

// Rules, not guesses by a model: what a clicked part usually is for each method, checked against the page.
object Suggest {
    val dateLike = Regex("(?i)\\b(ago|today|yesterday|jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec|\\d{1,4}[-/.]\\d{1,2}[-/.]\\d{1,4})")
    private val nextLike = Regex("(?i)^(next|older|more|»|›|>|→|next page|load more)\\s*[»›>]?$")
    val statusLike = Regex("(?i)\\b(ongoing|completed|complete|hiatus|cancelled|dropped|finished|releasing)\\b")

    fun forElement(doc: Document, e: Element, method: Method, chain: List<Block>): List<Suggestion> {
        val out = ArrayList<Suggestion>()
        val link = generateSequence(e) { it.parent() }.take(4).firstOrNull { it.tagName() == "a" && it.hasAttr("href") }
        if (method == Method.Search) nextPage(doc, e, link)?.let(out::add)
        val group = PagePick.repeating(e)
        when (method) {
            Method.Search, Method.Chapters, Method.Genres, Method.Sorts, Method.Videos -> if (group != null) list(doc, e, group, method, chain, out)
            Method.Details -> details(doc, e, group, chain, out)
            Method.Pages -> pages(doc, e, group, out)
        }
        out += Suggestion("Copy the selector", "for your own JavaScript", listOf(PagePick.first(doc, e)), null, copy = PagePick.first(doc, e))
        return out
    }

    private fun list(doc: Document, e: Element, group: Pair<Element, Int>, method: Method, chain: List<Block>, out: MutableList<Suggestion>) {
        val (item, count) = group
        val css = PagePick.listSelector(doc, item)
        val items = PagePick.select(doc, css)
        val fields = fieldsFor(method, item, e)
        val sample = items.take(3).map { one -> fields.joinToString("  ·  ") { f -> PagePick.take(PagePick.select(one, f.css).firstOrNull(), f.take, f.attr)?.take(40) ?: "-" } }
        out += Suggestion("Make a list of these ${items.size.coerceAtLeast(count)} items", "$css with ${fields.joinToString { it.name }}", sample, { c -> setList(c, css, fields) })
        val current = chain.filterIsInstance<MakeList>().firstOrNull { it.on }
        if (current != null && current.css.isNotBlank() && PagePick.select(doc, current.css).any { it == item || item in it.parents() || it in item.parents() }) {
            val holder = PagePick.select(doc, current.css).firstOrNull { e == it || e in it.getAllElements() } ?: item
            val names = when (method) {
                Method.Search -> listOf("title", "mangaId", "image", "author", "status")
                Method.Genres, Method.Sorts -> listOf("label", "id")
                Method.Videos -> listOf("server", "url", "quality")
                else -> listOf("name", "id", "number", "time", "group", "volume")
            }
            kinds(e).forEach { (take, about) ->
                val target = when (take) {
                    "link" -> generateSequence(e) { it.parent() }.takeWhile { it != holder.parent() }.firstOrNull { it.tagName() == "a" } ?: e
                    "image" -> if (e.tagName() == "img") e else e.selectFirst("img") ?: e
                    else -> e
                }
                val rel = PagePick.relative(holder, target)
                val value = PagePick.take(PagePick.select(holder, rel).firstOrNull(), take).orEmpty()
                val name = guessName(e, take, method, names)
                out += Suggestion("Add $about as $name", "to the list, read from ${rel.ifBlank { "the item" }}", listOf(value.take(80)), { c -> addField(c, field(name, rel, take)) })
            }
        }
    }

    fun fieldsFor(method: Method, item: Element, e: Element): List<FieldRead> = when (method) {
        Method.Search -> searchFields(item, e)
        Method.Genres, Method.Sorts -> Filters.fields(item, if (item.tagName() == "a") item else item.selectFirst("a[href]"))
        Method.Videos -> listOf(FieldRead("url", "", "link", fixes = listOf(Fix("absolute"))), FieldRead("server"))
        else -> chapterFields(item, e)
    }

    fun searchFields(item: Element, e: Element): List<FieldRead> = buildList {
        val a = if (item.tagName() == "a") item else item.selectFirst("a[href]")
        if (a != null) add(FieldRead("mangaId", PagePick.relative(item, a), "link", fixes = listOf(Fix("path"))))
        val titleEl = e.takeIf { it.ownText().isNotBlank() && it.tagName() != "img" }
            ?: item.selectFirst("h1, h2, h3, h4, h5, .title, [class*=title], [class*=name]")
            ?: a
        when {
            titleEl != null && titleEl.text().isNotBlank() -> add(FieldRead("title", PagePick.relative(item, titleEl)))
            a != null && a.attr("title").isNotBlank() -> add(FieldRead("title", PagePick.relative(item, a), "attr", "title"))
            item.selectFirst("img[alt]") != null -> add(FieldRead("title", PagePick.relative(item, item.selectFirst("img[alt]")!!), "attr", "alt"))
        }
        item.selectFirst("img")?.let { add(FieldRead("image", PagePick.relative(item, it), "image", fixes = listOf(Fix("absolute")))) }
    }

    fun chapterFields(item: Element, e: Element): List<FieldRead> = buildList {
        val a = if (item.tagName() == "a") item else item.selectFirst("a[href]")
        if (a != null) add(FieldRead("id", PagePick.relative(item, a), "link", fixes = listOf(Fix("path"))))
        val nameEl = e.takeIf { it.ownText().isNotBlank() && !dateLike.containsMatchIn(it.ownText()) } ?: a
        if (nameEl != null) {
            val rel = PagePick.relative(item, nameEl)
            add(FieldRead("name", rel))
            add(FieldRead("number", rel, fixes = listOf(Fix("number"))))
        }
        item.getAllElements().firstOrNull { it != item && it.ownText().length in 3..40 && dateLike.containsMatchIn(it.ownText()) }?.let {
            add(FieldRead("time", PagePick.relative(item, it), fixes = listOf(Fix("date"))))
        }
    }

    private fun details(doc: Document, e: Element, group: Pair<Element, Int>?, chain: List<Block>, out: MutableList<Suggestion>) {
        val css = PagePick.first(doc, e)
        val text = e.text().trim()
        val img = if (e.tagName() == "img") e else e.selectFirst("img")
        if (group != null && (group.first.tagName() == "a" || group.first.selectFirst("a") != null) && text.length < 40) {
            val list = PagePick.listSelector(doc, group.first)
            val values = PagePick.select(doc, list).map { it.text().trim() }.filter { it.isNotBlank() }
            out += Suggestion("Use these ${values.size} as tags", list, values.take(6), { c -> addField(c, FieldRead("tags", list, many = true)) })
        }
        if (img != null) out += Suggestion("Use as the cover", css, listOfNotNull(PagePick.take(img, "image")), { c -> addField(c, FieldRead("image", css, "image", fixes = listOf(Fix("absolute")))) })
        if (text.isNotBlank()) {
            val tag = e.tagName()
            val order = when {
                statusLike.containsMatchIn(text) && text.length < 40 -> listOf("status", "title", "desc")
                tag in setOf("h1", "h2") || text.length in 1..90 && e.select("p").isEmpty() -> listOf("title", "author", "desc")
                else -> listOf("desc", "title", "author")
            }
            order.forEach { name ->
                val f = when (name) {
                    "status" -> FieldRead("status", css, fixes = listOf(Fix("status")))
                    else -> FieldRead(name, css)
                }
                out += Suggestion("Use as $name", css, listOf(text.take(120)), { c -> addField(c, f) })
            }
        }
        if (chain.none { it is MakeObject }) out.add(0, Suggestion("Start a details object here", "adds a Make an object block", listOf(text.take(60)), { c -> addField(c, FieldRead("title", css)) }))
    }

    private fun pages(doc: Document, e: Element, group: Pair<Element, Int>?, out: MutableList<Suggestion>) {
        val img = if (e.tagName() == "img") e else e.selectFirst("img") ?: return
        val holder = group?.first ?: img
        val list = PagePick.listSelector(doc, holder).let { if (holder == img) it else "$it img" }
        val all = PagePick.select(doc, list).mapNotNull { PagePick.take(it, "image") }
        out += Suggestion("Use these ${all.size} pictures as the pages", list, all.take(4).map { it.takeLast(70) }, { c -> setValues(c, FieldRead("value", list, "image", fixes = listOf(Fix("absolute")))) })
    }

    private fun nextPage(doc: Document, e: Element, link: Element?): Suggestion? {
        val a = link ?: return null
        val text = a.text().trim()
        if (!(nextLike.matches(text) || a.attr("rel") == "next" || a.hasClass("next"))) return null
        val css = PagePick.first(doc, a)
        return Suggestion("Use this link to know there is a next page", css, listOf(text.ifBlank { a.attr("href") }), { c ->
            val i = c.indexOfFirst { it is Fetch }
            if (i < 0) c else c.toMutableList().also { it[i] = (c[i] as Fetch).copy(next = css) }
        })
    }

    // What a part can give: its link, picture or text.
    fun kinds(e: Element): List<Pair<String, String>> = buildList {
        if (e.tagName() == "img" || e.selectFirst("img") != null && e.text().isBlank()) add("image" to "the picture")
        if (e.tagName() == "a" || generateSequence(e.parent()) { it.parent() }.take(3).any { it.tagName() == "a" }) add("link" to "the link")
        if (e.text().isNotBlank()) add("text" to "the text")
    }

    private fun guessName(e: Element, take: String, method: Method, names: List<String>): String = when {
        take == "image" -> "image"
        take == "link" -> when (method) { Method.Search -> "mangaId"; Method.Videos -> "url"; else -> "id" }
        method == Method.Chapters && dateLike.containsMatchIn(e.ownText()) -> "time"
        method == Method.Search && statusLike.containsMatchIn(e.text()) -> "status"
        else -> names.first()
    }

    fun field(name: String, css: String, take: String) = FieldRead(
        name,
        css,
        take,
        fixes = when {
            take == "image" -> listOf(Fix("absolute"))
            take == "link" -> listOf(Fix("path"))
            name == "time" -> listOf(Fix("date"))
            name == "number" -> listOf(Fix("number"))
            name == "status" -> listOf(Fix("status"))
            name == "ageRating" -> listOf(Fix("age"))
            name == "duration" -> listOf(Fix("length"))
            name in setOf("rating", "views", "chapters") -> listOf(Fix("count"))
            name == "year" -> listOf(Fix("regex", "(\\d{4})"))
            name == "banner" || name == "thumbnail" -> listOf(Fix("absolute"))
            else -> emptyList()
        },
    )

    // Hints about the page itself: data built into it, or a page that needs the browser.
    fun hints(html: String, chain: List<Block>, at: Int): List<Suggestion> {
        val out = ArrayList<Suggestion>()
        val insert = { block: Block -> { c: List<Block> -> c.toMutableList().apply { add((at + 1).coerceAtMost(size), block) }.toList() } }
        if ("id=\"__NEXT_DATA__\"" in html) out += Suggestion("Read the data built into the page", "Next.js keeps the page data as JSON", emptyList(), insert(Script(code = "return JSON.parse(${'$'}('#__NEXT_DATA__').text()).props.pageProps;")))
        if ("application/ld+json" in html) out += Suggestion("Read the JSON-LD data", "search engines' copy of the details", emptyList(), insert(Script(code = "return JSON.parse(${'$'}('script[type=\"application/ld+json\"]').first().text());")))
        val bodyText = Regex("<body[\\s\\S]*$").find(html)?.value?.replace(Regex("<script[\\s\\S]*?</script>|<style[\\s\\S]*?</style>|<[^>]+>"), " ")?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        val fetch = chain.getOrNull(at) as? Fetch
        val challenge = "cf-chl" in html || "challenge-platform" in html || "Just a moment" in html
        if (fetch != null && !fetch.browser && (challenge || bodyText.length < 300 && Regex("<script").findAll(html).count() > 4)) {
            out += Suggestion(
                if (challenge) "This is a bot check page. Open it in the browser" else "The page is built by scripts. Open it in the browser",
                "turns on Use the browser for this fetch",
                emptyList(),
                { c -> c.toMutableList().also { it[at] = fetch.copy(browser = true) } },
            )
        }
        return out
    }

    fun setList(chain: List<Block>, css: String, fields: List<FieldRead>): List<Block> {
        val i = chain.indexOfFirst { it is MakeList }
        if (i >= 0) return chain.toMutableList().also { it[i] = (chain[i] as MakeList).copy(css = css, fields = fields, on = true) }
        return afterFetch(chain, MakeList(css = css, fields = fields))
    }

    fun setValues(chain: List<Block>, read: FieldRead): List<Block> {
        val i = chain.indexOfFirst { it is MakeValues }
        if (i >= 0) return chain.toMutableList().also { it[i] = (chain[i] as MakeValues).copy(read = read, on = true) }
        return afterFetch(chain, MakeValues(read = read))
    }

    // Puts the field in the list or object block, in place of one with the same name.
    fun addField(chain: List<Block>, field: FieldRead): List<Block> {
        val i = chain.indexOfFirst { it is MakeList || it is MakeObject }
        if (i < 0) return afterFetch(chain, MakeObject(fields = listOf(field)))
        val put = { list: List<FieldRead> -> list.indexOfFirst { it.name == field.name }.let { at -> if (at >= 0) list.toMutableList().also { it[at] = field } else list + field } }
        return chain.toMutableList().also {
            it[i] = when (val b = chain[i]) {
                is MakeList -> b.copy(fields = put(b.fields))
                is MakeObject -> b.copy(fields = put(b.fields))
                else -> b
            }
        }
    }

    private fun afterFetch(chain: List<Block>, block: Block): List<Block> {
        val at = chain.indexOfLast { it is Fetch }
        return chain.toMutableList().apply { add(at + 1, block) }
    }
}
