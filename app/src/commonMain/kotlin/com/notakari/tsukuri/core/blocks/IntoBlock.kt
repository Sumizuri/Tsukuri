package com.notakari.tsukuri.core.blocks

import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element

// What a clicked part becomes in the block that is picked as the target: a field, the list, the values or the next page link.
object IntoBlock {
    private val chapterLike = Regex("(?i)\\b(chapter|ch\\.?|episode|ep\\.?)\\s*\\d")

    fun names(method: Method): List<String> = when (method) {
        Method.Search -> listOf("mangaId", "title", "image", "author", "status", "desc", "rating", "tags", "ageRating")
        Method.Details -> listOf("title", "image", "desc", "author", "artist", "status", "tags", "altTitles", "rating", "year", "ageRating", "publisher", "views", "banner", "related", "cast")
        Method.Chapters -> listOf("id", "name", "number", "time", "group", "volume", "locked", "language", "season", "thumbnail", "duration")
        Method.Pages -> listOf("value")
        Method.Genres, Method.Sorts -> listOf("id", "label")
        Method.Videos -> listOf("url", "quality", "server")
    }

    // The block clicks go into when none was picked: the first list, object or values block.
    fun default(chain: List<Block>): Int? = chain.indexOfFirst { it.on && (it is MakeList || it is MakeObject || it is MakeValues) }.takeIf { it >= 0 }

    fun canTake(block: Block?): Boolean = block is MakeList || block is MakeObject || block is MakeValues || block is Fetch

    // A line for the pop-up and the Suggestions tab saying where clicks go.
    fun about(chain: List<Block>, at: Int?): String {
        val block = at?.let { chain.getOrNull(it) } ?: return "No block takes clicks. Add a list, object or values block, or click one."
        return "Clicks go into block ${at + 1}, ${BlockCode.title(block)}. Click another block in Tsukuri to change it."
    }

    fun suggest(doc: Document, e: Element, method: Method, chain: List<Block>, at: Int?): List<Suggestion> {
        val i = at ?: return emptyList()
        if (!BlockCode.readsPage(chain, i) && chain.getOrNull(i) !is Fetch) return emptyList()
        return when (val block = chain.getOrNull(i)) {
            is MakeList -> list(doc, e, method, i, block)
            is MakeObject -> obj(doc, e, method, i, block)
            is MakeValues -> values(doc, e, i)
            is Fetch -> fetch(doc, e, i)
            else -> emptyList()
        }
    }

    private fun list(doc: Document, e: Element, method: Method, at: Int, block: MakeList): List<Suggestion> {
        val n = at + 1
        val holder = PagePick.select(doc, block.css).takeIf { block.css.isNotBlank() }?.firstOrNull { it == e || e in it.getAllElements() }
        if (holder == null) {
            val (item, count) = PagePick.repeating(e) ?: return emptyList()
            val css = PagePick.listSelector(doc, item)
            val fields = Suggest.fieldsFor(method, item, e)
            val found = PagePick.select(doc, css).size.coerceAtLeast(count)
            return listOf(
                Suggestion("Make these $found items the list of block $n", "$css with ${fields.joinToString { it.name }}", listOf(e.text().take(80)), { c ->
                    (c.getOrNull(at) as? MakeList)?.let { b -> put(c, at, b.copy(css = css, fields = fields, on = true)) } ?: c
                }),
            )
        }
        return Suggest.kinds(e).map { (take, about) ->
            val target = target(e, take, holder)
            val rel = PagePick.relative(holder, target)
            val name = guess(e, take, method, block.fields.map { it.name })
            val value = PagePick.take(PagePick.select(holder, rel).firstOrNull(), take).orEmpty()
            Suggestion("Add $about to block $n as $name", "read from ${rel.ifBlank { "the item" }} in each item", listOf(value.take(80)), { c ->
                (c.getOrNull(at) as? MakeList)?.let { b -> put(c, at, b.copy(fields = putField(b.fields, Suggest.field(name, rel, take)))) } ?: c
            })
        }
    }

