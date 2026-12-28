package com.notakari.tsukuri.core.auto

import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import com.notakari.tsukuri.core.blocks.FieldRead
import com.notakari.tsukuri.core.blocks.Fix
import com.notakari.tsukuri.core.blocks.PagePick
import kotlin.io.encoding.Base64

// The fields of a details page, with what each one gives on the first page.
class Details(val fields: List<FieldRead>, val shown: Map<String, String>, val titleFits: Boolean, val changes: Boolean)

// Reads two pages of titles beside each other. What is the same on both belongs to the site, what differs is the data.
class DetailFinder(private val pages: List<SitePage>, private val titles: List<Title>, private val shape: String? = null) {
    private val docs: List<Document> = pages.map { it.doc }
    private val home = docs.first()

    private val labels: Map<String, Regex> = mapOf(
        "author" to Regex("(?i)^(authors?|author\\(s\\)|autor(es|a)?|auteurs?|writers?|written by|story( by)?|by|mangaka|作者|autore|автор)$"),
        "artist" to Regex("(?i)^(artists?|artist\\(s\\)|artistas?|dessinateur|illustrators?|art( by)?|drawn by|художник)$"),
        "status" to Regex("(?i)^(status|estado|statut|state|publication status|publishing status|status in coo|stato|статус|状态)$"),
        "tags" to Regex("(?i)^(genres?|genre\\(s\\)|tags?|categor(y|ies|ias?)|g[ée]neros?|themes?|generi|жанры?|类型)$"),
        "altTitles" to Regex("(?i)^(alternative( titles?| names?)?|alt(ernate)?\\.? (titles?|names?)|other (titles?|names?)|associated names?|also known as|aka|synonyms?|(títulos?|nombres?) alternativos?|其他名称)$"),
        "year" to Regex("(?i)^(year|released?( date| year)?|publication( date| year)?|published( on| in)?|release date|first aired?|premiered|aired|air date|año|ano|année|jahr|год|yayın yılı)$"),
        "publisher" to Regex("(?i)^(publishers?|serialization|serialized in|magazines?|studios?|networks?|editorial|editora|издательство)$"),
        "views" to Regex("(?i)^((total )?views?|visitas|vistas|visualizações|vues|просмотры)$"),
        "rating" to Regex("(?i)^(rating|score|average( rating)?|puntuación|nota|imdb)$"),
    )

    fun find(): Details {
        val out = ArrayList<FieldRead>()
        val shown = LinkedHashMap<String, String>()
        fun put(field: FieldRead?) {
            field ?: return
            val value = value(home, field) ?: return
            out += field
            shown[field.name] = value
        }
        val title = title()
        put(title)
        put(cover())
        put(description(shown["title"].orEmpty()))
        put(labelled("author"))
        put(labelled("artist"))
        put(status())
        put(tags())
        put(labelled("altTitles")?.let(::names))
        put(labelled("year")?.let { it.copy(fixes = it.fixes + Fix("regex", "(\\d{4})")) }?.takeIf { f -> value(home, f)?.contains(Regex("(19|20)\\d{2}")) == true })
        put(labelled("publisher"))
        put(labelled("views")?.let { it.copy(fixes = it.fixes + Fix("count")) }?.takeIf { f -> value(home, f)?.any(Char::isDigit) == true })
        put(labelled("rating")?.let { it.copy(fixes = it.fixes + Fix("count")) }?.takeIf { f -> value(home, f)?.any(Char::isDigit) == true })
        MoreDetails(pages, titles, shape).find(shown.keys.toSet(), shown["image"]).forEach { f -> if (f.fields.isEmpty()) put(f) else { out += f; shown[f.name] = "${PagePick.select(home, f.css).size}" } }
        val at = out.indexOfFirst { it.name == "title" }
        if (at >= 0) out[at] = trimmed(out[at])
        val fits = title != null && docs.indices.all { i -> value(docs[i], title)?.let { Words.alike(it, titles[i].name) >= 0.6 } == true }
        val changes = docs.size < 2 || title != null && value(docs[0], title) != value(docs[1], title)
        return Details(out, shown, fits, changes)
    }

