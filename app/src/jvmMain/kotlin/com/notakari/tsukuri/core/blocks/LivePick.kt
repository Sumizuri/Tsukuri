package com.notakari.tsukuri.core.blocks

import com.notakari.hashiri.browser.WebHelper
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

// A visible window of the site where a click on any part asks Tsukuri what it could become, and shows the answer on the page.
class LivePick(private val helper: WebHelper) : PickWindow {
    private var page: Long? = null

    override val open: Boolean get() = page != null

    private val Script = PickScript.make(null, 0, 0)

    override suspend fun open(url: String, html: String) {
        close()
        helper.pageOpened()
        val made = try {
            (helper.ask("show", mapOf("url" to JsonPrimitive(url)))["page"] as? JsonPrimitive)?.longOrNull
        } catch (error: Throwable) {
            helper.pageClosed()
            throw error
        }
        if (made == null) {
            helper.pageClosed()
            return
        }
        page = made
        helper.ask("first", mapOf("page" to JsonPrimitive(made), "script" to JsonPrimitive(Script)))
        quiet("eval", mapOf("page" to JsonPrimitive(made), "script" to JsonPrimitive("$Script; true")))
    }

    // Waits until the person closes the window.
    override suspend fun closed() {
        val id = page ?: return
        helper.awaitClosed(id)
        if (page == id) {
            page = null
            helper.pageClosed()
        }
    }

    override suspend fun poll(): List<PickEvent> {
        val id = page ?: return emptyList()
        val text = runCatching {
            helper.ask("eval", mapOf("page" to JsonPrimitive(id), "script" to JsonPrimitive("JSON.stringify((window.__tsPicks || []).splice(0))")))["value"]
        }.getOrNull() as? JsonPrimitive ?: return emptyList()
        val list = runCatching { Json.parseToJsonElement(text.content) as? JsonArray }.getOrNull() ?: return emptyList()
        return list.mapNotNull { item -> (item as? JsonObject)?.let(PickEvent::parse) }
    }

    override suspend fun update(message: JsonObject) {
        val id = page ?: return
        quiet("eval", mapOf("page" to JsonPrimitive(id), "script" to JsonPrimitive("window.__tsUpdate && window.__tsUpdate($message)")))
    }

    override suspend fun close() {
        val id = page ?: return
        page = null
        withContext(NonCancellable) {
            quiet("close", mapOf("page" to JsonPrimitive(id)))
            helper.pageClosed()
        }
    }

    private suspend fun quiet(op: String, fields: Map<String, JsonPrimitive>) {
        try {
            helper.ask(op, fields)
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
        }
    }
}
