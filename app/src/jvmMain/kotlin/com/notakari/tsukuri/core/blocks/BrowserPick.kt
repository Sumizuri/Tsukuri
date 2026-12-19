package com.notakari.tsukuri.core.blocks

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue

// Picking in the person's own web browser: Tsukuri serves the fetched page on a local address only this computer can open.
class BrowserPick(private val bar: Boolean = true) : PickWindow {
    private var server: HttpServer? = null
    private var ended = CompletableDeferred<Unit>()
    private val events = ConcurrentLinkedQueue<PickEvent>()
    private val token = UUID.randomUUID().toString().replace("-", "")

    @Volatile private var html = ""

    @Volatile private var url = ""

    @Volatile private var version = 0

    @Volatile private var menu = "{\"seq\":0}"

    @Volatile private var seq = 0

    @Volatile private var reveal: List<String> = emptyList()

    override val open: Boolean get() = server != null

    // The address to open in the browser.
    val address: String get() = "http://127.0.0.1:${server?.address?.port ?: 0}/t/$token/page"

    override suspend fun open(url: String, html: String) {
        update(url, html)
        if (server != null) return
        ended = CompletableDeferred()
        val made = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        made.createContext("/t/$token/") { exchange -> exchange.use { answer(it) } }
        made.executor = java.util.concurrent.Executors.newFixedThreadPool(6) { r -> Thread(r, "tsukuri-pick").apply { isDaemon = true } }
        made.start()
        server = made
    }

    // Shows another page: an open browser tab reloads by itself.
    fun update(url: String, html: String, reveal: List<String> = this.reveal) {
        if (url == this.url && html == this.html && reveal == this.reveal) return
        this.url = url
        this.html = html
        this.reveal = reveal
        version++
    }

    override suspend fun poll(): List<PickEvent> = generateSequence { events.poll() }.toList()

    // Kept until the page asks again. The question stays for pages that load later.
    @Volatile private var lastAsk: JsonObject = PickUpdate.ask(null)

    override suspend fun update(message: JsonObject) {
        if ("ask" in message) lastAsk = message
        seq++
        menu = JsonObject(lastAsk + message + ("seq" to JsonPrimitive(seq))).toString()
    }

    override suspend fun closed() = ended.await()

    override suspend fun close() {
        server?.stop(0)
        server = null
        ended.complete(Unit)
    }

    private fun answer(exchange: HttpExchange) {
        val path = exchange.requestURI.path.substringAfter("/t/$token/")
        when {
            path == "page" -> send(exchange, "text/html; charset=utf-8", page())
            path == "img" -> {
                val address = exchange.requestURI.rawQuery.orEmpty().substringAfter("u=").substringBefore('&').let { java.net.URLDecoder.decode(it, Charsets.UTF_8) }
                val picture = address.takeIf { it.startsWith("http") }?.let { PagePictures.get(it, url) }
                if (picture == null) send(exchange, "text/plain", "no picture", 404) else sendBytes(exchange, picture.type, picture.bytes)
            }
            path == "menu" -> {
                val asked = exchange.requestURI.query.orEmpty().split('&').associate { it.substringBefore('=') to it.substringAfter('=') }
                val body = if (asked["v"]?.toIntOrNull() != version) "{\"reload\":true}" else menu
                send(exchange, "application/json", body)
            }
            path == "event" && exchange.requestMethod == "POST" -> {
                val text = exchange.requestBody.readBytes().decodeToString()
                runCatching { Json.parseToJsonElement(text) as JsonObject }.getOrNull()?.let { events += PickEvent.parse(it) }
                send(exchange, "text/plain", "ok")
            }
            else -> send(exchange, "text/plain", "not here", 404)
        }
    }

    // The page as the source sees it: no scripts, links pointing at the site, pictures through Tsukuri, and the pick script added.
    private fun page(): String {
        val doc = org.jsoup.Jsoup.parse(html, url)
        doc.select("script, base, noscript, meta[http-equiv~=(?i)content-security-policy]").remove()
        doc.select("source[srcset]").remove()
        val base = "http://127.0.0.1:${server?.address?.port}/t/$token"
        doc.select("img").forEach { img ->
            val real = listOf("data-src", "data-lazy-src", "data-original", "src").firstNotNullOfOrNull { a -> img.absUrl(a).takeIf { img.attr(a).isNotBlank() && !img.attr(a).startsWith("data:") } }
                ?: img.attr("srcset").trim().split(Regex("\\s+")).firstOrNull()?.takeIf { it.isNotBlank() }?.let { java.net.URI(url).resolve(it).toString() }
            if (real != null) {
                img.attr("data-ts-src", real)
                img.attr("src", "$base/img?u=" + java.net.URLEncoder.encode(real, Charsets.UTF_8))
            }
            img.removeAttr("srcset").removeAttr("sizes").removeAttr("loading")
        }
        val head = doc.head()
        head.prependElement("style").text("html,body{opacity:1!important;visibility:visible!important}[id*=preload],[class*=preloader]{display:none!important}")
        head.prependElement("meta").attr("name", "referrer").attr("content", "no-referrer")
        head.prependElement("base").attr("href", url)
        head.prependElement("meta").attr("charset", "utf-8")
        doc.body().appendElement("script").appendChild(org.jsoup.nodes.DataNode(PickScript.make(base, version, seq, reveal, (lastAsk["ask"] as? JsonPrimitive)?.content.orEmpty(), bar)))
        return doc.outerHtml()
    }

    private fun send(exchange: HttpExchange, type: String, body: String, code: Int = 200) = sendBytes(exchange, type, body.toByteArray(), code)

    private fun sendBytes(exchange: HttpExchange, type: String, bytes: ByteArray, code: Int = 200) {
        exchange.responseHeaders.add("Content-Type", type)
        exchange.responseHeaders.add("Cache-Control", "no-store")
        exchange.sendResponseHeaders(code, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }
}