    // Fields that were already there, with the ones that read nothing on these pages taken from what was found here.
    fun mended(own: List<FieldRead>): List<FieldRead> {
        val reads = { f: FieldRead -> f.fields.isNotEmpty() || docs.any { value(it, f) != null } }
        val found = find().fields.associateBy { it.name }
        return own.map { f -> if (reads(f)) f else found[f.name] ?: f } + found.values.filter { f -> own.none { it.name == f.name } }
    }

    // Other names stand in one line, with a mark between them that no name has.
    private fun names(f: FieldRead): FieldRead {
        val text = value(home, f).orEmpty()
        val mark = listOf(";", " / ", "|", "•", "·", "、", ", ").firstOrNull { m -> docs.any { value(it, f).orEmpty().contains(m) } && (m != ", " || text.split(m).all { it.length > 3 }) }
        return if (f.many || mark == null) f else f.copy(fixes = f.fixes + Fix("split", mark))
    }

    private fun value(doc: Document, f: FieldRead): String? = (listOf(f.css) + f.or).firstNotNullOfOrNull { css ->
        val found = PagePick.select(doc, css)
        if (f.many) found.mapNotNull { PagePick.take(it, f.take, f.attr) }.joinToString(", ").ifBlank { null } else PagePick.take(found.firstOrNull(), f.take, f.attr)
    }

    private fun meta(name: String): String? = listOf("meta[property=$name]", "meta[name=$name]").firstOrNull { css -> docs.all { it.select(css).first()?.attr("content")?.isNotBlank() == true } }

    private fun title(): FieldRead? {
        val tries = home.select("h1, h2, h3, [itemprop=name], [class*=title], [class*=name]").filter { it.text().length in 1..200 && !Links.inFrame(it) }.take(60)
        val best = tries.mapNotNull { e ->
            val near = Words.alike(e.text(), titles[0].name)
            if (near < 0.5) return@mapNotNull null
            val css = Selectors.first(docs, e) { i, x -> Words.alike(x.text(), titles[i].name) >= 0.5 } ?: return@mapNotNull null
            val tag = when (e.tagName()) { "h1" -> 0.5; "h2" -> 0.25; else -> 0.0 }
            val extra = (e.text().length - titles[0].name.length).coerceAtLeast(0) / 60.0
            Triple(css, near + tag - extra, e)
        }.maxByOrNull { it.second }
        val own = best?.let { (css, _, e) -> FieldRead("title", css, if (bare(css)) "own" else "text") }
        if (own != null) return own
        val e = home.selectFirst("h1")
        if (e != null && docs.all { it.selectFirst("h1") != null } && (docs.size < 2 || docs[0].selectFirst("h1")!!.text() != docs[1].selectFirst("h1")!!.text())) return FieldRead("title", "h1", if (bare("h1")) "own" else "text")
        meta("og:title")?.let { return FieldRead("title", it, "attr", "content") }
        // Some sites only have the name beside the cover, or in what the tab of the browser says.
        val held = home.select("img[alt], a[title], [aria-label], li.active, li:last-child").filter { !Links.inFrame(it) || it.tagName() == "li" }.firstNotNullOfOrNull { e ->
            val attr = listOf("alt", "title", "aria-label").firstOrNull { Words.alike(e.attr(it), titles[0].name) >= 0.8 }
            if (attr == null && Words.alike(e.ownText().ifEmpty { e.text() }, titles[0].name) < 0.8) return@firstNotNullOfOrNull null
            val read = { x: Element -> if (attr == null) x.text() else x.attr(attr) }
            Selectors.first(docs, e) { i, x -> Words.alike(read(x), titles[i].name) >= 0.7 }?.let { css -> if (attr == null) FieldRead("title", css) else FieldRead("title", css, "attr", attr) }
        }
        // A few sites write the name in base64 and let a script turn it back.
        val coded = home.select("h1, h2, h3, [itemprop=name]").firstNotNullOfOrNull { e -> e.attributes().firstOrNull { a -> Words.alike(plain(a.value), titles[0].name) >= 0.7 }?.let { a ->
            Selectors.first(docs, e) { i, x -> Words.alike(plain(x.attr(a.key)), titles[i].name) >= 0.6 }?.let { FieldRead("title", it, "attr", a.key, fixes = listOf(Fix("base64"))) }
        } }
        return held ?: coded ?: FieldRead("title", "title").takeIf { f -> docs.indices.all { Words.alike(value(docs[it], f).orEmpty(), titles[it].name) >= 0.5 } }
    }

