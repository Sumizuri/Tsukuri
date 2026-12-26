package com.notakari.tsukuri.core.auto

import com.notakari.tsukuri.core.blocks.Block
import com.notakari.tsukuri.core.blocks.Dig
import com.notakari.tsukuri.core.blocks.FieldRead
import com.notakari.tsukuri.core.blocks.Fix
import com.notakari.tsukuri.core.blocks.Keep
import com.notakari.tsukuri.core.blocks.MakeValues
import com.notakari.tsukuri.core.blocks.PagePick
import com.notakari.tsukuri.core.blocks.Prose
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jsoup.nodes.Element
import java.util.IdentityHashMap

// One way to read a chapter: the blocks, how many pictures or letters it gives, and whether it is text.
class Reading(val blocks: List<Block>, val title: String, val count: Int, val text: Boolean, val score: Double, val sample: List<String>, val all: List<String> = emptyList(), val video: Boolean = false)

// Finds what a chapter page is for: its pictures, in the page or in its scripts, the text of a novel, or a video.
class ReadFinder(private val page: SitePage, private val other: SitePage?) {
    private val picture = Regex("(?i)\\.(jpe?g|png|webp|avif|gif)(\\?|$)")

    fun find(): List<Reading> = listOfNotNull(images().takeIf { !watched }, scripts().takeIf { !watched }, prose().takeIf { !watched }, VideoFinder(page, other).find() ?: player().takeIf { watched && page.browser }).sortedByDescending { it.score }

    // A player that stays empty until a person presses play. The check of the made source presses it.
    private fun player() = Reading(listOf(com.notakari.tsukuri.core.blocks.Streams()), "The player once play is pressed", 1, false, 1.0, emptyList(), video = true)

    // A page with a player on it is there to watch, so the covers and comments around it are not what is looked for.
    private val watched: Boolean by lazy {
        !Regex("(?i)\\b(read|manga|manhwa|manhua|novel|leer|chapter|raw|scan)").containsMatchIn(page.doc.title()) && (Regex("(?i)^/(movies?|films?|tv-?shows?|tv|peliculas?)/").containsMatchIn(Links.path(page.url)) ||
            Regex("(?i)\\b(watch|episode|anime|stream(ing)?|online subtitulado|episodio)\\b").containsMatchIn(page.doc.title()) && page.doc.select("video, #player, #video-player, .video-player, #media-player, .player-container, [id^=player], [class*=player-frame]").isNotEmpty())
    }

    private fun address(e: Element): Pair<String, String>? {
        val lazy = PagePick.take(e, "image")
        val odd = e.attributes().firstOrNull { it.key.startsWith("data-") && it.key !in PagePick.lazyNames && picture.containsMatchIn(it.value) }
        return when {
            odd != null && (lazy == null || lazy.startsWith("data:") || !picture.containsMatchIn(lazy) || Regex("(?i)load|spin|blank|placeholder|pixel").containsMatchIn(lazy)) -> odd.key to odd.value.trim()
            lazy != null && !lazy.startsWith("data:") && !lazy.startsWith("blob:") -> "" to lazy
            else -> null
        }
    }

