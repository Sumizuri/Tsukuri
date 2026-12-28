package com.notakari.tsukuri.core.auto

import com.notakari.tsukuri.core.blocks.BlockCode
import com.notakari.tsukuri.core.blocks.BlockSource
import com.notakari.tsukuri.core.blocks.Fetch
import com.notakari.tsukuri.core.blocks.Method

// What versioning.json says about a source, worked out from what the walk saw.
class Listing(
    val language: String = "en",
    val rating: String = "safe",
    val medium: String = "comics",
    val icon: String = "",
    val description: String = "",
    val capabilities: List<String> = basic,
    val bigCovers: Boolean = false,
) {
    companion object {
        val basic: List<String> = listOf("browse", "search", "details", "chapters", "reader")

        // What the blocks themselves can do.
        fun abilities(source: BlockSource): List<String> {
            val video = Method.Videos in source.needed()
            return basic.filter { it != "reader" || !video } + listOfNotNull("genres".takeIf { Method.Genres in source.used() }, "videos".takeIf { video })
        }

        fun of(source: BlockSource, home: SitePage?, pages: List<SitePage>, seen: Seen, novel: Boolean, genres: List<String>): Listing {
            val video = Method.Videos in source.needed()
            val all = listOfNotNull(home) + pages
            val words = genres.map { it.lowercase() }
            val meta = home?.doc?.select("meta[name=rating], meta[http-equiv=PICS-Label]")?.joinToString(" ") { it.attr("content") }.orEmpty()
            val age = (seen.details?.get("ageRating") as? kotlinx.serialization.json.JsonPrimitive)?.content?.toDoubleOrNull() ?: 0.0
            val front = home?.doc?.title().orEmpty() + " " + home?.doc?.selectFirst("meta[name=description]")?.attr("content").orEmpty()
            val adult = Regex("(?i)adult|mature|RTA-5042").containsMatchIn(meta) || Regex("(?i)\\b(hentai|porn|18\\+|xxx)").containsMatchIn(front)
            val rating = if (adult) "adult" else if (age >= 16 || words.any { Regex("\\b(adult|smut|hentai|mature|ecchi|erotica)\\b").containsMatchIn(it) }) "mature" else "safe"
            val icon = home?.doc?.select("link[rel~=(?i)icon]")?.maxByOrNull { Regex("\\d+").find(it.attr("sizes"))?.value?.toIntOrNull() ?: if ("apple" in it.attr("rel")) 180 else 16 }?.absUrl("href").orEmpty()
            return Listing(Language.of(all.map { it.doc }), rating, if (video) "anime" else if (novel) "novel" else "comics", icon, about(source, all, seen, novel, video, words), abilities(source), source.bigCover.isNotBlank())
        }

        // The first line says what there is to read, and the rest only names limits that were met.
        private fun about(source: BlockSource, pages: List<SitePage>, seen: Seen, novel: Boolean, video: Boolean, genres: List<String>): String {
            // A genre called Drama does not make a site one for dramas.
            val text = pages.joinToString(" ") { it.doc.title() + " " + it.doc.body().text().take(6000) }.let { t -> genres.fold(t) { all, g -> all.replace(Regex("(?i)\\b${Regex.escape(g)}\\b"), " ") } }
            val kinds = when {
                video -> listOf("Anime" to "anime", "Donghua" to "donghua", "Movies" to "(movies|films?|pel[ií]culas|filmes)", "Series" to "(tv shows?|series|s[eé]ries)", "Dramas" to "([kcj]-?dramas?|dramas)").filter { Regex("(?i)\\b${it.second}\\b").containsMatchIn(text) }.map { it.first }.ifEmpty { listOf("Videos") }
                novel -> listOf("Web Novels", "Light Novels").filter { text.contains(it.removeSuffix("s"), true) }.ifEmpty { listOf("Novels") }
                else -> listOf("Manga", "Manhwa", "Manhua", "Webtoons").filter { Regex("(?i)\\b" + it.removeSuffix("s")).containsMatchIn(text) }.ifEmpty { listOf("Comics") }
            }
            val limits = listOfNotNull(
                "Locked Chapters".takeIf { seen.chapters.any { "isLocked" in it } },
                "Web View".takeIf { Method.entries.any { m -> BlockCode.deep(source.chain(m)).any { it is Fetch && it.on && it.browser } } },
            )
            return kinds.joinToString("・") + if (limits.isEmpty()) "" else "\n\nRestrictions:\n" + limits.joinToString("\n") { "・$it" }
        }
    }
}

// Tells the language of a site from its writing, since many sites say English in their code and mean another one.
object Language {
    private val scripts = listOf(
        "ja" to Regex("[\\u3040-\\u30ff]"), "ko" to Regex("[\\uac00-\\ud7af]"), "zh" to Regex("[\\u4e00-\\u9fff]"), "ru" to Regex("[\\u0400-\\u04ff]"),
        "ar" to Regex("[\\u0600-\\u06ff]"), "th" to Regex("[\\u0e00-\\u0e7f]"), "he" to Regex("[\\u0590-\\u05ff]"), "vi" to Regex("[ạảấầẩẫậắằẳẵặẹẻẽếềểễệỉịọỏốồổỗộớờởỡợụủứừửữựỳỵỷỹđ]"),
    )
    private val small = mapOf(
        "en" to "the and of to is with for that from his her", "es" to "el la los las que con una por para del pero su", "pt" to "o os que com uma não para do da em mas seu", "fr" to "le les des et une dans est pour qui avec sur sa",
        "it" to "il gli che di una per con non del della sono suo", "de" to "der die das und ist ein eine mit von nicht auf sein", "id" to "yang dan di dengan untuk dari ini itu tidak adalah dalam ke", "tr" to "ve bir bu için ile olan çok ama gibi daha onun değil", "pl" to "i w na się nie jest z do że jak od jego",
    ).mapValues { it.value.split(' ').toSet() }

    fun of(docs: List<com.fleeksoft.ksoup.nodes.Document>): String {
        val said = docs.firstNotNullOfOrNull { it.selectFirst("html")?.attr("lang")?.trim()?.takeIf { l -> l.length >= 2 } }?.replace('_', '-').orEmpty()
        val text = docs.takeLast(2).joinToString(" ") { it.body().text().take(8000) }
        val letters = text.count(Char::isLetter).coerceAtLeast(1)
        scripts.firstOrNull { (_, r) -> r.findAll(text).count() > letters * (if (r.pattern.startsWith("[ạ")) 0.04 else 0.15) }?.let { return code(it.first, said) }
        val words = Words.words(text)
        val counts = small.mapValues { (_, own) -> words.count { it in own } }
        val best = counts.maxByOrNull { it.value } ?: return "en"
        val own = counts[said.take(2).lowercase()]
        return when {
            said.isNotEmpty() && (best.value < 12 || own != null && best.value < own * 2) -> code(said.take(2).lowercase(), said)
            best.value >= 6 -> code(best.key, said)
            else -> if (said.isEmpty()) "en" else code(said.take(2).lowercase(), said)
        }
    }

    // The code of the site is kept when it only says more about the same language, such as pt-BR.
    private fun code(found: String, said: String): String = if (said.startsWith(found, true) && Regex("(?i)^(pt-br|es-419|es-la|zh-hans|zh-hant|zh-tw|zh-hk)$").matches(said)) said.substringBefore('-').lowercase() + "-" + said.substringAfter('-').let { if (it.length == 2) it.uppercase() else it } else found
}
