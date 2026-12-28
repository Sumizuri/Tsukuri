package com.notakari.tsukuri.core.auto

import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import com.notakari.tsukuri.core.blocks.FieldRead
import com.notakari.tsukuri.core.blocks.Fix
import com.notakari.tsukuri.core.blocks.PagePick

// The fields of a list that not every site has. Each is taken only when most items agree on it.
object MoreFields {
    private val ageWord = Regex("(?i)^\\W*(18\\s*\\+|r-?18|adults?( only)?|mature|nsfw|16\\s*\\+|17\\s*\\+|erotica|hentai)\\W*$")
    private val lengthWord = Regex("(?i)^\\d{1,3}:\\d{2}(:\\d{2})?$|^\\d+\\s*(m|min|mins|minutes)$|^\\d+\\s*h(ours?)?\\s*\\d+\\s*m\\w*$")
    private val groupWord = Regex("(?i)group|scanlat|team|translat|uploader|fansub")
    private val rateWord = Regex("(?i)(^|[-_\\s])(ratings?|scores?|rate|stars?|imdb)($|[-_\\s])")
    private val lockWord = Regex("(?i)^(?!.*unlock)(.*[-_])?(locks?|locked|paid|premium|coins?|vip)([-_].*)?$")

    fun title(readers: List<Reader>): List<FieldRead> {
        val texts = readers.filter { it.take == "text" || it.take == "own" }
        val status = texts.filter { r -> r.covers >= 0.6 && r.filled.count { Words.status.matches(it) } >= r.filled.size * 0.8 }.minByOrNull { it.css.length }
        val rating = texts.filter { r -> r.covers >= 0.5 && rated(r.sample) && r.filled.all { (Regex("^\\W*(\\d{1,2}([.,]\\d+)?)(\\s*/\\s*\\d+)?\\W*$").find(it)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull() ?: 99.0) <= 10.0 } }.minByOrNull { it.css.length }
        val age = texts.filter { r -> r.css.contains('.') && r.filled.isNotEmpty() && r.filled.all { ageWord.matches(it) } }.maxByOrNull { it.covers }
        return listOfNotNull(status?.field("status", Fix("status")), rating?.field("rating", Fix("count")), age?.field("ageRating", Fix("age")))
    }

    private fun rated(e: Element): Boolean = generateSequence(e) { it.parent() }.take(2).any { rateWord.containsMatchIn(it.className()) }

    fun chapter(items: List<Element>, readers: List<Reader>, name: Reader?): List<FieldRead> {
        val texts = readers.filter { it.take == "text" || it.take == "own" }
        val names = name?.filled.orEmpty()
        val most = { r: Regex -> names.isNotEmpty() && names.count { r.containsMatchIn(it) } >= names.size * 0.6 }
        val group = group(texts)?.takeIf { it !== name }
        val length = length(texts)
        val picture = ItemFields.cover(readers)?.copy(name = "thumbnail")
        return listOfNotNull(
            group?.field("group"),
            name?.takeIf { most(Regex("(?i)\\bvol(ume)?\\.?\\s*\\d")) }?.field("volume", Fix("regex", "[Vv][Oo][Ll](?:[Uu][Mm][Ee])?\\.?\\s*(\\d+)")),
            name?.takeIf { most(Regex("\\b[Ss](eason)?\\s*\\d+")) }?.field("season", Fix("regex", "\\b[Ss](?:eason)?\\s*(\\d+)")),
            length?.field("duration", Fix("length")),
            picture,
            locked(items),
        )
    }

    fun group(readers: List<Reader>): Reader? = readers.filter { r -> (r.take == "text" || r.take == "own") && r.covers >= 0.4 && r.filled.all { it.length in 2..60 && !Words.date.containsMatchIn(it) && !Words.looksChapter(it) } && (groupWord.containsMatchIn(r.sample.className()) || groupWord.containsMatchIn(r.sample.attr("href"))) }.maxByOrNull { it.covers }

    fun length(readers: List<Reader>): Reader? = readers.filter { r -> (r.take == "text" || r.take == "own") && r.covers >= 0.6 && r.filled.all { lengthWord.matches(it) } }.minByOrNull { it.css.length }

    // A mark that only some chapters have, by a class that says so or by a drawn lock.
    private fun locked(items: List<Element>): FieldRead? {
        if (items.size < 2) return null
        val own = items.count { i -> i.classNames().any(lockWord::matches) }
        if (own in 1 until items.size) {
            val name = items.firstNotNullOf { i -> i.classNames().firstOrNull(lockWord::matches) }
            return FieldRead("locked", "", "attr", "class", fixes = listOf(Fix("regex", "(?:^|\\s)(" + name.replace(Regex("([^\\w-])"), "\\\\$1") + ")(?:\\s|$)")))
        }
        val names = items.flatMap { i -> i.getAllElements().drop(1).flatMap { it.classNames() }.filter(lockWord::matches).distinct() }.groupingBy { it }.eachCount()
        val css = names.entries.filter { it.value < items.size }.maxByOrNull { it.value }?.key ?: return null
        return FieldRead("locked", ".$css", "attr", "class")
    }
}

// What a details page has besides the main fields: a rating, an age, a wide picture, the people in it, and titles like it.
class MoreDetails(private val pages: List<SitePage>, private val titles: List<Title>, private val shape: String?) {
    private val docs: List<Document> = pages.map { it.doc }
    private val home = docs.first()

    fun find(have: Set<String>, cover: String?): List<FieldRead> = listOfNotNull(
        rating().takeIf { "rating" !in have }, age(), banner(cover), related(), cast(),
    )

