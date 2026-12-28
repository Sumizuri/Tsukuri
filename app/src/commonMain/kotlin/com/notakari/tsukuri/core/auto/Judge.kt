package com.notakari.tsukuri.core.auto

import com.fleeksoft.ksoup.internal.StringUtil
import com.notakari.hashiri.net.HttpRequest
import com.notakari.hashiri.net.Transport
import com.notakari.tsukuri.core.Platform
import com.notakari.tsukuri.core.blocks.Block
import com.notakari.tsukuri.core.blocks.BlockRunner
import com.notakari.tsukuri.core.blocks.BlockSource
import com.notakari.tsukuri.core.blocks.Choose
import com.notakari.tsukuri.core.blocks.Got
import com.notakari.tsukuri.core.blocks.Method
import com.notakari.tsukuri.core.blocks.RunOutcome
import com.notakari.tsukuri.core.blocks.Sample
import com.notakari.tsukuri.core.blocks.Streams
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

// What a source gave when it ran, kept so a later run can be held against it.
class Seen(
    val titles: List<JsonObject>,
    val id: String,
    val details: JsonObject?,
    val chapters: List<JsonObject>,
    val chapter: String,
    val pages: List<String>,
    val text: String,
)

// Runs a block source in the real engine from the list to the last page, and checks each step against the others.
class Judge(private val runner: BlockRunner, private val transport: Transport, private val agent: String?) {
    class Verdict(val parts: List<Part>, val seen: Seen, val needsReferer: Boolean)

    // How many bytes a picture has, or nothing when it does not open.
    suspend fun size(url: String, referer: String?): Int? = load(url, referer)?.takeIf { picture(it) }?.size

    // spare is a title that is known to have chapters, for lists that start with ones that have none yet.
    suspend fun judge(source: BlockSource, word: String, prefer: String? = null, chapter: String? = null, spare: String? = null): Verdict {
        val browse = runner.run(source, null, Method.Search, Sample(feed = source.feeds.firstOrNull()?.id.orEmpty()))
        val titles = Got.results(browse)
        val found = if (word.isBlank()) null else runner.run(source, null, Method.Search, Sample(query = word))
        val second = if (titles.isNotEmpty() && (browse.result as? JsonObject)?.get("metadata") is JsonObject) runner.run(source, null, Method.Search, Sample(feed = source.feeds.firstOrNull()?.id.orEmpty(), page = 2)) else null
        val all = titles + Got.results(found)
        val picked = all.firstOrNull { text(it, "mangaId") == prefer } ?: if (prefer != null && prefer == spare) null else all.firstOrNull()
        val id = picked?.let { text(it, "mangaId") } ?: prefer.orEmpty()
        val search = search(browse, titles, found, second, word)
        if (id.isEmpty()) return Verdict(listOf(search), Seen(titles, "", null, emptyList(), "", emptyList(), ""), false)
        val shown = runner.run(source, null, Method.Chapters, Sample(id = id))
        // A title can be so new that it has no chapters, so two others are asked before the blocks are called wrong.
        if (Got.results(shown).isEmpty() && prefer == null) {
            val other = all.mapNotNull { text(it, "mangaId") }.distinct().filter { it != id }.let { l -> listOfNotNull(l.getOrNull(l.size / 3), l.getOrNull(l.size * 2 / 3), spare?.takeIf { it != id }) }.distinct()
                .firstOrNull { Got.results(runner.run(source, null, Method.Chapters, Sample(id = it))).isNotEmpty() }
            if (other != null) return judge(source, word, other, chapter, other)
        }
        val details = runner.run(source, null, Method.Details, Sample(id = id))
        val chapterRun = shown
        val chapters = Got.results(chapterRun)
        val ids = chapters.mapNotNull { text(it, "id") }
        // A locked chapter opens for nobody here, so a free one is tried.
        val free = chapters.filter { "isLocked" !in it }.mapNotNull { text(it, "id") }.ifEmpty { ids }
        val open = chapter?.takeIf { it in ids } ?: free.getOrNull(free.size / 2)
        val info = Got.info(details)
        val parts = mutableListOf(search, details(details, info, picked), chapters(chapterRun, chapters, id))
        if (open == null) return Verdict(parts, Seen(titles, id, info, chapters, "", emptyList(), ""), false)
        if (Method.Videos in source.needed()) {
            val played = runner.run(source, null, Method.Videos, Sample(id = id, chapter = open))
            val videos = Got.videos(played)
            parts += videos(played, videos)
            parts += extras(source, titles, info)
            return Verdict(parts, Seen(titles, id, info, chapters, open, videos.mapNotNull { text(it, "url") }, ""), false)
        }
        val shows = { out: RunOutcome -> (out.result as? JsonObject)?.let { text(it, "text") != null || (it["pages"] as? JsonArray).orEmpty().isNotEmpty() } == true }
        var read = runner.run(source, null, Method.Pages, Sample(id = id, chapter = open))
        // Where chapters are sold, the oldest one is mostly free.
        val sold = !shows(read) && free.last() != open
        if (sold) runner.run(source, null, Method.Pages, Sample(id = id, chapter = free.last())).takeIf(shows)?.let { read = it }
        val root = read.result as? JsonObject
        val pages = (root?.get("pages") as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull ?: (it as? JsonObject)?.let { o -> text(o, "url") } }
        val prose = root?.let { text(it, "text") }.orEmpty()
        val plain = pages.firstOrNull()?.let { opens(it, null) }
        val referred = if (plain == false) opens(pages.first(), source.base + "/") else plain
        val cut = if (referred == true) cut(pages, if (plain == false) source.base + "/" else null) else null
        val opened = pages(read, pages, prose, referred, cut)
        parts += if (sold && opened.works) Part(Method.Pages, opened.proofs + Proof(false, "A chapter in the middle shows nothing. It may be one to pay for")) else opened
        parts += extras(source, titles, info)
        return Verdict(parts, Seen(titles, id, info, chapters, open, pages, prose), plain == false && referred == true)
    }

