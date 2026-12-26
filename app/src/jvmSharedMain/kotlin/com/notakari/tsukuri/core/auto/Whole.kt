package com.notakari.tsukuri.core.auto

import com.notakari.tsukuri.core.blocks.Block
import com.notakari.tsukuri.core.blocks.Choose
import com.notakari.tsukuri.core.blocks.Fetch
import com.notakari.tsukuri.core.blocks.Keep

// Searching for a site that has none of its own: all its titles are on one page, so the names there are looked through.
class Whole(val blocks: List<Block>, val size: Int) {
    companion object {
        fun of(home: SitePage, opened: TitleList, feeds: FeedWay?): Whole? {
            val rows = feeds?.list ?: opened
            // A list with more pages would only be searched in part.
            if (rows.titles.size < 8 || feeds != null && feeds.more) return null
            // A title seen elsewhere on the site that is not in the list shows there are more.
            val names = rows.titles.mapTo(HashSet()) { it.url }
            if (opened.titles.any { it.url !in names }) return null
            val all = feeds?.feeds?.firstOrNull { it.id == "all" }
            // The front page has only some of the titles, unless it has a box that looks through what is there.
            if (all == null && !SearchBox.loose(home.doc)) return null
            val browse = Fetch(url = feeds?.url ?: "{base}/", browser = feeds?.browser ?: home.browser, wait = if (feeds?.browser == true) rows.css else "")
            val named = Keep(field = "title", test = "search")
            val first = feeds?.feeds?.firstOrNull()
            if (all == null || all === first) return Whole(listOf(browse) + rows.blocks() + named, rows.titles.size)
            val looking = browse.copy(url = "{base}" + all.path)
            return Whole(listOf(Choose(test = "query", then = listOf(looking), other = listOf(browse))) + rows.blocks() + named, rows.titles.size)
        }
    }
}
