package com.notakari.tsukuri.core.auto

import com.fleeksoft.ksoup.nodes.Element
import com.notakari.tsukuri.core.blocks.Arrange
import com.notakari.tsukuri.core.blocks.Block
import com.notakari.tsukuri.core.blocks.FieldRead
import com.notakari.tsukuri.core.blocks.Fix
import com.notakari.tsukuri.core.blocks.Keep
import com.notakari.tsukuri.core.blocks.MakeList
import com.notakari.tsukuri.core.blocks.PagePick
import kotlin.math.ln

// One title seen in a list.
class Title(val href: String, val name: String, val image: String?) {
    val url: String = Links.clean(href)
}

// A list of titles found on a page, and the block that reads it.
class TitleList(val css: String, val fields: List<FieldRead>, val titles: List<Title>, val shape: String, val score: Double, val whole: Boolean = true, val twice: Boolean = false) {
    // Items that have no name, such as banners between them, are left out, and so are titles that stand in two rows of the page.
    fun blocks(): List<Block> = listOfNotNull(MakeList(css = css, fields = fields), Keep(field = "title").takeIf { !whole }, Keep(field = "mangaId", test = "unique").takeIf { twice })
}

// The same list, but only the part of the page that has the items with a word, for pages that repeat their lists at the side.
fun TitleList.around(page: SitePage, word: String): TitleList? {
    if (',' in css) return null
    val hit = PagePick.select(page.doc, css).firstOrNull { it.text().contains(word, true) } ?: return null
    return hit.parents().take(5).filter { it.tagName() != "body" && it.tagName() != "html" }.firstNotNullOfOrNull { up ->
        val name = if (Regex("[A-Za-z][\\w-]*").matches(up.id())) "#${up.id()}" else PagePick.simple(up).takeIf { '.' in it } ?: return@firstNotNullOfOrNull null
        val left = PagePick.select(page.doc, "$name $css").flatMap { e -> (e.select("a[href]") + e).map { Links.clean(it.absUrl("href")) } }.toSet()
        val some = titles.filter { it.url in left }
        if (some.isEmpty() || some.size == titles.size || !some.first().name.contains(word, true) && some.count { it.name.contains(word, true) } < some.size * 0.5) null else TitleList("$name $css", fields, some, shape, score + 0.5, whole, twice)
    }
}

// What the same selectors read on another page, for search pages with too few hits to find a list in.
fun TitleList.on(page: SitePage): TitleList? {
    val link = fields.firstOrNull { it.name == "mangaId" } ?: return null
    val name = fields.firstOrNull { it.name == "title" } ?: return null
    val some = PagePick.select(page.doc, css).mapNotNull { item ->
        val href = PagePick.select(item, link.css).firstOrNull()?.absUrl("href")?.substringBefore('#').orEmpty()
        val text = (listOf(name.css) + name.or).firstNotNullOfOrNull { css -> PagePick.take(PagePick.select(item, css).firstOrNull(), name.take, name.attr)?.takeIf { it.isNotBlank() } }
        if (href.isBlank() || text == null) null else Title(href, text, null)
    }.distinctBy { it.url }
    return if (some.isEmpty()) null else TitleList(css, fields, some, shape, score, whole, twice)
}

// Finds lists of titles: links of one family, each alone in its part of the page, with a name and mostly a cover.
object TitleLists {
    // With deep the links may look like chapters, for lists that link straight to the first one.
    fun find(page: SitePage, shape: String? = null, skip: Set<String> = emptySet(), deep: Boolean = false): List<TitleList> {
        val links = Links.of(page.doc).filterNot { Links.inFrame(it.element) || it.url == page.url.trimEnd('/') || Words.menu(it.path) }
        val families = if (shape == null) Links.families(links) else listOfNotNull(Links.family(links, shape))
        return families.filter { it.shape !in skip }
            .flatMap { family -> lists(page, family, single = shape != null, deep) }
            .sortedByDescending { it.score }
    }

    private fun lists(page: SitePage, family: Family, single: Boolean, deep: Boolean): List<TitleList> {
        // Small groups have only a few titles, so three are enough when the address says what they are.
        val least = if (single) 1 else if (family.links.isNotEmpty() && Words.pathHint(family.links.first().path) > 0) 3 else 4
        if (family.urls.size < least) return emptyList()
        val entries = Links.entries(family.links)
        // The same parts of the page, by their tag, classes and the place they sit in.
        val groups = entries.groupBy { e -> PagePick.simple(e.item) + "<" + e.item.parent()?.let(PagePick::simple) }.values.sortedByDescending { it.size }.take(8)
        val looser = entries.groupBy { it.item.tagName() + "<" + it.item.parent()?.tagName() }.values.sortedByDescending { it.size }.take(3)
        return (groups + looser).distinctBy { g -> g.size to g.first().item }.filter { it.size >= least }.mapNotNull { list(page, family, it, deep) }
    }

