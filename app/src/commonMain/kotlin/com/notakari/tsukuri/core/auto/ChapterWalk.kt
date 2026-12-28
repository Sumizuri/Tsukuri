package com.notakari.tsukuri.core.auto

import com.notakari.tsukuri.core.blocks.Block
import com.notakari.tsukuri.core.blocks.Fetch
import com.notakari.tsukuri.core.blocks.FieldRead
import com.notakari.tsukuri.core.blocks.Fix
import com.notakari.tsukuri.core.blocks.MakeObject
import com.notakari.tsukuri.core.blocks.PagePick

// The chapters of a title and the blocks that load the page they are on.
class Chapters(val load: List<Block>, val found: ChapterList, val others: List<ChapterList>, val all: Boolean = false)

// Finds where a site keeps the chapters of a title: on its page, over several pages, behind a button, or only in the browser.
class ChapterWalk(private val web: SiteWeb, private val say: (WalkNote) -> Unit) {
    private val calls = ChapterCalls(web)

    // Said in the report when a title still has fewer chapters than its page speaks of.
    var short: String = ""
        private set

    private fun looking(text: String) = say(WalkNote(text, WalkNote.State.Looking))

    private fun found(text: String) = say(WalkNote(text, WalkNote.State.Found))

    fun chaptersOf(page: SitePage, other: SitePage?, shape: String): Chapters? {
        val lists = ChapterLists.find(page, other, shape).filter { it.score > 2.2 || it.hrefs.size == 1 && it.score > 1.9 }
        val best = lists.firstOrNull() ?: return null
        return Chapters(listOf(Fetch(url = "{id}", browser = page.browser, wait = if (page.browser) best.css else "")), best, lists.drop(1).distinctBy { it.css }.take(3))
    }

    // All chapters when the page only shows a few of them beside a button for the rest.
    suspend fun whole(title: Title, page: SitePage, second: Pair<Title, SitePage>?, one: Chapters, shape: String): Chapters {
        val more = door(title, page, second, shape) ?: return joined(title, page, one, shape)
        return if (more.found.hrefs.size > one.found.hrefs.size) more else joined(title, page, one, shape)
    }

    // The list of the page is held against what the page says it has. When some are missing, the call that loads the rest is looked for.
    suspend fun full(title: Title, page: SitePage, second: Pair<Title, SitePage>?, one: Chapters, shape: String): Chapters {
        val all = whole(title, page, second, one, shape)
        val joined = all.load.any { it is Fetch && it.all }
        val size = all.found.hrefs.size
        val should = if (joined) null else Shortage.of(page, all.found.hrefs)
        // Sites that show a part mostly show a round number.
        val round = !joined && size in setOf(10, 12, 15, 20, 24, 25, 30, 40, 50, 100)
        if (!web.hasBrowser || should == null && !round && !page.browser) return all
        if (should != null) looking("The page speaks of $should chapters but shows $size, so the rest is looked for") else looking("Looking for the call that loads the chapters")
        val more = calls.find(title, page, second, all.found, shape)
        if (more != null && (more.all || more.found.hrefs.size > size || page.browser && more.found.hrefs.size == size)) {
            found("The site loads its chapters by a call of its own, so that is asked")
            return more
        }
        if (should == null) return all
        (inside(title, page, all) ?: counted(title, page, all))?.let { return it }
        // The call can be signed so that only the site's own scripts can make it. Then the browser shows the list.
        val drawn = if (page.browser) null else web.tryPage(title.href, render = true)?.let { shown -> chaptersOf(shown, second?.second, shape) }
        if (drawn != null && drawn.found.hrefs.size > size * 1.2) {
            found("${drawn.found.hrefs.size} chapters are there once the browser opened the page")
            if (drawn.found.hrefs.size < should * 0.85) short = "${title.name.take(40)} goes up to $should on its page but only ${drawn.found.hrefs.size} chapters came out, so some may be missing"
            return drawn
        }
        return all.also { short = "${title.name.take(40)} goes up to $should on its page but only $size chapters came out, so some may be missing" }
    }

