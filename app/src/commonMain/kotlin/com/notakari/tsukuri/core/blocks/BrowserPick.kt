package com.notakari.tsukuri.core.blocks

import com.fleeksoft.ksoup.Ksoup
import com.notakari.hashiri.net.resolveUrl
import com.notakari.tsukuri.core.LocalServer
import com.notakari.tsukuri.core.PageAsk
import com.notakari.tsukuri.core.PageReply
import com.notakari.tsukuri.system.formDecoded
import com.notakari.tsukuri.system.formEncoded
import kotlin.concurrent.Volatile
import kotlin.uuid.Uuid
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

// Picking in the person's own web browser: Tsukuri serves the fetched page on a local address only this device can open.
class BrowserPick(private val bar: Boolean = true) : PickWindow {
    private var server: LocalServer? = null
    private var ended = CompletableDeferred<Unit>()
    private val events = Channel<PickEvent>(Channel.UNLIMITED)
    private val token = Uuid.random().toHexString()

    @Volatile private var html = ""

    @Volatile private var url = ""

    @Volatile private var version = 0

    @Volatile private var menu = "{\"seq\":0}"

    @Volatile private var seq = 0

    @Volatile private var reveal: List<String> = emptyList()

    override val open: Boolean get() = server != null

    // The address to open in the browser.
    val address: String get() = "http://127.0.0.1:${server?.port ?: 0}/t/$token/page"

    override suspend fun open(url: String, html: String) {
        update(url, html)
        if (server != null) return
        ended = CompletableDeferred()
        server = LocalServer(::answer)
    }

    // Shows another page: an open browser tab reloads by itself.
    fun update(url: String, html: String, reveal: List<String> = this.reveal) {
        if (url == this.url && html == this.html && reveal == this.reveal) return
        this.url = url
        this.html = html
        this.reveal = reveal
        version++
    }

    override suspend fun poll(): List<PickEvent> = generateSequence { events.tryReceive().getOrNull() }.toList()

    // Kept until the page asks again. The question stays for pages that load later.
    @Volatile private var lastAsk: JsonObject = PickUpdate.ask(null)

    override suspend fun update(message: JsonObject) {
        if ("ask" in message) lastAsk = message
        seq++
        menu = JsonObject(lastAsk + message + ("seq" to JsonPrimitive(seq))).toString()
    }

    override suspend fun closed() = ended.await()

    override suspend fun close() {
        server?.close()
        server = null
        ended.complete(Unit)
    }

    private fun answer(asked: PageAsk): PageReply {
        if (!asked.path.startsWith("/t/$token/")) return PageReply("text/plain", "not here", 404)
        val query = asked.query.split('&').associate { it.substringBefore('=') to formDecoded(it.substringAfter('=', "")) }
        return when (asked.path.substringAfter("/t/$token/")) {
            "page" -> PageReply("text/html; charset=utf-8", page())
            "img" -> query["u"]?.takeIf { it.startsWith("http") }?.let { PagePictures.get(it, url) }?.let { PageReply(it.type, it.bytes) } ?: PageReply("text/plain", "no picture", 404)
            "menu" -> PageReply("application/json", if (query["v"]?.toIntOrNull() != version) "{\"reload\":true}" else menu)
            "event" -> {
                runCatching { Json.parseToJsonElement(asked.body.decodeToString()) as JsonObject }.getOrNull()?.let { events.trySend(PickEvent.parse(it)) }
                PageReply("text/plain", "ok")
            }
            else -> PageReply("text/plain", "not here", 404)
        }
    }

    // The page as the source sees it: no scripts, links pointing at the site, pictures through Tsukuri, and the pick script added.
    private fun page(): String {
        val doc = Ksoup.parse(html, url)
        doc.select("script, base, noscript, meta[http-equiv~=(?i)content-security-policy]").remove()
        doc.select("source[srcset]").remove()
        val base = "http://127.0.0.1:${server?.port}/t/$token"
        doc.select("img").forEach { img ->
            val real = listOf("data-src", "data-lazy-src", "data-original", "src").firstNotNullOfOrNull { a -> img.absUrl(a).takeIf { img.attr(a).isNotBlank() && !img.attr(a).startsWith("data:") } }
                ?: img.attr("srcset").trim().split(Regex("\\s+")).firstOrNull()?.takeIf { it.isNotBlank() }?.let { resolveUrl(url, it) }
            if (real != null) {
                img.attr("data-ts-src", real)
                img.attr("src", "$base/img?u=" + formEncoded(real))
            }
            img.removeAttr("srcset").removeAttr("sizes").removeAttr("loading")
        }
        val head = doc.head()
        head.prependElement("style").text("html,body{opacity:1!important;visibility:visible!important}[id*=preload],[class*=preloader]{display:none!important}")
        head.prependElement("meta").attr("name", "referrer").attr("content", "no-referrer")
        head.prependElement("base").attr("href", url)
        // A page with no word about phones would show tiny, with the menu for picking as small.
        if (doc.selectFirst("meta[name=viewport]") == null) head.prependElement("meta").attr("name", "viewport").attr("content", "width=device-width, initial-scale=1")
        head.prependElement("meta").attr("charset", "utf-8")
        doc.body().appendElement("script").appendChild(com.fleeksoft.ksoup.nodes.DataNode(PickScript.make(base, version, seq, reveal, (lastAsk["ask"] as? JsonPrimitive)?.content.orEmpty(), bar)))
        return doc.outerHtml()
    }
}
