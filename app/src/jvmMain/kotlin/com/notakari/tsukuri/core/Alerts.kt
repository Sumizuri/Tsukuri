package com.notakari.tsukuri.core

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

// Tells the person when sources break or come back: a desktop notice, and ntfy or Discord when set.
object Alerts {
    var desktop: ((title: String, text: String) -> Unit)? = null
    private val client by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build() }

    fun afterRun(changes: Map<String, Change>, names: Map<String, String>) {
        val prefs = PrefsStore.now
        val broke = changes.filterValues { it == Change.NewlyBroken }.keys.map { names[it] ?: it }
        val fixed = changes.filterValues { it == Change.Fixed }.keys.map { names[it] ?: it }
        val lines = buildList {
            if (prefs.noticeBroken && broke.isNotEmpty()) add("${broke.size} broke: ${broke.take(6).joinToString()}${more(broke)}")
            if (prefs.noticeFixed && fixed.isNotEmpty()) add("${fixed.size} fixed: ${fixed.take(6).joinToString()}${more(fixed)}")
        }
        if (lines.isEmpty()) return
        send("Tsukuri: sources changed", lines.joinToString("\n"))
    }

    fun send(title: String, text: String): List<String> {
        val prefs = PrefsStore.now
        val problems = mutableListOf<String>()
        desktop?.invoke(title, text)
        if (prefs.ntfyUrl.isNotBlank()) {
            post(prefs.ntfyUrl.trim(), text, mapOf("Title" to title, "Tags" to "warning"))?.let { problems += "ntfy: $it" }
        }
        if (prefs.discordWebhook.isNotBlank()) {
            val body = "{\"content\":${kotlinx.serialization.json.JsonPrimitive("**$title**\n$text")}}"
            post(prefs.discordWebhook.trim(), body, mapOf("Content-Type" to "application/json"))?.let { problems += "Discord: $it" }
        }
        return problems
    }

    private fun post(url: String, body: String, headers: Map<String, String>): String? = runCatching {
        val request = HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(15)).POST(HttpRequest.BodyPublishers.ofString(body))
        headers.forEach { (k, v) -> request.header(k, v) }
        val status = client.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode()
        if (status in 200..299) null else "answered $status"
    }.getOrElse { it.message ?: it.toString() }

    private fun more(list: List<String>) = if (list.size > 6) " and ${list.size - 6} more" else ""
}
