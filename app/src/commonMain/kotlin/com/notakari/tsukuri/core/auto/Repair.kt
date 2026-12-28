package com.notakari.tsukuri.core.auto

import com.notakari.tsukuri.core.blocks.Block
import com.notakari.tsukuri.core.blocks.BlockCode
import com.notakari.tsukuri.core.blocks.BlockSource
import com.notakari.tsukuri.core.blocks.FieldRead
import com.notakari.tsukuri.core.blocks.MakeList
import com.notakari.tsukuri.core.blocks.MakeObject
import com.notakari.tsukuri.core.blocks.Method
import kotlinx.serialization.json.JsonObject

// How a repair went: the source with the changes in it, how each part does now, and what was changed in plain words.
class RepairReport(val source: BlockSource, val before: List<Part>, val after: List<Part>, val changes: List<String>, val warning: String?, val seen: Seen?) {
    val broken: Boolean get() = before.any { !it.works } || changes.isNotEmpty()
    val works: Boolean get() = source.used().all { m -> after.any { it.method == m && it.works } }
}

// Finds what stopped working in a source and mends only that. Parts that still work stay as the person made them.
class Repair(private val web: SiteWeb, private val judge: Judge, private val walk: suspend (String) -> SiteReport, private val say: (WalkNote) -> Unit) {
    private val changes = ArrayList<String>()

    private fun looking(text: String) = say(WalkNote(text, WalkNote.State.Looking))

    private fun found(text: String) = say(WalkNote(text, WalkNote.State.Found))

    private fun missing(text: String) = say(WalkNote(text, WalkNote.State.Missing))

    suspend fun run(old: BlockSource, known: Remembered?): RepairReport {
        var source = moved(old)
        val word = known?.word.orEmpty()
        looking("Running every part of the source")
        val first = judge.judge(source, word, known?.id, known?.chapter)
        val before = judged(first, known)
        before.filter { it.works }.forEach { found("${it.method.title} works") }
        val lost = if (known == null) covers(source, first.seen) else lost(first.seen, known)
        val bad = source.used().filter { m -> before.none { it.method == m && it.works } }
        if (bad.isEmpty() && lost.isEmpty()) return RepairReport(source, before, before, changes, NewIds.takeIf { newIds(first.seen, known) }, first.seen)
        bad.forEach { missing("${it.title} does not work any more") }
        lost.forEach { (m, field) -> missing("${m.title} lost its $field") }

        looking("Reading the site again to see what changed")
        val fresh = walk(source.base)
        val blocked = fresh.problem
        if (fresh.parts.none { it.works }) return RepairReport(source, before, before, changes, blocked ?: "The site could not be read well enough to mend this", first.seen)

        // Lost fields first, since the rest of those chains is fine.
        for ((method, field) in lost.filter { it.first !in bad }) {
            val chain = source.chain(method)
            val now = field(fresh.source.chain(method), field) ?: continue
            put(chain, now)?.let { source = source.withChain(method, it); changes += "${method.title}: reads the $field from ${now.css.ifBlank { "the item" }}" }
        }
        // Then whole chains, one at a time, so a change is only kept when it helps.
        var last = judge.judge(source, word, known?.id, known?.chapter)
        for (method in bad) {
            if (fresh.part(method)?.works != true) continue
            // A genre or an order needs the search that knows what to do with it.
            val with = if (method.optional && method != Method.Videos) source.withChain(Method.Search, fresh.source.search) else source
            val tried = with.withChain(method, fresh.source.chain(method)).copy(feeds = if (method == Method.Search) fresh.source.feeds else source.feeds, referer = source.referer || fresh.source.referer)
            val verdict = judge.judge(tried, word, known?.id, known?.chapter)
            if (score(verdict) > score(last)) {
                changes += "${method.title}: ${told(source.chain(method), tried.chain(method))}"
                source = tried
                last = verdict
            }
        }
        // When the parts do not fit each other any more, the ids of the site changed, and only a whole new set works.
        var warning: String? = null
        if (source.needed().any { m -> last.parts.none { it.method == m && it.works } }) {
            if (fresh.works) {
                source = fresh.source.copy(rate = old.rate)
                last = judge.judge(source, word)
                changes.clear()
                changes += "All parts: read again from the start, since the addresses of titles changed"
            } else {
                warning = blocked ?: "Some parts could not be mended. Pick them by hand in the page panel"
            }
        }
        if (newIds(last.seen, known)) warning = NewIds
        val after = judged(last, known)
        after.forEach { part -> if (part.works) found("${part.method.title} works, ${part.sure}% sure") else missing("${part.method.title} still does not work") }
        return RepairReport(source, before, after, changes, warning, last.seen)
    }