    private fun obj(doc: Document, e: Element, method: Method, at: Int, block: MakeObject): List<Suggestion> {
        val n = at + 1
        val out = Suggest.kinds(e).map { (take, about) ->
            val target = target(e, take, null)
            val css = PagePick.first(doc, target)
            val name = guess(e, take, method, block.fields.map { it.name })
            val value = PagePick.take(target, take).orEmpty()
            Suggestion("Add $about to block $n as $name", css, listOf(value.take(100)), { c ->
                (c.getOrNull(at) as? MakeObject)?.let { b -> put(c, at, b.copy(fields = putField(b.fields, Suggest.field(name, css, take)))) } ?: c
            })
        }.toMutableList()
        val group = PagePick.repeating(e)
        if (group != null && e.text().isNotBlank()) {
            val css = PagePick.listSelector(doc, group.first).let { base -> if (group.first == e) base else "$base ${PagePick.relative(group.first, e)}".trim() }
            val all = PagePick.select(doc, css).mapNotNull { PagePick.take(it, "text") }
            val name = if (method == Method.Details && block.fields.none { it.name == "tags" }) "tags" else guess(e, "text", method, block.fields.map { it.name })
            out += Suggestion("Add all ${all.size} like it to block $n as $name", css, all.take(6), { c ->
                (c.getOrNull(at) as? MakeObject)?.let { b -> put(c, at, b.copy(fields = putField(b.fields, FieldRead(name, css, many = true)))) } ?: c
            })
        }
        return out
    }

    private fun values(doc: Document, e: Element, at: Int): List<Suggestion> {
        val image = Suggest.kinds(e).any { it.first == "image" }
        val target = if (image) target(e, "image", null) else e
        val group = PagePick.repeating(target)
        val css = if (group == null) PagePick.first(doc, target) else PagePick.listSelector(doc, group.first).let { base -> if (group.first == target) base else "$base ${PagePick.relative(group.first, target)}" }
        val take = if (image) "image" else "text"
        val all = PagePick.select(doc, css).mapNotNull { PagePick.take(it, take) }
        val read = FieldRead("value", css, take, fixes = if (image) listOf(Fix("absolute")) else emptyList())
        return listOf(
            Suggestion("Make these ${all.size} ${if (image) "pictures" else "texts"} the values of block ${at + 1}", css, all.take(4).map { it.takeLast(70) }, { c ->
                (c.getOrNull(at) as? MakeValues)?.let { b -> put(c, at, b.copy(read = read, on = true)) } ?: c
            }),
        )
    }

    private fun fetch(doc: Document, e: Element, at: Int): List<Suggestion> {
        val a = generateSequence(e) { it.parent() }.take(4).firstOrNull { it.tagName() == "a" && it.hasAttr("href") } ?: return emptyList()
        val css = PagePick.first(doc, a)
        return listOf(
            Suggestion("Use this link as the next page of block ${at + 1}", css, listOf(a.text().trim().ifBlank { a.attr("href") }), { c ->
                (c.getOrNull(at) as? Fetch)?.let { b -> put(c, at, b.copy(next = css)) } ?: c
            }),
        )
    }

    private fun target(e: Element, take: String, holder: Element?): Element = when (take) {
        "link" -> generateSequence(e) { it.parent() }.takeWhile { holder == null || it != holder.parent() }.take(6).firstOrNull { it.tagName() == "a" } ?: e
        "image" -> if (e.tagName() == "img") e else e.selectFirst("img") ?: e
        else -> e
    }

    // A field name for the part that the block does not have yet, when one fits.
    private fun guess(e: Element, take: String, method: Method, taken: List<String>): String {
        val text = e.text().trim()
        val wanted = when {
            take == "image" -> if (method == Method.Pages) "value" else "image"
            take == "link" -> when (method) { Method.Chapters, Method.Genres, Method.Sorts -> "id"; Method.Videos -> "url"; else -> "mangaId" }
            method == Method.Chapters && Suggest.dateLike.containsMatchIn(e.ownText()) -> "time"
            method == Method.Chapters && chapterLike.containsMatchIn(text) -> "name"
            Suggest.statusLike.containsMatchIn(text) && text.length < 40 -> "status"
            method == Method.Details && text.length > 120 -> "desc"
            method == Method.Details && e.tagName() == "h1" -> "title"
            else -> null
        }
        if (wanted != null) return wanted
        val skip = setOf("mangaId", "id", "image", "value")
        return names(method).firstOrNull { it !in taken && it !in skip } ?: names(method).first()
    }

    private fun put(chain: List<Block>, at: Int, block: Block): List<Block> = chain.toMutableList().also { it[at] = block }

    private fun putField(fields: List<FieldRead>, field: FieldRead): List<FieldRead> =
        fields.indexOfFirst { it.name == field.name }.let { at -> if (at >= 0) fields.toMutableList().also { it[at] = field } else fields + field }
}