    private fun images(): Reading? {
        val shared = other?.doc?.select("img")?.mapNotNullTo(HashSet()) { address(it)?.second }.orEmpty()
        val found = page.doc.select("img").mapNotNull { e -> address(e)?.let { Triple(e, it.first, it.second) } }
            .filter { (e, _, url) -> url !in shared && !Links.inFrame(e) && !Regex("(?i)logo|avatar|icon|banner|gravatar|emoji").containsMatchIn(url.substringAfterLast('/') + " " + e.className()) }
            // A picture that leads to another page of the site is a cover, unless it leads to the next page of this chapter.
            .filter { (e, _, _) -> e.parents().firstOrNull { it.tagName() == "a" }?.let { a -> Words.pathHint(Links.path(a.absUrl("href"))) <= 0 || Links.clean(a.absUrl("href")).startsWith(Links.clean(page.url)) || Words.pathLooksChapter(a.attr("href")) } != false }
        if (found.isEmpty()) return null
        val inside = IdentityHashMap<Element, Int>()
        found.forEach { (e, _, _) -> e.parents().forEach { inside.merge(it, 1, Int::plus) } }
        val hint = Regex("(?i)read|page|chapter|viewer|content|image|comic|strip|canvas")
        val boxes = inside.entries.filter { it.key.tagName() !in setOf("html") }
        val most = boxes.maxOf { it.value }
        // The smallest part that still has nearly all of them.
        val box = boxes.filter { it.value >= maxOf(1.0, most * 0.85) }.minBy { it.key.allElements.size }.key
        val mine = found.filter { (e, _, _) -> e.parents().any { it === box } }
        val attr = mine.groupingBy { it.second }.eachCount().maxBy { it.value }.key
        val css = Selectors.forItems(page.doc, mine.map { it.first })?.takeIf { it.missed == 0 && it.bad == 0 }?.css ?: (PagePick.first(page.doc, box) + " img")
        val got = PagePick.select(page.doc, css)
        val every = got.mapNotNull { if (attr.isEmpty()) PagePick.take(it, "image") else it.attr(attr) }
        val urls = every.distinct()
        if (urls.isEmpty()) return null
        // Two ways to read on one page show every picture twice.
        val twice = every.size > urls.size
        val read = FieldRead("value", css, if (attr.isEmpty()) "image" else "attr", attr, true, listOf(Fix("absolute")))
        val works = other == null || PagePick.select(other.doc, css).isNotEmpty()
        val counted = urls.count { Regex("\\d").containsMatchIn(it.substringAfterLast('/')) }.toDouble() / urls.size
        val named = box.parents().take(2).plus(box).any { hint.containsMatchIn(it.className() + " " + it.id()) }
        val score = minOf(urls.size, 30) / 10.0 + counted + (if (named) 0.8 else 0.0) + (if (works) 0.6 else -1.0) - (if (urls.size < 3) 1.0 else 0.0)
        return Reading(listOfNotNull(MakeValues(read = read), Keep(test = "unique").takeIf { twice }), "The pictures in $css", urls.size, false, score, urls.take(3), urls)
    }

    // The pages out of the data a site sent for this chapter. call is the address the data came from, with {chapter} in it.
    fun data(answer: SitePage, second: SitePage?, call: List<Block>): Reading? {
        val root = JsonLook.parse(answer.text) ?: return null
        val named = Regex("(?i)(^|\\.)(image|img|url|src|page|file|path|link|original)(_?(url|src|path|link|original))?$")
        return JsonLook.arrays(root).mapNotNull { (path, list) ->
            val rows = list.map { e -> (e as? JsonPrimitive)?.contentOrNull?.let { mapOf("" to it) } ?: (e as? JsonObject)?.let { JsonLook.flat(it) }.orEmpty() }
            if (rows.size < 2) return@mapNotNull null
            val key = rows.first().keys.filter { k ->
                val all = rows.mapNotNull { it[k] }
                all.size == rows.size && all.distinct().size == all.size && all.all { Regex("^(https?:)?/[^\\s]+$").containsMatchIn(it) } && (all.all(picture::containsMatchIn) || named.containsMatchIn(k)) && !Regex("(?i)thumb|avatar|small|blur").containsMatchIn(k)
            }.minByOrNull { k -> if (named.containsMatchIn(k)) 0 else 1 } ?: return@mapNotNull null
            val at = if (key.isEmpty()) path else "$path.*.$key"
            if (second != null && JsonLook.parse(second.text)?.let { JsonLook.arrays(it) }?.none { it.first == path && it.second != list } == true) return@mapNotNull null
            // Addresses without a host belong to the site that answered.
            val host = answer.url.substringBefore("://") + "://" + answer.url.substringAfter("://").substringBefore('/')
            val fixes = if (rows.first()[key].orEmpty().startsWith("http")) emptyList() else listOf(Fix("fill", "$host{}"))
            val urls = rows.map { r -> r[key].orEmpty().let { if (it.startsWith("http")) it else host + it } }
            Reading(call + MakeValues(read = FieldRead("value", at, many = true, fixes = fixes)), "The pages in a call of the site", urls.size, false, minOf(urls.size, 30) / 10.0 + 2.0, urls.take(3), urls)
        }.maxByOrNull { it.count }
    }

    private fun clean(text: String) = text.replace("\\/", "/").replace("\\u002F", "/").replace("\\u002f", "/")

