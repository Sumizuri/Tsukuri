package com.notakari.tsukuri.core.auto

import com.notakari.tsukuri.core.blocks.BlockCode
import com.notakari.tsukuri.core.blocks.BlockSource
import com.notakari.tsukuri.core.blocks.Fetch
import com.notakari.tsukuri.core.blocks.FieldRead
import com.notakari.tsukuri.core.blocks.Filters
import com.notakari.tsukuri.core.blocks.Keep
import com.notakari.tsukuri.core.blocks.MakeList
import com.notakari.tsukuri.system.formEncoded
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// Adds a genre filter to a source that reads JSON: the genres are in the titles or at an address of their own, and the usual names for the filter are tried.
class JsonFilters(private val web: SiteWeb, private val base: String) {
    // A genre with every value that could stand for it in an address, by its path.
    private class Tag(val label: String, val ids: Map<String, String>)

    // Where the genres are: the address, the list in it, the path of the name, and the genres.
    private class Spot(val url: String, val css: String, val label: String, val tags: List<Tag>)

    var genres = 0
        private set

    suspend fun add(source: BlockSource): BlockSource {
        val load = BlockCode.deep(source.search).filterIsInstance<Fetch>().lastOrNull { it.read == "json" } ?: return source
        val read = BlockCode.deep(source.search).filterIsInstance<MakeList>().lastOrNull() ?: return source
        val address = load.emptyUrl.ifBlank { load.url }
        val id = read.fields.firstOrNull { it.name == "mangaId" }?.css ?: return source
        val plain = rows(address, read.css) ?: return source
        val ids = plain.mapNotNull { JsonLook.flat(it)[id] }
        val inside = inTitles(plain, read.css, address)
        // A list of every genre is better than the ones a few titles happen to have.
        val own = ownAddress(address)
        val spot = own?.takeIf { it.tags.size >= (inside?.tags?.size ?: 0) } ?: inside ?: return source
        // One that some titles have and others do not says the most.
        val tag = spot.tags.firstOrNull { t -> inside != null && plain.count { has(it, t.label) } in 1 until plain.size } ?: spot.tags[spot.tags.size / 3]
        var tries = 0
        val many = Regex("(?i)tag").containsMatchIn(spot.css)
        val names = (if (many) listOf("includedTags[]", "tags[]", "tag", "tags", "genre", "genres") else listOf("genre", "genres", "genres[]", "genre[]", "tag", "category", "genre_id"))
        for (name in names) for ((path, value) in tag.ids.entries.distinctBy { it.value }) {
            if (tries++ > 14) return source
            val url = address + (if ('?' in address) "&" else "?") + "$name={genre}"
            val got = rows(url.replace("{genre}", formEncoded(value).replace("+", "%20")), read.css) ?: continue
            val found = got.mapNotNull { JsonLook.flat(it)[id] }
            if (found.isEmpty() || found == ids || inside != null && !got.all { has(it, tag.label) }) continue
            genres = spot.tags.size
            val picks = listOf(Fetch(url = first(spot.url), read = "json"), MakeList(css = spot.css, fields = listOf(FieldRead("id", path), FieldRead("label", spot.label))), Keep(field = "id", test = "unique"))
            return source.copy(genres = picks, search = Filters.into(source.search, "genre", Fetch(url = url, read = "json"), listOf(read)))
        }
        return source
    }

    private fun first(url: String): String = url.replace("{page}", "1").replace(Regex("\\{skip\\.\\d+\\}"), "0")

    private suspend fun ask(url: String): JsonElement? = web.tryPage(first(url).replace("{base}", base), render = false)?.takeIf { it.json }?.let { JsonLook.parse(it.text) }

    private suspend fun rows(url: String, css: String): List<JsonObject>? {
        val root = ask(url) ?: return null
        val list = JsonLook.arrays(root).firstOrNull { it.first == css }?.second ?: return null
        return list.mapNotNull { it as? JsonObject }
    }

    private val name = Regex("(?i)(^|\\.)(genres?|tags?|categories|themes?)$")

    private fun lists(o: JsonObject): List<Pair<String, JsonArray>> = JsonLook.arrays(o).filter { (key, v) -> name.containsMatchIn(key) && v.isNotEmpty() }

    private fun label(o: JsonObject): String? = JsonLook.flat(o).keys.firstOrNull { it.removeSuffix(".*").substringAfterLast('.') in setOf("name", "title", "label") }

    private fun tag(e: JsonElement): Tag? = when (e) {
        is JsonPrimitive -> e.contentOrNull?.takeIf { it.length in 2..40 }?.let { Tag(it, mapOf("" to it)) }
        is JsonObject -> label(e)?.let { key ->
            val flat = JsonLook.flat(e)
            Tag(flat.getValue(key), flat.filterKeys { it.substringAfterLast('.') in setOf("id", "slug", "value", "key") } + (key to flat.getValue(key)))
        }
        else -> null
    }

    private fun has(o: JsonObject, label: String): Boolean = lists(o).any { (_, v) -> v.any { tag(it)?.label == label } }

    private fun inTitles(rows: List<JsonObject>, css: String, url: String): Spot? {
        val (path, one) = rows.firstNotNullOfOrNull { lists(it).firstOrNull() } ?: return null
        val tags = rows.flatMap { r -> lists(r).firstOrNull { it.first == path }?.second.orEmpty().mapNotNull(::tag) }.distinctBy { it.label }
        if (tags.size < 3) return null
        return Spot(url, (if (css.isEmpty()) "*" else "$css.*") + ".$path", (one.first() as? JsonObject)?.let(::label).orEmpty(), tags)
    }

    private suspend fun ownAddress(url: String): Spot? {
        val at = url.substringBefore('?').trimEnd('/')
        val folder = at.substringBeforeLast('/')
        for (to in listOf("$folder/genres", "$folder/tags", "$folder/categories", "$at/genres", "$at/tag")) {
            val root = ask(to) ?: continue
            val (path, list) = JsonLook.arrays(root).firstOrNull { it.second.size >= 3 && it.second.all { e -> tag(e) != null } } ?: continue
            return Spot(to, path, (list.first() as? JsonObject)?.let(::label).orEmpty(), list.mapNotNull(::tag).distinctBy { it.label })
        }
        return null
    }
}