    // A film has no episodes, so its own page is the one to play.
    fun film(pages: List<Pair<Title, SitePage>>): Chapters? {
        val (title, page) = pages.firstOrNull { (_, page) -> (VideoFinder(page, pages.firstOrNull { it.second !== page }?.second).find()?.score ?: 0.0) > 3 }
            // Some films show their player only once play is pressed, but their address says what they are.
            ?: pages.firstOrNull { (title, _) -> web.hasBrowser && Regex("(?i)^/(movies?|films?|peliculas?)/").containsMatchIn(Links.path(title.href)) } ?: return null
        found("A title plays by itself, so it is its own only episode")
        val made = com.notakari.tsukuri.core.blocks.Script(code = "return [{ id: input.id, name: 'Full', number: 1 }];")
        return Chapters(emptyList(), ChapterList(listOf(made), listOf(title.href), listOf("Full"), 3.0, false, ""), emptyList())
    }

    // Chapters a button shows without loading anything, since the page has them all in a script already.
    private fun inside(title: Title, page: SitePage, one: Chapters): Chapters? {
        val at = Links.path(title.href).substringBefore('?').trimEnd('/') + "/"
        val parts = one.found.hrefs.map { Links.path(it).trimEnd('/') }.map { if (it.startsWith(at)) it.removePrefix(at) else return null }
        val word = Regex("^[a-zA-Z_-]+(?=\\d)").find(parts.first())?.value ?: return null
        if (page.browser || parts.any { !Regex("^" + Regex.escape(word) + "\\d[\\d._-]*$").matches(it) }) return null
        val top = parts.mapNotNull { Words.chapterNumber(it) }.maxOrNull() ?: return null
        // Other titles on the page can have chapters in the script too, so nothing above the newest one shown is taken.
        val all = Regex("(?:[\"']|" + Regex.escape(at) + ")" + Regex.escape(word) + "\\d[\\d._-]*(?=[\\\\\"'])").findAll(page.text).map { it.value.substring(it.value.lastIndexOf(word)) }.distinct().filter { (Words.chapterNumber(it) ?: 1e9) <= top }.toList()
        if (all.count { it in parts } < parts.size * 0.8 || all.size <= parts.size * 1.1) return null
        val code = """
            const at = T.fix(input.id, [{ kind: 'path' }]).replace(/\/$/, '') + '/';
            const number = (x) => parseFloat(x.slice(${word.length}).replace(/[-_]/g, '.')) || 0;
            const have = {};
            v.forEach((x) => { have[String(x.id).replace(/\/$/, '')] = true; });
            const top = Math.max(0, ...v.map((x) => number(String(x.id).replace(/\/$/, '').split('/').pop())));
            const more = $.__html.split(/["']|\\/).map((x) => (x.indexOf(at) === 0 ? x.slice(at.length) : x)).filter((x) => /^$word\d[\d._-]*$/.test(x));
            const out = v.slice();
            more.forEach((x) => { if (!have[at + x] && number(x) <= top) { have[at + x] = true; out.push({ id: at + x, name: 'Chapter ' + number(x), number: number(x) }); } });
            return out.sort((a, b) => number(String(b.id).split('/').filter((y) => y).pop()) - number(String(a.id).split('/').filter((y) => y).pop()));
        """.trimIndent()
        val origin = page.url.substringBefore("://") + "://" + page.url.substringAfter("://").substringBefore('/')
        val hrefs = one.found.hrefs + all.filter { it !in parts }.map { origin + at + it }
        found("${hrefs.size} chapters are in a script of the page, so they are read from there")
        return Chapters(one.load, ChapterList(one.found.blocks + com.notakari.tsukuri.core.blocks.Script(code = code), hrefs, one.found.names, one.found.score, false, one.found.css), one.others)
    }

