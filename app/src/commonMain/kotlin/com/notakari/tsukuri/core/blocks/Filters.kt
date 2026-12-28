package com.notakari.tsukuri.core.blocks

import com.fleeksoft.ksoup.nodes.Element

// How a picked genre or order goes into an address, read from one link of the site.
object Filters {
    private const val Genre = "genres?|tags?|categor(?:y|ies|ias?)|themes?|g[eé]neros?"
    private const val Order = "sort|order|sort_?by|order_?by|m_orderby|orderby|ordering"

    // An address with {genre} or {sort} where the pick goes, the name in front of it, and the fix that takes the pick out of such a link.
    class Way(val url: String, val value: String, val fix: Fix)

    private val genreParam = param(Genre, "\\w*(?:\\[\\]|%5B%5D)?")
    private val genrePath = Regex("(?i)/((?:[\\w-]+-)?(?:$Genre)(?:-\\w+)?)/([^/?#]+)")
    private val orderParam = param(Order, "")

    private fun param(names: String, tail: String) = Regex("(?i)(?<=[?&])((?:$names)$tail)=([^&#]+)")

    private fun plain(name: String) = name.replace(Regex("([\\[\\]().*+?^$|\\\\])"), "\\\\$1")

    fun genre(href: String): Way? {
        genreParam.find(href)?.let { m -> return Way(put(href, m.groups[2]!!.range, "{genre}"), m.groupValues[2], Fix("regex", "[?&]${plain(m.groupValues[1])}=([^&#]+)")) }
        val m = genrePath.find(href) ?: return null
        return Way(put(href, m.groups[2]!!.range, "{genre}"), m.groupValues[2], Fix("regex", "/${plain(m.groupValues[1])}/([^/?#]+)"))
    }

    fun order(href: String): Way? = orderParam.find(href)?.let { m -> Way(put(href, m.groups[2]!!.range, "{sort}"), m.groupValues[2], Fix("regex", "[?&]${plain(m.groupValues[1])}=([^&#]+)")) }

    fun isGenreName(name: String): Boolean = Regex("(?i)(?:[\\w-]*[_-])?(?:$Genre)\\w*(?:\\[\\])?").matches(name)

    fun isOrderName(name: String): Boolean = Regex("(?i)(?:$Order)").matches(name)

    private fun put(href: String, at: IntRange, name: String) = href.replaceRange(at, name)

    // The fields that read a list of genre links or form options.
    fun fields(item: Element, link: Element?): List<FieldRead> {
        val way = link?.attr("href")?.let { genre(it) ?: order(it) }
        return when {
            link != null -> listOf(FieldRead("id", PagePick.relative(item, link), "link", fixes = listOf(way?.fix ?: Fix("path"))), FieldRead("label", PagePick.relative(item, link)))
            item.tagName() == "option" -> listOf(FieldRead("id", "", "attr", "value"), FieldRead("label"))
            else -> listOf(FieldRead("id", "input", "attr", "value"), FieldRead("label"))
        }
    }

    // Puts a way of its own for a pick in front of a search chain. What both ways end with is written once.
    fun into(search: List<Block>, test: String, load: Block, read: List<Block>): List<Block> {
        val front = search.dropLast(read.size.coerceAtMost(search.size))
        val same = front.isNotEmpty() && sameBlocks(search.takeLast(read.size), read)
        return tidy(
            if (same) listOf(Choose(test = test, then = listOf(load), other = front)) + search.takeLast(read.size)
            else listOf(Choose(test = test, then = listOf(load) + read.map { it.fresh() }, other = search)),
        )
    }

    // Lists of the same items get the same fields, and what both ways of an If end with moves out of it.
    fun tidy(chain: List<Block>): List<Block> {
        val lists = BlockCode.deep(chain).filterIsInstance<MakeList>().groupBy { it.css }.mapValues { (_, all) ->
            val best = all.maxBy { it.fields.size }
            // The same part under another class on another page is read either way.
            best.fields.map { f ->
                val also = all.flatMap { it.fields }.filter { it.name == f.name && alike(it, f) }.flatMap { listOf(it.css) + it.or }.filter { it.isNotBlank() && it != f.css }
                if (f.css.isBlank() || also.isEmpty()) f else f.copy(or = (f.or + also).distinct().take(4))
            } + all.flatMap { it.fields }.filter { f -> best.fields.none { it.name == f.name } }.distinctBy { it.name }
        }
        return outer(chain, lists)
    }

    private fun alike(a: FieldRead, b: FieldRead) = a.take == b.take && a.attr == b.attr

    private fun outer(chain: List<Block>, lists: Map<String, List<FieldRead>>): List<Block> = chain.flatMap { block ->
        when (block) {
            // A field this list reads in another way stays as it is, since only that way fits its page.
            is MakeList -> listOf(block.copy(fields = lists.getValue(block.css).map { f -> block.fields.firstOrNull { it.name == f.name }?.takeIf { own -> !alike(own, f) || own.css.isBlank() != f.css.isBlank() } ?: f }))
            is Choose -> {
                val then = outer(block.then, lists)
                val other = outer(block.other, lists)
                val same = then.asReversed().zip(other.asReversed()).takeWhile { (a, b) -> sameBlocks(listOf(a), listOf(b)) }.size
                val one = if (then.size - same == 1 && other.size - same == 1) folded(block.test, then.first() as? Fetch, other.first() as? Fetch) else null
                if (one != null) listOf(one) + other.takeLast(same)
                else if (same == 0 || same == then.size && same == other.size) listOf(block.copy(then = then, other = other))
                else listOf(block.copy(then = then.dropLast(same), other = other.dropLast(same))) + other.takeLast(same)
            }
            else -> listOf(block)
        }
    }

    // Two ways that only load another address of the same kind are one block with two addresses.
    private fun folded(test: String, then: Fetch?, other: Fetch?): Fetch? {
        if (then == null || other == null || test !in setOf("query", "genre", "sort") || then.addresses().size > 1) return null
        val paged = { f: Fetch -> f.addresses().map { "{page}" in it || "{skip." in it }.distinct() }
        val alike = { a: String, b: String -> a == b || a.isEmpty() || b.isEmpty() }
        val fits = listOf(then, other).all { it.on && !it.post && it.body.isEmpty() && !it.all } && then.read == other.read && then.browser == other.browser && then.headers == other.headers && alike(then.next, other.next) && alike(then.wait, other.wait) && paged(then) == paged(other)
        if (!fits) return null
        val made = other.copy(next = other.next.ifEmpty { then.next }, wait = other.wait.ifEmpty { then.wait })
        return when {
            test == "genre" && made.genreUrl.isEmpty() -> made.copy(genreUrl = then.url)
            test == "sort" && made.sortUrl.isEmpty() -> made.copy(sortUrl = then.url)
            test == "query" && made.emptyUrl.isEmpty() -> made.copy(url = then.url, emptyUrl = other.url)
            else -> null
        }
    }

    fun uses(search: List<Block>, name: String): Boolean = BlockCode.deep(search).any { it is Fetch && it.on && "{$name" in it.addresses().joinToString(" ") + it.body || it is Script && "input.$name" in it.code }
}
