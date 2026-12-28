package com.notakari.tsukuri.core.auto

import com.notakari.hashiri.nowMillis
import com.notakari.tsukuri.core.blocks.Block
import com.notakari.tsukuri.core.blocks.BlockJson
import com.notakari.tsukuri.core.blocks.BlockRunner
import com.notakari.tsukuri.core.blocks.BlockSource
import com.notakari.tsukuri.core.blocks.Choose
import com.notakari.tsukuri.core.blocks.Feed
import com.notakari.tsukuri.core.blocks.Fetch
import com.notakari.tsukuri.core.blocks.FieldRead
import com.notakari.tsukuri.core.blocks.Fix
import com.notakari.tsukuri.core.blocks.Keep
import com.notakari.tsukuri.core.blocks.MakeObject
import com.notakari.tsukuri.core.blocks.MakeValues
import com.notakari.tsukuri.core.blocks.Method
import com.notakari.tsukuri.core.blocks.PagePick
import com.notakari.tsukuri.core.blocks.Prose
import com.notakari.tsukuri.core.blocks.Templates
import com.notakari.tsukuri.system.*
import kotlinx.coroutines.CancellationException

// Walks a site from its first page to the pages of a chapter, works out how each step is read, and gives back a source that was run and checked.
class SiteWalk(private val web: SiteWeb, private val runner: BlockRunner, private val judge: Judge, private val say: (WalkNote) -> Unit) {
    private val chapterWalk = ChapterWalk(web, say)
    private val started = nowMillis()
    private val reader = ReadWalk(web, say)
    private var entry: SitePage? = null
    private var moved = false
    private var sample: String? = null
    private var shown = emptyList<SitePage>()

    // Two titles whose pages were opened, with the chapters of the first one.
    private class Opened(val list: TitleList, val titles: List<Title>, val pages: List<SitePage>, val chapters: Chapters?, val from: SitePage)

    private fun looking(text: String) = say(WalkNote(text, WalkNote.State.Looking))

    private fun found(text: String) = say(WalkNote(text, WalkNote.State.Found))

    private fun missing(text: String) = say(WalkNote(text, WalkNote.State.Missing))

    suspend fun run(address: String): SiteReport {
        var draft: BlockSource? = null
        return try {
            walk(address) { draft = it }
        } catch (stop: PageBudgetException) {
            missing(stop.message.orEmpty())
            val left = draft ?: return report(BlockSource(base = origin(address)), emptyList(), false, "nothing yet", stop.message)
            report(left, emptyList(), false, "a part of the site", stop.message)
        } catch (stop: CancellationException) {
            throw stop
        } catch (stop: Error) {
            if (!tooDeep(stop)) throw stop
            missing("A page of the site is too big to read")
            report(draft ?: BlockSource(base = origin(address)), emptyList(), false, "nothing yet", "A page of the site is too big to read")
        } catch (stop: Exception) {
            val why = stop.message.orEmpty().substringAfter(": ").ifBlank { stop.toString() }
            missing(why)
            val check = if (Regex("(?i)bot check|captcha|challenge").containsMatchIn(why)) origin(address) + "/" else null
            val help = if (check != null) ". Only a person can pass it. Pass it once, then read the site again" else ""
            report(draft ?: BlockSource(base = origin(address)), emptyList(), false, "nothing yet", why + help, check = check)
        }
    }

