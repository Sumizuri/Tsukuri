package com.notakari.tsukuri.core.auto

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// Finds JSON inside scripts and lists of things inside JSON, no matter how deep they are.
object JsonLook {
    private val loose = Json { isLenient = true; allowTrailingComma = true }

    // Where a list of pictures is in some JSON. field is the part of each object that has the address.
    class Pictures(val path: String, val field: String, val urls: List<String>)

    // Every value set or passed in a script, with the text right before it as the mark to find it again.
    fun starts(script: String): List<Pair<String, JsonElement>> {
        val out = ArrayList<Pair<String, JsonElement>>()
        val spots = Regex("(?:[\\w$.\\]\"']+\\s*[=:(]\\s*|^\\s*)(?=[\\[{])").findAll(script).take(400)
        var until = 0
        for (m in spots) {
            val at = m.range.last + 1
            if (at < until || out.size > 20) continue
            val part = balanced(script, at)?.takeIf { it.length > 40 } ?: continue
            val value = parse(part) ?: continue
            until = at + part.length
            // Numbers in the mark change from page to page, so the mark starts after the last one.
            val mark = m.value.let { text -> if (text.any(Char::isDigit)) text.substring(text.indexOfLast(Char::isDigit) + 1) else text }
            if (mark.trim().length < 3) continue
            out += mark to value
        }
        return out
    }

    fun at(text: String, mark: String): JsonElement? {
        val at = text.indexOf(mark).takeIf { it >= 0 } ?: return null
        val start = text.indexOfAny(charArrayOf('{', '['), at + mark.length).takeIf { it >= 0 } ?: return null
        return balanced(text, start)?.let(::parse)
    }

    fun parse(text: String): JsonElement? = runCatching { Json.parseToJsonElement(text) }.getOrNull()?.takeIf { it !is JsonPrimitive }
        ?: runCatching { loose.parseToJsonElement(text.replace(Regex("'((?:[^'\\\\]++|\\\\.)*+)'")) { m -> JsonPrimitive(m.groupValues[1]).toString() }) }.getOrNull()?.takeIf { it !is JsonPrimitive && !broken(it) }

    // Lenient reading takes code for text, so values with code in them are not JSON.
    private fun broken(e: JsonElement): Boolean = when (e) {
        is JsonPrimitive -> !e.isString && e.content.any { it in "(){};" }
        is JsonArray -> e.take(5).any(::broken)
        is JsonObject -> e.values.take(12).any(::broken)
    }

    private fun balanced(text: String, start: Int): String? {
        var depth = 0
        var quote = ' '
        var i = start
        while (i < text.length) {
            val c = text[i]
            if (quote != ' ') {
                if (c == '\\') i++ else if (c == quote) quote = ' '
            } else when (c) {
                '"', '\'', '`' -> quote = c
                '{', '[' -> depth++
                '}', ']' -> if (--depth == 0) return text.substring(start, i + 1)
            }
            i++
        }
        return null
    }

    // Every list in some JSON with its path.
    fun arrays(root: JsonElement, path: String = "", depth: Int = 0): List<Pair<String, JsonArray>> {
        if (depth > 7) return emptyList()
        val at = { key: String -> if (path.isEmpty()) key else "$path.$key" }
        return when (root) {
            is JsonArray -> listOf(path to root) + root.take(3).flatMapIndexed { i, e -> arrays(e, at("$i"), depth + 1) }
            is JsonObject -> root.entries.filter { '.' !in it.key }.flatMap { (key, e) -> arrays(e, at(key), depth + 1) }
            else -> emptyList()
        }
    }

    // A list whose items each say what they are, such as an author and a cover.
    private fun typed(list: JsonArray): Boolean = list.isNotEmpty() && list.all { one -> ((one as? JsonObject)?.get("type") as? JsonPrimitive)?.contentOrNull?.matches(Regex("[\\w-]+")) == true } &&
        list.mapTo(HashSet()) { ((it as JsonObject)["type"] as JsonPrimitive).content }.size > 1

    private val language = Regex("[a-z]{2}(-[a-zA-Z]{2,4})?")

    // The values of an object, also those one or two objects deeper, by their path.
    fun flat(o: JsonObject, path: String = "", depth: Int = 0): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val seen = HashSet<String>()
        // The same text in several languages is one value, since each item can have others.
        if (path.isNotEmpty() && o.isNotEmpty() && o.keys.all { language.matches(it) } && o.values.all { it is JsonPrimitive }) {
            (o.values.first() as JsonPrimitive).contentOrNull?.takeIf { it.isNotBlank() }?.let { out["$path.*"] = it }
            return out
        }
        o.forEach { (key, e) ->
            if ('.' in key) return@forEach
            val name = if (path.isEmpty()) key else "$path.$key"
            when (e) {
                is JsonPrimitive -> e.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }?.let { out[name] = it }
                is JsonObject -> if (depth < 2) out += flat(e, name, depth + 1)
                is JsonArray -> if (depth < 2 && typed(e)) e.forEach { one ->
                    val type = ((one as JsonObject)["type"] as JsonPrimitive).content
                    if ("$name.type=$type" !in seen) out += flat(one, "$name.type=$type", depth + 1).also { seen += "$name.type=$type" }
                } else if (depth < 2) (e.firstOrNull() as? JsonObject)?.let { out += flat(it, "$name.0", depth + 1) } ?: (e.firstOrNull() as? JsonPrimitive)?.contentOrNull?.let { out["$name.0"] = it }
            }
        }
        return out
    }

    fun pictures(root: JsonElement, picture: Regex): Pictures? = arrays(root).mapNotNull { (path, list) ->
        if (list.isEmpty()) return@mapNotNull null
        val texts = list.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        if (texts.size == list.size) return@mapNotNull if (texts.all { full(it) && picture.containsMatchIn(it) }) Pictures(path, "", texts) else null
        val rows = list.mapNotNull { (it as? JsonObject)?.let { o -> flat(o) } }
        if (rows.size != list.size) return@mapNotNull null
        val field = rows.first().keys.firstOrNull { key -> rows.all { r -> r[key]?.let { full(it) && picture.containsMatchIn(it) } == true } } ?: return@mapNotNull null
        Pictures(path, field, rows.map { it.getValue(field) })
    }.maxByOrNull { it.urls.size }

    private fun full(url: String) = url.startsWith("http") || url.startsWith("/")
}