    // A site that sends its first page to another address has moved.
    private suspend fun moved(source: BlockSource): BlockSource {
        looking("Opening ${Links.host(source.base)}")
        val home = web.tryPage(source.base + "/", render = false) ?: return source
        val to = home.url.substringBefore("://") + "://" + home.url.substringAfter("://").substringBefore('/')
        if (to == source.base || Links.host(to) == Links.host(source.base) && to.substringBefore("://") == source.base.substringBefore("://")) return source
        changes += "The site moved from ${source.base} to $to"
        found("The site moved to $to")
        return source.copy(base = to)
    }

    // A part that runs but gives far less than it did counts as broken too.
    private fun judged(v: Judge.Verdict, known: Remembered?): List<Part> = v.parts.map { part ->
        val less = when {
            known == null -> null
            part.method == Method.Chapters && known.chapters > 5 && v.seen.id == known.id && v.seen.chapters.size < known.chapters / 2 -> "Only ${v.seen.chapters.size} chapters, and there were ${known.chapters}"
            part.method == Method.Pages && known.pages > 3 && v.seen.chapter == known.chapter && v.seen.pages.size < known.pages / 2 && v.seen.text.isEmpty() -> "Only ${v.seen.pages.size} pages, and there were ${known.pages}"
            else -> null
        }
        if (less == null) part else Part(part.method, part.proofs + Proof(false, less, must = true), part.options)
    }

    // With nothing remembered, only a cover that is read but never comes out is surely lost.
    private fun covers(source: BlockSource, seen: Seen): List<Pair<Method, String>> {
        val gone = { method: Method, out: List<JsonObject> -> out.isNotEmpty() && field(source.chain(method), "image") != null && out.none { "image" in Memory.words(it) } }
        return listOf(Method.Details to listOfNotNull(seen.details), Method.Search to seen.titles).filter { (m, out) -> gone(m, out) }.map { it.first to "image" }
    }

    private fun lost(seen: Seen, known: Remembered): List<Pair<Method, String>> {
        val now = seen.details?.let(Memory::words)?.keys.orEmpty()
        val details = if (seen.details == null) emptyList() else known.details.keys.filter { it !in now && it in setOf("title", "image", "desc", "author", "artist", "status", "tags", "altTitles", "rating", "year", "publisher", "views", "banner") }
        val list = Memory.shared(seen.titles).let { have -> if (seen.titles.isEmpty()) emptyList() else known.fields.filter { it !in have } }
        val chapters = Memory.shared(seen.chapters).let { have -> if (seen.chapters.isEmpty()) emptyList() else known.chapterFields.filter { it !in have } }
        return details.map { Method.Details to it } + list.map { Method.Search to it } + chapters.map { Method.Chapters to it }
    }

    // True when the addresses of titles are written another way than before.
    private fun newIds(seen: Seen, known: Remembered?): Boolean {
        val folder = { id: String -> if ('/' in id) id.trimEnd('/').substringBeforeLast('/') else if (id.all(Char::isDigit)) "number" else "name" }
        val now = seen.titles.mapNotNull { Memory.words(it)["mangaId"] }
        return known != null && known.id.isNotEmpty() && now.isNotEmpty() && known.id !in now && now.none { folder(it) == folder(known.id) }
    }

    private fun score(v: Judge.Verdict): Int = v.parts.sumOf { if (it.works) 1000 + it.sure else 0 }

    private fun field(chain: List<Block>, name: String): FieldRead? = BlockCode.deep(chain).firstNotNullOfOrNull { b ->
        when (b) {
            is MakeObject -> b.fields.firstOrNull { it.name == name }
            is MakeList -> b.fields.firstOrNull { it.name == name }
            else -> null
        }
    }

    // Changes one field in the last block that has fields, and keeps the old way as a second try.
    private fun put(chain: List<Block>, field: FieldRead): List<Block>? {
        val i = chain.indexOfLast { it is MakeObject || it is MakeList }
        if (i < 0) return null
        val mix = { fields: List<FieldRead> -> fields.filter { it.name != field.name } + field }
        return chain.toMutableList().also {
            it[i] = when (val b = chain[i]) {
                is MakeObject -> b.copy(fields = mix(b.fields))
                is MakeList -> b.copy(fields = mix(b.fields))
                else -> b
            }
        }
    }

    // The first thing that is different between two chains.
    private fun told(old: List<Block>, new: List<Block>): String {
        val a = old.filterIsInstance<MakeList>().firstOrNull()?.css
        val b = new.filterIsInstance<MakeList>().firstOrNull()?.css
        return if (a != null && b != null && a != b) "the list is now $b, it was $a" else "read in a new way"
    }

    private companion object {
        const val NewIds = "The site writes the addresses of titles in another way now, so titles people saved from this source may not open. They would have to move those titles over"
    }
}
