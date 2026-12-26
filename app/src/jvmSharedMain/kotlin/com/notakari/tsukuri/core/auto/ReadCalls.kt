package com.notakari.tsukuri.core.auto

import com.notakari.tsukuri.core.blocks.Fetch
import com.notakari.tsukuri.core.blocks.MakeObject

// Finds the pages of a chapter in what the reader of a site asks for, for readers built by scripts.
class ReadCalls(private val web: SiteWeb) {
    suspend fun find(chapter: String, second: String?): Pair<Fetch, Reading>? {
        val opening = Calls(web).of(chapter) ?: return null
        val parts = Links.path(chapter).split('/', '-', '?').filter { it.length > 1 }
        val likely = opening.calls.filter { it.body == null }.sortedByDescending { c -> parts.count { it in c.url } + if (Regex("(?i)chapter|page|read|image|cap").containsMatchIn(c.url)) 2 else 0 }.take(5)
        for (call in likely) {
            val answer = web.tryPage(call.url, false)?.takeIf { it.json } ?: continue
            if (ReadFinder(answer, null).data(answer, null, emptyList()) == null) continue
            val page = web.tryPage(chapter, false) ?: continue
            val other = second?.let { web.tryPage(it, false) }
            val way = Addresses.way(call, "chapter", chapter, page, other) ?: continue
            val there = if (second == null) null else web.tryPage(Addresses.fill(way.url, "chapter", second, other ?: page, way.fields), false)?.takeIf { it.json } ?: continue
            val load = Fetch(url = way.url, read = "json")
            val before = if (way.fields.isEmpty()) emptyList() else listOf(MakeObject(fields = way.fields), load)
            val reading = ReadFinder(answer, there).data(answer, there, before) ?: continue
            return (if (way.fields.isEmpty()) load else Fetch(url = "{chapter}")) to reading
        }
        return null
    }
}
