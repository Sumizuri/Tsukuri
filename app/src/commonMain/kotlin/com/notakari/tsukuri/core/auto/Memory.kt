package com.notakari.tsukuri.core.auto

import com.notakari.hashiri.files.*
import com.notakari.hashiri.nowMillis
import com.notakari.tsukuri.core.AppPaths
import com.notakari.tsukuri.core.Workspaces
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// What a source gave when it last worked: one title with its details, how many chapters it had, and what one chapter held.
@Serializable
data class Remembered(
    val base: String,
    val id: String,
    val name: String,
    val word: String = "",
    val details: Map<String, String> = emptyMap(),
    val fields: List<String> = emptyList(),
    val chapterFields: List<String> = emptyList(),
    val chapters: Int = 0,
    val chapter: String = "",
    val pages: Int = 0,
    val letters: Int = 0,
    val at: Long = 0,
)

// Keeps what sources gave in Tsukuri's own folder, not in the repository, so a repair knows what is missing.
object Memory {
    private val json = Json { ignoreUnknownKeys = true }

    private fun file(index: File): File {
        val folder = File(AppPaths.root, "known").apply { mkdirs() }
        return File(folder, "${index.absoluteFile.parentFile?.name}-${Workspaces.hash(index.absolutePath.encodeToByteArray()).take(12)}.json")
    }

    fun read(index: File): Remembered? = file(index).takeIf { it.isFile }?.let { runCatching { json.decodeFromString(Remembered.serializer(), it.readText()) }.getOrNull() }

    fun keep(index: File, known: Remembered) = file(index).writeText(json.encodeToString(Remembered.serializer(), known))

    // What a source gave is found by its path, so it moves with the source.
    fun follow(from: File, to: File) {
        val inside = if (to.isDirectory) to.walkTopDown { !it.name.startsWith(".") && it.name != "node_modules" }.filter { it.name == "index.js" }.map { it.relativeTo(to).path }.toList() else listOf("")
        for (path in inside) {
            val before = file(if (path.isEmpty()) from else File(from, path))
            if (before.isFile) before.moveOver(file(if (path.isEmpty()) to else File(to, path)))
        }
    }

    fun of(base: String, seen: Seen, word: String): Remembered? {
        if (seen.id.isEmpty() || seen.details == null || seen.chapters.isEmpty()) return null
        return Remembered(
            base = base,
            id = seen.id,
            name = words(seen.details)["title"].orEmpty(),
            word = word,
            details = words(seen.details),
            fields = shared(seen.titles),
            chapterFields = shared(seen.chapters),
            chapters = seen.chapters.size,
            chapter = seen.chapter,
            pages = seen.pages.size,
            letters = seen.text.length,
            at = nowMillis(),
        )
    }

    fun words(o: JsonObject): Map<String, String> = o.mapNotNull { (key, v) ->
        val text = when (v) {
            is JsonPrimitive -> v.contentOrNull
            is JsonArray -> v.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.joinToString(", ")
            else -> null
        }
        text?.takeIf { it.isNotBlank() && it != "UNKNOWN" }?.let { key to it.take(400) }
    }.toMap()

    // The fields most items of a list have.
    fun shared(list: List<JsonObject>): List<String> = list.flatMap { words(it).keys }.groupingBy { it }.eachCount().filter { it.value >= list.size * 0.6 }.keys.toList()
}
