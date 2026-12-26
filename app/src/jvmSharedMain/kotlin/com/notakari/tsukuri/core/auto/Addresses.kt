package com.notakari.tsukuri.core.auto

import com.notakari.tsukuri.core.blocks.FieldRead
import com.notakari.tsukuri.core.blocks.Fix

// The address of a call with places for what changes from title to title. fields are the values that have to be read from the page of the title first.
class Way(val url: String, val body: String?, val fields: List<FieldRead>)

// Finds out which parts of an address belong to the title or the chapter it was asked for.
object Addresses {
    private val fixed = Regex("(?i)^(page|p|limit|size|per_?page|page_?size|count|take|sort|order|dir|offset|skip|lang|language|cursor|_|v|t)$")
    private val paging = Regex("(?i)(?<=[?&]|^)(page|p|pg|page_?(?:no|num|number|index)?|paged)=(\\d+)")

    // href is what the call was made for and other another one like it. name is id for a title and chapter for a chapter.
    fun way(call: Call, name: String, href: String, page: SitePage, other: SitePage?): Way? {
        val at = Links.clean(href)
        var url = call.url.substringBefore('#')
        var body = call.body
        val fields = ArrayList<FieldRead>()
        var found = false
        if (url.startsWith(at)) {
            url = "{$name}" + url.removePrefix(at).let { if (href.endsWith("/")) it.removePrefix("/") else it }
            found = true
        }
        val swap = { value: String, to: String ->
            val whole = Regex("(?<=[/=,:\"]|^)" + Regex.escape(value) + "(?=[/?&.,:\"]|$)")
            val front = if (url.startsWith("{")) 0 else url.indexOf('/', url.indexOf("://") + 3).coerceAtLeast(0)
            val before = url + body
            url = url.take(front) + whole.replace(url.drop(front)) { to }
            body = body?.let { b -> whole.replace(b) { to } }
            before != url + body
        }
        val parts = Links.path(href).substringBefore('?').split('/').filter { it.isNotEmpty() }
        parts.withIndex().filter { (i, p) -> p.length > 1 && (i == parts.lastIndex || p.any { it.isDigit() || it == '-' }) }.sortedByDescending { it.value.length }.forEach { (i, part) ->
            if (swap(part, if (i == parts.lastIndex) "{$name.last}" else "{$name.${i + 1}}")) found = true
        }
        parts.lastOrNull()?.let { last -> Regex("\\d+").findAll(last).lastOrNull()?.value?.takeIf { it.length > 1 && it != last && swap(it, "{$name.num}") }?.let { found = true } }
        parts.lastOrNull()?.takeIf { '-' in it }?.let { last ->
            if (last.substringAfter('-').length > 5 && swap(last.substringAfter('-'), "{$name.tail}")) found = true
            if (last.substringBefore('-').let { it.length > 5 || it.length > 1 && it.any(Char::isDigit) } && swap(last.substringBefore('-'), "{$name.head}")) found = true
        }
        // What is left can be a number the page of the title has somewhere.
        val values = (url.substringBefore('?').substringAfter("://", url).split('/').drop(1).map { "" to it } + (url.substringAfter('?', "") + "&" + body.orEmpty()).split('&').filter { '=' in it }.map { it.substringBefore('=') to it.substringAfter('=') })
            .filter { (key, v) -> '{' !in v && v.length in 2..60 && (v.all(Char::isDigit) || v.length > 5 && v.any(Char::isDigit) && v.any(Char::isLetter)) && !fixed.matches(key) && !Regex("(?i)v\\d+").matches(v) }
        for ((_, value) in values.distinctBy { it.second }.take(3)) {
            val read = PageValue.find(page, value, other) ?: continue
            val key = "x${fields.size + 1}"
            fields += read.copy(name = key)
            if (swap(value, "{value.$key}")) found = true
        }
        return if (found) Way(url, body, fields) else null
    }

    // The same call for the next pages, with {n} in it.
    fun paged(url: String): String? = paging.find(url)?.let { m -> url.replaceRange(m.range, "${m.groupValues[1]}={n}") }

    // The call as it would be for another title.
    fun fill(text: String, name: String, href: String, page: SitePage, fields: List<FieldRead>): String {
        val parts = Links.path(href).substringBefore('?').split('/').filter { it.isNotEmpty() }
        return Regex("\\{(\\w+)(?:\\.(\\w+))?\\}").replace(text) { m ->
            val (key, part) = m.destructured
            when {
                key == name && part.isEmpty() -> href
                key == name && part == "last" -> parts.lastOrNull().orEmpty()
                key == name && part == "head" -> parts.lastOrNull().orEmpty().substringBefore('-')
                key == name && part == "tail" -> parts.lastOrNull().orEmpty().substringAfter('-')
                key == name && part == "num" -> parts.lastOrNull()?.let { l -> Regex("\\d+").findAll(l).lastOrNull()?.value }.orEmpty()
                key == name -> parts.getOrNull((part.toIntOrNull() ?: 0) - 1).orEmpty()
                key == "value" -> fields.firstOrNull { it.name == part }?.let { PageValue.read(page, it) }.orEmpty()
                else -> m.value
            }
        }
    }
}

// Finds what stands in front of a value in a page, so the same value can be found in the page of another title.
object PageValue {
    fun find(page: SitePage, value: String, other: SitePage?): FieldRead? {
        val text = html(page)
        var at = text.indexOf(value)
        var tries = 0
        while (at >= 0 && tries++ < 60) {
            val end = at + value.length
            if ((at == 0 || !text[at - 1].isLetterOrDigit()) && (end >= text.length || !text[end].isLetterOrDigit())) {
                val front = Regex("[\\w\"'-]{2,40}[\\s]*[=:/(][\\s\"'(]*$").find(text.substring(maxOf(0, at - 60), at))?.value
                if (front != null && front.any(Char::isLetter)) {
                    val read = FieldRead("x", "html", "html", fixes = listOf(Fix("regex", front.replace(Regex("[\\\\^$.|?*+()\\[\\]{}/]")) { "\\" + it.value } + "([A-Za-z0-9_]+)")))
                    val there = other?.let { read(it, read) }
                    if (read(page, read) == value && (other == null || !there.isNullOrEmpty() && there != value)) return read
                }
            }
            at = text.indexOf(value, at + 1)
        }
        return null
    }

    fun read(page: SitePage, read: FieldRead): String? = Regex(read.fixes.first().a).find(html(page))?.groupValues?.get(1)

    private fun html(page: SitePage): String = page.doc.selectFirst("html")?.html() ?: page.text
}
