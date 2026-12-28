package com.notakari.tsukuri.core.auto

import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import com.notakari.tsukuri.core.blocks.Block
import com.notakari.tsukuri.core.blocks.Feed
import com.notakari.tsukuri.core.blocks.Filters
import com.notakari.tsukuri.core.blocks.SearchFinder
import com.notakari.tsukuri.system.formEncoded

// A way to search that was tried and gave titles with the searched word.
class SearchWay(val url: String, val post: String, val list: TitleList, val page: SitePage, val next: String, val browser: Boolean, val word: String, val json: Boolean = false, val before: List<Block> = emptyList()) {
    // True when the site gives its whole list and the names are looked through here.
    val local: Boolean get() = "{query}" !in url + post
}

// The rows of the home of a source, and the address all of them share.
class FeedWay(val feeds: List<Feed>, val url: String, val list: TitleList, val next: String, val browser: Boolean, val json: Boolean = false, val post: String = "") {
    val more: Boolean get() = "{page}" in url + post || "{skip" in url + post || next.isNotEmpty()
}

// Finds how a site is searched and browsed, and how its next pages are written.
class SearchWays(private val web: SiteWeb, private val base: String) {
    private val guesses = listOf(
        "{base}/?s={query}", "{base}/search?q={query}", "{base}/search?query={query}", "{base}/search?keyword={query}", "{base}/titles?q={query}", "{base}/search/{query}",
        "{base}/browse?search={query}", "{base}/search?title={query}", "{base}/search?s={query}", "{base}/search?name={query}", "{base}/series?q={query}", "{base}/anime?search={query}", "{base}/search/?q={query}",
    )

    // A word that is in the name of a known title and in few others.
    fun word(titles: List<Title>, not: String = ""): String {
        val common = setOf("with", "that", "this", "from", "your", "have", "after", "manga", "novel", "comic", "webtoon", "season", "chapter", "world", "official")
        val counted = titles.flatMap { Words.words(it.name).distinct() }.groupingBy { it }.eachCount()
        return titles.take(12).flatMap { Words.words(it.name) }.filter { w -> w.length >= 4 && w.all { it.isLetter() && it.code < 128 } && w !in common && w != not }
            .minWithOrNull(compareBy({ counted[it] ?: 0 }, { -minOf(it.length, 9) })) ?: titles.firstOrNull()?.name.orEmpty().take(20)
    }

    // The whole name of a popular title. A site has to find that one, and its address tells which answer is right.
    fun phrase(titles: List<Title>): String {
        val names = titles.take(20).map { it.name.trim() }.filter { it.length >= 5 }
        return names.firstOrNull { n -> n.length <= 40 && ' ' in n && n.all { it == ' ' || it.isLetterOrDigit() && it.code < 128 } }
            ?: names.map { it.split(Regex("[:,!?(\\[–—~|]| - ")).first().trim() }.firstOrNull { it.length >= 5 } ?: names.firstOrNull().orEmpty()
    }

    private val box = SearchBox(web)
    private var typing = web.hasBrowser

    suspend fun search(home: Document, titles: List<Title>, word: String, shape: String, most: Int = 12): SearchWay? {
        // Sites in several languages keep each one in a folder of its own.
        val folder = Regex("^/([a-z]{2}(-[a-z]{2})?)(?=/|$)", RegexOption.IGNORE_CASE).find(Links.path(home.location().orEmpty()))?.value
        val plans = listOf<suspend () -> List<Pair<String, String>>>(
            { own(home) + listOfNotNull(described(home)?.let { it to "" }) },
            { box.page(home)?.let { own(it.doc) + quiet(it.doc) }.orEmpty() },
            // These mostly give only the first few, so the full search comes before them.
            { quiet(home) },
            { if (typing) box.typed(home.location().orEmpty(), word).also { typing = it.isNotEmpty() }.map { (url, body) -> open(url, word) to open(body, word) } else emptyList() },
            { (if (folder != null) guesses.filter { "{base}/search" in it }.take(4).map { it.replace("{base}", "{base}$folder") } else emptyList<String>()).plus(guesses).map { it to "" } },
        )
        val done = HashSet<Pair<String, String>>()
        // Each try takes seconds in the browser, so only the likely ones are made there.
        var left = if (web.needsBrowser) 5 else most
        for (plan in plans) {
            val guessing = plan === plans.last()
            for (one in plan()) {
                if (!done.add(one)) continue
                if (guessing && left-- <= 0) return null
                // The site's own ways may need the browser. A guess is only tried the cheap way.
                val ways = if ("{query}" !in one.first + one.second) listOf(false) else if (!guessing && web.hasBrowser && !web.needsBrowser) listOf(false, true) else listOf(web.needsBrowser)
                for (render in ways) attempt(one.first, one.second, titles, word, shape, render)?.let { return it }
            }
        }
        return null
    }