    private fun plain(text: String): String = if (text.length < 8 || !Regex("[A-Za-z0-9+/=]+").matches(text)) "" else runCatching { Base64.decode(text).decodeToString() }.getOrDefault("")

    // Marks like New or Hot stand inside the name on some pages, so the text without them is read where it fits as well.
    private fun bare(css: String): Boolean = docs.withIndex().all { (i, doc) ->
        val e = PagePick.select(doc, css).firstOrNull() ?: return@all i > 0
        e.ownText().isNotBlank() && Words.alike(e.ownText(), titles[i].name) >= Words.alike(e.text(), titles[i].name)
    }

    // Words all title pages put before or after the name, like the kind of the thing or the name of the site.
    private fun trimmed(f: FieldRead): FieldRead {
        val all = docs.map { value(it, f).orEmpty() }
        if (all.size < 2 || all[0] == all[1]) return f
        val before = all[0].commonPrefixWith(all[1]).let { it.take(it.lastIndexOf(' ') + 1) }
        val after = all[0].commonSuffixWith(all[1]).let { it.drop(it.indexOf(' ').takeIf { i -> i >= 0 } ?: it.length) }
        val names = titles.take(2).map { it.name }
        val fixes = listOfNotNull(
            before.trim().takeIf { it.isNotEmpty() && names.none { n -> n.startsWith(it, true) } }?.let { Fix("after", it) },
            after.takeIf { it.isNotBlank() && names.none { n -> n.endsWith(it, true) } }?.let { Fix("before", it.trimEnd()) },
        )
        return f.copy(fixes = f.fixes + fixes)
    }

    private fun file(url: String?): String = url.orEmpty().substringBefore('?').substringAfterLast('/').substringBeforeLast('.').replace(Regex("[-_]?\\d{2,4}x\\d{2,4}$|[-_](\\d{3,4}w?|thumb|small|medium|large|cover)$"), "").lowercase()

    private fun cover(): FieldRead? {
        val images = home.select("img").filter { !Links.inFrame(it) && Links.image(it) != null }
        val known = file(titles[0].image)
        val og = meta("og:image")
        val whole = { url: String? -> url.orEmpty().substringBefore('?').let { if ("://" in it) Links.path(it) else it }.trimStart('/', '.') }
        val same = images.firstOrNull { titles[0].image != null && whole(Links.image(it)) == whole(titles[0].image) }
            ?: images.firstOrNull { known.isNotEmpty() && known != "cover" && known != "image" && file(Links.image(it)) == known }
            ?: images.firstOrNull { og != null && file(Links.image(it)) == file(home.selectFirst(og)?.attr("content")) }
            ?: images.firstOrNull { Words.alike(it.attr("alt"), titles[0].name) >= 0.8 }
        val css = same?.let { e -> Selectors.first(docs, e) { i, x -> Links.image(x) != null && (i == 0 && x === e || i > 0 && Links.image(x) != Links.image(e)) } }
        if (css != null) return FieldRead("image", css, "image", fixes = listOf(Fix("absolute")))
        return og?.let { FieldRead("image", it, "attr", "content", fixes = listOf(Fix("absolute"))) }
    }