    private fun list(page: SitePage, family: Family, group: List<Entry>, deep: Boolean): TitleList? {
        // Links to chapters stand beside links to titles on many front pages.
        val chapterish = group.count { Words.pathLooksChapter(it.link.path) }.toDouble() / group.size
        if (chapterish > 0.6 && !deep) return null
        val items = group.map { it.item }
        val fit = Selectors.forItems(page.doc, items, Selectors.common(family.links.map { it.element })) { other -> Links.inside(other, family.urls) != null } ?: return null
        val found = PagePick.select(page.doc, fit.css)
        val hrefs = found.map { item -> Links.inside(item, family.urls)?.absUrl("href")?.substringBefore('#')?.trim().orEmpty() }
        val urls = hrefs.map(Links::clean)
        val readers = ItemFields.readers(found)
        val seen = found.take(60)
        val link = ItemFields.link(readers, seen, urls.take(60)) ?: return null
        val names = ItemFields.name(readers, urls.take(60))
        val name = names.firstOrNull() ?: return null
        val cover = ItemFields.cover(readers)
        val others = names.drop(1).filter { it.second > name.second - 1.2 && it.first.take == name.first.take && it.first.attr == name.first.attr && it.first.css.isNotBlank() }.map { it.first.css }.take(1)
        val fields = listOfNotNull(
            link.field("mangaId", Fix("path")),
            name.first.field("title").copy(or = if (name.first.covers < 0.98) others else emptyList()),
            cover,
        ) + MoreFields.title(readers.filter { it.css != name.first.css })
        val titles = found.mapIndexedNotNull { i, item ->
            val text = PagePick.take(PagePick.select(item, name.first.css).firstOrNull(), name.first.take, name.first.attr) ?: return@mapIndexedNotNull null
            if (urls[i].isBlank()) null else Title(hrefs[i], text, ItemFields.picture(item, cover))
        }.distinctBy { it.url }
        if (titles.isEmpty()) return null
        val hint = Words.pathHint(family.links.first().path)
        // A very long list of plain names is worth less than a page of titles with covers.
        val score = ln(1.0 + minOf(titles.size, 60)) + (if (cover != null) 2.2 else 0.0) + name.second * 0.8 + hint * 1.4 - chapterish * 2 -
            (if (items.any { it.parents().any { p -> p.tagName() == "aside" } }) 1.2 else 0.0) - fit.bad * 0.2
        return TitleList(fit.css, fields, titles, family.shape, score, titles.size > found.map { Links.inside(it, family.urls)?.absUrl("href") }.distinct().size * 0.98, urls.filter { it.isNotBlank() }.let { it.size > it.distinct().size })
    }
}

// The chapters found on a page and the blocks that read them.
class ChapterList(val blocks: List<Block>, val hrefs: List<String>, val names: List<String>, val score: Double, val rising: Boolean, val css: String)

object ChapterLists {
    // Lists of links that are on this title's page and not on another title's page.
    fun find(page: SitePage, other: SitePage?, titleShape: String?): List<ChapterList> {
        val shared = other?.let { o -> Links.of(o.doc).mapTo(HashSet()) { it.url } }.orEmpty()
        val others = other?.let { o -> Links.families(Links.of(o.doc)).associate { f -> f.shape to f.links.map { it.element } } }.orEmpty()
        // Some titles jump straight to their first episode, so the address that was asked for is the title then.
        val jumped = Words.pathLooksChapter(Links.path(page.url)) && !Words.pathLooksChapter(Links.path(page.asked))
        val self = (if (jumped) page.asked else page.url).substringBefore('#').substringBefore('?').trimEnd('/')
        val links = ownLinks(Links.of(page.doc).filter { it.url !in shared && it.url != self && it.url.substringBefore('?') != self }, self)
        // Some sites keep titles and chapters side by side at the root, so there only the name tells them apart.
        return Links.families(links).mapNotNull { f ->
            if (f.shape != titleShape) f else f.links.filter { Words.pathLooksChapter(it.path) }.takeIf { it.isNotEmpty() }?.let { Family(f.shape, it) }
        }.flatMap { family ->
            val chapterish = family.links.count { Words.pathLooksChapter(it.path) || Words.looksChapter(it.element.text()) }.toDouble() / family.links.size
            val under = family.urls.count { it.startsWith("$self/") }.toDouble() / family.urls.size
            val hint = Words.pathHint(family.links.first().path)
            if (chapterish < 0.3 && under < 0.5 || hint < 0 && chapterish < 0.8) return@flatMap emptyList()
            val entries = Links.entries(family.links)
            entries.groupBy { e -> PagePick.simple(e.item) + "<" + e.item.parent()?.let(PagePick::simple) }.values.sortedByDescending { it.size }.take(5)
                .mapNotNull { list(page, family, others[family.shape].orEmpty(), it, chapterish, under) }
        }.sortedByDescending { it.score }
    }