    private fun inCard(e: Element): Boolean = generateSequence(e) { it.parent() }.take(6).any { p -> p.select("a[href]").count { a -> Links.clean(a.absUrl("href")).let { it != Links.clean(pages[0].url) && shape != null && Links.families(Links.of(home)).any { f -> f.shape == shape && it in f.urls } } } == 1 && p.selectFirst("h1") == null }

    private fun rating(): FieldRead? {
        val number = Regex("^\\W*(\\d{1,2}([.,]\\d+)?)(\\s*/\\s*\\d+)?\\W*$")
        val marked = home.select("[itemprop=ratingValue]").firstOrNull()
        if (marked != null) return if (marked.hasAttr("content")) FieldRead("rating", "[itemprop=ratingValue]", "attr", "content", fixes = listOf(Fix("count"))) else FieldRead("rating", "[itemprop=ratingValue]", fixes = listOf(Fix("count")))
        val e = home.body().select("[class*=rat], [class*=score], [class*=star]").firstOrNull { e ->
            !Links.inFrame(e) && Regex("(?i)(^|[-_\\s])(ratings?|scores?|stars?)($|[-_\\s])").containsMatchIn(e.className()) && (number.find(e.text())?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull() ?: 0.0).let { it > 0 && it <= 10 } && !inCard(e)
        } ?: return null
        val css = Selectors.first(docs, e) { _, x -> number.matches(x.text()) } ?: return null
        return FieldRead("rating", css, fixes = listOf(Fix("count")))
    }

    private fun age(): FieldRead? {
        val word = Regex("(?i)^\\W*(18\\s*\\+|r-?18|adults? only|nsfw|16\\s*\\+|17\\s*\\+)\\W*$")
        val e = docs.firstNotNullOfOrNull { d -> d.body().select("span, div, b, i, em, strong, a, p, td, dd").firstOrNull { !Links.inFrame(it) && it.ownText().length < 14 && word.matches(it.ownText()) && PagePick.classes(it).isNotEmpty() && (shape == null || it.parents().take(3).none { p -> p.tagName() == "a" }) } } ?: return null
        return FieldRead("ageRating", "${PagePick.simple(e)}:contains(${e.ownText().trim()})", fixes = listOf(Fix("age")))
    }

    private fun banner(cover: String?): FieldRead? {
        val name = Regex("(?i)(^|[-_\\s])(banner|backdrop|hero|cover-?bg|bg-?cover|background|jumbotron|wallpaper)($|[-_\\s])")
        val address = { e: Element -> (if (e.tagName() == "img") Links.image(e) else null) ?: Regex("url\\(['\"]?([^'\")]+)").find(e.attr("style"))?.groupValues?.get(1) }
        val e = home.body().select("img, [style*=url]").firstOrNull { e -> generateSequence(e) { it.parent() }.take(3).any { name.containsMatchIn(it.className() + " " + it.id()) } && address(e)?.let { a -> a.substringBefore('?').substringAfterLast('/') != cover.orEmpty().substringBefore('?').substringAfterLast('/') && !a.startsWith("data:") } == true && !Links.inFrame(e) } ?: return null
        val css = Selectors.first(docs, e) { i, x -> address(x) != null && (i == 0 || address(x) != address(e)) } ?: return null
        return if (e.tagName() == "img") FieldRead("banner", css, "image", fixes = listOf(Fix("absolute"))) else FieldRead("banner", css, "attr", "style", fixes = listOf(Fix("regex", "url\\(['\"]?([^'\")]+)"), Fix("absolute")))
    }

    // A list of other titles that changes from title to title. What every page shows belongs to the site.
    private fun related(): FieldRead? {
        if (shape == null || pages.size < 2) return null
        val other = Links.families(Links.of(docs[1])).firstOrNull { it.shape == shape }?.urls.orEmpty()
        val list = TitleLists.find(pages[0], shape).firstOrNull { l ->
            val own = l.titles.filter { it.url != titles[0].url }
            own.size >= 3 && own.count { it.url !in other } > own.size * 0.6 && l.fields.any { it.name == "image" } && PagePick.select(docs[1], l.css).isNotEmpty()
        } ?: return null
        return FieldRead("related", list.css, many = true, fields = list.fields.filter { it.name in setOf("mangaId", "title", "image") })
    }

    private fun cast(): FieldRead? {
        val word = Regex("(?i)^\\W*(cast|main cast|casts?( and crew)?|characters?|actors?|starring|voice actors?|elenco|personajes|reparto)\\W*$")
        val head = home.body().select("h2, h3, h4, h5, strong, b, span, div, dt").firstOrNull { word.matches(it.ownText()) && !Links.inFrame(it) } ?: return null
        val box = generateSequence(head) { it.parent() }.take(3).mapNotNull { it.nextElementSibling() }.firstOrNull { it.select("img").size >= 2 } ?: return null
        val item = PagePick.repeating(box.selectFirst("img") ?: return null)?.first ?: return null
        val css = PagePick.listSelector(home, item)
        val items = PagePick.select(home, css)
        if (items.size !in 2..80 || items.any { it !in box.getAllElements() }) return null
        val readers = ItemFields.readers(items).filter { it.take == "text" || it.take == "own" }.filter { it.covers >= 0.8 && it.filled.all { t -> t.length in 2..60 } && it.sample.children().none { c -> c.text().isNotBlank() } }
        val name = readers.firstOrNull() ?: return null
        val role = readers.firstOrNull { it !== name && it.css != name.css }
        return FieldRead("cast", css, many = true, fields = listOfNotNull(name.field("name"), ItemFields.cover(ItemFields.readers(items)), role?.field("role")))
    }
}