    private suspend fun walk(address: String, keep: (BlockSource) -> Unit): SiteReport {
        val asked = address.trim().let { if ("://" in it) it else "https://$it" }
        looking("Opening ${Links.host(asked)}")
        // A folder that only says the language belongs to the front page.
        val front = Regex("^/[a-zA-Z]{2}([-_][a-zA-Z]{2})?/?$").matches(Links.path(asked))
        var home = web.page(if (front) asked else origin(asked) + "/", render = false)
        // Sites for phones often load their lists by script, while the ones for computers have them in the page.
        if (Regex("^m(obile)?\\.").containsMatchIn(home.url.substringAfter("://")) && !Regex("^m(obile)?\\.").containsMatchIn(asked.substringAfter("://"))) {
            looking("This is the site for phones, so the one for computers is opened")
            home = web.asComputer(if (front) asked else origin(asked) + "/")
        }
        val base = origin(home.url)
        if (home.shell && web.hasBrowser) {
            web.needsBrowser = true
            looking("The site is built by its scripts, so the hidden browser opens it")
            home = web.page(if (front) asked else "$base/")
        }
        if (home.status !in 200..299) {
            val check = if (home.status in setOf(403, 429, 503)) "$base/" else null
            val help = if (check != null) ". It may have a bot check that a person has to pass first" else ""
            return report(BlockSource(base = base), emptyList(), false, "nothing", "The site answered HTTP ${home.status}" + help, check = check)
        }
        // Some sites are only a front, and every chapter is on another one.
        if (!moved) Links.partner(home)?.let { there ->
            found("The chapters are all on ${Links.host(there)}, so that site is read")
            moved = true
            return walk("$there/", keep)
        }
        entry = home
        known(base, home)?.let { return it }

        var opened = titles(base, home, asked)
        if (opened == null && web.hasBrowser && !web.needsBrowser) {
            looking("Nothing in the plain pages, so the hidden browser opens the site")
            web.needsBrowser = true
            home = web.tryPage(if (Links.path(asked).trim('/').isEmpty()) "$base/" else asked) ?: home
            entry = home
            opened = titles(base, home, asked)
        }
        if (opened == null) return report(
            Templates.plain(base), emptyList(), false, "nothing",
            if (home.shell && !web.hasBrowser) "The page stays empty without a browser, and there is none here" else "No list of titles was found. Paste the address of a page that lists titles, or pick the parts by hand",
        )
        val shape = opened.list.shape
        found("${opened.list.titles.size} titles, such as ${opened.list.titles.first().name.take(50)}")

        val ways = SearchWays(web, base)
        var word = ways.word(opened.list.titles)
        looking("Looking for the pages that list titles")
        val rows = ways.feeds(home, TitleLists.find(home, shape).firstOrNull { it.titles.size >= 4 }, shape, opened.from)
        if (rows != null) found("${rows.feeds.size} ${if (rows.feeds.size == 1) "row" else "rows"}: ${rows.feeds.joinToString { it.name }}") else missing("No rows with next pages")
        ways.known = listOfNotNull(opened.list, rows?.list)
        looking("Trying to search for \"$word\"")
        val search = ways.search(home.doc, opened.list.titles, word, shape) ?: ways.phrase(opened.list.titles).takeIf { it.isNotEmpty() && it != word }?.let { name ->
            looking("Trying again with the title \"$name\"")
            ways.search(home.doc, opened.list.titles, name, shape, 8)
        }
        val own = if (search == null) Whole.of(home, opened.list, rows) else null
        val on = if (own != null || rows?.more == true) null else {
            looking("The list has no link to a next page, so the way to it is looked for")
            Endless(web, ways, base, shape).find(opened.from, rows?.list ?: opened.list, rows, search)?.also { found("The next pages of the list are at ${it.url}") }
        }
        val feeds = on ?: rows
        if (search != null) word = search.word
        if (search != null) found(if (search.local) "The site gives its whole list, so searching looks through that" else "Search works at ${search.url}")
        else if (own != null) found("The site has no search, so its list of ${own.size} titles is looked through") else missing("No working search was found")

        val better = search != null && ways.better(search, feeds?.list ?: opened.list)
        if (better) found("The search page lists titles with covers, so it is the list too")

        shown = opened.pages
        val details = DetailFinder(opened.pages, opened.titles, shape).find()
        found("Details: ${details.fields.joinToString { it.name }}")
        val live = opened.pages.first().browser
        val idLoad = Fetch(url = "{id}", browser = live, wait = if (live) details.fields.firstOrNull { it.name == "title" }?.css.orEmpty() else "")
        var source = BlockSource(
            base = base,
            rate = 3,
            feeds = feeds?.feeds?.takeIf { !better } ?: listOf(Feed("home", "Home", "/")),
            search = own?.blocks ?: if (better) listOf(looking(search!!)) + search.list.blocks() else searching(opened, feeds, search),
            details = listOf(idLoad, MakeObject(fields = details.fields)),
            chapters = opened.chapters?.let { it.load + it.found.blocks }.orEmpty(),
        )
        keep(source)
        sample = if (opened.chapters != null) Links.path(opened.titles.first().href) else null
        val options = HashMap<Method, List<Option>>()
        var novel = false
        if (opened.chapters != null) {
            found("${opened.chapters.found.hrefs.size} chapters")
            options[Method.Chapters] = opened.chapters.others.map { Option("The list ${it.css}", it.names.take(3).ifEmpty { it.hrefs.take(3) }, opened.chapters.load + it.blocks) }
            val read = reader.reading(opened.chapters.found, opened.chapters.found.hrefs.singleOrNull()?.let { h -> opened.titles.any { it.href == h } } == true)
            if (read != null) {
                novel = read.first().second.text
                val video = read.first().second.video
                val into = if (video) Method.Videos else Method.Pages
                source = source.withChain(into, read.first().let { (load, one) -> listOf<Block>(load) + one.blocks })
                options[into] = read.drop(1).filter { it.second.video == video }.map { (load, one) -> Option("${one.title}, ${one.count}", one.sample, listOf<Block>(load) + one.blocks) }
                found(if (video) "An episode is played, so this is a video source" else if (novel) "The chapter is text, so this is a novel source" else "${read.first().second.count} pages in a chapter")
            } else {
                missing("No pictures and no text in a chapter")
            }
        } else {
            missing("No chapters on the page of a title")
        }
        options[Method.Search] = TitleLists.find(home).filter { it.css != opened.list.css }.distinctBy { it.css }.take(3).map { other ->
            Option("The list ${other.css}", other.titles.take(3).map { it.name }, listOf(Fetch(url = "{base}/", browser = home.browser)) + other.blocks())
        }
        source = filtered(source, home, opened.pages, shape, (feeds?.list ?: opened.list).titles.map { it.url }, word.takeIf { search != null }.orEmpty())
        keep(source)
        val report = checked(source, word, novel, "by reading the site", options, search != null || own != null)
        return data(report, opened, home, feeds, search, word) ?: report
    }

