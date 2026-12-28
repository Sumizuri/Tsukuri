package com.notakari.tsukuri.core

import com.notakari.hashiri.net.Transport
import com.notakari.hashiri.net.resolveUrl
import com.notakari.tsukuri.system.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// One extension a list offers.
data class ListedExtension(val name: String, val packageName: String, val version: String, val languages: List<String>, val adult: Boolean, val jarUrl: String) {
    // What its file is called here.
    val fileName: String get() = safeName(if (version == OneFile) packageName else "$packageName-$version") + ".jar"

    companion object {
        // The version of something that came from a link of its own, which says none.
        const val OneFile = "file"
    }
}

// A list of extensions on the web, with the key it says they are signed with.
class ExtensionList(val name: String, val signer: String?, val items: List<ListedExtension>) {
    // How many extensions there are for each language, the most used first.
    val languages: List<Pair<String, Int>> by lazy { items.flatMap { it.languages }.groupingBy { it }.eachCount().toList().sortedWith(compareBy({ -it.second }, { it.first })) }

    fun matching(find: String, language: String? = null, adult: Boolean = true): List<ListedExtension> {
        val words = find.lowercase().split(' ').filter { it.isNotBlank() }
        return items.filter { item ->
            (adult || !item.adult) && (language == null || language in item.languages) && words.all { it in item.name.lowercase() || it in item.languages }
        }
    }

    companion object {
        private val lists = Regex("[^?#]+(\\.pb|\\.jar|/index(\\.min)?\\.json)([?#].*)?", RegexOption.IGNORE_CASE)
        private val page = Regex("https://(?:www\\.)?github\\.com/([^/]+/[^/]+)/blob/(.+)")

        // Whether an address looks like a list of extensions or one of them, and not like a repository.
        fun fits(typed: String): Boolean = typed.trim().let { it.startsWith("http") && lists.matches(it) }

        // Reads the list at an address. A link to one JAR becomes a list of one.
        suspend fun read(transport: Transport, typed: String): ExtensionList {
            val url = Installs.checked(typed.trim().replace(page, "https://github.com/$1/raw/$2"))
            val path = url.substringBefore('?').substringBefore('#')
            if (path.endsWith(".jar", ignoreCase = true)) {
                val name = path.substringAfterLast('/').dropLast(4)
                return ExtensionList(name, null, listOf(ListedExtension(name, name, ListedExtension.OneFile, emptyList(), false, url)))
            }
            val bytes = PackedList.unzipped(RepoFetch.bytes(transport, url) ?: error("Nothing came back from $url"))
            val found = (if (bytes.firstOrNull { it > ' '.code } == '{'.code.toByte()) plain(bytes.decodeToString(), url) else PackedList.read(bytes) { resolveUrl(url, it) })
                ?: error("This address is not a list of extensions with JARs")
            check(found.items.isNotEmpty()) { "This list has no JARs, only files for a phone app" }
            return ExtensionList(found.name.ifBlank { hostOf(url).orEmpty() }, found.signer?.filter { it != ':' }?.lowercase(), found.items)
        }

        private fun plain(text: String, url: String): ExtensionList? {
            val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
            val all = (root["extensionList"] as? JsonObject)?.get("extensions") as? JsonArray ?: error("This list names no extensions")
            return ExtensionList(root.word("name").orEmpty(), root.word("signingKey"), all.mapNotNull { item(it, url) })
        }

        private fun item(from: JsonElement, list: String): ListedExtension? {
            val it = from as? JsonObject ?: return null
            val sources = (it["sources"] as? JsonArray).orEmpty().mapNotNull { source -> (source as? JsonObject)?.word("language") }
            return ListedExtension(
                name = it.word("name") ?: return null,
                packageName = it.word("packageName") ?: return null,
                version = it.word("versionName").orEmpty(),
                languages = sources.distinct(),
                adult = it.word("contentWarning").orEmpty().let { word -> word.endsWith("NSFW") || word.endsWith("ADULT") },
                jarUrl = resolveUrl(list, (it["resources"] as? JsonObject)?.word("jarUrl") ?: return null),
            )
        }

        private fun JsonObject.word(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
    }
}