    // The genres and orders of a source: they have to be there, and picking one has to change the list.
    private suspend fun extras(source: BlockSource, titles: List<JsonObject>, info: JsonObject?): List<Part> {
        val first = titles.mapNotNull { text(it, "mangaId") }
        return listOf(Method.Genres, Method.Sorts).filter { it in source.used() }.map { method ->
            val out = runner.run(source, null, method, Sample())
            val picks = Got.options(out)
            val proofs = ArrayList(failed(out) + shape(out))
            val what = if (method == Method.Genres) "genres" else "orders"
            proofs += Proof(picks.size > 1, "${picks.size} $what, such as ${picks.take(3).joinToString { it.label }}", must = true)
            if (picks.size > 1) {
                val tags = (info?.get("tags") as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase() }
                val pick = picks.firstOrNull { it.label.lowercase() in tags } ?: if (method == Method.Genres) picks[picks.size / 3] else picks.last()
                val sample = if (method == Method.Genres) Sample(feed = source.feeds.firstOrNull()?.id.orEmpty(), genres = listOf(pick)) else Sample(feed = source.feeds.firstOrNull()?.id.orEmpty(), sort = pick.id)
                val tried = runner.run(source, null, Method.Search, sample)
                val got = Got.results(tried).mapNotNull { text(it, "mangaId") }
                proofs += failed(tried)
                proofs += Proof(got.isNotEmpty(), if (got.isEmpty()) "${pick.label} gave no titles" else "${pick.label} gives ${got.size} titles", must = true)
                if (got.isNotEmpty() && method == Method.Genres) proofs += Proof(got != first || got.size < 3, "They are not just the front page")
                if (method == Method.Genres && tags.isNotEmpty()) proofs += Proof(picks.any { it.label.lowercase() in tags }, "The names fit the tags of a title")
            }
            Part(method, proofs)
        }
    }

