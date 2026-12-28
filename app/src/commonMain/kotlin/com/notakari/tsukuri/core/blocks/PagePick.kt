package com.notakari.tsukuri.core.blocks

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element

// A part of a fetched page that can be picked: what it is, a short look at it, and the element itself.
class Part(val element: Element, val title: String, val look: String, val count: Int = 1)

// What the page in the browser window says about the element that was clicked.
data class Fingerprint(val tag: String, val id: String = "", val cls: String = "", val text: String = "", val href: String = "", val src: String = "")

// Reads a fetched page the way cheerio would, and makes selectors that find the same parts again.
object PagePick {
    private val noisy = Regex("(^|-)(active|current|selected|hover|show|open|lazy|loaded|swiper-slide-.*|col-.*|d-.*|m[trblxy]?-\\d|p[trblxy]?-\\d)$")

    // Where sites keep the real address of a picture that loads late.
    val lazyNames: List<String> = listOf("data-src", "data-lazy-src", "data-original", "data-lazy", "data-cfsrc", "data-url", "data-image")

    // The engine's reader adds no tbody of its own, so one that jsoup added is taken out to get the same selectors.
    fun parse(html: String, url: String): Document = Ksoup.parse(html, url).also { doc -> if (!html.contains("<tbody", true)) doc.select("tbody").unwrap() }

    // The classes worth naming in a selector: no state classes, no long generated names.
    fun classes(e: Element, most: Int = 2): List<String> = e.classNames().filter { c ->
        c.isNotBlank() && c.length <= 40 && !noisy.containsMatchIn(c) && c.count(Char::isDigit) < 4 && !c.contains(':') && !c.contains('[')
    }.take(most)

    fun simple(e: Element): String {
        val cls = classes(e)
        return e.tagName() + cls.joinToString("") { ".${escape(it)}" }
    }

    private fun escape(name: String): String = name.replace(Regex("([^A-Za-z0-9_-])"), "\\\\$1")

    private fun sameKind(a: Element, b: Element) = a.tagName() == b.tagName() && classes(a) == classes(b)

    // The closest element, from e up, that repeats at least three times beside its siblings, and how often.
    fun repeating(e: Element): Pair<Element, Int>? {
        var at: Element? = e
        var depth = 0
        while (at != null && depth < 9 && at.tagName() != "body") {
            val parent = at.parent() ?: break
            val same = parent.children().count { sameKind(it, at) }
            if (same >= 3) return at to same
            at = parent
            depth++
        }
        return null
    }

    // A selector for every item like this one on the page, as tight as it can be without missing any.
    fun listSelector(doc: Document, item: Element): String {
        val parent = item.parent()
        val siblings = parent?.children()?.count { sameKind(it, item) } ?: 1
        val tries = buildList {
            add(simple(item))
            if (parent != null) add("${simple(parent)} > ${simple(item)}")
            val grand = parent?.parent()
            if (parent != null && grand != null) add("${simple(grand)} > ${simple(parent)} > ${simple(item)}")
            if (parent != null) idOf(parent)?.let { add("#$it > ${simple(item)}") }
        }
        return tries.firstOrNull { css ->
            val found = runCatching { doc.select(css) }.getOrNull() ?: return@firstOrNull false
            item in found && found.size in siblings..(siblings * 2)
        } ?: tries.last()
    }

    private fun idOf(e: Element): String? = e.id().takeIf { it.isNotBlank() && it.count(Char::isDigit) < 3 && it.matches(Regex("[A-Za-z][\\w-]*")) }

    // The shortest selector, inside item, whose first match is e. Empty when e is the item.
    fun relative(item: Element, e: Element): String {
        if (item == e) return ""
        val chain = generateSequence(e) { it.parent() }.takeWhile { it != item }.toList()
        for (n in 1..chain.size) {
            val css = chain.take(n).reversed().joinToString(" ") { simple(it) }
            if (runCatching { item.select(css).first() }.getOrNull() == e) return css
        }
        val css = chain.reversed().joinToString(" > ") { "${simple(it)}:nth-of-type(${(it.parent()?.children()?.filter { s -> s.tagName() == it.tagName() }?.indexOf(it) ?: 0) + 1})" }
        return css
    }

    // A selector whose first match on the page is e.
    fun first(doc: Document, e: Element): String {
        idOf(e)?.let { return "#$it" }
        val chain = generateSequence(e) { it.parent() }.takeWhile { it.tagName() != "body" && it.tagName() != "html" }.toList()
        for (n in 1..chain.size.coerceAtMost(5)) {
            val css = chain.take(n).reversed().joinToString(" ") { idOf(it)?.let { id -> "#$id" } ?: simple(it) }
            if (runCatching { doc.select(css).first() }.getOrNull() == e) return css
        }
        return relative(doc.body(), e)
    }

