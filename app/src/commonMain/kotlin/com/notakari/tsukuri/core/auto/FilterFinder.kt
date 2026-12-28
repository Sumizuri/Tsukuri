package com.notakari.tsukuri.core.auto

import com.fleeksoft.ksoup.nodes.Element
import com.notakari.tsukuri.core.blocks.Block
import com.notakari.tsukuri.core.blocks.BlockCode
import com.notakari.tsukuri.core.blocks.BlockSource
import com.notakari.tsukuri.core.blocks.Feed
import com.notakari.tsukuri.core.blocks.Fetch
import com.notakari.tsukuri.core.blocks.FieldRead
import com.notakari.tsukuri.core.blocks.Filters
import com.notakari.tsukuri.core.blocks.Fix
import com.notakari.tsukuri.core.blocks.Given
import com.notakari.tsukuri.core.blocks.Keep
import com.notakari.tsukuri.core.blocks.MakeList
import com.notakari.tsukuri.core.blocks.PagePick
import com.notakari.tsukuri.core.blocks.Pick
import com.notakari.tsukuri.system.formEncoded

// Finds how a site filters its titles by genre and puts them in another order, and tries each way before it is taken.
class FilterFinder(private val web: SiteWeb, private val ways: SearchWays, private val base: String, private val shape: String) {
    // One way to filter that a page shows: the address with the pick left open, what can be picked, and the blocks that read the picks.
    private class Offer(val url: String, val picks: List<Pick>, val read: List<Block>)

    // A way that was tried: the block that loads a pick, the list it gives, and the picks.
    private class Tried(val load: Fetch, val list: TitleList, val offer: Offer, val sample: Pick)

    var genres = 0
        private set
    var orders = 0
        private set
    var joined = false
        private set

    // The source with its genres and orders, as far as they were found. shown are the addresses the first row lists.
    suspend fun add(source: BlockSource, pages: List<SitePage>, shown: List<String>, word: String = ""): BlockSource {
        ways.pageName = BlockCode.deep(source.search).filterIsInstance<Fetch>().firstNotNullOfOrNull { f -> f.addresses().map(ways::nameOfPage).firstOrNull { it.isNotEmpty() } }.orEmpty()
        val more = pages.firstOrNull()?.let { SearchBox(web).page(it.doc) }
        val genre = genre(pages, listOfNotNull(more), shown)
        val order = order(pages + listOfNotNull(more), source.feeds, shown)
        var made = source.copy(search = Filters.tidy(source.search))
        val both = if (genre != null && order != null) both(genre, order) else null
        if (word.isNotEmpty() && genre != null) made = made.copy(search = searched(made.search, genre, word))
        if (order != null) {
            orders = order.offer.picks.size
            made = made.copy(sorts = listOf(Given(picks = order.offer.picks)), search = Filters.into(made.search, "sort", order.load, order.list.blocks()))
        }
        if (genre != null) {
            genres = genre.offer.picks.size
            made = made.copy(genres = genre.offer.read, search = Filters.into(made.search, "genre", both ?: genre.load, genre.list.blocks()))
        }
        return made
    }

    private suspend fun genre(pages: List<SitePage>, more: List<SitePage>, shown: List<String>): Tried? {
        val offers = (pages + more).flatMap(::genreOffers).sortedByDescending(::worth).toMutableList()
        // A page of its own that lists every genre is better than the few in the menu.
        if ((offers.firstOrNull()?.picks?.size ?: 0) < 12) {
            val all = pages.flatMap { Links.of(it.doc) }.firstOrNull { Regex("(?i)/(genres?|tags?|categor(y|ies|ias)|g[eé]neros?|genre-list|tag-list)/?$").containsMatchIn(it.path) }
            all?.let { web.tryPage(it.href) }?.let { page -> offers += genreOffers(page) }
        }
        if (offers.isEmpty()) return null
        val tags = pages.drop(1).flatMap { genreOffers(it) }.flatMap { it.picks }.map { it.label.lowercase() }.toSet()
        for (offer in offers.sortedByDescending(::worth).distinctBy { it.url }.take(3)) {
            if (offer.picks.size < 3) continue
            val pick = offer.picks.firstOrNull { it.label.lowercase() in tags } ?: offer.picks[offer.picks.size / 3]
            // Where nearly every title has the same genre, only a rarer one changes the list.
            for (one in listOf(pick, offer.picks.last(), offer.picks[offer.picks.size / 2]).distinct()) attempt(offer, one, "{genre}", shown)?.let { return it }
        }
        return null
    }

    // Tags are often just other names of one title, so a few of them count less than real genres.
    private fun worth(offer: Offer): Double = offer.picks.size * (if (Regex("(?i)[/?&_-]tags?\\b").containsMatchIn(offer.url)) 0.4 else 1.0)