    private fun own(page: Document): List<Pair<String, String>> = listOfNotNull(SearchFinder.find(page, base)?.let { it to "" }, form(page))

    // Boxes that ask the site while a person types, with the address in an attribute.
    private fun quiet(page: Document): List<Pair<String, String>> = page.select("input[name]:not([type=hidden])").flatMap { input ->
        listOfNotNull(input, input.closest("form")).flatMap { e -> listOf("hx-post", "hx-get", "data-hx-post", "data-hx-get").filter { e.hasAttr(it) }.map { it to e.absUrl(it) } }
            .filter { (_, url) -> url.startsWith("http") && Links.sameSite(url, base) }
            .map { (how, url) -> if (how.endsWith("post")) short(url) to "${input.attr("name")}={query}" else short(url + (if ('?' in url) "&" else "?") + "${input.attr("name")}={query}") to "" }
    }.distinct().take(3)

    // An address the site went to for a word, with the place of the word open.
    private fun open(url: String, word: String): String = short(listOf(encode(word), word.replace(" ", "+"), word).fold(url) { all, w -> all.replace(w, "{query}", true) })

    // Tries one search address, and keeps it when what comes back really answers the word.
    suspend fun attempt(url: String, body: String, titles: List<Title>, word: String, shape: String, render: Boolean): SearchWay? {
        val page = web.tryPage(fill(url, word, 1), render, body.takeIf { it.isNotEmpty() }?.let { fill(it, word, 1) }) ?: return null
        if (page.json) return data(url, body, titles, word, page)
        if ("{query}" !in url + body) return null
        // Names can differ between two pages, so the address of a title with the word counts too.
        val right = titles.filter { it.name.contains(word, true) }.mapTo(HashSet()) { it.url }
        val fits = { t: Title -> t.name.contains(word, true) || t.url in right }
        val hits = { list: TitleList -> list.titles.count(fits) }
        // One hit alone opens the title itself on many sites, so a word more titles have is needed to see the list.
        if (titles.any { it.url == Links.clean(page.url) }) {
            val more = frequent(titles)?.takeIf { it != word } ?: return null
            return attempt(url, body, titles, more, shape, render)
        }
        val lists = (TitleLists.find(page, shape) + known.mapNotNull { it.on(page) }).filter { hits(it) > 0 }.ifEmpty { listOfNotNull(SearchHits.further(page, titles, word)) }.filter { hits(it) > 0 }
        val list = (lists + lists.mapNotNull { it.around(page, word) }).maxByOrNull { hits(it).toDouble() / it.titles.size + it.score / 20 } ?: return null
        val good = hits(list)
        // The list the site shows anyway is no answer. Others are, also when only the first one has the word, since many sites search other names too.
        val shown = titles.mapTo(HashSet()) { it.url }
        val same = list.titles.size > 3 && list.titles.all { it.url in shown }
        if (same || good < list.titles.size * 0.25 && !fits(list.titles.first())) return null
        val paged = paging(page, fill(url, word, 1))?.let { (to, _) -> to.replace(encode(word), "{query}", true).replace(word.replace(" ", "+"), "{query}", true) }
        val more = if (paged == null && !url.contains("{page}") && body.isEmpty()) wide(url, titles, render) else null
        val address = when {
            more != null -> more
            url.contains("{page}") -> url
            paged != null && paged.contains("{query}") -> short(paged)
            body.isEmpty() -> guess(fill(url, word, 1), url, list.titles.map { it.url }, shape, render) ?: url
            else -> url
        }
        return keyed(SearchWay(address, body, list, page, next(page), render && web.hasBrowser, word))
    }

    // A search that answers with data. A second title has to come out right too. One without the word in it has to be the whole list.
    private suspend fun data(url: String, body: String, titles: List<Title>, word: String, page: SitePage): SearchWay? {
        val list = SearchHits.data(page, titles, word) ?: return null
        val whole = "{query}" !in url + body
        val (id, fixes) = list.fields.first().let { it.css to it.fixes }
        val names = list.titles.mapTo(HashSet()) { it.name.lowercase() }
        if (whole) return if (names.size >= 20 && titles.count { it.name.lowercase() in names } > titles.size * 0.7) SearchWay(url, body, list, page, "", false, word, json = true) else null
        // An address that does not listen to the word gives everything it has.
        val good = list.titles.count { it.name.contains(word, true) }
        if (good == 0 || good < list.titles.size * 0.25 && !list.titles.first().name.contains(word, true)) return null
        val other = titles.firstOrNull { !it.name.contains(word, true) && it.name.length > 4 }
        if (other != null) {
            val text = phrase(listOf(other))
            val again = web.tryPage(fill(url, text, 1), false, body.takeIf { it.isNotEmpty() }?.let { fill(it, text, 1) })?.takeIf { it.json }?.let { SearchHits.data(it, listOf(other), text) }
            if (again != null && again.fields.first().let { it.css != id || it.fixes != fixes }) return null
        }
        return keyed(SearchWay(url, body, list, page, "", false, word, json = true))
    }

