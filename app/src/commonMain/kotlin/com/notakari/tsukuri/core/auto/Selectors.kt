package com.notakari.tsukuri.core.auto

import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import com.notakari.tsukuri.core.blocks.PagePick

// Makes selectors for many parts at once, using only the classes all of them share.
object Selectors {
    private fun safe(name: String): String = name.replace(Regex("([^A-Za-z0-9_-])"), "\\\\$1")

    // The tag and up to two classes that every one of these has.
    fun shared(all: List<Element>): String {
        val tags = all.map { it.tagName() }.distinct()
        val classes = all.map { PagePick.classes(it, 6).toSet() }.reduceOrNull { a, b -> a intersect b }.orEmpty().take(2)
        val tag = tags.singleOrNull() ?: if (classes.isEmpty()) "*" else ""
        return tag + classes.joinToString("") { ".${safe(it)}" }
    }

    private fun sharedId(all: List<Element>): String? {
        val one = all.distinct().singleOrNull() ?: return null
        return one.id().takeIf { it.matches(Regex("[A-Za-z][\\w-]*")) && it.count(Char::isDigit) < 3 }?.let { "#$it" }
    }

    // The shortest selector that finds all of these and hardly anything else. bad says how many wrong parts it also finds.
    class Fit(val css: String, val missed: Int, val bad: Int, val total: Int)

    fun forItems(doc: Document, items: List<Element>, link: String = "", fine: (Element) -> Boolean = { false }): Fit? {
        if (items.isEmpty()) return null
        val want = HashMap<Element, Boolean>().apply { items.forEach { put(it, true) } }
        val levels = ArrayList<List<Element>>()
        var now = items
        while (levels.size < 6 && now.isNotEmpty()) {
            levels += now
            now = now.mapNotNull { it.parent() }.distinct().filter { it.tagName() != "body" && it.tagName() != "html" }
        }
        val tries = LinkedHashSet<String>()
        val own = shared(levels[0])
        if (own != "*") tries += own
        var chain = own
        for (i in 1 until levels.size) {
            val name = sharedId(levels[i]) ?: shared(levels[i])
            if (name.startsWith("#") || "." in name) tries += "$name $own"
            chain = "$name > $chain"
            tries += chain
            if (name.startsWith("#")) break
        }
        // Without good classes, the address in the link still tells the items from the rest.
        if (link.isNotEmpty()) (if (own == "a") listOf("a[href*=\"$link\"]") else tries.take(3).map { "$it:has(a[href*=\"$link\"])" }).forEach { tries += it }
        return tries.mapNotNull { css ->
            val found = runCatching { doc.select(css) }.getOrNull() ?: return@mapNotNull null
            val got = found.count { want.containsKey(it) }
            // A part inside or around an item would give the same thing twice.
            val bad = found.count { e -> !want.containsKey(e) && (!fine(e) || e.parents().any(want::containsKey) || e.getAllElements().any { it !== e && want.containsKey(it) }) }
            Fit(css, want.size - got, bad, found.size)
        }.minWithOrNull(compareBy({ it.missed * 3 + it.bad * 2 }, { if (it.css.contains('.') || it.css.contains('#')) 0 else 1 }, { it.css.length }))
            ?.takeIf { it.missed <= want.size / 3 && it.bad <= it.total / 3 }
    }

    // The part of the address that every one of these links has as the page writes it.
    fun common(links: List<Element>): String {
        val all = links.map { it.attr("href").substringAfter("://").let { h -> if ("://" in it.attr("href")) "/" + h.substringAfter('/', "") else h } }
        val same = all.reduceOrNull { a, b -> a.commonPrefixWith(b) }.orEmpty()
        val cut = same.lastIndexOfAny(charArrayOf('/', '=', '?', '-')) + 1
        return same.take(cut).takeIf { it.length >= 3 && '"' !in it }.orEmpty()
    }

    // A selector that gives a fitting first match on every page it is tried on.
    fun first(pages: List<Document>, e: Element, fits: (Int, Element) -> Boolean): String? {
        val home = pages.first()
        val chain = generateSequence(e) { it.parent() }.takeWhile { it.tagName() != "body" && it.tagName() != "html" }.take(5).toList()
        val tries = LinkedHashSet<String>()
        e.attr("itemprop").takeIf { it.isNotBlank() }?.let { tries += "[itemprop=\"$it\"]" }
        for (n in 1..chain.size) {
            tries += chain.take(n).reversed().joinToString(" ") { name(it) }
            if (n > 1) tries += name(chain[n - 1]) + " " + name(e)
        }
        tries += PagePick.first(home, e)
        // A class or an id says more than a bare tag, and counting places breaks first of all.
        val rank = { css: String -> if (":nth" in css) 2 else if (css.any { it in ".#[" } || css == "h1") 0 else 1 }
        return tries.sortedBy(rank).firstOrNull { css -> pages.withIndex().all { (i, doc) -> runCatching { doc.select(css).first() }.getOrNull()?.let { fits(i, it) } == true } }
    }

    private fun name(e: Element): String = sharedId(listOf(e)) ?: shared(listOf(e))
}