    // Adds the genres and the orders of the list, when the site has any.
    private suspend fun filtered(source: BlockSource, home: SitePage, pages: List<SitePage>, shape: String, listed: List<String>, word: String = ""): BlockSource {
        looking("Looking for genres and orders of the list")
        val finder = FilterFinder(web, SearchWays(web, source.base), source.base, shape)
        return finder.add(source, listOf(home) + pages, listed, word).also {
            if (finder.joined) found("A genre can be picked while searching too")
            if (finder.genres > 0) found("${finder.genres} genres to filter by") else if (!web.needsBrowser) missing("No genres to filter by")
            if (finder.orders > 0) found("${finder.orders} orders for the list")
        }
    }

    // A site that needs the browser mostly loads its data from an address of its own. Asking that directly is faster and breaks less.
    private suspend fun data(report: SiteReport, opened: Opened, home: SitePage, feeds: FeedWay?, search: SearchWay?, word: String): SiteReport? {
        if (!web.needsBrowser || opened.chapters == null || opened.pages.size < 2 || report.video) return null
        looking("Looking for the address the site gets its data from")
        val listing = feeds?.let { web.tryPage(SearchWays(web, home.url.trimEnd('/')).fill(it.url.replace("{feed}", it.feeds.first().path), "", 1)) } ?: home
        val list = TitleLists.find(listing, opened.list.shape).firstOrNull() ?: return null
        val chapters = opened.chapters.found
        val pictures = reader.reads.firstOrNull()?.let { ReadFinder(it, reader.reads.getOrNull(1)).find().firstOrNull { r -> !r.text }?.all ?: drawn(it, reader.reads.getOrNull(1)) }.orEmpty()
        val known = Known(report.source.base, listing, list.titles, opened.titles, opened.pages, chapters.names, chapters.hrefs, reader.reads, pictures, search?.page, word)
        val json = JsonWalk(web)
        val filters = JsonFilters(web, known.base)
        val source = json.find(known)?.let { filters.add(it) }
        if (source == null) {
            missing("The site's own data does not have ${json.missing}, so the browser stays")
            return null
        }
        found("The site has its data as JSON, so no browser is needed")
        if (filters.genres > 0) found("${filters.genres} genres to filter by")
        val direct = checked(source, word, report.novel, "from the data the site loads", emptyMap(), BlockJson.encodeToString(BlockSource.serializer(), source).contains("{query}"))
        val sure = { r: SiteReport -> r.parts.filterNot { it.method.optional }.sumOf { it.sure } }
        if (!direct.works || sure(direct) < sure(report) - 40) return null
        return direct
    }