    // True when the search without a word lists titles with covers, and the list of the site has none.
    suspend fun better(way: SearchWay, rows: TitleList): Boolean {
        val covers = { list: TitleList -> list.fields.any { it.name == "image" } && list.titles.any { it.image != null } }
        if (way.json || way.post.isNotEmpty() || way.before.isNotEmpty() || covers(rows) || !covers(way.list)) return false
        return (web.tryPage(fill(way.url, "", 1), way.browser)?.let { way.list.on(it) }?.titles?.size ?: 0) >= 8
    }

    // The same search with a fresh key each time, when it has one.
    private suspend fun keyed(way: SearchWay): SearchWay {
        if (!Regex("(?i)(nonce|token|csrf|security)[\\w-]*=").containsMatchIn(way.url + "&" + way.post)) return way
        val front = web.tryPage("$base/", render = false) ?: return way
        val key = SearchKeys.find(front, "{base}/", way.url, way.post) ?: return way
        return SearchWay(key.url, key.body, way.list, way.page, way.next, way.browser, way.word, way.json, key.before)
    }

    fun frequent(titles: List<Title>): String? = titles.flatMap { Words.words(it.name).distinct() }.filter { w -> w.length > 2 && w.all { it.code < 128 } }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key

    // A word many titles have fills more than one page, which shows how the next pages of a search are written.
    private suspend fun wide(url: String, titles: List<Title>, render: Boolean): String? {
        val word = frequent(titles) ?: return null
        val page = web.tryPage(fill(url, word, 1), render) ?: return null
        val to = paging(page, fill(url, word, 1))?.first ?: return null
        return short(to.replace(Regex("(?<=[=/])" + Regex.escape(encode(word)) + "(?=[&/?]|$)", RegexOption.IGNORE_CASE), "{query}")).takeIf { "{query}" in it }
    }

    // Lists other pages of the site have, which often look the same on the search page.
    var known: List<TitleList> = emptyList()

    // The word the site uses for the page in its addresses, once a list with more pages was seen.
    var pageName: String = ""

    fun nameOfPage(url: String): String = Regex("[?&]([\\w-]+)=\\{page\\}").find(url)?.groupValues?.get(1).orEmpty()

    // Adds the page to an address whose list fit on one page, when the site listens to it there too. own is the address that was loaded.
    suspend fun guess(own: String, pattern: String, shown: List<String>, shape: String, render: Boolean = web.needsBrowser): String? {
        if (pageName.isEmpty() || "{page}" in pattern || "$pageName=" in pattern) return null
        val add = { url: String, page: String -> url + (if ('?' in url) "&" else "?") + "$pageName=$page" }
        val second = web.tryPage(add(own, "2"), render)?.let { page -> TitleLists.find(page, shape).firstOrNull()?.titles.orEmpty().map { it.url } }.orEmpty()
        return add(pattern, "{page}").takeIf { second.none { it in shown } }
    }

