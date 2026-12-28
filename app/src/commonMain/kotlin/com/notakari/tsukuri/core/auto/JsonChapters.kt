package com.notakari.tsukuri.core.auto

import com.notakari.tsukuri.core.blocks.Arrange
import com.notakari.tsukuri.core.blocks.Block
import com.notakari.tsukuri.core.blocks.FieldRead
import com.notakari.tsukuri.core.blocks.Fix
import com.notakari.tsukuri.core.blocks.MakeList

// Makes chapters out of the data of a site.
object JsonChapters {
    // The part of the rows that has the names that were seen on the page.
    private fun named(rows: List<Map<String, String>>, names: List<String>): String? {
        val wanted = names.filter { it.isNotBlank() }.mapTo(HashSet()) { Words.words(it).joinToString(" ") }
        return rows.take(3).flatMap { it.keys }.distinct().map { key -> key to rows.count { row -> row[key]?.let { Words.words(it).joinToString(" ") in wanted } == true } }.maxByOrNull { it.second }?.takeIf { it.second > 0 }?.first
    }

    // What some sites also say about a chapter, by the usual names for it.
    private fun extras(rows: List<Map<String, String>>, keys: List<String>): List<FieldRead> {
        val find = { words: String, fits: (String) -> Boolean -> keys.filter { key -> Regex("(?i)(^|\\.|=)($words)(\\.attributes)?(\\.(name|title))?$").containsMatchIn(key) && rows.mapNotNull { it[key] }.let { v -> v.isNotEmpty() && v.all(fits) } }.minByOrNull { it.length } }
        val picture = { v: String -> v.startsWith("http") || v.startsWith("/") }
        return listOfNotNull(
            find("vol(ume)?(_?(number|no))?") { it.length < 8 }?.let { FieldRead("volume", it) },
            find("(scanlation_?)?groups?|scanlators?|teams?|translators?|uploader") { it.length < 80 && !picture(it) && !Regex("^[0-9a-f-]{20,}$|^\\d+$").matches(it) }?.let { FieldRead("group", it) },
            find("(translated_?)?lang(uage)?(_?code)?") { it.length in 2..12 }?.let { FieldRead("language", it) },
            find("season(_?(number|no))?") { it.length < 8 }?.let { FieldRead("season", it) },
            find("duration|length|runtime") { it.any(Char::isDigit) }?.let { FieldRead("duration", it, fixes = listOf(Fix("length"))) },
            find("thumb(nail)?(_?url)?|still|preview", picture)?.let { FieldRead("thumbnail", it, fixes = listOf(Fix("absolute"))) },
            find("(is_?)?(locked|premium|paid|vip)") { it in setOf("true", "false", "0", "1") }?.let { FieldRead("locked", it) },
            find("(unlock|free|public)(s|ed)?_?(at|date|on)") { Regex("^\\d{4}-\\d\\d-\\d\\d|^\\d{10}(\\d{3})?$").containsMatchIn(it) }?.let { FieldRead("unlockAt", it, fixes = listOf(Fix("date"))) },
        )
    }

    // The blocks that make chapters out of the rows of some data. id says how the address of a chapter is made.
    fun blocks(path: String, rows: List<Map<String, String>>, id: FieldRead, names: List<String>): List<Block> {
        val keys = rows.flatMap { it.keys }.distinct()
        val covers = { key: String -> rows.count { it[key] != null }.toDouble() / rows.size }
        val number = keys.filter { covers(it) > 0.8 && Regex("(?i)(^|\\.|_)(number|num|chapter|chap|chapter_?(number|num|no)|episode|order|index|no)$").containsMatchIn(it) && rows.all { row -> row[it]?.toDoubleOrNull() != null || row[it] == null } }.minByOrNull { it.length }
        val name = named(rows, names) ?: keys.firstOrNull { covers(it) > 0.8 && Regex("(?i)(^|\\.)(name|title|label)$").containsMatchIn(it) }
        val time = keys.filter { covers(it) > 0.6 && Regex("(?i)(date|time|created|published|updated|release|_at|At)").containsMatchIn(it) && Regex("^\\d{4}-\\d\\d-\\d\\d|^\\d{10}(\\d{3})?$").containsMatchIn(rows.first()[it].orEmpty()) }
            .minByOrNull { if (Regex("(?i)publish|release").containsMatchIn(it)) 0 else if (Regex("(?i)creat").containsMatchIn(it)) 1 else 2 }
        val fields = listOfNotNull(
            id,
            name?.let { FieldRead("name", it) } ?: number?.let { FieldRead("name", it, fixes = listOf(Fix("prefix", "Chapter "))) },
            number?.let { FieldRead("number", it, fixes = listOf(Fix("number"))) } ?: name?.let { FieldRead("number", it, fixes = listOf(Fix("chapter"))) },
            time?.let { FieldRead("time", it, fixes = listOf(Fix("date"))) },
        ) + extras(rows, keys)
        val numbers = rows.mapNotNull { number?.let(it::get)?.toDoubleOrNull() }
        val rising = Words.rising(numbers)
        return listOfNotNull(MakeList(css = path, fields = fields), Arrange(how = "reverse").takeIf { rising })
    }
}