    private suspend fun videos(out: RunOutcome, videos: List<JsonObject>): Part {
        val proofs = ArrayList(failed(out) + shape(out))
        proofs += Proof(videos.isNotEmpty(), if (videos.isEmpty()) "No video was found" else "${videos.size} videos", must = true)
        val direct = videos.filter { text(it, "type") != "embed" }
        if (videos.isNotEmpty() && direct.isEmpty()) proofs += Proof(false, "Only players to embed were found, which few apps can open")
        direct.firstOrNull()?.let { one ->
            val url = text(one, "url").orEmpty()
            val plays = plays(url, (one["headers"] as? JsonObject)?.let { text(it, "Referer") }, (one["headers"] as? JsonObject)?.let { text(it, "User-Agent") } ?: agent, text(one, "type") in setOf("hls", "dash"))
            proofs += Proof(plays, if (plays) "The first video opens" else "The first video did not open")
        }
        val subs = direct.sumOf { (it["subtitles"] as? JsonArray)?.size ?: 0 }
        if (subs > 0) proofs += Proof(true, "$subs subtitles")
        return Part(Method.Videos, proofs)
    }

    // When only players were found, they are tried again with the hidden browser. Gives the source and its new check when that finds a video.
    suspend fun pressed(source: BlockSource, verdict: Verdict): Pair<BlockSource, Verdict>? {
        val urls = verdict.seen.pages
        if (Method.Videos !in source.needed() || verdict.parts.none { it.method == Method.Videos && it.proofs.any { p -> !p.ok } }) return null
        fun press(chain: List<Block>): List<Block> = chain.map { b -> when (b) {
            is Streams -> b.copy(press = true)
            is Choose -> b.copy(then = press(b.then), other = press(b.other))
            else -> b
        } }
        val next = source.withChain(Method.Videos, press(source.chain(Method.Videos)))
        val played = runner.run(next, null, Method.Videos, Sample(id = verdict.seen.id, chapter = verdict.seen.chapter))
        val videos = Got.videos(played)
        if (videos.none { text(it, "type") != "embed" }) return null
        val part = videos(played, videos)
        val seen = verdict.seen.let { Seen(it.titles, it.id, it.details, it.chapters, it.chapter, videos.mapNotNull { v -> text(v, "url") }.ifEmpty { urls }, it.text) }
        return next to Verdict(verdict.parts.map { if (it.method == Method.Videos) part else it }, seen, verdict.needsReferer)
    }

    // A playlist is read. A whole file would be too much, so only its headers are asked for.
    private suspend fun plays(url: String, referer: String?, agent: String?, list: Boolean): Boolean = try {
        val headers = buildMap { agent?.let { put("User-Agent", it) }; referer?.let { put("Referer", it) } }
        if (list || Regex("(?i)\\.(m3u8|mpd)(\\?|$)").containsMatchIn(url)) {
            val answer = transport.send(HttpRequest(url, "GET", headers))
            answer.status in 200..299 && answer.body.copyOf(minOf(answer.body.size, 400)).decodeToString().let { "#EXTM3U" in it || "<MPD" in it }
        } else {
            val fine = { a: com.notakari.hashiri.net.RawResponse -> a.status in 200..399 && !a.headers["content-type"].orEmpty().startsWith("text/") }
            // Some servers refuse to give only the headers, so the first bytes are asked for then.
            fine(follow(url, "HEAD", headers)) || kotlinx.coroutines.withTimeoutOrNull(8000) { fine(follow(url, "GET", headers + ("Range" to "bytes=0-1023"))) } == true
        }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        false
    }

    private suspend fun follow(url: String, method: String, headers: Map<String, String>): com.notakari.hashiri.net.RawResponse {
        var at = url
        repeat(4) {
            val answer = transport.send(HttpRequest(at, method, headers))
            val to = answer.headers["location"]?.takeIf { answer.status in 300..399 } ?: return answer
            at = StringUtil.resolve(at, to)
        }
        return transport.send(HttpRequest(at, method, headers))
    }

