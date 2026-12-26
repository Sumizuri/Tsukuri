package com.notakari.tsukuri.cli.mcp

import com.notakari.tsukuri.core.Answer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// Shapes an answer for an AI app: long lists and long texts are cut so one call never floods its context.
object Results {
    const val Items = 40
    private const val Chars = 6000
    private const val TextChars = 120_000

    // What was cut, told once at the end so the AI app knows to ask for more.
    private class Cuts {
        var lists = 0
        var texts = 0
    }

    fun of(answer: Answer, maxItems: Int?, full: Boolean): JsonObject = buildJsonObject {
        val items = if (full) Int.MAX_VALUE else (maxItems ?: Items).coerceIn(1, 5000)
        val parsed = answer.json.takeIf { it.isNotEmpty() }?.let { runCatching { Json.parseToJsonElement(it) }.getOrNull() }
        val cuts = Cuts()
        val shown = parsed?.let { cut(it, items, if (full) Int.MAX_VALUE else Chars, cuts) }
        val note = buildList {
            if (cuts.lists > 0) add("$items items shown per list, ${cuts.lists} lists were cut")
            if (cuts.texts > 0) add("${cuts.texts} long texts were cut")
        }.takeIf { it.isNotEmpty() }?.joinToString(". ", postfix = ". Pass max_items or full: true for more.")
        val text = when {
            shown != null -> shown.toString()
            answer.json.isNotEmpty() -> answer.json
            else -> answer.text
        }.let { if (!full && it.length > TextChars) it.take(TextChars) + "\n... cut at $TextChars characters" else it }
        put("content", buildJsonArray {
            add(buildJsonObject { put("type", "text"); put("text", text) })
            if (note != null) add(buildJsonObject { put("type", "text"); put("text", note) })
        })
        when (shown) {
            is JsonObject -> put("structuredContent", shown)
            null -> Unit
            else -> put("structuredContent", buildJsonObject { put("items", shown) })
        }
        put("isError", !answer.ok && answer.json.isEmpty())
    }

    private fun cut(e: JsonElement, items: Int, chars: Int, cuts: Cuts): JsonElement = when (e) {
        is JsonArray -> buildJsonArray {
            e.take(items).forEach { add(cut(it, items, chars, cuts)) }
            if (e.size > items) {
                cuts.lists++
                add(JsonPrimitive("... ${e.size - items} more, ${e.size} in all"))
            }
        }
        is JsonObject -> JsonObject(e.mapValues { (_, v) -> cut(v, items, chars, cuts) })
        is JsonPrimitive -> if (e.isString && e.content.length > chars) {
            cuts.texts++
            JsonPrimitive(e.content.take(chars) + " ... cut, ${e.content.length} characters in all")
        } else {
            e
        }
    }
}
