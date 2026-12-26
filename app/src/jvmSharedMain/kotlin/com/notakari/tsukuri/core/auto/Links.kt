package com.notakari.tsukuri.core.auto

import com.notakari.tsukuri.core.blocks.PagePick
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.util.IdentityHashMap

// A link on a page that stays on the site. href is the address as the page writes it, url the same one tidied for comparing.
class Link(val element: Element, val href: String, val url: String, val path: String)

// One entry of a list: the biggest part of the page that holds the link of one thing and of no other.
class Entry(val item: Element, val link: Link)

// Links that share the shape of their address, such as every link to a title.
class Family(val shape: String, val links: List<Link>) {
    val urls: Set<String> = links.mapTo(LinkedHashSet()) { it.url }
}

object Links {
    fun host(url: String): String = url.substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore(':').removePrefix("www.").lowercase()

    // The same site also when it is a part of it, such as read.site.com.
    fun sameSite(a: String, b: String): Boolean {
        val x = host(a)
        val y = host(b)
        return x == y || x.endsWith(".$y") || y.endsWith(".$x")
    }

    fun path(url: String): String = "/" + url.substringAfter("://").substringAfter('/', "").substringBefore('#')

    // Another site that this one leads to for its chapters, when more of them are there than here.
    fun partner(page: SitePage): String? {
        val far = Regex("(?i)facebook|twitter|google|reddit|discord|telegram|patreon|youtube|instagram|pinterest|wikipedia|myanimelist|anilist")
        val chapters = page.doc.select("a[href]").map { it.absUrl("href") }.filter { it.startsWith("http") && Words.pathLooksChapter(path(it)) }.distinct()
        val (own, away) = chapters.partition { sameSite(it, page.url) }
        val links = away.filterNot { far.containsMatchIn(host(it)) }.groupBy(::host).values.maxByOrNull { it.size } ?: return null
        return if (links.size >= 8 && links.size > own.size * 2) links.first().substringBefore("://") + "://" + links.first().substringAfter("://").substringBefore('/') else null
    }

    fun clean(url: String): String = url.substringBefore('#').trim().trimEnd('/')

    fun of(doc: Document): List<Link> = doc.select("a[href]").mapNotNull { a ->
        val raw = a.attr("href").trim()
        if (raw.isEmpty() || raw.startsWith("#") || raw.startsWith("javascript:") || raw.startsWith("mailto:")) return@mapNotNull null
        val url = clean(a.absUrl("href"))
        if (!url.startsWith("http") || !sameSite(url, doc.location())) return@mapNotNull null
        val path = path(url)
        if (path == "/" || path.substringBefore('?').matches(Regex("(?i).*\\.(jpe?g|png|webp|gif|css|js|xml|rss|zip|pdf)"))) return@mapNotNull null
        Link(a, a.absUrl("href").substringBefore('#').trim(), url, path)
    }

    // Puts links into families. A part of the address counts as changing when many links differ there.
    fun families(links: List<Link>): List<Family> {
        val split = links.map { link ->
            val at = link.path.substringBefore('?').split('/').filter { it.isNotBlank() }
            val names = link.path.substringAfter('?', "").split('&').filter { it.contains('=') }.map { it.substringBefore('=') }
            Triple(link, at, names)
        }
        // How many values each place has among addresses of the same length and first part.
        val values = HashMap<String, MutableSet<String>>()
        split.forEach { (_, at, _) -> at.forEachIndexed { i, part -> values.getOrPut("${at.size}|${if (i == 0) "" else at[0]}|$i") { HashSet() }.add(part) } }
        return split.groupBy { (_, at, names) ->
            at.mapIndexed { i, part ->
                val last = i == at.lastIndex && names.none(::idName)
                val many = i > 0 && (values["${at.size}|${at[0]}|$i"]?.size ?: 0) >= 4
                if (last || many || part.any(Char::isDigit) && part.length > 2 || part.count { it == '-' } > 1) "*" else part.lowercase()
            }.joinToString("/") + if (names.any(::idName)) "?" + names.filter(::idName).sorted().joinToString("&") else ""
        }.map { (shape, all) -> Family(shape, all.map { it.first }) }
    }

