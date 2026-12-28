package com.notakari.tsukuri.core.auto

import com.fleeksoft.ksoup.internal.StringUtil
import com.fleeksoft.ksoup.nodes.Element
import com.notakari.tsukuri.core.blocks.FieldRead
import com.notakari.tsukuri.core.blocks.Fix
import com.notakari.tsukuri.core.blocks.PagePick
import com.notakari.tsukuri.system.*

// One way to read something from every item of a list, with what it gives for each of them.
class Reader(val css: String, val take: String, val attr: String, val values: List<String?>, val sample: Element) {
    val filled: List<String> = values.filterNotNull()
    val covers: Double = if (values.isEmpty()) 0.0 else filled.size.toDouble() / values.size
    val distinct: Double = if (filled.isEmpty()) 0.0 else filled.toSet().size.toDouble() / filled.size

    fun field(name: String, vararg fixes: Fix): FieldRead = FieldRead(name, css, take, attr, fixes = fixes.toList())
}

// Finds the fields of the items of a list by reading many parts in all of them and comparing what comes out.
object ItemFields {
    private const val Most = 60

    // Every way to read the items, taken from a few of them and tried on all.
    fun readers(items: List<Element>): List<Reader> {
        val all = items.take(Most)
        val from = listOf(0, all.size / 2, all.size - 1, all.size / 4).distinct().mapNotNull { all.getOrNull(it) }
        val tries = LinkedHashMap<Triple<String, String, String>, Element>()
        from.forEach { item ->
            item.getAllElements().take(160).forEach { e ->
                if (e.tagName() in setOf("script", "style", "svg", "path", "option", "noscript")) return@forEach
                val css by lazy { relative(all, item, e) }
                if (e.ownText().isNotBlank()) {
                    tries.keepFirst(Triple(css, "text", ""), e)
                    if (e.children().any { it.text().isNotBlank() }) tries.keepFirst(Triple(css, "own", ""), e)
                } else if (e.childrenSize() > 0 && e.text().length in 1..160 && e.children().none { it.tagName() in setOf("div", "ul", "li", "table") }) {
                    tries.keepFirst(Triple(css, "text", ""), e)
                }
                if (e.tagName() == "a" && e.hasAttr("href")) tries.keepFirst(Triple(css, "link", ""), e)
                if (e.tagName() == "img") tries.keepFirst(Triple(css, "image", ""), e)
                listOf("title", "alt", "datetime", "data-title", "data-name", "data-bg", "aria-label", "content").forEach { name -> if (e.attr(name).isNotBlank()) tries.keepFirst(Triple(css, "attr", name), e) }
                if (e.attr("style").contains("url(")) tries.keepFirst(Triple(css, "attr", "style"), e)
            }
        }
        return tries.map { (key, sample) ->
            val (css, take, attr) = key
            Reader(css, take, attr, all.map { PagePick.take(PagePick.select(it, css).firstOrNull(), take, attr) }, sample)
        }
    }

    // A selector inside the item, made from classes the same part has in the other items where that works.
    private fun relative(all: List<Element>, item: Element, e: Element): String {
        if (item === e) return ""
        val css = PagePick.relative(item, e)
        if (!css.contains(":nth-of-type")) return css
        val index = e.elementSiblingIndex() + 1
        val short = PagePick.simple(e.parent() ?: return css) + " > " + e.tagName() + ":nth-child($index)"
        return if (PagePick.select(item, short).firstOrNull() === e && all.count { PagePick.select(it, short).isNotEmpty() } >= all.size / 2) short else css
    }

    fun link(readers: List<Reader>, items: List<Element>, urls: List<String>): Reader? =
        readers.filter { it.take == "link" }.maxByOrNull { r ->
            val right = r.values.indices.count { i -> r.values[i]?.let { full(items[i], it) == urls[i] } == true }
            right * 10 - r.css.length / 20.0
        }?.takeIf { r -> r.values.indices.count { i -> r.values[i]?.let { full(items[i], it) == urls[i] } == true } >= r.values.size * 0.7 }

