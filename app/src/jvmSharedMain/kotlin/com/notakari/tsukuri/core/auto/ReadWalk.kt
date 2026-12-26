package com.notakari.tsukuri.core.auto

import com.notakari.tsukuri.core.blocks.Block
import com.notakari.tsukuri.core.blocks.Choose
import com.notakari.tsukuri.core.blocks.Fetch
import com.notakari.tsukuri.core.blocks.Keep
import com.notakari.tsukuri.core.blocks.MakeValues
import com.notakari.tsukuri.core.blocks.PagePick
import com.notakari.tsukuri.core.blocks.Prose

// Opens chapters and finds how they are read.
class ReadWalk(private val web: SiteWeb, private val say: (WalkNote) -> Unit) {
    // The chapters that were opened.
    var reads = emptyList<SitePage>()
        private set

    private fun looking(text: String) = say(WalkNote(text, WalkNote.State.Looking))

    private fun found(text: String) = say(WalkNote(text, WalkNote.State.Found))

    // Opens two chapters and finds what they are for.
    suspend fun reading(list: ChapterList, film: Boolean = false): List<Pair<Fetch, Reading>>? {
        this.film = film
        looking("Opening a chapter")
        // From the older half, since the newest ones are locked on some sites.
        val old = if (list.rising) list.hrefs else list.hrefs.reversed()
        val first = old.getOrNull(old.size / 4) ?: return null
        val second = old.getOrNull(old.size / 4 + 1)?.takeIf { it != first } ?: old.firstOrNull { it != first }
        opened(first, second, old)?.let { return it }
        // Sites that sell their chapters mostly give the first ones away.
        if (old.size < 8) return null
        looking("That chapter shows nothing, so the first one is tried")
        opened(old[0], old[1], old)?.let { return it }
        // Only the newest ones may be listed, so the very first one is asked for by its number.
        val one = Regex("(?<=[^\\d.])\\d+(/?)$").find(old[0])?.let { old[0].replaceRange(it.range, "1" + it.groupValues[1]) }?.takeIf { it !in old && Words.pathLooksChapter(Links.path(it)) } ?: return null
        return opened(one, null, old)
    }

    // A title that plays by itself has only covers around its player.
    private var film = false

    private suspend fun opened(first: String, second: String?, old: List<String>): List<Pair<Fetch, Reading>>? {
        val ways = if (web.hasBrowser && !web.needsBrowser) listOf(false, true) else listOf(web.needsBrowser)
        for (render in ways) {
            if (render) ReadCalls(web).find(first, second)?.let { got ->
                found("The reader asks for its pages by a call, so that is asked")
                return listOf(got)
            }
            val page = web.tryPage(first, render) ?: continue
            val other = second?.let { web.tryPage(it, render) }
            val found = ReadFinder(page, other).find().filter { it.score > 0.4 && (it.video || !film) }
            if (found.isEmpty() || !render && page.shell && ways.size > 1) continue
            val wait = (found.first().blocks.firstOrNull() as? MakeValues)?.read?.css ?: (found.first().blocks.firstOrNull() as? Prose)?.css
            reads = listOfNotNull(page, other)
            val load = Fetch(url = "{chapter}", browser = page.browser, wait = if (page.browser) wait.orEmpty() else "")
            val best = found.first()
            if (!best.text && !best.video && best.count <= 2) spread(page, first, old)?.let { all -> return listOf(load.copy(url = all, all = true, limit = 150) to unique(best)) + found.drop(1).map { load to it } }
            if (!best.text && !best.video && best.count <= 1 && !render && ways.size > 1) continue
            return listOf(load to both(best, old, page)) + found.drop(1).map { load to it }
        }
        return null
    }

    // Some sites show new chapters in another way than old ones. Then the source looks which of the two it got.
    private suspend fun both(one: Reading, chapters: List<String>, page: SitePage): Reading {
        val css = (one.blocks.firstOrNull() as? MakeValues)?.read?.css?.takeIf { it.isNotBlank() && !one.text && !one.video } ?: return one
        for (at in listOf(chapters.size - 1 - chapters.size / 2, chapters.size - 1).distinct()) {
            val chapter = chapters.getOrNull(at) ?: continue
            val there = web.tryPage(chapter, page.browser) ?: continue
            if (PagePick.select(there.doc, css).isNotEmpty()) continue
            val other = ReadFinder(there, page).find().firstOrNull { it.score > 0.4 && !it.text && !it.video } ?: continue
            val every = if (other.count <= 2) spread(there, chapter, chapters) else null
            if (other.count <= 1 && every == null) continue
            found("Some chapters are shown in another way, so both ways are read")
            val rest = if (every != null) listOf<Block>(Fetch(url = every, browser = page.browser, all = true, limit = 150)) + unique(other).blocks else other.blocks
            return Reading(listOf(Choose(test = "has", value = css, then = one.blocks, other = rest)), one.title, one.count, false, one.score, one.sample)
        }
        return one
    }

    private fun unique(one: Reading) = Reading(one.blocks + Keep(test = "unique"), one.title, one.count, false, one.score, one.sample)

    // Some sites show one picture on each page of a chapter. This gives the address of page n when a link to page 2 shows how it is written.
    private suspend fun spread(page: SitePage, chapter: String, chapters: List<String>): String? {
        val at = Links.clean(chapter)
        // The chapter can already lead to its page 1. Then every chapter ends that way, or else it is chapter 1.
        if (chapters.size > 1 && chapters.all { Links.clean(it).endsWith("/1") } && Links.path(at).count { it == '/' } > 2) {
            val shown = ReadFinder(page, null).find().firstOrNull { !it.text && !it.video }?.all.orEmpty()
            val next = web.tryPage(at.removeSuffix("1") + "2", page.browser)?.let { ReadFinder(it, page).find().firstOrNull { r -> !r.text && !r.video } }
            if (next != null && next.all.any { it !in shown }) {
                found("Each page of a chapter has an address of its own")
                return "{chapter.up}/{n}"
            }
        }
        val two = (page.doc.select("a[href]").map { it.absUrl("href") } + page.doc.select("option[value]").map { it.absUrl("value") }).map(Links::clean)
            .firstOrNull { url -> url.startsWith(at) && Regex("^[/?&_-](page[/=-]?|p=)?2(\\.html?)?$").matches(url.removePrefix(at)) } ?: return null
        val end = two.removePrefix(at)
        val tail = end.substringBeforeLast('2') + "{n}" + end.substringAfterLast('2')
        // Page 1 has to open the same way, or else the first page would be lost.
        web.tryPage(at + tail.replace("{n}", "1"), page.browser) ?: return null
        found("Each page of a chapter has an address of its own")
        return "{chapter}" + if (chapter.endsWith("/")) tail.removePrefix("/") else tail
    }
}