    private fun description(title: String): FieldRead? {
        val hint = Regex("(?i)desc|summary|synop|excerpt|about|story|plot|overview|sinopsis|resumen|intro")
        val other = docs.getOrNull(1)?.body()?.text().orEmpty()
        val best = home.body().select("div, p, section, article, span, blockquote, td, dd").asSequence()
            .filter { e -> !Links.inFrame(e) && e.text().length in 50..6000 }
            .filter { e -> e.select("h1, img, form, li a, table").isEmpty() && e.select("a[href]").sumOf { it.text().length } < e.text().length * 0.3 }
            .mapNotNull { e ->
                val text = e.text()
                if (other.contains(text.take(120))) return@mapNotNull null
                val name = "${e.className()} ${e.id()} ${e.attr("itemprop")}"
                val near = e.parent()?.let { "${it.className()} ${it.id()}" }.orEmpty()
                var score = minOf(text.length, 700) / 700.0
                if (hint.containsMatchIn(name)) score += 1.0 else if (hint.containsMatchIn(near)) score += 0.6
                if (e.attr("itemprop") == "description") score += 1
                if (Regex("(?i)comment|review|footer|cookie|disclaimer|notice|reply").containsMatchIn("$name $near")) score -= 1.5
                if (Words.looksChapter(text) && Words.date.containsMatchIn(text)) score -= 0.6
                if (title.isNotBlank() && text.startsWith("Read ") && text.contains("online", true)) score -= 0.8
                e to score
            }.sortedByDescending { it.second }.take(8)
            .firstNotNullOfOrNull { (e, _) -> Selectors.first(docs, e) { i, x -> x.text().length >= 20 && (i > 0 || x === e) }?.let { it to e } }
        val whole = best?.first
        val some = if (whole == null) sometimes(hint) else null
        val described = meta("og:description") ?: meta("description")
        return when {
            whole != null && ":nth" !in whole -> FieldRead("desc", whole)
            described != null && docs.map { it.selectFirst(described)?.attr("content") }.let { it.size < 2 || it[0] != it[1] } -> FieldRead("desc", described, "attr", "content")
            whole != null -> FieldRead("desc", whole)
            some != null -> FieldRead("desc", some)
            else -> null
        }
    }

    // The text of this page when the other title has none at all.
    private fun sometimes(hint: Regex): String? = home.body().select("p, div, span").filter { e ->
        !Links.inFrame(e) && e.text().length in 80..6000 && e.select("h1, img, form, li, table, p, div").all { it === e } && e.select("a[href]").sumOf { it.text().length } < e.text().length * 0.3
    }.sortedByDescending { e -> minOf(e.text().length, 700) / 700.0 + if (hint.containsMatchIn("${e.className()} ${e.parent()?.className()}")) 1.0 else 0.0 }.take(3).firstNotNullOfOrNull { e ->
        Selectors.first(listOf(home), e) { _, x -> x === e }?.takeIf { css -> ":nth" !in css && ('.' in css || '#' in css) && docs.drop(1).all { d -> (d.selectFirst(css)?.text()?.length ?: 99) >= 20 } }
    }

    // A value beside a word like Author or Status. The selector holds on to the word, so another order of the rows does not matter.
    private fun labelled(name: String): FieldRead? {
        val label = labels.getValue(name)
        val word = { text: String -> text.trim().trimEnd(':', '：', '-', ' ').trim() }
        val spots = home.body().select("*").filter { e -> !Links.inFrame(e) && e.ownText().isNotBlank() && (label.matches(word(e.ownText())) || e.ownText().contains(':') && label.matches(word(e.ownText().substringBefore(':')))) }
        spots.firstNotNullOfOrNull { role(name, it) }?.let { return it }
        for (e in spots.take(5)) {
            val text = word(e.ownText().substringBefore(':'))
            val tries = ArrayList<FieldRead>()
            val inline = e.ownText().substringAfter(':', "").trim()
            val many = name == "tags"
            // A value in the same line as its word is the value. What comes after the line is something else.
            e.nextElementSibling()?.takeIf { it.text().isNotBlank() && inline.isBlank() }?.let { next ->
                val spot = "${PagePick.simple(e)}:contains($text) + ${next.tagName()}"
                if (next.select("a").isNotEmpty()) tries += FieldRead(name, "$spot a", many = many)
                if (next.tagName() == "a" && many) tries += FieldRead(name, "${PagePick.simple(e)}:contains($text) ~ a", many = true)
                if (next.tagName() == "a" && many) tries += FieldRead(name, "${PagePick.simple(e.parent()!!)}:has(> ${PagePick.simple(e)}:contains($text)) > a", many = true)
                tries += FieldRead(name, spot)
            }
            val rows = generateSequence(e) { it.parent() }.take(3).filter { it.tagName() != "body" }.toList()
            rows.forEach { row ->
                val css = "${PagePick.simple(row)}:contains($text)"
                if (row.select("a").isNotEmpty()) tries += FieldRead(name, "$css a", many = many)
                if (!many || inline.isNotBlank()) tries += FieldRead(name, css, fixes = listOf(Fix("after", if (row.text().contains("$text:")) "$text:" else text)))
            }
            val wanted = when {
                inline.isNotBlank() -> inline
                else -> e.nextElementSibling()?.text()?.trim().orEmpty().ifBlank { rows.getOrNull(1)?.text()?.substringAfter(text)?.trim(':', ' ').orEmpty() }
            }
            tries.firstOrNull { f -> fits(f, wanted, name) }?.let { f -> return when {
                name == "status" -> f.copy(fixes = f.fixes + Fix("status"))
                many && !f.many && f.css.substringAfterLast(' ') == "a" -> f.copy(many = true)
                many && !f.many -> f.copy(many = true, fixes = f.fixes + Fix("split", ","))
                else -> f
            } }
        }
        return null
    }

