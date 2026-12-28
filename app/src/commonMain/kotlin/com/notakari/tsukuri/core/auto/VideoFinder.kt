package com.notakari.tsukuri.core.auto

import com.fleeksoft.ksoup.nodes.Element
import com.notakari.tsukuri.core.blocks.PagePick
import com.notakari.tsukuri.core.blocks.Streams
import kotlin.io.encoding.Base64

// Tells whether a page plays something: a video in it, a list of servers, or the player of another site in a frame.
class VideoFinder(private val page: SitePage, private val other: SitePage?) {
    private val video = Regex("(?i)(?:https?:)?//?[^\"'\\s<>()]+?\\.(?:m3u8|mpd|mp4|mkv)(?=[?\"'\\s<>)\\\\]|$)")
    private val strange = Regex("(?i)youtube|youtu\\.be|google|facebook|twitter|disqus|doubleclick|recaptcha|analytics|/ads?[/.]")

    fun find(): Reading? {
        val text = clean(page.text)
        val shared = other?.let { clean(it.text) }.orEmpty()
        val direct = (video.findAll(text).map { it.value } + page.calls.filter { video.containsMatchIn(it) }).filter { !Regex("(?i)trailer|preview|sample|sprite|test-?videos?\\b|big_?buck_?bunny").containsMatchIn(it) && it !in shared }.distinct().toList()
        val servers = servers()
        val frames = page.doc.select("iframe").mapNotNull(::frame).filter { !strange.containsMatchIn(it) }.filter { it !in shared || other == null }.distinct()
        val scripted = if (direct.isEmpty() && servers == null) scripted(page).filter { it !in other?.let(::scripted).orEmpty() } else emptyList()
        val carried = frames.any { Regex("(?i)https?(%3A|:)[^&]*\\.(m3u8|mp4|mpd)").containsMatchIn(it.substringAfter('?', "")) }
        if (direct.isEmpty() && servers == null && frames.isEmpty() && scripted.isEmpty()) return null
        val css = servers?.first.orEmpty()
        val sample = direct.ifEmpty { servers?.second.orEmpty().ifEmpty { scripted.ifEmpty { frames } } }
        val score = when {
            direct.isNotEmpty() -> 6.0
            servers != null || carried -> 4.6
            scripted.isNotEmpty() -> 4.2
            // A frame alone can be an advert, so the address or the page has to say that something is watched here.
            Regex("(?i)episode|watch|player|embed|movie|/ep-?\\d|anime").containsMatchIn(page.url + " " + frames.first()) -> 3.4
            else -> 0.6
        }
        val count = maxOf(direct.size, servers?.second?.size ?: 0, maxOf(frames.size, scripted.size))
        return Reading(listOf(Streams(css = css)), if (css.isEmpty()) "The video of the page" else "The servers in $css", count, false, score, sample.take(3), video = true)
    }

    // Players a script writes into the page, also when the script was packed to be small.
    private fun scripted(page: SitePage): List<String> {
        val code = page.doc.select("script").joinToString("\n") { it.data() + "\n" + unpack(it.data()) }.let(::clean).replace(Regex("\\\\+(['\"])"), "$1")
        val own = page.url.substringAfter("://").substringBefore('/')
        val frames = Regex("(?i)<iframe[^>]+?src=[\"']([^\"'\\s]+)").findAll(code).map { it.groupValues[1] }
        val named = Regex("(?i)[\"']((?:https?:)?//[^\"'\\s<>]+?/(?:e|v|f|d|embed|player|watch|play|video)[/\\-.?][^\"'\\s<>]*)[\"']").findAll(code).map { it.groupValues[1] }.filter { own !in it.substringBefore('?') }
        return (frames + named).filter { !strange.containsMatchIn(it) && !Regex("(?i)\\.(js|css|png|jpe?g|webp|gif|svg|json|xml|vtt|srt)(\\?|$)").containsMatchIn(it) }.distinct().take(20).toList()
    }

    private fun unpack(code: String): String = packed.findAll(code).joinToString("\n", transform = ::words)

    private fun words(m: MatchResult): String {
        val base = m.groupValues[2].toInt()
        val words = m.groupValues[3].split('|')
        val digits = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
        return Regex("\\w+").replace(m.groupValues[1]) { w ->
            val at = w.value.fold(0L) { n, c -> digits.indexOf(c).let { d -> if (n < 0 || d < 0 || d >= base || n > 100_000) -1L else n * base + d } }
            words.getOrNull(at.toInt())?.takeIf { at >= 0 && it.isNotEmpty() } ?: w.value
        }
    }

    private val packed = Regex("\\}\\s*\\(\\s*'((?:[^'\\\\]++|\\\\.)*+)'\\s*,\\s*(\\d+)\\s*,\\s*\\d+\\s*,\\s*'((?:[^'\\\\]++|\\\\.)*+)'\\s*\\.split\\('\\|'\\)")

    private fun clean(text: String) = text.replace("\\/", "/").replace("\\u002F", "/").replace("&amp;", "&")

    private fun frame(e: Element): String? = listOf("data-src", "data-lazy-src", "data-litespeed-src", "src").map { e.attr(it).trim() }.firstOrNull { it.isNotEmpty() && !Regex("^(about|javascript|data):").containsMatchIn(it) }

    // Buttons that each hold the address of a player, plain, in base64 or as the HTML of a frame.
    private fun servers(): Pair<String, List<String>>? {
        val held = page.doc.body().select("a, li, button, option, div, span").filter { !Links.inFrame(it) }.mapNotNull { e -> held(e)?.let { e to it } }
        val group = held.groupBy { (e, _) -> PagePick.simple(e) }.values.filter { it.size in 1..30 && it.first().first.text().isNotBlank() }.maxByOrNull { it.size } ?: return null
        val css = Selectors.forItems(page.doc, group.map { it.first })?.css ?: return null
        return css to group.map { it.second }
    }

    private fun held(e: Element): String? {
        val values = e.attributes().filter { it.key.startsWith("data-") || it.key == "value" }
        return values.firstNotNullOfOrNull { (key, value) ->
            val raw = value.orEmpty().trim()
            // The name of the attribute can already say that a player is in it.
            val told = Regex("(?i)video|embed|iframe|player").containsMatchIn(key)
            val text = if (Regex("^[A-Za-z0-9+/=]{24,}$").matches(raw)) runCatching { Base64.decode(raw).decodeToString() }.getOrDefault(raw) else raw
            val url = Regex("(?i)<iframe[^>]+src=[\"']([^\"']+)").find(text)?.groupValues?.get(1) ?: text
            url.takeIf { Regex("(?i)^(https?:)?//").containsMatchIn(it) && !strange.containsMatchIn(it) && !Regex("(?i)\\.(jpe?g|png|webp|gif|avif|svg|css|js)(\\?|$)").containsMatchIn(it) && (told || Regex("(?i)embed|player|/e/|/v/|video|stream|watch|play").containsMatchIn(it) || video.containsMatchIn(it)) }
        }
    }
}