    // Every link whose address has the shape, where a star stands for anything.
    fun family(links: List<Link>, shape: String): Family? {
        val parts = shape.substringBefore('?').split('/')
        val names = shape.substringAfter('?', "")
        return links.filter { link ->
            val at = link.path.substringBefore('?').split('/').filter { it.isNotBlank() }
            val own = link.path.substringAfter('?', "").split('&').filter { it.contains('=') }.map { it.substringBefore('=') }.filter(::idName).sorted().joinToString("&")
            at.size == parts.size && own == names && at.indices.all { parts[it] == "*" || parts[it] == at[it].lowercase() }
        }.takeIf { it.isNotEmpty() }?.let { Family(shape, it) }
    }

    // True when folders that sound like genres are the titles themselves, since the chapters beside them carry the same name.
    fun titleFolders(page: SitePage, shape: String): Boolean {
        val all = of(page.doc)
        val names = family(all, shape)?.urls.orEmpty().map { it.substringBefore('?').substringAfterLast('/') }.filter { it.length > 3 }.distinct()
        val chapters = all.map { it.path }.filter(Words::pathLooksChapter).map { it.trimEnd('/').substringAfterLast('/') }
        return names.size >= 4 && names.count { n -> chapters.any { it.startsWith("$n-") } } > names.size * 0.6
    }

    private fun idName(name: String) = name.lowercase() in setOf("id", "mid", "cid", "manga", "title", "title_no", "titleno", "book", "series", "chapter", "ch", "chapter_id", "episode_no", "no", "sid", "novel")

    // For each link, the biggest part around it that has no other link of the family.
    fun entries(family: Collection<Link>): List<Entry> {
        val inside = IdentityHashMap<Element, HashSet<String>>()
        family.forEach { link ->
            var at: Element? = link.element
            while (at != null) {
                inside.getOrPut(at) { HashSet(2) }.add(link.url)
                at = at.parent()
            }
        }
        val seen = IdentityHashMap<Element, Boolean>()
        return family.mapNotNull { link ->
            var item = link.element
            while (true) {
                val up = item.parent() ?: break
                if (up.tagName() == "body" || up.tagName() == "html" || (inside[up]?.size ?: 0) > 1) break
                item = up
            }
            if (seen.put(item, true) != null) null else Entry(item, link)
        }
    }

    // True for the top, bottom and menus of a page, where nothing worth taking is.
    fun inFrame(e: Element): Boolean = generateSequence(e) { it.parent() }.any {
        val tag = it.tagName()
        val frame = tag == "footer" || tag == "nav" || tag == "header" && it.parents().none { p -> p.tagName() == "article" || p.tagName() == "main" } && it.selectFirst("h1") == null ||
            frameName.matches(it.id()) || it.classNames().any { c -> frameName.matches(c) }
        frame && !whole(it)
    }

    private val sizes = java.util.Collections.synchronizedMap(java.util.WeakHashMap<Element, Boolean>())

    // A menu that was never closed holds the whole page, so it is no frame then.
    private fun whole(e: Element): Boolean = sizes.getOrPut(e) { e.text().length > (e.ownerDocument()?.body()?.text()?.length ?: 0) * 0.6 }

    private val frameName = Regex("(?i)(site-)?(footer|navbar|nav|navigation|menu|main-menu|header|topbar|breadcrumbs?)")

    // The link of the family inside an item, or the item itself.
    fun inside(item: Element, urls: Set<String>): Element? = (if (item.tagName() == "a") listOf(item) else item.select("a[href]")).firstOrNull { clean(it.absUrl("href")) in urls }

    fun image(e: Element): String? = PagePick.take(e, "image")
}