    private fun scripts(): Reading? {
        val best = page.doc.select("script").map { it.data() }.filter { it.length > 60 }.mapNotNull { script ->
            JsonLook.starts(script).mapNotNull { (mark, value) ->
                val spot = JsonLook.pictures(value, picture) ?: return@mapNotNull null
                val unique = page.text.indexOf(mark).let { it >= 0 && page.text.indexOf(mark) == page.text.indexOf(script).let { at -> if (at < 0) it else at + script.indexOf(mark) } }
                val works = other == null || JsonLook.at(other.text, mark)?.let { JsonLook.pictures(it, picture)?.path } == spot.path
                if (!unique || !works) null else spot to mark
            }.maxByOrNull { it.first.urls.size }
        }.maxByOrNull { it.first.urls.size }
        if (best != null && best.first.urls.size >= 2) {
            val (spot, mark) = best
            val blocks = listOf(Dig(kind = "json", mark = mark, path = spot.path), MakeValues(read = FieldRead("value", "", many = true, fixes = listOf(Fix("absolute")))))
            val plain = if (spot.field.isEmpty()) blocks else listOf(blocks[0], com.notakari.tsukuri.core.blocks.MakeList(css = "", fields = listOf(FieldRead("url", spot.field, fixes = listOf(Fix("absolute"))))))
            return Reading(plain, "The picture list in the page's scripts", spot.urls.size, false, minOf(spot.urls.size, 30) / 10.0 + 1.6, spot.urls.take(3))
        }
        val all = Regex("(?i)(?:https?:)?//[^\\s\"'<>\\\\)]+").findAll(clean(page.doc.select("script").joinToString("\n") { it.data() })).map { it.value }
            .filter { picture.containsMatchIn(it) }.distinct().toList()
        val shared = other?.let { clean(it.text) }.orEmpty()
        val fresh = all.filterNot { it in shared }
        val folder = fresh.groupBy { it.substringBeforeLast('/') }.maxByOrNull { it.value.size } ?: return null
        if (folder.value.size < 3) return null
        val host = folder.key.substringAfter("//").substringBefore('/')
        val blocks = listOf(Dig(kind = "addresses", mark = host, path = "(?:jpe?g|png|webp|avif)"))
        return Reading(blocks, "Every picture address in the page's scripts", folder.value.size, false, minOf(folder.value.size, 30) / 10.0 + 0.4, folder.value.take(3))
    }

    private fun prose(): Reading? {
        val near = page.doc.body().select("div, article, section, main, td").filter { !Links.inFrame(it) }.maxByOrNull { own(it) - comment(it) } ?: return null
        val e = if (own(near) >= 500) near else spread() ?: return null
        val many = { x: Element -> if (e === near) own(x) else x.select("p").sumOf { it.text().length } }
        val size = many(e)
        val pages = listOfNotNull(page.doc, other?.doc)
        val css = Selectors.first(pages, e) { i, x -> if (i == 0) x === e else many(x) > 200 && x.text().take(300) != e.text().take(300) } ?: Selectors.first(listOf(page.doc), e) { _, x -> x === e } ?: return null
        val drop = e.select("[class*=share], [class*=advert], [class*=ads], [class*=nav], [class*=button], [class*=comment], form, iframe").map { PagePick.simple(it) }.filter { '.' in it }.distinct().take(5).joinToString(", ")
        return Reading(listOf(Prose(css = css, drop = drop)), "The text in $css", size, true, minOf(size, 6000) / 1000.0 - 0.5, listOf(e.text().take(160)))
    }

    // Paragraphs that each sit deep in parts of their own. The smallest part with nearly all of them is the text.
    private fun spread(): Element? {
        val lines = page.doc.body().select("p").filter { p -> p.text().length > 30 && !Links.inFrame(p) && comment(p) == 0 && p.select("a").sumOf { it.text().length } < p.text().length / 2 }
        val whole = lines.sumOf { it.text().length }
        if (lines.size < 6 || whole < 800) return null
        val inside = IdentityHashMap<Element, Int>()
        lines.forEach { p -> p.parents().forEach { inside.merge(it, p.text().length, Int::plus) } }
        return inside.entries.filter { it.value >= whole * 0.8 && it.key.tagName() !in setOf("html", "body") }.minByOrNull { it.key.allElements.size }?.key
    }

    // The letters of a part. Some sites wrap every paragraph in a part of its own, so many alike ones in a row count too.
    private fun own(e: Element): Int = lines(e) + e.children().filter { it.tagName() == "div" || it.tagName() == "section" }.groupBy { it.className() }.values.filter { it.size >= 5 }.sumOf { all -> all.sumOf { lines(bare(it)) } }

    // What is left once the parts around it that hold nothing else are taken away.
    private fun bare(e: Element): Element = generateSequence(e) { x -> x.children().singleOrNull()?.takeIf { x.ownText().isBlank() && it.tagName() == "div" } }.take(5).last()

    private fun lines(e: Element): Int = e.children().filter { it.tagName() in setOf("p", "blockquote", "span", "em", "i", "b", "strong") }.sumOf { p -> p.text().length - p.select("a").sumOf { it.text().length } } + e.ownText().length

    private fun comment(e: Element): Int = if (generateSequence(e) { it.parent() }.any { Regex("(?i)comment|review|disqus|footer|cookie").containsMatchIn(it.className() + " " + it.id()) }) 5000 else 0
}