    private suspend fun order(pages: List<SitePage>, feeds: List<Feed>, shown: List<String>): Tried? {
        for (offer in pages.flatMap(::orderOffers).sortedByDescending { it.picks.size }.distinctBy { it.url }.take(2)) {
            // Rows that already are these orders need no second way to pick them.
            if (offer.picks.all { p -> feeds.any { it.path.contains("=" + p.id) } }) continue
            for (pick in offer.picks.reversed().take(2)) attempt(offer, pick, "{sort}", shown)?.let { return it }
        }
        return null
    }

    // Loads one pick. It counts when titles come out that are not just the ones the site shows anyway.
    private suspend fun attempt(offer: Offer, pick: Pick, name: String, shown: List<String>): Tried? {
        val url = offer.url.replace(name, safe(pick.id))
        val page = web.tryPage(url) ?: return null
        val list = TitleLists.find(page, shape).firstOrNull { it.titles.isNotEmpty() } ?: return null
        val got = list.titles.map { it.url }
        if (got == shown.take(got.size) && got.size > 1) return null
        val two = ways.paging(page, url)?.first?.let { if ("[]" in url) it.replace("%5B%5D", "[]", true) else it }
        val paged = two?.replace(url, offer.url)?.takeIf { name in it } ?: two?.let { t -> open(t, offer.url, pick.id, name) }
            ?: ways.guess(url, offer.url, got, shape)
        return Tried(Fetch(url = ways.short(paged ?: offer.url), next = ways.next(page), browser = page.browser, wait = if (page.browser) list.css else ""), list, offer, pick)
    }

    // Leaves the place of the pick open again in an address the site wrote.
    private fun open(url: String, pattern: String, value: String, name: String): String? {
        val before = pattern.substringBefore(name).takeLastWhile { it != '&' && it != '?' && it != '/' }
        val front = if (before.isEmpty()) "/" else before
        return listOf(safe(value), value).firstNotNullOfOrNull { v -> url.replace(front + v, front + name).takeIf { name in it } }
    }

    // One address for a genre and an order together, when the site takes both in the same place.
    private suspend fun both(genre: Tried, order: Tried): Fetch? {
        val path = { url: String -> url.substringBefore('?') }
        if (path(genre.offer.url) != path(order.offer.url)) return null
        val more = order.offer.url.substringAfter('?').split('&').first { "{sort}" in it }
        val page = web.tryPage(genre.offer.url.replace("{genre}", safe(genre.sample.id)) + "&" + more.replace("{sort}", safe(order.sample.id))) ?: return null
        val got = TitleLists.find(page, shape).firstOrNull()?.titles.orEmpty().map { it.url }
        if (got.isEmpty() || got == genre.list.titles.map { it.url } && got.size > 2) return null
        return genre.load.copy(url = genre.load.url + "&" + more)
    }

    // The search takes the genre as well when both are the same page of the site and the genre makes a difference there.
    private suspend fun searched(chain: List<Block>, genre: Tried, word: String): List<Block> {
        val way = BlockCode.deep(chain).filterIsInstance<Fetch>().firstOrNull { "{query}" in it.url && !it.post && it.read == "html" } ?: return chain
        val piece = genre.offer.url.substringAfter('?', "").split('&').firstOrNull { "{genre}" in it } ?: return chain
        val at = { url: String -> url.substringBefore('?').replace("{base}", base).trimEnd('/') }
        if (at(way.url) != at(genre.offer.url) || piece in way.url || '?' !in way.url) return chain
        // A word many titles of the genre have, so something is left with the genre and something falls away.
        val common = ways.frequent(genre.list.titles) ?: word
        val load: suspend (String) -> List<String> = { more -> web.tryPage(ways.fill(way.url, common, 1) + more, way.browser)?.let { TitleLists.find(it, shape).firstOrNull() }?.titles.orEmpty().map { it.url } }
        val plain = load("")
        val picks = (listOf(genre.sample) + genre.offer.picks.take(12)).distinct().take(3)
        if (picks.none { pick -> load("&" + piece.replace("{genre}", safe(pick.id))).let { it.isNotEmpty() && it != plain } }) return chain
        joined = true
        fun add(blocks: List<Block>): List<Block> = blocks.map { b -> when {
            b is Fetch && b.id == way.id -> b.copy(url = b.url + "&" + piece)
            b is com.notakari.tsukuri.core.blocks.Choose -> b.copy(then = add(b.then), other = add(b.other))
            else -> b
        } }
        return add(chain)
    }

    private fun safe(value: String): String = if (Regex("%[0-9a-fA-F]{2}").containsMatchIn(value)) value else formEncoded(value).replace("+", "%20")