    private fun full(item: Element, href: String): String = StringUtil.resolve(item.baseUri(), href).substringBefore('#').trim().trimEnd('/')

    // The name of each item: there in most of them, different from each other, and often close to the address.
    fun name(readers: List<Reader>, urls: List<String>): List<Pair<Reader, Double>> = readers.asSequence()
        .filter { it.take in setOf("text", "own", "attr") && it.attr !in setOf("style", "datetime", "data-bg", "content") && it.covers >= 0.7 }
        .map { r ->
            val sizes = r.filled.map { it.length }
            val mean = sizes.average()
            val fits = r.values.indices.mapNotNull { i -> r.values[i]?.let { Words.fitsAddress(it, urls[i]) } }.average()
            var score = r.covers + r.distinct * 1.2 + fits * 2.2
            if (mean < 2.5 || mean > 130) score -= 2
            if (r.filled.count { Words.looksChapter(it) && !it.lowercase().startsWith("ch") || Words.looksChapter(it) && it.length < 18 } > r.filled.size / 2) score -= 1.6
            if (r.filled.count { Words.date.containsMatchIn(it) } > r.filled.size / 2) score -= 1.5
            if (r.filled.count { v -> v.none(Char::isLetter) } > r.filled.size / 2) score -= 2
            val hints = r.sample.className().lowercase() + " " + r.sample.tagName()
            if (Regex("title|name|h[1-6]\\b").containsMatchIn(hints)) score += 0.35
            if (r.sample.tagName() == "a" || r.sample.parents().take(4).any { it.tagName() == "a" }) score += 0.45
            if (r.take == "attr") score -= if (r.attr == "title") 0.12 else 0.3
            if (r.take == "own") score -= 0.05
            score - r.css.length / 400.0 to r
        }
        .filter { it.first > 1.6 }.sortedByDescending { it.first }.map { it.second to it.first }.toList()

    fun cover(readers: List<Reader>): FieldRead? {
        val picture = readers.filter { it.take == "image" && it.covers >= 0.6 && it.distinct > 0.6 }.maxByOrNull { it.covers + it.distinct - it.css.length / 400.0 }
        if (picture != null && picture.filled.count { it.startsWith("data:") } < picture.filled.size / 2) return picture.field("image", Fix("absolute"))
        val drawn = readers.filter { it.take == "attr" && it.attr in setOf("style", "data-bg") && it.covers >= 0.6 && it.distinct > 0.6 }.maxByOrNull { it.covers } ?: return null
        return if (drawn.attr == "style") drawn.field("image", Fix("regex", "url\\(['\"]?([^'\")]+)"), Fix("absolute")) else drawn.field("image", Fix("absolute"))
    }

    fun dates(readers: List<Reader>): Reader? =
        readers.filter { it.attr == "datetime" && it.covers >= 0.6 }.maxByOrNull { it.covers } ?: readers.filter { r -> r.take != "link" && r.covers >= 0.5 && r.filled.count { it.length < 45 && Words.date.containsMatchIn(it) } >= r.filled.size * 0.8 }
            .minByOrNull { r -> r.filled.sumOf { it.length }.toDouble() / r.filled.size + r.css.length / 50.0 }

    // Turns a CSS background or a plain address into a full one, for showing a sample here.
    fun picture(item: Element, field: FieldRead?): String? {
        field ?: return null
        val raw = (listOf(field.css) + field.or).firstNotNullOfOrNull { PagePick.take(PagePick.select(item, it).firstOrNull(), field.take, field.attr) } ?: return null
        val url = Regex("url\\(['\"]?([^'\")]+)").find(raw)?.groupValues?.get(1) ?: raw
        return StringUtil.resolve(item.baseUri(), url)
    }
}
