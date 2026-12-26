package com.notakari.tsukuri.core.auto

// Looks on the page of a title for signs that it has more chapters than were found.
object Shortage {
    private val counted = Regex("(?i)(\\d{1,5})\\s*(?:total\\s*)?(?:chapters|episodes|cap[ií]tulos|epis[oó]dios|chapitres|[eé]pisodes|kapitel|chương)|(?:chapters|episodes|cap[ií]tulos|epis[oó]dios|chapitres)\\s*[:(]?\\s*(\\d{1,5})(?![\\d.]|\\s*[-–])")

    // Long codes made of letters and digits, whose digits count nothing.
    private val code = Regex("(?i)[0-9a-f]{8}-[0-9a-f]{4}-|(?=[a-z]*\\d)(?=\\d*[a-z])[a-z\\d]{16,}")

    // The number of chapters there should be, or nothing when the list seems whole.
    fun of(page: SitePage, found: List<String>): Int? {
        val size = found.size
        val top = highest(page, found)
        val said = page.doc.body().text().let { text -> counted.findAll(text).take(2).mapNotNull { m -> m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.toIntOrNull() }.maxOrNull() }
        val held = page.doc.select("[data-total-chapters], [data-chapters], [data-chapter-count]").firstNotNullOfOrNull { e -> listOf("data-total-chapters", "data-chapters", "data-chapter-count").firstNotNullOfOrNull { e.attr(it).toIntOrNull() } }
        val most = listOfNotNull(top, held, said?.takeIf { it < 20000 && it !in 1950..2040 }).maxOrNull() ?: return null
        return most.takeIf { it > size * 1.15 + 1 }
    }

    // The highest number among all links to chapters of this title, also those outside of the list, such as the latest ones.
    fun highest(page: SitePage, found: List<String>): Int? {
        val front = found.firstOrNull()?.let { Links.clean(it).substringBeforeLast('/') } ?: return null
        if (Links.path(front).length < 6) return null
        return Links.of(page.doc).filter { it.url.startsWith("$front/") }.mapNotNull { it.url.removePrefix("$front/").takeUnless(code::containsMatchIn)?.let(Words::chapterNumber) }.filter { it < 20000 }.maxOrNull()?.toInt()
    }
}