    private fun genreOffers(page: SitePage): List<Offer> {
        val titles = (if (shape.startsWith("*")) null else Links.family(Links.of(page.doc), shape))?.urls.orEmpty()
        val links = Links.of(page.doc).filter { it.url !in titles }.mapNotNull { l -> Filters.genre(l.href)?.let { l to it } }.filter { (l, _) -> l.element.text().trim().length in 2..40 }
        val fromLinks = links.groupBy { it.second.url }.map { (url, all) ->
            // A name that has a part of its own next to how many titles there are.
            val part = all.mapNotNull { (l, _) -> named(l.element) }.takeIf { it.size > all.size / 2 }?.let { PagePick.relative(it.first().parent()!!, it.first()) }.orEmpty()
            val text = { l: Link -> (if (part.isEmpty()) null else named(l.element))?.text()?.trim() ?: bare(l.element.text()) }
            val picks = all.map { (l, way) -> Pick(way.value, text(l)) }.distinctBy { it.id }
            val counted = part.isEmpty() && all.count { (l, _) -> bare(l.element.text()) != l.element.text().trim() } > all.size / 2
            val piece = url.substringBefore("{genre}").let { it.substring(maxOf(it.trimEnd('/').lastIndexOf('/'), it.lastIndexOf('?'), it.lastIndexOf('&')).coerceAtLeast(0)).trimStart('?', '&') }
            val css = "a[href*=\"$piece\"]"
            val label = FieldRead("label", part, fixes = if (counted) listOf(Fix("regex", "^(.*?)\\s*[\\[(]?[\\d.,]+[kK]?[\\])]?$")) else emptyList())
            Offer(url, picks, listOf(here(page), MakeList(css = css, fields = listOf(FieldRead("id", "", "link", fixes = listOf(all.first().second.fix)), label)), Keep(field = "id", test = "unique")))
        }
        return fromLinks.filter { it.picks.size >= 3 } + forms(page, Filters::isGenreName, "{genre}")
    }

    private fun named(link: Element): Element? = link.children().firstOrNull { it.text().isNotBlank() }?.takeIf { e -> e.text().length > 1 && e.text().none(Char::isDigit) && Regex("^[\\s(\\[]*\\d").containsMatchIn(link.text().trim().removePrefix(e.text().trim())) }

    private fun bare(text: String): String = text.trim().replace(Regex("\\s*[\\[(]?[\\d.,]+[kK]?[\\])]?$"), "").ifBlank { text.trim() }

    private fun orderOffers(page: SitePage): List<Offer> {
        val links = Links.of(page.doc).mapNotNull { l -> Filters.order(l.href)?.let { l to it } }.filter { (l, _) -> l.element.text().trim().length in 2..30 && !Words.next.matches(l.element.text()) && l.element.text().none(Char::isDigit) }
        val fromLinks = links.groupBy { it.second.url }.map { (url, all) -> Offer(url, all.map { (l, way) -> Pick(way.value, l.element.text().trim()) }.distinctBy { it.id }, emptyList()) }
        return (fromLinks + forms(page, Filters::isOrderName, "{sort}")).filter { it.picks.size >= 2 }
    }

    private fun here(page: SitePage): Fetch = Fetch(url = ways.short(page.asked), browser = page.browser)

    // Menus and tick boxes of a search form. The form tells the address and the name to send.
    private fun forms(page: SitePage, named: (String) -> Boolean, hole: String): List<Offer> {
        val address = { e: Element, name: String ->
            val form = e.closest("form")?.takeUnless { it.attr("method").equals("post", true) }
            val to = form?.absUrl("action")?.ifBlank { null } ?: page.url.substringBefore('?')
            to.substringBefore('?').substringBefore('#') + "?$name=$hole"
        }
        val posted = { e: Element -> e.closest("form")?.attr("method").equals("post", true) }
        val menus = page.doc.select("select[name]").filter { named(it.attr("name")) && !posted(it) }.map { menu ->
            val css = "select[name=\"${menu.attr("name")}\"] option"
            val picks = menu.select("option").filter { it.attr("value").isNotBlank() && it.attr("value") !in setOf("0", "-1", "all", "any") }.map { Pick(it.attr("value"), bare(it.text())) }
            Offer(address(menu, menu.attr("name")), picks, listOf(here(page), MakeList(css = css, fields = listOf(FieldRead("id", "", "attr", "value"), FieldRead("label"))), Keep(field = "id")))
        }
        val boxes = page.doc.select("input[type=checkbox][name], input[type=radio][name]").filter { named(it.attr("name")) && !posted(it) && it.attr("value").isNotBlank() }.groupBy { it.attr("name") }.mapNotNull { (name, all) ->
            // The part around one box that has its label and no other box.
            val around = { e: Element -> generateSequence(e.parent()) { it.parent() }.take(3).firstOrNull { p -> p.text().isNotBlank() && p.select("input").size == 1 } }
            val parts = all.mapNotNull { e -> around(e)?.let { e to it } }
            if (parts.size < all.size * 0.8) return@mapNotNull null
            val css = "${PagePick.simple(parts.first().second)}:has(input[name=\"$name\"])"
            val inside = parts.first().second.select("label").firstOrNull { it.text().isNotBlank() }?.let { "label" }.orEmpty()
            Offer(address(all.first(), name), parts.map { (e, p) -> Pick(e.attr("value"), bare(p.text())) }, listOf(here(page), MakeList(css = css, fields = listOf(FieldRead("id", "input", "attr", "value"), FieldRead("label", inside))), Keep(field = "id")))
        }
        return (menus + boxes).filter { it.picks.size >= 2 }
    }
}
