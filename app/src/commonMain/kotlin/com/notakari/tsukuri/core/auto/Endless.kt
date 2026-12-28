package com.notakari.tsukuri.core.auto

import com.notakari.tsukuri.core.blocks.Feed

// Finds the next pages of a list that has no link to them, such as one that loads more while a person scrolls.
class Endless(private val web: SiteWeb, private val ways: SearchWays, private val base: String, private val shape: String) {
    private fun titles(page: SitePage?): List<String> = page?.let { TitleLists.find(it, shape).firstOrNull() }?.titles.orEmpty().map { it.url }

    // Mostly titles that were not there before.
    private fun fresh(got: List<String>, shown: List<String>) = got.size >= 4 && got.count { it !in shown } > got.size * 0.6

    suspend fun find(from: SitePage, list: TitleList, feeds: FeedWay?, search: SearchWay?): FeedWay? {
        val at = feeds?.feeds?.first()?.path?.let { base + it } ?: Links.clean(from.url)
        return written(at, from, list, feeds) ?: tested(buttons(from), list) ?: searched(search, list) ?: scrolled(at, list)
    }

    // Addresses in the page that a button or a part at the end of the list loads.
    private fun buttons(page: SitePage): List<Call> = page.doc.select("[hx-get], [data-url], [data-href], [data-next], [data-next-url]").flatMap { e -> listOf("hx-get", "data-url", "data-href", "data-next", "data-next-url").map(e::absUrl) }
        .filter { it.startsWith("http") && Links.sameSite(it, base) && !Words.pathLooksChapter(Links.path(it)) }.distinct().map { Call(it, null) }

    // The usual ways to write page 2, tried on the address of the list.
    private suspend fun written(at: String, from: SitePage, list: TitleList, feeds: FeedWay?): FeedWay? {
        if ('?' in at) return null
        val shown = list.titles.map { it.url }
        val slash = at.endsWith("/")
        val names = listOf(ways.pageName, "page").filter { it.isNotEmpty() }.distinct().map { "?$it={page}" } + if (slash) "page/{page}/" else "/page/{page}"
        for (tail in names) {
            val two = titles(web.tryPage(at + tail.replace("{page}", "2"), from.browser))
            if (!fresh(two, shown)) continue
            // A page that shuffles its titles would look the same as one with more pages, so the same page has to come again.
            val three = titles(web.tryPage(at + tail.replace("{page}", "3"), from.browser))
            if (!fresh(three, two) && three.isNotEmpty()) continue
            val rows = feeds?.feeds ?: listOf(Feed("all", "All", Links.path(at)))
            return FeedWay(rows, "{base}{feed}" + if (tail.startsWith("/") && rows.first().path == "/") tail.removePrefix("/") else tail, feeds?.list ?: list, "", from.browser)
        }
        return null
    }

    // A search without a word often lists everything there is.
    private suspend fun searched(way: SearchWay?, list: TitleList): FeedWay? {
        if (way == null || way.json || way.post.isNotEmpty() || way.before.isNotEmpty() || way.local) return null
        if ("{page}" !in way.url && "{skip" !in way.url) return web.tryPage(ways.fill(way.url, "", 1), way.browser)?.let { page -> way.list.on(page)?.takeIf { it.titles.size >= 8 }?.let { tested(buttons(page), it) } }
        val load = { n: Int -> ways.fill(way.url, "", n) }
        val one = web.tryPage(load(1), way.browser)?.let { way.list.on(it) }?.titles.orEmpty()
        val two = web.tryPage(load(2), way.browser)?.let { way.list.on(it) }?.titles.orEmpty().map { it.url }
        if (one.size < 8 || !fresh(two, one.map { it.url })) return null
        if (list.titles.any { it.image != null } && one.none { it.image != null }) return null
        return FeedWay(listOf(Feed("all", "All", "/")), way.url.replace("{query}", ""), way.list, "", way.browser)
    }

    // The call the site makes once a person scrolls down.
    private suspend fun scrolled(at: String, list: TitleList): FeedWay? {
        if (!web.hasBrowser) return null
        val opening = Calls(web).of(at) ?: return null
        return tested(opening.calls, list)
    }

    // Tries the calls a page makes for more titles. Page 1 has to have the titles of the page itself and page 2 other ones.
    private suspend fun tested(calls: List<Call>, list: TitleList): FeedWay? {
        val shown = list.titles.map { it.url }
        for (call in calls.sortedByDescending { if (Regex("(?i)load|more|latest|list|page|series|manga|title").containsMatchIn(it.url + it.body)) 1 else 0 }.take(8)) {
            val open = opened(call) ?: continue
            for (zero in listOf(false, true)) {
                val way = if (zero) Call(open.url.replace("{page}", "{skip.1}"), open.body?.replace("{page}", "{skip.1}")) else open
                val one = load(way, 1, list) ?: break
                val had = one.titles.map { it.url }
                if (had.isEmpty() || had.count { it in shown } < minOf(3, had.size)) continue
                val two = load(way, 2, list)?.titles?.map { it.url } ?: continue
                if (!fresh(two, had)) continue
                val json = one.json
                return FeedWay(listOf(Feed("all", "All", "/")), ways.short(way.url), one.list, "", false, json, way.body.orEmpty())
            }
        }
        return null
    }

    private class Loaded(val list: TitleList, val json: Boolean) {
        val titles get() = list.titles
    }

    private suspend fun load(call: Call, page: Int, list: TitleList): Loaded? {
        val fill = { text: String -> text.replace("{page}", "$page").replace(Regex("\\{skip\\.(\\d+)\\}")) { "${(page - 1) * it.groupValues[1].toInt()}" } }
        val answer = web.tryPage(fill(call.url), false, call.body?.let(fill)) ?: return null
        if (answer.json) return SearchHits.data(answer, list.titles, "")?.let { Loaded(it, true) }
        return TitleLists.find(answer, shape).firstOrNull()?.let { Loaded(it, false) }
    }

    // The same call with the number of the page left open.
    private fun opened(call: Call): Call? {
        Addresses.paged(call.url)?.let { return Call(it.replace("{n}", "{page}"), call.body) }
        call.body?.let(Addresses::paged)?.let { return Call(call.url, it.replace("{n}", "{page}")) }
        Regex("/2(?=$|\\?)").find(call.url)?.let { return Call(call.url.replaceRange(it.range, "/{page}"), call.body) }
        val skip = Regex("(?i)(?<=[?&]|^)(offset|skip|start|from)=(\\d+)")
        val m = skip.find(call.url) ?: return null
        val size = m.groupValues[2].toInt().takeIf { it > 0 } ?: Regex("(?i)(limit|size|count|take)=(\\d+)").find(call.url)?.groupValues?.get(2)?.toInt() ?: return null
        return Call(call.url.replaceRange(m.range, "${m.groupValues[1]}={skip.$size}"), call.body)
    }
}