    // The next page address with {page} in it, from a link to page 2, and the link itself.
    fun paging(page: SitePage, own: String): Pair<String, Element>? {
        val mark = Regex("(?i)([?&](?:page|p|pg|paged|pagenum|page_num)=)2(?=&|$)|(/page[/-]?)2(?=/|$|\\?)")
        val ends = Links.clean(own).substringBefore('?')
        // Buttons that load more say it in an attribute, often with how many to skip.
        page.doc.select("[hx-get]").firstNotNullOfOrNull { e ->
            val url = e.absUrl("hx-get").replace('+', ' ').replace(" ", "%20")
            if (url.substringBefore('?').trimEnd('/') != ends) return@firstNotNullOfOrNull null
            Regex("(?<=[?&])(offset|skip)=([1-9]\\d*)").find(url)?.let { m -> url.replaceRange(m.range, "${m.groupValues[1]}={skip.${m.groupValues[2]}}") to e }
        }?.let { return it }
        return page.doc.select("a[href]").firstNotNullOfOrNull { a ->
            val href = a.absUrl("href").substringBefore('#')
            if (!Links.sameSite(href, page.url)) return@firstNotNullOfOrNull null
            // Page 2 under a word of the language of the site, such as /seite-2.
            Regex("^/[\\p{L}]+[-_]2(?=(\\.html?)?/?$)").find(href.removePrefix(ends.replace(Regex("\\.html?$"), "")).takeIf { it != href }.orEmpty())?.takeIf { a.text().trim() == "2" && !Words.pathLooksChapter(it.value) && !Words.season.containsMatchIn(it.value) }?.let { m ->
                return@firstNotNullOfOrNull href.replaceFirst(m.value, m.value.dropLast(1) + "{page}") to a
            }
            val m = mark.find(href)
            when {
                m == null && a.text().trim() == "2" && Regex("[?&][\\w-]+=2$").containsMatchIn(href) && href.substringBefore('?').trimEnd('/') == ends -> href.dropLast(1) + "{page}" to a
                m != null -> href.replaceRange(m.range, m.value.dropLast(1) + "{page}") to a
                Links.clean(href) == "$ends/2" && a.text().trim() in setOf("2", "Next", "›", "»", ">") -> href.replaceRange(ends.length + 1, ends.length + 2, "{page}") to a
                Regex("/2\\.html?$").containsMatchIn(href) && href.startsWith("$ends/") && href.removePrefix("$ends/").none { it == '/' } -> href.replaceRange(ends.length + 1, ends.length + 2, "{page}") to a
                else -> null
            }
        }
    }

    // A selector for the link to the next page, only when it is one the last page would not have.
    fun next(page: SitePage): String {
        page.doc.selectFirst("a[rel=next]")?.let { return "a[rel=next]" }
        val a = page.doc.select("a[href]").firstOrNull { a -> a.text().isNotBlank() && Words.next.matches(a.text()) && Regex("\\d").containsMatchIn(a.attr("href")) } ?: return ""
        val own = a.classNames().firstOrNull { it.contains("next", true) }
        if (own != null) return "a.$own"
        val around = a.parents().take(2).firstOrNull { p -> p.classNames().any { it.contains("next", true) } } ?: return ""
        return "." + around.classNames().first { it.contains("next", true) } + " a"
    }