    // A person with the role after the name, such as a name and a small Author under it.
    private fun role(name: String, e: Element): FieldRead? {
        if (name !in setOf("author", "artist") || e.nextElementSibling() != null || ':' in e.ownText()) return null
        val row = e.parent() ?: return null
        val before = e.previousElementSiblings().firstOrNull { it.text().length in 2..60 && it.text().any(Char::isLetter) } ?: return null
        val css = "${PagePick.simple(row)}:has(> ${PagePick.simple(e)}:contains(${e.ownText().trim()})) > ${PagePick.simple(before)}"
        val f = FieldRead(name, css)
        return f.takeIf { '.' in PagePick.simple(e) && value(home, f)?.endsWith(before.text()) == true && before.text().trim().length > 2 }
    }

    private fun fits(f: FieldRead, wanted: String, name: String): Boolean {
        if (wanted.isBlank()) return false
        return docs.withIndex().all { (i, doc) ->
            val raw = value(doc, f) ?: return@all i > 0 && name != "status"
            val got = f.fixes.firstOrNull { it.kind == "after" }?.let { raw.substringAfter(it.a, raw).trim() } ?: raw
            if (got.length > (when (name) { "tags" -> 700; "altTitles" -> 500; else -> 90 })) return@all false
            i > 0 || if (name == "tags") got.isNotBlank() else Words.alike(got, wanted) > 0.5 && got.length <= wanted.length + 5
        }
    }

    private fun status(): FieldRead? {
        labelled("status")?.let { return it }
        val e = home.body().select("*").firstOrNull { !Links.inFrame(it) && it.ownText().length < 24 && Words.status.matches(it.ownText()) } ?: return null
        val css = Selectors.first(docs, e) { _, x -> Words.status.matches(x.text()) } ?: return null
        return FieldRead("status", css, fixes = listOf(Fix("status")))
    }

    private fun tags(): FieldRead? {
        val genre = Regex("(?i)/(genres?|tags?|categor(y|ies)|themes?|generos?)[/=]|[?&](genres?|tags?|category)\\w*(\\[\\]|%5B%5D)?=|/(manga|comics?|novel|book)-(genre|category)/")
        val menu = docs.getOrNull(1)?.let { Links.of(it).count { l -> genre.containsMatchIn(l.path) } } ?: 0
        val links = Links.of(home).filter { genre.containsMatchIn(it.path) && !Links.inFrame(it.element) && it.element.text().length in 2..32 }
        val box = links.groupBy { it.element.parents().firstOrNull { p -> p.select("a[href]").size > 1 } ?: it.element.parent()!! }.values.filter { it.size in 1..25 }.maxByOrNull { it.size }
        if (box != null) {
            val items = box.map { it.element }
            val fit = Selectors.forItems(home, items)
            if (fit != null && fit.bad == 0 && docs.drop(1).all { d -> PagePick.select(d, fit.css).size < 40 }) return FieldRead("tags", fit.css, many = true)
            if (menu < 40) {
                val piece = genre.find(box.first().path)!!.value
                if (links.size == box.size) return FieldRead("tags", "a[href*=\"$piece\"]", many = true)
            }
        }
        return labelled("tags")
    }
}