    // The pictures a chapter page loaded by itself, for sites that draw them without leaving an address in the page.
    private fun drawn(page: SitePage, other: SitePage?): List<String> = page.calls.filter { it !in other?.calls.orEmpty() && Regex("(?i)\\.(jpe?g|png|webp|avif)(\\?|$)").containsMatchIn(it) }
        .groupBy { it.substringBeforeLast('/') }.values.maxByOrNull { it.size }.orEmpty()

    // Every block that loads a page says it is a computer, when the walk had to.
    private fun dressed(source: BlockSource): BlockSource {
        val agent = web.agent ?: return source
        fun dress(chain: List<Block>): List<Block> = chain.map { b -> when (b) {
            is Fetch -> if (b.browser || "User-Agent" in b.headers) b else b.copy(headers = listOf(b.headers, "User-Agent: $agent").filter { it.isNotBlank() }.joinToString("\n"))
            is Choose -> b.copy(then = dress(b.then), other = dress(b.other))
            else -> b
        } }
        return Method.entries.fold(source) { all, m -> if (all.chain(m).isEmpty()) all else all.withChain(m, dress(all.chain(m))) }
    }

    private suspend fun checked(plain: BlockSource, word: String, novel: Boolean, how: String, options: Map<Method, List<Option>>, search: Boolean): SiteReport {
        val first = dressed(plain)
        looking("Running the made source from the list to the last page")
        val once = judge.judge(first, word.takeIf { search }.orEmpty(), spare = sample)
        val (source, verdict) = (if (web.hasBrowser) judge.pressed(first, once)?.also { found("The players give their video once play is pressed") } else null) ?: (first to once)
        val covers = verdict.seen.titles.take(30).mapNotNull { (it["image"] as? kotlinx.serialization.json.JsonPrimitive)?.content }
        val big = BigCovers(judge, source.base).find(covers, verdict.needsReferer)
        if (big.isNotEmpty()) found("The site has its covers in a bigger size too")
        val done = source.copy(referer = source.referer || verdict.needsReferer, bigCover = big)
        val parts = verdict.parts.map { part ->
            val more = if (part.method == Method.Chapters && chapterWalk.short.isNotEmpty()) listOf(Proof(false, chapterWalk.short)) else if (part.method == Method.Search && !search) listOf(Proof(false, "No working search was found, so it only browses")) else emptyList()
            Part(part.method, part.proofs + more, options[part.method].orEmpty())
        }
        parts.forEach { part -> if (part.works) found("${part.method.title} works, ${part.sure}% sure") else missing("${part.method.title} does not work yet") }
        val genres = if (Method.Genres in done.used()) com.notakari.tsukuri.core.blocks.Got.options(runner.run(done, null, Method.Genres, com.notakari.tsukuri.core.blocks.Sample())).map { it.label } else emptyList()
        return report(done, parts, novel, how, null, Memory.of(done.base, verdict.seen, word.takeIf { search }.orEmpty()), listing = Listing.of(done, entry, shown, verdict.seen, novel, genres))
    }

    private fun report(source: BlockSource, parts: List<Part>, novel: Boolean, how: String, problem: String?, known: Remembered? = null, check: String? = null, listing: Listing? = null) =
        SiteReport(source, parts, novel, how, web.asked, nowMillis() - started, problem, known, check, listing)

    private fun origin(url: String): String {
        val full = url.trim().let { if ("://" in it) it else "https://$it" }
        return full.substringBefore("://") + "://" + full.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
    }