    // The pages of the menu that list titles, joined to one address with {feed} where they differ.
    suspend fun feeds(home: SitePage, homeList: TitleList?, shape: String, from: SitePage = home): FeedWay? {
        class Found(val feed: Feed, val path: String, val tail: String, val list: TitleList, val next: String, val browser: Boolean)

        val found = ArrayList<Found>()
        val taken = HashSet<String>()
        val urls = { page: SitePage? -> page?.let { TitleLists.find(it, shape).firstOrNull() }?.titles.orEmpty().map { it.url } }
        val fresh = { two: List<String>, one: List<String> -> two.size >= 4 && two.count { it !in one } > two.size * 0.6 }
        suspend fun add(id: String, name: String, url: String, page: SitePage) {
            val list = TitleLists.find(page, shape).firstOrNull { it.titles.size >= 4 } ?: return
            // The address stays as the site writes it, since some want the slash at the end.
            val slash = url.substringBefore('#').substringBefore('?').endsWith("/") && '?' !in url
            // The front page can have pages for its news while the titles on it stay the same.
            val two = paging(page, url)?.first?.takeIf { next -> id != "home" || urls(web.tryPage(next.replace("{page}", "2").replace(Regex("\\{skip\\.(\\d+)\\}"), "$1"), page.browser)).let { t -> t.isEmpty() || fresh(t, list.titles.map { it.url }) } }
            val at = Links.clean(url).let { c -> if (slash && Links.path(c) != "/" && two?.startsWith("$c/") != false) "$c/" else c }
            val path = Links.path(at)
            // What comes after the address of the feed itself, such as ?page={page}.
            val tail = two?.let { full -> if (full.startsWith(at)) full.removePrefix(at) else null } ?: ""
            if (two != null && tail.isEmpty()) return
            found += Found(Feed(id, name, path), path, if (path == "/") tail.removePrefix("/") else tail, list, next(page), page.browser)
        }
        val known = homeList?.titles.orEmpty().map { it.url }.toSet()
        val menu = home.doc.select("a[href]").mapNotNull { a ->
            val url = a.absUrl("href").substringBefore('#').trim()
            val text = a.text().trim()
            if (text.length !in 2..30 || !Links.sameSite(url, base) || Links.clean(url) == Links.clean(home.url) || Links.clean(url) in known) return@mapNotNull null
            if (Words.looksChapter(text) || Filters.genre(url) != null || Regex("(?i)/(genres?|tags?|categor|login|register|blog|news|forum)").containsMatchIn(url)) return@mapNotNull null
            Words.feeds.firstOrNull { it.third.containsMatchIn(text) }?.let { Triple(it.first, it.second, url) }
        }.distinctBy { Links.clean(it.third) }
        val order = Words.feeds.map { it.first }
        for ((id, name, url) in menu.sortedBy { order.indexOf(it.first) }) {
            if (id in taken || found.size >= 4 || taken.size >= 6) continue
            taken += id
            val page = web.tryPage(url) ?: continue
            add(id, name, page.url, page)
        }
        if (homeList != null) add("home", "Home", home.url, home)
        // The page the titles were found on, when nothing else led there.
        if (from !== home && found.none { Links.clean(base + it.path) == Links.clean(from.url) || it.feed.id == "all" }) add("all", "All", from.url, from)
        // The folder all titles lie in often lists every one of them.
        val folder = shape.substringBefore("/*").takeIf { it.isNotEmpty() && '*' !in it && '?' !in it && shape == "$it/*" }
        if (folder != null && found.none { it.tail.isNotEmpty() }) {
            val page = web.tryPage("$base/$folder/")?.takeIf { Links.path(it.url).trim('/') == folder }
            val list = page?.let { TitleLists.find(it, shape).firstOrNull() }
            if (list != null && list.titles.size >= 8) {
                val end = if (page.url.endsWith("/")) "" else "/"
                val tail = paging(page, page.url)?.first?.removePrefix(page.url)?.takeIf { "{page}" in it && !it.startsWith("http") }
                    ?: listOf("?page={page}", "${end}page/{page}/").firstOrNull { t -> fresh(urls(web.tryPage(page.url + t.replace("{page}", "2"), page.browser)), list.titles.map { it.url }) }
                if (tail != null) found += Found(Feed("all", "All", Links.path(page.url)), Links.path(page.url), tail, list, "", page.browser)
            }
        }
        // Only feeds whose next pages are written the same way fit into one address. Those with pages come first.
        val best = found.groupBy { it.tail to it.browser }.maxByOrNull { (key, all) -> all.size + (if (key.first.isNotEmpty()) 2.5 else 0.0) }?.value ?: return null
        val main = best.maxBy { it.list.score }
        val fits = listOf(main) + best.filter { f -> f !== main && f.list.css == main.list.css && f.list.fields.map { it.css } == main.list.fields.map { it.css } }
        pageName = nameOfPage(main.tail)
        return FeedWay(fits.map { it.feed }, "{base}{feed}" + main.tail, main.list, main.next, main.browser)
    }

    private fun form(home: Document): Pair<String, String>? {
        val form = home.select("form").firstOrNull { f -> f.attr("method").equals("post", true) && f.select("input[type=search], input[type=text]").isNotEmpty() && f.select("input[type=password]").isEmpty() && f.text().length < 200 } ?: return null
        val input = form.selectFirst("input[type=search], input[type=text]") ?: return null
        if (input.attr("name").isBlank()) return null
        val extra = form.select("input[type=hidden][name]").joinToString("") { "&${it.attr("name")}=${encode(it.attr("value"))}" }
        return short(form.absUrl("action").ifBlank { home.location().orEmpty() }) to "${input.attr("name")}={query}$extra"
    }

    private suspend fun described(home: Document): String? {
        val link = home.selectFirst("link[rel=search][href]")?.absUrl("href")?.takeIf { it.startsWith("http") && Links.sameSite(it, base) } ?: return null
        val text = web.tryPage(link, render = false)?.text ?: return null
        return Regex("template=\"([^\"]*\\{searchTerms\\}[^\"]*)\"").find(text)?.groupValues?.get(1)?.replace("&amp;", "&")?.replace("{searchTerms}", "{query}")?.replace(Regex("[&?]\\w+=\\{[^}]*\\?\\}"), "")?.let(::short)
    }

    private fun encode(text: String): String = formEncoded(text).replace("+", "%20")

    // JSON takes the word as it is, an address and a form take it encoded.
    fun fill(url: String, word: String, page: Int): String = if (url.startsWith("{") && !url.startsWith("{base}")) url.replace("{query}", word.replace("\"", "")) else url.replace("{base}", base).replace("{query}", encode(word)).replace("{page}", "$page").replace(Regex("\\{skip\\.(\\d+)\\}")) { "${(page - 1) * it.groupValues[1].toInt()}" }

    fun short(url: String): String = if (url.startsWith(base)) "{base}" + url.removePrefix(base) else url
}