    // What cheerio gives for one field, read the same way here so the suggestions show real values.
    fun take(e: Element?, take: String, attr: String = ""): String? {
        e ?: return null
        val value: String = when (take) {
            "own" -> e.ownText().trim()
            "html" -> e.html().trim()
            "link" -> e.attr("href").ifBlank { e.selectFirst("a")?.attr("href").orEmpty() }
            "image" -> {
                val img = if (e.tagName() == "img") e else e.selectFirst("img") ?: return null
                val set = img.attr("data-srcset").ifBlank { img.attr("srcset") }.trim().split(Regex("\\s+")).first().trimEnd(',')
                lazyNames.map { img.attr(it).trim() }.firstOrNull { it.isNotBlank() && !it.startsWith("data:") }
                    ?: set.takeIf { it.isNotBlank() && !it.startsWith("data:") }
                    ?: img.attr("src").trim()
            }
            "attr" -> e.attr(attr)
            else -> e.text().trim()
        }
        return value.takeIf { it.isNotBlank() }
    }

    fun select(root: Element, css: String): List<Element> = if (css.isBlank()) listOf(root) else runCatching { root.select(css).toList() }.getOrDefault(emptyList())

    // Parts worth picking: lists that repeat, headings, big pictures and long texts.
    fun parts(doc: Document): List<Part> {
        val body = doc.body()
        val seen = HashSet<Element>()
        val lists = ArrayList<Part>()
        for (e in body.select("*")) {
            if (e in seen || e.tagName() in setOf("script", "style", "option", "br", "svg", "path")) continue
            val parent = e.parent() ?: continue
            val same = parent.children().filter { sameKind(it, e) }
            if (same.size < 3 || same.first() != e) continue
            if (same.none { it.selectFirst("a[href], img") != null || it.tagName() == "a" }) continue
            seen += same
            val look = same.take(3).joinToString("  ·  ") { it.text().take(30) }.ifBlank { "pictures" }
            lists += Part(e, "${same.size} × ${simple(e)}", look, same.size)
        }
        val heads = body.select("h1, h2").take(4).map { Part(it, it.tagName(), it.text().take(80)) }
        val pictures = body.select("img").filter { take(it, "image") != null }.take(6).map { Part(it, "picture", take(it, "image").orEmpty().takeLast(60)) }
        val texts = body.select("p, div").filter { it.ownText().length > 140 }.take(3).map { Part(it, "long text", it.ownText().take(90)) }
        return heads + lists.sortedByDescending { it.count * (1 + it.element.select("a[href], img").size.coerceAtMost(4)) }.take(14) + texts + pictures
    }

    // Elements whose own text, alt or title has this text. Same case and the whole text come first, then parts that repeat for a list, or headings for details.
    fun find(doc: Document, text: String, list: Boolean = true): List<Element> {
        val raw = text.trim()
        val needle = raw.lowercase()
        if (needle.length < 2) return emptyList()
        val word = Regex("(?i)(^|\\W)" + Regex.escape(raw) + "(\\W|$)")
        return doc.body().select("*").mapNotNull { e ->
            val own = e.ownText().trim()
            val score = when {
                own == raw -> 6
                own.equals(raw, true) -> 4
                own.lowercase().startsWith(needle) && word.containsMatchIn(own) -> 3
                word.containsMatchIn(own) -> 2
                word.containsMatchIn(e.attr("alt")) || word.containsMatchIn(e.attr("title")) -> 1
                else -> return@mapNotNull null
            }
            val inList = when {
                list -> if (repeating(e) != null) 3 else 0
                e.tagName() == "h1" -> 3
                e.tagName() == "h2" -> 1
                else -> 0
            }
            val form = if (e.tagName() in setOf("input", "option", "label", "title", "button") || e.parents().any { it.tagName() in setOf("form", "header", "nav") }) -4 else 0
            e to score + inList + form
        }.sortedByDescending { it.second }.take(30).map { it.first }
    }

    // The element in the fetched page that best fits what was clicked in the browser window.
    fun match(doc: Document, print: Fingerprint): Element? {
        val path = { u: String -> u.substringAfter("://").substringAfter('/').substringBefore('#') }
        // A browser puts line breaks between the parts of a box and the parser does not, so spaces do not count.
        val bare = { t: String -> t.filterNot { it.isWhitespace() } }
        val said = bare(print.text)
        val cut = print.text.length >= 200
        return doc.getElementsByTag(print.tag.lowercase()).map { e ->
            var score = 0
            if (print.id.isNotBlank() && e.id() == print.id) score += 4
            if (print.href.isNotBlank() && path(e.absUrl("href").ifBlank { e.attr("href") }) == path(print.href)) score += 5
            if (print.src.isNotBlank() && take(e, "image")?.let { path(e.absUrl(if (e.hasAttr("data-src")) "data-src" else "src")) == path(print.src) || print.src.endsWith(it) } == true) score += 5
            if (said.isNotEmpty()) {
                val text = bare(e.text())
                if (text == said || (cut && text.startsWith(said))) score += 3 else if (said.length > 3 && text.contains(said.take(40))) score += 1
            }
            score += print.cls.split(' ').count { it.isNotBlank() && e.hasClass(it) }.coerceAtMost(2)
            e to score
        }.filter { it.second >= 3 }.maxByOrNull { it.second }?.first
    }
}
