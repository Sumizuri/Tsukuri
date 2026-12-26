package com.notakari.tsukuri.core.auto

import com.notakari.tsukuri.core.blocks.Fix

// Works out how a known address is made from the values of an item in some data.
object JsonFit {
    fun tail(url: String) = url.substringBefore('?').substringAfterLast('/').lowercase()

    // The value a picture's address is made from, and how. Other values of the same item can be in the address too.
    fun picture(pairs: List<Pair<Map<String, String>, String>>): Pair<String, List<Fix>>? {
        if (pairs.isEmpty()) return null
        return pairs.first().first.keys.firstNotNullOfOrNull { key ->
            val ok = pairs.filter { (row, url) -> row[key]?.let { it.length > 3 && tail(it) in tail(url) } == true }
            if (ok.size < pairs.size * 0.7) return@firstNotNullOfOrNull null
            val (row, url) = ok.first()
            val value = row.getValue(key)
            if (value.startsWith("http") || value.startsWith("/")) return@firstNotNullOfOrNull key to listOf(Fix("absolute"))
            val text = template(url.substringBefore('?'), value, row.filterKeys { it != key }) ?: return@firstNotNullOfOrNull null
            if (ok.count { (r, u) -> filled(text, r.getValue(key), r) == u.substringBefore('?') } >= ok.size * 0.9) key to listOf(Fix("fill", text)) else null
        }
    }

    // An address with {} where the value is, and the names of other values where those are.
    fun template(url: String, value: String, others: Map<String, String>): String? {
        val at = url.lastIndexOf(value).takeIf { it >= 0 } ?: return null
        val used = others.entries.filter { it.value.length > 5 && ' ' !in it.value }.sortedByDescending { it.value.length }
        var front = url.take(at)
        used.forEach { (key, v) -> if (v in front && '{' !in v) front = front.replace(v, "{$key}") }
        return front + "{}" + url.drop(at + value.length)
    }

    private fun filled(text: String, value: String, row: Map<String, String>) = Regex("\\{([^}]*)\\}").replace(text) { m -> if (m.groupValues[1].isEmpty()) value else if (m.groupValues[1].startsWith("@")) m.value else row[m.groupValues[1]].orEmpty() }

    // The value the address of a title is made from, and how. Any other value of the item can be in it too.
    fun address(row: Map<String, String>, href: String): Pair<String, List<Fix>>? {
        val path = Links.path(href)
        row.entries.firstOrNull { it.value.startsWith("http") && Links.clean(it.value) == Links.clean(href) || it.value.startsWith("/") && it.value.trimEnd('/') == path.trimEnd('/') }?.let { return it.key to listOf(Fix("path")) }
        val inside = { v: String -> Regex("(?<=[/=_-])" + Regex.escape(v) + "(?=[/&?_-]|$)") }
        val (key, value) = row.entries.filter { it.value.length > 1 && ' ' !in it.value && inside(it.value).containsMatchIn(path) }.maxByOrNull { it.value.length } ?: return null
        var text = inside(value).replaceFirst(path, "{}")
        row.entries.filter { it.key != key && ' ' !in it.value && it.value.length < value.length }.sortedByDescending { it.value.length }.forEach { (other, v) ->
            // Only what stands outside the names already filled in is looked at.
            text = text.split(Regex("(?=\\{)|(?<=\\})")).joinToString("") { part -> if (part.startsWith("{")) part else part.replaceFirst(if (v.all(Char::isLetter)) Regex("(?<=[/_-])" + Regex.escape(v) + "(?=[_-])") else inside(v), "{$other}") }
        }
        return key to listOf(Fix("fill", text))
    }

    // What the fixes above make of an item.
    fun made(row: Map<String, String>, key: String, fixes: List<Fix>): String? {
        val value = row[key] ?: return null
        val fix = fixes.firstOrNull() ?: return value
        return if (fix.kind == "fill") filled(fix.a, value, row) else if (value.startsWith("http")) Links.path(value) else value
    }
}
