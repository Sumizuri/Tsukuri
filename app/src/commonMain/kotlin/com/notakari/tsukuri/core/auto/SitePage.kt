package com.notakari.tsukuri.core.auto

import com.fleeksoft.ksoup.nodes.Document
import com.notakari.hashiri.browser.PageBrowser
import com.notakari.hashiri.browser.RenderRequest
import com.notakari.hashiri.net.HostRules
import com.notakari.hashiri.net.HttpRequest
import com.notakari.hashiri.net.HttpRules
import com.notakari.hashiri.net.SourceHttp
import com.notakari.hashiri.net.Transport
import com.notakari.hashiri.nowMillis
import com.notakari.tsukuri.core.blocks.PagePick
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// One loaded page: where it is, what came back, and the addresses it asked for when the browser opened it.
class SitePage(val url: String, val asked: String, val status: Int, val text: String, val browser: Boolean, val calls: List<String> = emptyList(), val posted: Boolean = false) {
    val doc: Document by lazy { PagePick.parse(markup ?: text, url) }

    // The HTML some calls put inside of JSON.
    private val markup: String? by lazy {
        if (!text.trimStart().startsWith("{")) return@lazy null
        val root = JsonLook.parse(text) as? JsonObject ?: return@lazy null
        (root.values + (root["data"] as? JsonObject)?.values.orEmpty()).mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.filter { Regex("<\\w+[\\s>]").containsMatchIn(it) }.joinToString("\n").takeIf { it.isNotEmpty() }
    }

    val json: Boolean by lazy { markup == null && text.trimStart().let { it.startsWith("{") || it.startsWith("[") } }

    // True when the page is an empty shell that its scripts fill.
    val shell: Boolean by lazy {
        val copy = doc.clone()
        copy.select("script, style, noscript, svg").remove()
        !json && copy.body().text().length < 400 && copy.select("a[href]").size < 12 && doc.select("script").size > 1
    }
}

// Too many pages were asked for, so the walk stops instead of loading the site.
class PageBudgetException(message: String) : Exception(message)

// Loads the pages of one site for the walk: slowly, never the same page twice, and only up to a limit.
class SiteWeb(
    transport: Transport,
    rules: HttpRules,
    private val browser: PageBrowser?,
    private val most: Int = 70,
    private val gap: Long = 500,
    private val seen: (SitePage) -> Unit = {},
) {
    private val http = SourceHttp("auto", transport, HostRules(null), rules, null, browser)
    private val kept = HashMap<String, SitePage>()
    private var last = 0L

    var asked = 0
        private set

    // Set when the pages of this site only make sense once a browser ran their scripts.
    var needsBrowser = false

    // Sent instead of the phone one the apps use, for sites that lead phones to a smaller site.
    var agent: String? = null

    val hasBrowser: Boolean get() = browser != null

    suspend fun page(url: String, render: Boolean = needsBrowser, post: String? = null): SitePage {
        val real = render && browser != null
        val key = (if (real) "browser " else "") + (if (post != null) "POST $post " else "") + url
        kept[key]?.let { return it }
        if (asked >= most) throw PageBudgetException("Stopped after $most pages, so the site is not loaded too much")
        val wait = last + gap - nowMillis()
        if (wait > 0) delay(wait)
        asked++
        try {
            val page = if (real) rendered(url) else plain(url, post)
            kept[key] = page
            if (page.status in 200..299) seen(page)
            return page
        } finally {
            last = nowMillis()
        }
    }

    // The same page, or null when it cannot be loaded.
    suspend fun tryPage(url: String, render: Boolean = needsBrowser, post: String? = null): SitePage? = try {
        page(url, render, post).takeIf { it.status in 200..299 }
    } catch (error: CancellationException) {
        throw error
    } catch (error: PageBudgetException) {
        throw error
    } catch (_: Exception) {
        null
    }

    private suspend fun plain(url: String, post: String?): SitePage {
        val headers = if (post != null) mapOf("Content-Type" to if (post.trimStart().startsWith("{")) "application/json" else "application/x-www-form-urlencoded", "X-Requested-With" to "XMLHttpRequest") else emptyMap<String, String>()
        val answer = http.send(HttpRequest(url, if (post != null) "POST" else "GET", headers + listOfNotNull(agent?.let { "User-Agent" to it }), post))
        return SitePage(answer.url, url, answer.status, answer.data, false, posted = post != null)
    }

    // What a script says that ran in the page of an address, or nothing when there is no browser.
    suspend fun ask(url: String, script: String, early: Boolean = false): String? {
        if (browser == null || asked >= most) return null
        asked++
        return try {
            withTimeoutOrNull(70.seconds) { browser.render(if (early) RenderRequest(url, early = script, timeout = 25.seconds) else RenderRequest(url, script = script, timeout = 25.seconds)) }?.result
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        } finally {
            last = nowMillis()
        }
    }

    // Waits until the page has stopped growing and loading for two seconds, since many sites show an empty frame first.
    private val quiet = """
        new Promise(function (done) {
          var start = Date.now(), since = start, last = '';
          (function look() {
            var now = Date.now(), at = document.getElementsByTagName('*').length + '/' + performance.getEntriesByType('resource').length;
            if (at !== last) { last = at; since = now; }
            if (now - since > 2000 || now - start > 14000) done('ok'); else setTimeout(look, 250);
          })();
        })
    """.trimIndent()

    // The same page asked for anew, as a computer would.
    suspend fun asComputer(url: String): SitePage {
        agent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0 Safari/537.36"
        kept.clear()
        return page(url, render = false)
    }

    private suspend fun rendered(url: String): SitePage {
        // The browser has its own limits, but one that never answers at all must not stop the whole walk.
        val answer = withTimeoutOrNull(70.seconds) { browser!!.render(RenderRequest(url, capture = ".", script = quiet, timeout = 25.seconds)) } ?: throw IllegalStateException("The hidden browser gave no answer")
        return SitePage(answer.url, url, 200, answer.html, true, answer.resources)
    }
}