    // Chapters that are numbered one by one in their address, when only the first ones are listed.
    private fun counted(title: Title, page: SitePage, one: Chapters): Chapters? {
        val hrefs = one.found.hrefs
        val top = Shortage.highest(page, hrefs)?.takeIf { it > hrefs.size } ?: return null
        val paths = hrefs.map { Links.path(it) }
        val at = Links.path(title.href).trimEnd('/')
        val m = Regex("^(.*?)(\\d+)(/?)$").find(paths.first()) ?: return null
        val (front, _, end) = m.destructured
        val numbers = paths.map { Regex("^" + Regex.escape(front) + "(\\d+)" + Regex.escape(end) + "$").find(it)?.groupValues?.get(1)?.toIntOrNull() ?: return null }.sorted()
        // Every number has to be there in what is listed, or else some addresses would lead nowhere.
        if (!front.startsWith("$at/") || numbers.first() > 1 || numbers.take(10).zipWithNext().any { (a, b) -> b != a + 1 }) return null
        val rest = front.removePrefix("$at/")
        val code = """
            const at = input.id.replace(/\/$/, '') + '/$rest';
            const names = {};
            let top = 0;
            $('a[href*="$rest"]').each((_, e) => {
              const path = T.fix($(e).attr('href'), [{ kind: 'path' }]);
              if (path.indexOf(at) !== 0) return;
              const n = parseInt(path.slice(at.length), 10);
              if (n) { names[n] = names[n] || $(e).text().trim(); top = Math.max(top, n); }
            });
            const out = [];
            for (let n = top; n > 0; n--) out.push({ id: at + n + '$end', name: names[n] || 'Chapter ' + n, number: n });
            return out;
        """.trimIndent()
        found("The chapters are numbered up to $top, so the ones not shown are made from their number")
        val all = (top downTo 1).map { page.url.substringBefore("://") + "://" + page.url.substringAfter("://").substringBefore('/') + front + it + end }
        return Chapters(one.load, ChapterList(listOf(com.notakari.tsukuri.core.blocks.Script(code = code)), all, all.map { "" }, one.found.score, false, one.found.css), one.others)
    }

    // A link or a button that opens every chapter. The address stands in the attribute of that name.
    private class Door(val element: com.fleeksoft.ksoup.nodes.Element, val attr: String, val url: String)

    private fun doors(page: SitePage): List<Door> = page.doc.select("a[href], [hx-get], [data-url], [data-href]").mapNotNull { e ->
        val attr = listOf("hx-get", "data-url", "data-href", "href").first { e.hasAttr(it) }
        val url = e.absUrl(attr).substringBefore('#')
        val path = Links.path(url)
        val says = Words.allChapters.containsMatchIn(e.text()) || Regex("(?i)(all|full)[-_]?chapters?|chapters?[-_](list|all)").containsMatchIn(path)
        if (!says || !url.startsWith("http") || !Links.sameSite(url, page.url) || Links.clean(url) == Links.clean(page.url) || Links.inFrame(e) && !Links.clean(url).startsWith(Links.clean(page.url))) null
        else if (Words.pathLooksChapter(path) && "list" !in path) null else Door(e, attr, url)
    }

    private suspend fun door(title: Title, page: SitePage, second: Pair<Title, SitePage>?, shape: String): Chapters? {
        val at = Links.clean(page.url)
        val door = doors(page).firstOrNull() ?: return null
        val list = web.tryPage(door.url, render = web.needsBrowser && door.attr == "href") ?: return null
        val under = Links.clean(door.url).startsWith(at)
        val got: Chapters?
        if (under) {
            val rest = Links.clean(door.url).removePrefix(at)
            val other = second?.let { (t, _) -> web.tryPage(Links.clean(t.href) + rest, list.browser) }
            got = chaptersOf(list, other, shape)?.let { Chapters(listOf(Fetch(url = "{id}" + door.url.removePrefix(at).let { if (title.href.endsWith("/")) it.removePrefix("/") else it }, browser = list.browser)), it.found, it.others) }
        } else {
            // The address is written in a way of its own, so the made blocks follow the button.
            val name = door.element.text().trim()
            val css = if (name.isNotBlank()) "${PagePick.simple(door.element)}:contains($name)" else "[${door.attr}*=chapter]"
            if (PagePick.select(page.doc, css).firstOrNull()?.absUrl(door.attr) != door.element.absUrl(door.attr)) return null
            val there = second?.let { PagePick.select(it.second.doc, css).firstOrNull()?.absUrl(door.attr) }?.takeIf { it.startsWith("http") }?.let { web.tryPage(it, list.browser) }
            val read = FieldRead("url", css, if (door.attr == "href") "link" else "attr", if (door.attr == "href") "" else door.attr, fixes = listOf(Fix("absolute")))
            got = chaptersOf(list, there, shape)?.let { Chapters(listOf(Fetch(url = "{id}", browser = page.browser), MakeObject(fields = listOf(read)), Fetch(url = "{value.url}", browser = list.browser)), it.found, it.others) }
        }
        if (got != null) found("The chapters are on a page of their own")
        return got
    }

