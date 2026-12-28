package com.notakari.tsukuri.core.blocks

import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// What a click did: the new blocks and a short line to show, or only the line when the click did not fit.
class Answer(val chain: List<Block>?, val said: String)

// One question Tsukuri asks about the page, like "Click the title of any result", and what a click on it does.
class Ask(
    val id: String,
    val prompt: String,
    val optional: Boolean,
    val done: (RunOutcome?, List<Block>, Document?) -> Boolean,
    val take: (Document, Element, List<Block>) -> Answer,
)

// Reads what a run gave, for the questions and the guide.
object Got {
    fun results(out: RunOutcome?): List<JsonObject> = when (val v = out?.result) {
        is JsonObject -> (v["results"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        is JsonArray -> v.mapNotNull { it as? JsonObject }
        else -> emptyList()
    }

    fun info(out: RunOutcome?): JsonObject? = (out?.result as? JsonObject)?.get("mangaInfo") as? JsonObject

    fun pages(out: RunOutcome?): Int = ((out?.result as? JsonObject)?.get("pages") as? JsonArray)?.size ?: 0

    // The genres or orders a source gives, by their id.
    fun options(out: RunOutcome?): List<Pick> = results(out).mapNotNull { o -> Pick((o["id"] as? JsonPrimitive)?.content ?: return@mapNotNull null, (o["label"] as? JsonPrimitive)?.content.orEmpty()) }

    fun videos(out: RunOutcome?): List<JsonObject> = results(out)

    fun has(o: JsonObject?, key: String) = (o?.get(key) as? JsonPrimitive)?.content?.isNotBlank() == true || (o?.get(key) as? JsonArray)?.isNotEmpty() == true
}

object Asks {
    fun forMethod(method: Method): List<Ask> = when (method) {
        Method.Search -> search
        Method.Details -> details
        Method.Chapters -> chapters
        Method.Pages -> pages
        Method.Genres -> genres
        Method.Sorts, Method.Videos -> emptyList()
    }

    // The first question that is not answered by the last run yet and was not skipped.
    fun current(method: Method, out: RunOutcome?, chain: List<Block>, doc: Document?, skipped: Set<String>, answered: Set<String>): Ask? =
        forMethod(method).firstOrNull { it.id !in skipped && !(it.optional && it.id in answered) && !it.done(out, chain, doc) }

    private fun miss(text: String) = Answer(null, text)

    private val nextWords = Regex("(?i)^(next|next page|older|more|load more|»|›|>|→|\\d{1,4})\\s*[»›>→]?$")
    private val pageInLink = Regex("(?i)([?&](page|p|pg)=\\d+|/page/\\d+)")

    private fun looksNext(a: Element): Boolean =
        nextWords.matches(a.text().trim()) || a.attr("rel") == "next" || a.className().contains("next", true) || pageInLink.containsMatchIn(a.attr("href"))

    // Sets the next page link on the first fetch, or on the first one of each way when the chain starts with a choice.
    private fun paged(chain: List<Block>, css: String): List<Block> {
        val i = chain.indexOfFirst { it is Fetch || it is Choose }
        if (i < 0) return chain
        return chain.toMutableList().also {
            it[i] = when (val b = chain[i]) {
                is Fetch -> b.copy(next = css)
                is Choose -> b.copy(then = paged(b.then, css), other = paged(b.other, css))
                else -> b
            }
        }
    }

    private fun listed(chain: List<Block>) = chain.any { it is MakeList && it.on && it.css.isNotBlank() }

    private fun linkOf(e: Element): Element? = generateSequence(e) { it.parent() }.take(5).firstOrNull { it.tagName() == "a" && it.hasAttr("href") }

    private fun imageOf(e: Element): Element? = if (e.tagName() == "img") e else e.selectFirst("img") ?: e.parent()?.selectFirst("img")

    private fun holder(doc: Document, chain: List<Block>, e: Element): Element? {
        val list = chain.filterIsInstance<MakeList>().firstOrNull { it.on && it.css.isNotBlank() } ?: return null
        return PagePick.select(doc, list.css).firstOrNull { it == e || e in it.getAllElements() }
    }

    private fun makeList(doc: Document, e: Element, chain: List<Block>, fields: (Element) -> List<FieldRead>, what: String): Answer {
        val (item, _) = PagePick.repeating(e) ?: return miss("That part is not in a list. Click the $what of one item in the list.")
        val css = PagePick.listSelector(doc, item)
        val made = fields(item)
        val count = PagePick.select(doc, css).size
        return Answer(Suggest.setList(chain, css, made), "Found $count, with ${made.joinToString { it.name }}")
    }

    private fun inList(doc: Document, e: Element, chain: List<Block>, name: String, take: String, what: String): Answer {
        val item = holder(doc, chain, e) ?: return miss("Click the $what inside one of the items that were found.")
        val target = if (take == "image") imageOf(e) ?: return miss("There is no picture there. Click the $what.") else e
        if (target !in item.getAllElements()) return miss("Click the $what inside one of the items that were found.")
        val rel = PagePick.relative(item, target)
        val value = PagePick.take(PagePick.select(item, rel).firstOrNull(), take).orEmpty()
        return Answer(Suggest.addField(chain, Suggest.field(name, rel, take)), "Took the $what: ${value.take(60)}")
    }

    private val search = listOf(
        Ask("title", "Click the title of any result.", false, { out, chain, _ -> listed(chain) && Got.results(out).let { r -> r.any { Got.has(it, "title") } && r.any { Got.has(it, "mangaId") } } }) { doc, e, chain ->
            makeList(doc, e, chain, { item -> Suggest.searchFields(item, e) }, "title")
        },
        Ask("image", "Click the cover picture of a result.", true, { out, _, _ -> Got.results(out).any { Got.has(it, "image") } }) { doc, e, chain ->
            inList(doc, e, chain, "image", "image", "cover")
        },
        Ask("next", "Click the link to the next page of results, if there is one.", true, { _, chain, doc ->
            doc != null && BlockCode.deep(chain).any { it is Fetch && it.next.isNotBlank() && PagePick.select(doc, it.next).isNotEmpty() }
        }) { doc, e, chain ->
            val a = linkOf(e) ?: return@Ask miss("That is not a link. Click the next page link.")
            if (!looksNext(a)) return@Ask miss("That link does not look like a next page link. Click Next, a page number, or Skip.")
            val css = PagePick.first(doc, a)
            if (BlockCode.deep(chain).none { it is Fetch }) miss("There is no fetch block") else Answer(paged(chain, css), "Took the next page link")
        },
    )

    private val genres = listOf(
        Ask("genre", "Click any genre in the site's list of genres.", false, { out, chain, _ -> chain.any { it is Given } || Got.options(out).size > 1 }) { doc, e, chain ->
            if (linkOf(e)?.let { Filters.genre(it.attr("href")) } == null) return@Ask miss("That does not look like the link of a genre. Click one in the genre menu.")
            makeList(doc, e, chain, { item -> Suggest.fieldsFor(Method.Genres, item, e) }, "genre")
        },
    )

    private fun detailField(id: String, prompt: String, optional: Boolean, take: String = "text", many: Boolean = false, fix: String? = null) =
        Ask(id, prompt, optional, { out, _, _ -> Got.has(Got.info(out), id) && !(id == "status" && (Got.info(out)?.get(id) as? JsonPrimitive)?.content == "UNKNOWN") }) { doc, e, chain ->
            val target = when (take) {
                "image" -> imageOf(e) ?: return@Ask miss("There is no picture there. Click the cover.")
                else -> e
            }
            val group = if (many) PagePick.repeating(target) else null
            val css = if (group != null) {
                PagePick.listSelector(doc, group.first).let { base -> if (group.first == target) base else "$base ${PagePick.relative(group.first, target)}" }
            } else {
                PagePick.first(doc, target)
            }
            val fixes = listOfNotNull(fix?.let { Fix(it) }, Fix("absolute").takeIf { take == "image" })
            val value = if (many) PagePick.select(doc, css).mapNotNull { PagePick.take(it, take) }.joinToString(", ") else PagePick.take(target, take).orEmpty()
            Answer(Suggest.addField(chain, FieldRead(id, css, take, many = many, fixes = fixes)), "Took the $id: ${value.take(70)}")
        }

    private val details = listOf(
        detailField("title", "Click the name of the title at the top of the page.", false),
        detailField("image", "Click the cover picture.", false, take = "image"),
        detailField("desc", "Click the description, the text about the story.", true),
        detailField("author", "Click the author's name.", true),
        detailField("status", "Click the status, like Ongoing or Completed.", true, fix = "status"),
        detailField("tags", "Click one genre or tag. Tsukuri takes all of them.", true, many = true),
    )

    private val chapters = listOf(
        Ask("name", "Click the name of any chapter, like Chapter 1.", false, { out, chain, _ -> listed(chain) && Got.results(out).let { r -> r.any { Got.has(it, "id") } && r.any { Got.has(it, "name") } } }) { doc, e, chain ->
            makeList(doc, e, chain, { item -> Suggest.chapterFields(item, e) }, "chapter name")
        },
        Ask("time", "Click the date of a chapter, if the site shows one.", true, { out, _, _ -> Got.results(out).any { Got.has(it, "time") } }) { doc, e, chain ->
            inList(doc, e, chain, "time", "text", "date")
        },
    )

    private val pages = listOf(
        Ask("picture", "Click one page picture of the chapter.", false, { out, _, _ -> Got.pages(out) > 0 }) { doc, e, chain ->
            val img = imageOf(e) ?: return@Ask miss("There is no picture there. Click a page picture.")
            val group = PagePick.repeating(img)
            val css = if (group == null) PagePick.first(doc, img) else PagePick.listSelector(doc, group.first).let { base -> if (group.first == img) base else "$base ${PagePick.relative(group.first, img)}" }
            val count = PagePick.select(doc, css).size
            Answer(Suggest.setValues(chain, FieldRead("value", css, "image", fixes = listOf(Fix("absolute")))), "Found $count page pictures")
        },
    )
}