    // A kind of site many share has ready blocks. They are taken only when all four parts of them work here.
    private suspend fun known(base: String, home: SitePage): SiteReport? {
        val kind = Templates.detect(home.text).takeIf { it != "plain" } ?: return null
        val template = Templates.all.first { it.id == kind }
        looking("It looks like ${template.title}, trying its blocks")
        val source = template.make(base).let { s -> if (home.browser) s.copy(search = browsed(s.search), details = browsed(s.details), chapters = browsed(s.chapters), pages = browsed(s.pages)) else s }
        val first = judge.judge(source, "")
        val names = first.seen.titles.mapNotNull { (it["title"] as? kotlinx.serialization.json.JsonPrimitive)?.content }
        // Chapters without names say that the list was changed, so it is read from the page instead.
        val bare = first.seen.chapters.isNotEmpty() && first.seen.chapters.none { row -> (row["name"] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() } != null }
        if (first.parts.size < 4 || first.parts.any { !it.works }) {
            missing("Those blocks do not fit, so the site is read from scratch")
            return null
        }
        val word = SearchWays(web, base).word(names.map { Title("", it, null) })
        val list = TitleLists.find(home).firstOrNull()
        val title = web.tryPage(base + "/" + first.seen.id.removePrefix(base).trimStart('/'))
        val second = first.seen.titles.mapNotNull { (it["mangaId"] as? kotlinx.serialization.json.JsonPrimitive)?.content }.firstOrNull { it != first.seen.id }?.let { web.tryPage(base + "/" + it.removePrefix(base).trimStart('/')) }
        shown = listOfNotNull(title, second)
        // Themes write their details in their own way, so what the blocks miss is looked for on the page.
        val both = shown.map { page -> Title(page.asked, first.seen.titles.firstOrNull { t -> (t["mangaId"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.trim('/') == Links.path(page.asked).trim('/') }?.let { (it["title"] as? kotlinx.serialization.json.JsonPrimitive)?.content }.orEmpty(), null) }
        val mended = if (shown.size < 2) source else source.copy(details = source.details.map { if (it is MakeObject) it.copy(fields = DetailFinder(shown, both).mended(it.fields)) else it })
        val own = title?.takeIf { bare }?.let { chapterWalk.chaptersOf(it, second, "") }?.takeIf { it.found.hrefs.size >= first.seen.chapters.size }
        val named = if (own == null) mended else mended.copy(chapters = own.load + own.found.blocks)
        val whole = if (list == null || title == null) named else filtered(named, home, shown, Links.families(Links.of(home.doc)).firstOrNull { f -> Links.clean(title.url) in f.urls }?.shape ?: list.shape, list.titles.map { it.url })
        return checked(whole, word, false, "with the ${template.title} blocks", emptyMap(), true).takeIf { it.works }
    }

    private fun browsed(chain: List<Block>) = chain.map { if (it is Fetch) it.copy(browser = true) else it }

    // The families of links that could be titles, tried by opening two of each until one has chapters.
    private suspend fun titles(base: String, home: SitePage, asked: String): Opened? {
        val pages = ArrayList<suspend () -> SitePage?>()
        if (Links.path(asked) != "/") pages += { web.tryPage(asked) }
        pages += { home }
        // Some front pages are only a cover of the site, with one button that leads inside.
        home.doc.select("a[href]").map { Links.clean(it.absUrl("href")) }.firstOrNull { Links.sameSite(it, base) && Links.path(it) in setOf("/home", "/browse", "/home/", "/library") }?.let { inside -> pages += { web.tryPage(inside) } }
        val menu = home.doc.select("a[href]").filter { a -> Words.feeds.any { it.third.containsMatchIn(a.text()) } && a.text().length < 30 && Links.sameSite(a.absUrl("href"), base) }
            .map { it.absUrl("href").substringBefore('#') }.distinct().filter { Links.clean(it) != base }.take(4)
        menu.forEach { url -> pages += { web.tryPage(url) } }
        listOf("browse", "series", "manga", "projects", "comics", "novels", "latest", "directory", "search").forEach { name -> pages += { web.tryPage("$base/$name") } }
        val tried = HashSet<String>()
        var fallback: Opened? = null
        for (load in pages) {
            var page = load() ?: continue
            if (page.shell && web.hasBrowser && !page.browser) page = web.tryPage(page.asked, render = true) ?: continue
            // Some pages ask for their list by themselves once they are open.
            if (TitleLists.find(page).isEmpty()) page.doc.select("[hx-get][hx-trigger*=load]").firstOrNull()?.absUrl("hx-get")?.takeIf { Links.sameSite(it, base) }?.let { url -> web.tryPage(url, render = false)?.let { page = it } }
            for (list in TitleLists.find(page).filter { it.shape !in tried && (Words.pathHint(it.shape) >= 0 || Links.titleFolders(page, it.shape)) }.distinctBy { it.shape }.take(3)) {
                tried += list.shape
                looking("Opening two of the links that look like titles")
                val opened = open(list, page) ?: continue
                if (opened.chapters != null) return opened
                val details = DetailFinder(opened.pages, opened.titles).find()
                if (fallback == null && details.titleFits && details.fields.size >= 3) fallback = opened
            }
            if (tried.size >= 5) break
        }
        return fallback
    }

    private suspend fun open(list: TitleList, from: SitePage): Opened? {
        val picks = listOf(list.titles.first(), list.titles.getOrNull(list.titles.size / 2), list.titles.last()).filterNotNull().distinctBy { it.url }
        val pages = ArrayList<Pair<Title, SitePage>>()
        for (title in picks) {
            var page = web.tryPage(title.href) ?: continue
            if (page.shell && web.hasBrowser && !page.browser) page = web.tryPage(title.href, render = true) ?: page
            pages += title to page
            if (pages.size == 2) break
        }
        if (pages.isEmpty()) return null
        // New titles and films often have no chapters yet, so two others are opened before the site is given up.
        if (pages.none { (title, page) -> chapterWalk.chaptersOf(page, pages.firstOrNull { it.first !== title }?.second, list.shape) != null }) {
            val rest = list.titles.filter { t -> picks.none { it.url == t.url } }.let { left -> listOfNotNull(left.getOrNull(left.size / 4), left.getOrNull(left.size * 3 / 4)) }
            val more = rest.mapNotNull { t -> web.tryPage(t.href)?.let { t to it } }
            val good = more.filter { (_, page) -> chapterWalk.chaptersOf(page, pages[0].second, list.shape) != null }
            if (good.isNotEmpty()) pages.addAll(0, good).also { while (pages.size > 2) pages.removeAt(pages.lastIndex) }
        }
        val sides = listOf(pages, pages.reversed()).map { side -> side to chapterWalk.chaptersOf(side[0].second, side.getOrNull(1)?.second, list.shape) }
        // The title with more chapters says more about how they are written.
        val best = sides.filter { it.second != null }.maxByOrNull { it.second!!.found.hrefs.size }
        // One chapter alone is often just a button to start reading, while a script loads the rest.
        val lone = best != null && best.second!!.found.hrefs.size == 1
        val rest = if (lone) chapterWalk.hidden(pages[0], pages.getOrNull(1), list.shape)?.takeIf { it.first.found.hrefs.size > 1 } else null
        if (rest != null) return Opened(list, pages.map { it.first }, rest.second, rest.first, from)
        if (best != null) return Opened(list, best.first.map { it.first }, best.first.map { it.second }, chapterWalk.full(best.first[0].first, best.first[0].second, best.first.getOrNull(1), best.second!!, list.shape), from)
        val hidden = chapterWalk.hidden(pages[0], pages.getOrNull(1), list.shape) ?: chapterWalk.film(pages)?.let { it to pages.map { p -> p.second } }
        return Opened(list, pages.map { it.first }, hidden?.second ?: pages.map { it.second }, hidden?.first, from)
    }

    private fun looking(search: SearchWay) = Fetch(url = search.url, post = search.post.isNotEmpty(), body = search.post, next = search.next, browser = search.browser, read = if (search.json) "json" else "html")

    private fun searching(opened: Opened, feeds: FeedWay?, search: SearchWay?): List<Block> {
        val browse = feeds?.let { Fetch(url = it.url, next = it.next, browser = it.browser, wait = if (it.browser) it.list.css else "", post = it.post.isNotEmpty(), body = it.post, read = if (it.json) "json" else "html") } ?: Fetch(url = "{base}" + Links.path(opened.from.url), browser = opened.from.browser, wait = if (opened.from.browser) opened.list.css else "")
        val rows = feeds?.list ?: opened.list
        if (search == null) return listOf(browse) + rows.blocks()
        val looking = looking(search)
        if (search.json || search.before.isNotEmpty()) {
            val named = if (search.local) listOf(Keep(field = "title", test = "search")) else emptyList()
            return listOf(Choose(test = "query", then = search.before + looking + search.list.blocks() + named, other = listOf(browse) + rows.blocks()))
        }
        val same = !looking.post && !browse.post && browse.read == looking.read && looking.browser == browse.browser && looking.next == browse.next && looking.url.contains("{page}") == browse.url.contains("{page}")
        if (same && search.list.css == rows.css && search.list.fields == rows.fields) return listOf(looking.copy(emptyUrl = browse.url)) + rows.blocks()
        if (search.list.css == rows.css && search.list.fields.map { it.copy() } == rows.fields) return listOf(Choose(test = "query", then = listOf(looking), other = listOf(browse))) + rows.blocks()
        return listOf(Choose(test = "query", then = listOf(looking) + search.list.blocks(), other = listOf(browse) + rows.blocks()))
    }
}