    private fun failed(out: RunOutcome): List<Proof> = out.error?.let { listOf(Proof(false, it.take(160), must = true)) }.orEmpty()

    private fun shape(out: RunOutcome): List<Proof> = out.issues.filter { it.severity.name == "Fail" }.take(3).map { Proof(false, "${it.path} ${it.message}", must = true) }

    private fun search(out: RunOutcome, titles: List<JsonObject>, found: RunOutcome?, second: RunOutcome?, word: String): Part {
        val names = titles.mapNotNull { text(it, "title") }
        val proofs = ArrayList(failed(out) + shape(out))
        proofs += Proof(titles.isNotEmpty(), if (titles.isEmpty()) "The list is empty" else "${titles.size} titles in the list", must = true)
        if (titles.isNotEmpty()) {
            proofs += Proof(names.size >= titles.size * 0.9 && names.toSet().size >= names.size * 0.7, "${names.size} of them have a name", must = true)
            val covers = titles.count { text(it, "image") != null }
            proofs += Proof(covers >= titles.size * 0.6, "$covers of them have a cover")
        }
        if (second != null) {
            val more = Got.results(second).mapNotNull { text(it, "mangaId") }
            val first = titles.mapNotNull { text(it, "mangaId") }.toSet()
            proofs += Proof(more.count { it !in first } > more.size / 3, if (more.isEmpty()) "Page 2 gave nothing" else "Page 2 gives ${more.count { it !in first }} new titles")
        }
        if (found != null) {
            val hits = Got.results(found)
            val right = hits.count { text(it, "title").orEmpty().contains(word, true) }
            proofs += Proof(right > 0 && (right >= minOf(hits.size, 5) / 2 || text(hits.first(), "title").orEmpty().contains(word, true)), if (hits.isEmpty()) "Searching for \"$word\" gave nothing" else "Searching for \"$word\" gave ${hits.size}, $right with that word")
        }
        return Part(Method.Search, proofs)
    }

    private fun details(out: RunOutcome, info: JsonObject?, listed: JsonObject?): Part {
        val proofs = ArrayList(failed(out) + shape(out))
        val title = info?.let { text(it, "title") }
        val known = listed?.let { text(it, "title") }.orEmpty()
        proofs += Proof(title != null, if (title == null) "No title on the details page" else "The title is $title", must = true)
        if (title != null && known.isNotEmpty()) proofs += Proof(Words.alike(title, known) >= 0.6, "It fits the name in the list", must = true)
        proofs += Proof(info?.let { text(it, "image") } != null, "It has a cover")
        proofs += Proof((info?.let { text(it, "desc") }?.length ?: 0) >= 20, "It has a description")
        val more = listOf("author", "artist", "status", "tags", "altTitles", "rating", "year", "publisher", "views", "ageRating", "banner", "related", "cast").filter { Got.has(info, it) && info?.let { o -> text(o, it) } != "UNKNOWN" }
        proofs += Proof(more.isNotEmpty(), if (more.isEmpty()) "No author, status or tags found" else "Also found: ${more.joinToString()}")
        return Part(Method.Details, proofs)
    }