    // Long chapter lists can go over several pages. When page 2 has other chapters, all pages are joined.
    suspend fun joined(title: Title, page: SitePage, one: Chapters, shape: String): Chapters {
        val (two, a) = SearchWays(web, page.url.substringBefore("://") + "://" + page.url.substringAfter("://").substringBefore('/')).paging(page, page.url) ?: return one
        if ("{page}" !in two) return one
        val at2 = a.absUrl("href").substringBefore('#')
        // Tried twice, since a busy site that skips one answer would leave only the first page of chapters.
        val next = web.tryPage(at2, page.browser) ?: web.tryPage(at2, page.browser) ?: return one
        val more = chaptersOf(next, null, shape)?.found?.hrefs.orEmpty().map(Links::clean)
        if (more.isEmpty() || more.count { it in one.found.hrefs.map(Links::clean) } > more.size / 2) return one
        val load = one.load.first() as Fetch
        val at = title.href
        // The phone and the desktop site can have another host for the same address.
        val whole = listOf(at, Links.clean(at), Links.clean(page.url)).firstOrNull { two.startsWith(it) } ?: Links.path(at).takeIf { it != "/" && Links.path(two).startsWith(it) }?.let { two.substringBefore(it) + it }
        val joined = when {
            whole != null -> load.copy(url = "{id}" + two.removePrefix(whole).replace("{page}", "{n}").let { if (at.endsWith("/")) it.removePrefix("/") else it }, all = true, limit = 60)
            else -> SearchWays(web, page.url.substringBefore("://") + "://" + page.url.substringAfter("://").substringBefore('/')).next(page).takeIf { it.isNotEmpty() }?.let { load.copy(next = it, all = true, limit = 60) } ?: return one
        }
        found("The chapters go over several pages, so all of them are joined")
        return Chapters(listOf(joined) + one.load.drop(1), one.found, one.others)
    }

    // Chapters that are not on the page itself: behind a link, loaded by a script, or only there in the browser.
    suspend fun hidden(first: Pair<Title, SitePage>, second: Pair<Title, SitePage>?, shape: String): Pair<Chapters, List<SitePage>>? {
        val (title, page) = first
        val own = listOfNotNull(page, second?.second)
        val at = Links.clean(page.url)
        door(title, page, second, shape)?.let { return it to own }
        if ("wp-manga" in page.text || "ajaxurl" in page.text) {
            val address = "$at/ajax/chapters/"
            val list = web.tryPage(address, render = false, post = "")
            if (list != null) chaptersOf(list, null, shape)?.let { got ->
                found("The chapters come from the site's own chapter call")
                return Chapters(listOf(Fetch(url = if (title.href.endsWith("/")) "{id}ajax/chapters/" else "{id}/ajax/chapters/", post = true)), got.found, got.others) to own
            }
        }
        if (web.hasBrowser && !page.browser) {
            looking("No chapters in the plain page, opening it in the hidden browser")
            val shown = web.tryPage(title.href, render = true) ?: return null
            val other = second?.let { web.tryPage(it.first.href, render = true) }
            val sides = listOfNotNull(Triple(title, shown, chaptersOf(shown, other, shape)), if (other != null) Triple(second.first, other, chaptersOf(other, shown, shape)) else null)
            val (of, on, best) = sides.maxBy { it.third?.found?.hrefs?.size ?: 0 }
            if (best != null) return full(of, on, sides.firstOrNull { it.second !== on }?.let { it.first to it.second }, best, shape) to listOfNotNull(shown, other)
        }
        // Some sites have only buttons for their chapters, with no address in them.
        if (web.hasBrowser) calls.find(title, page, second, null, shape)?.let { got ->
            found("The chapters are only in a call of the site")
            return got to own
        }
        return null
    }
}
