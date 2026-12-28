package com.notakari.tsukuri.core.blocks

import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import com.notakari.tsukuri.system.addressOf
import com.notakari.tsukuri.system.formDecoded

// Finds a site's search address: from its search form, or from the search line it gives search engines in its page data.
object SearchFinder {
    private val searchAction = Regex("\"(?:target|urlTemplate)\"\\s*:\\s*\"([^\"]*\\{search_term_string\\}[^\"]*)\"")
    private val names = listOf("s", "q", "query", "search", "keyword", "keywords", "title", "term", "k", "text", "name", "search_query")

    // True when the part is the site's search box, its button, or inside its form.
    fun isSearchBox(e: Element): Boolean = generateSequence(e) { it.parent() }.take(4).any { x ->
        val words = listOf(x.attr("type"), x.attr("name"), x.attr("placeholder"), x.attr("aria-label"), x.attr("role"), x.className(), x.id()).joinToString(" ").lowercase()
        x.tagName() == "form" || x.tagName() == "input" || "search" in words || x.tagName() == "button" && x.ownText().contains("search", true)
    }

    // The search address with {query}, and {base} where it starts with the site.
    fun find(doc: Document, base: String): String? {
        val box = { e: Element -> e.attr("name").isNotBlank() && e.attr("type") !in setOf("hidden", "checkbox", "radio", "submit") && (e.attr("type") == "search" || e.attr("name").lowercase() in names) }
        // A form with a script and no address of its own goes where only the script knows.
        val form = doc.select("form").firstOrNull { f -> f.select("input").any(box) && f.select("input[type=password], input[type=email]").isEmpty() && (f.attr("onsubmit").isBlank() || f.attr("action").isNotBlank()) }
        if (form != null && !form.attr("method").equals("post", true)) {
            val input = form.select("input").first(box)
            val action = form.absUrl("hx-get").ifBlank { form.absUrl("action") }.ifBlank { doc.location().orEmpty() }.substringBefore('?')
            // The short menus of the form go along the way the site would send them.
            val menus = form.select("select[name]").mapNotNull { m -> (m.selectFirst("option[selected]") ?: m.selectFirst("option"))?.attr("value")?.takeIf { it.isNotBlank() }?.let { "&${m.attr("name")}=$it" } }.take(4)
            val extra = form.select("input[type=hidden][name]").filter { it.attr("value").isNotBlank() }.joinToString("") { "&${it.attr("name")}=${it.attr("value")}" } + menus.joinToString("")
            return tidy("$action?${input.attr("name")}={query}$extra", base)
        }
        val ld = doc.select("script[type=application/ld+json]").joinToString("\n") { it.data() }
        searchAction.find(ld)?.let { m -> return tidy(m.groupValues[1].replace("\\/", "/").replace("{search_term_string}", "{query}"), base) }
        return null
    }

    // Turns an address of a results page, like site.com/browse?search=solo&page=2, into a search address.
    fun fromResults(address: String, base: String): String? {
        val uri = addressOf(address.trim()) ?: return null
        val path = uri.path.replace(Regex("/page/\\d+"), "/page/{page}")
        val pairs = uri.query.split('&').filter { it.contains('=') }.map { it.substringBefore('=') to formDecoded(it.substringAfter('=')) }
        val word = pairs.filter { (k, v) -> v.isNotBlank() && v.toIntOrNull() == null && k.lowercase() !in setOf("type", "sort", "order", "orderby", "lang") }
            .maxByOrNull { (k, v) -> (if (k.lowercase() in names) 100 else 0) + v.length }
        val query = pairs.joinToString("&") { (k, v) ->
            when {
                word != null && k == word.first -> "$k={query}"
                k.lowercase() in setOf("page", "p", "pg") && v.toIntOrNull() != null -> "$k={page}"
                else -> "$k=$v"
            }
        }
        if (word == null) {
            val last = path.trimEnd('/').substringAfterLast('/')
            if (last.isBlank() || last.toIntOrNull() != null || last == "{page}") return null
            return tidy("${uri.scheme}://${uri.authority}${path.trimEnd('/').substringBeforeLast('/')}/{query}" + if (query.isNotBlank()) "?$query" else "", base)
        }
        return tidy("${uri.scheme}://${uri.authority}$path?$query", base)
    }

    private fun tidy(address: String, base: String): String {
        val root = base.trimEnd('/')
        val plain = root.replace("://www.", "://")
        return when {
            address.startsWith(root) -> "{base}" + address.removePrefix(root)
            address.replace("://www.", "://").startsWith(plain) -> "{base}" + address.replace("://www.", "://").removePrefix(plain)
            else -> address
        }
    }
}