    private fun chapters(out: RunOutcome, list: List<JsonObject>, title: String): Part {
        val proofs = ArrayList(failed(out) + shape(out))
        proofs += Proof(list.isNotEmpty(), if (list.isEmpty()) "No chapters" else "${list.size} chapters", must = true)
        if (list.isNotEmpty()) {
            proofs += Proof(list.count { text(it, "name") != null } >= list.size * 0.9, "They have names")
            // A film is its own only episode.
            if (list.size == 1 && text(list.first(), "id") != title) proofs += Proof(false, "Only one chapter, so look if the site shows more")
            val numbers = list.mapNotNull { (it["number"] as? JsonPrimitive)?.doubleOrNull }
            proofs += Proof(numbers.size >= list.size * 0.6, "${numbers.size} have a number")
            // Numbers far above the count mean the page only had a part of the list.
            val top = numbers.maxOrNull() ?: 0.0
            if (list.size > 4 && top > list.size * 1.6 && top - (numbers.minOrNull() ?: 0.0) < list.size * 1.2) proofs += Proof(false, "The numbers go up to ${top.toInt()} but only ${list.size} came out, so older ones may be missing")
            val more = listOf("time", "volume", "group", "language", "season", "thumbnail", "duration", "isLocked").filter { key -> list.any { key in it } }
            if (more.isNotEmpty()) proofs += Proof(true, "Also found: ${more.joinToString { if (it == "isLocked") "locks" else it }}")
            if (numbers.size > 2) proofs += Proof(numbers.first() >= numbers.last(), "The newest is first")
        }
        return Part(Method.Chapters, proofs)
    }

    private fun pages(out: RunOutcome, pages: List<String>, prose: String, opens: Boolean?, cut: Pair<Int, Int>?): Part {
        val proofs = ArrayList(failed(out) + shape(out).filter { prose.isEmpty() })
        if (prose.isNotEmpty()) {
            proofs += Proof(prose.length > 400, "${prose.length} letters of text", must = true)
        } else {
            proofs += Proof(pages.isNotEmpty(), if (pages.isEmpty()) "No pages" else "${pages.size} pages", must = true)
            if (pages.isNotEmpty()) {
                proofs += Proof(pages.size > 1, "More than one page")
                proofs += Proof(pages.toSet().size == pages.size, "No page twice")
                if (cut != null) proofs += Proof(false, "The pages look cut into ${cut.first} by ${cut.second} tiles in a mixed order. The Unscramble pages block joins them once the order is known")
                proofs += Proof(opens == true, if (opens == true) "The first picture opens" else "The first picture did not open")
            }
        }
        return Part(Method.Pages, proofs)
    }

    // Two pages from the middle have to be cut the same way, since a drawing alone can have straight lines too.
    private suspend fun cut(pages: List<String>, referer: String?): Pair<Int, Int>? {
        if (pages.size < 3) return null
        val first = load(pages[pages.size / 2], referer)?.let(Platform::shade)?.let(CutUp::tiles) ?: return null
        return first.takeIf { it == load(pages[pages.size / 2 + 1], referer)?.let(Platform::shade)?.let(CutUp::tiles) }
    }

    private suspend fun opens(url: String, referer: String?): Boolean = load(url, referer)?.let(::picture) == true

    private suspend fun load(url: String, referer: String?): ByteArray? = try {
        val headers = buildMap {
            agent?.let { put("User-Agent", it) }
            put("Accept", "image/*,*/*")
            referer?.let { put("Referer", it) }
        }
        var at = url
        var answer = transport.send(HttpRequest(at, "GET", headers))
        repeat(3) {
            val to = answer.headers["location"]
            if (answer.status in 300..399 && to != null) {
                at = com.notakari.hashiri.net.resolveUrl(at, to)
                answer = transport.send(HttpRequest(at, "GET", headers))
            }
        }
        answer.body.takeIf { answer.status in 200..299 }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

    // Looks at the first bytes, since some sites send a page or a wrong type instead of a picture.
    private fun picture(b: ByteArray): Boolean {
        if (b.size < 12) return false
        val head = CharArray(12) { (b[it].toInt() and 255).toChar() }.concatToString()
        return head.startsWith("\u00FF\u00D8") || head.startsWith("\u0089PNG") || head.startsWith("GIF8") || head.startsWith("RIFF") || head.substring(4).startsWith("ftyp") || head.trimStart().startsWith("<svg")
    }

    private fun text(o: JsonObject, key: String): String? = (o[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
}
