package com.notakari.tsukuri.core.auto

import com.notakari.tsukuri.core.blocks.FieldRead
import com.notakari.tsukuri.core.blocks.Fix
import kotlinx.serialization.json.JsonObject

// Reads the answer of a search by looking in it for a title that is already known, whatever form the answer has.
object SearchHits {
    // Titles in a search that answers with data. The known address of the title shows how the addresses of all of them are made.
    fun data(page: SitePage, titles: List<Title>, word: String): TitleList? {
        val root = JsonLook.parse(page.text) ?: return null
        // Names come before other matches, so the titles with the word are tried first.
        val known = titles.sortedByDescending { it.name.contains(word, true) }
        return JsonLook.arrays(root).mapNotNull { (path, list) ->
            val rows = list.mapNotNull { (it as? JsonObject)?.let { o -> JsonLook.flat(o) } }
            if (rows.isEmpty() || rows.size != list.size) null else read(path, rows, known)
        }.maxByOrNull { it.titles.size }
    }

    private fun read(path: String, rows: List<Map<String, String>>, known: List<Title>): TitleList? {
        for (title in known) {
            val row = rows.firstOrNull { r -> r.values.any { it.equals(title.name, true) } } ?: rows.firstOrNull { r -> r.values.any { plain(it) == plain(title.name) } } ?: continue
            val name = row.entries.filter { plain(it.value) == plain(title.name) }.maxByOrNull { (key, v) -> (if (Regex("(?i)(title|name|label|value|text)$").containsMatchIn(key)) 2 else 0) + (if (v.equals(title.name, true)) 1 else 0) }?.key ?: continue
            val (id, fixes) = JsonFit.address(row, title.href) ?: continue
            // Many sites keep the cover in a folder with the short name of the title.
            val short = "/${row.getValue(id)}/"
            val cover = title.image?.let { JsonFit.picture(listOf(row to it)) ?: if (short in it) id to listOf(Fix("fill", it.replace(short, "/{}/"))) else null } ?: row.keys.firstOrNull { key -> Regex("(?i)cover|thumb|poster|image|img|pic").containsMatchIn(key) && row.getValue(key).let { it.startsWith("http") || it.startsWith("/") } }?.let { it to listOf(Fix("absolute")) }
            val fields = listOfNotNull(FieldRead("mangaId", id, fixes = fixes), FieldRead("title", name), cover?.let { FieldRead("image", it.first, fixes = it.second) })
            val origin = title.href.substringBefore("://") + "://" + title.href.substringAfter("://").substringBefore('/')
            val all = rows.mapNotNull { r -> JsonFit.made(r, id, fixes)?.let { at -> r[name]?.let { Title(if (at.startsWith("http")) at else origin + at, it, null) } } }
            return TitleList(path, fields, all, "", 1.0, all.size == rows.size)
        }
        return null
    }

    private fun plain(text: String) = Words.words(text).joinToString(" ")

    // Titles whose links go one step further here than in the other lists, such as straight to the first episode.
    fun further(page: SitePage, titles: List<Title>, word: String): TitleList? {
        val links = Links.of(page.doc).filterNot { Links.inFrame(it.element) }
        val (link, title) = titles.filter { it.name.contains(word, true) }.firstNotNullOfOrNull { t -> links.firstOrNull { it.url.startsWith(t.url + "/") }?.let { it to t } } ?: return null
        val more = link.url.removePrefix(title.url)
        val end = more.takeWhile { !it.isDigit() }.takeIf { it.length > 2 } ?: return null
        val shape = Links.families(links).firstOrNull { f -> f.links.any { it.url == link.url } }?.shape ?: return null
        return TitleLists.find(page, shape, deep = true).firstOrNull()?.let { list ->
            val fields = list.fields.map { f -> if (f.name == "mangaId") f.copy(fixes = listOf(Fix("before", end)) + f.fixes) else f }
            TitleList(list.css, fields, list.titles.map { Title(it.href.substringBefore(end), it.name, it.image) }.distinctBy { it.url }, shape, list.score, list.whole, true)
        }
    }
}