    // Sliders with new chapters of other titles stand on many pages. Those links lie in the folders of the other titles.
    private fun ownLinks(links: List<Link>, self: String): List<Link> {
        val folder = self.substringBeforeLast('/') + "/"
        if (folder.count { it == '/' } < 4) return links
        val own = self.substringAfterLast('/')
        val next = links.associateWith { it.url.takeIf { u -> u.startsWith(folder) }?.removePrefix(folder)?.takeIf { rest -> '/' in rest }?.substringBefore('/') }
        val names = next.values.filterNotNull().filter { it != own }.distinct()
        return if (names.size < 3) links else links.filter { next[it] == null || next[it] == own }
    }

    private fun list(page: SitePage, family: Family, others: List<Element>, group: List<Entry>, chapterish: Double, under: Double): ChapterList? {
        val items = group.map { it.item }
        val has = { e: Element -> Links.inside(e, family.urls) }
        // A list with one chapter climbs to a big part of the page, so its link alone is taken then.
        val parts = if (items.size == 1) listOf(group.first().link.element) else items
        val fit = Selectors.forItems(page.doc, parts, if (others.isEmpty()) "" else Selectors.common(family.links.map { it.element } + others)) { has(it) != null } ?: return null
        val found = PagePick.select(page.doc, fit.css).filter { has(it) != null }
        if (found.isEmpty()) return null
        val hrefs = found.map { has(it)!!.absUrl("href").substringBefore('#').trim() }
        val urls = hrefs.map(Links::clean)
        val readers = ItemFields.readers(found)
        val link = ItemFields.link(readers, found.take(60), urls.take(60)) ?: return null
        val date = ItemFields.dates(readers)
        val beside = listOfNotNull(date, MoreFields.length(readers), MoreFields.group(readers))
        val name = readers.filter { it.take in setOf("text", "own", "attr") && it.attr !in setOf("style", "datetime", "content") && it.covers >= 0.8 }.maxByOrNull { r ->
            val named = r.filled.count { Words.looksChapter(it) }.toDouble() / r.filled.size
            // The text of a part that has the date, the length or the group inside it is the name with that stuck to it.
            val holds = r.take == "text" && beside.any { b -> r.sample === b.sample || r.values.indices.any { i -> b.values[i]?.let { d -> r.values[i]?.contains(d) } == true } }
            val dated = if (holds) 1.0 else r.filled.count { Words.date.containsMatchIn(it) }.toDouble() / r.filled.size
            val mean = r.filled.sumOf { it.length }.toDouble() / r.filled.size
            r.covers + r.distinct * 1.5 + named * 1.5 - dated * 1.8 - (if (mean > 120) 1 else 0) - (if (r.take == "attr") 0.4 else 0.0) - r.css.length / 400.0 - (if (mean < 2) 0.4 else 0.0)
        }
        val time = date?.field("time", Fix("date"))
        val names = found.map { item -> name?.let { PagePick.take(PagePick.select(item, it.css).firstOrNull(), it.take, it.attr) }.orEmpty() }
        val fromName = names.mapNotNull(Words::chapterNumber)
        val fromPath = urls.mapNotNull { Words.chapterNumber(Links.path(it).trimEnd('/').substringAfterLast('/')) }
        val useName = fromName.size >= found.size * 0.6 && fromName.toSet().size >= fromPath.toSet().size * 0.8
        val numbers = if (useName) fromName else fromPath
        val number = when {
            numbers.size < found.size * 0.4 -> null
            useName && name != null -> name.field("number", Fix("chapter"))
            else -> link.field("number", Fix("regex", "([^/]+)/?$"), Fix("chapter"))
        }
        val rising = Words.rising(numbers)
        val fields = listOfNotNull(link.field("id", Fix("path")), name?.field("name"), number, time) + MoreFields.chapter(found.take(60), readers, name)
        val blocks = listOfNotNull(MakeList(css = fit.css, fields = fields), Arrange(how = "reverse").takeIf { rising }, Arrange(how = "count").takeIf { number == null && found.size > 1 })
        val framed = Links.inFrame(found.first()) || found.first().parents().any { it.tagName() == "aside" }
        val score = ln(1.0 + urls.toSet().size) + chapterish * 3 + under + (if (time != null) 0.6 else 0.0) + (if (number != null) 0.8 else 0.0) - (if (framed) 3 else 0)
        return ChapterList(blocks, hrefs, names, score, rising, fit.css)
    }
}
