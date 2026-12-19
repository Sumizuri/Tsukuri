package com.notakari.tsukuri.core.blocks

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

// A source made of blocks: the site, its feeds, and one chain of blocks for each method. Saved as blocks.json beside index.js.
@Serializable
data class BlockSource(
    val version: Int = 1,
    val base: String = "",
    val rate: Int = 4,
    val feeds: List<Feed> = listOf(Feed("recent", "Latest")),
    val search: List<Block> = emptyList(),
    val details: List<Block> = emptyList(),
    val chapters: List<Block> = emptyList(),
    val pages: List<Block> = emptyList(),
    val codeHash: String = "",
) {
    fun chain(method: Method): List<Block> = when (method) {
        Method.Search -> search
        Method.Details -> details
        Method.Chapters -> chapters
        Method.Pages -> pages
    }

    fun withChain(method: Method, blocks: List<Block>): BlockSource = when (method) {
        Method.Search -> copy(search = blocks)
        Method.Details -> copy(details = blocks)
        Method.Chapters -> copy(chapters = blocks)
        Method.Pages -> copy(pages = blocks)
    }
}

// One feed of the browse page. Its path goes where {feed} is written in an address.
@Serializable
data class Feed(val id: String, val name: String, val path: String = "")

// The four methods the apps call, what each one gets, and the shape it must give back.
enum class Method(val title: String, val js: String, val inputs: String) {
    Search("Search and browse", "getSearchResults", "{query} {page} {feed}"),
    Details("Details", "getMangaDetails", "{id}"),
    Chapters("Chapters", "getChapters", "{id}"),
    Pages("Pages", "getChapterDetails", "{id} {chapter}"),
}

// What a value is between two blocks, so each block knows how to read what it gets.
enum class Kind(val title: String) { Nothing("nothing"), Page("a page"), Json("JSON"), Text("text"), Items("a list"), Values("a list of values"), Thing("an object"), Any("anything") }

@Serializable
sealed interface Block {
    val id: String
    val on: Boolean

    fun turned(on: Boolean): Block = when (this) {
        is Fetch -> copy(on = on)
        is MakeList -> copy(on = on)
        is MakeObject -> copy(on = on)
        is MakeValues -> copy(on = on)
        is Keep -> copy(on = on)
        is Script -> copy(on = on)
    }
}

// Gets a page. Search uses emptyUrl when there is no search text, so browse and search can differ.
@Serializable
@SerialName("fetch")
data class Fetch(
    override val id: String = newId(),
    override val on: Boolean = true,
    val url: String = "{base}/",
    val emptyUrl: String = "",
    val post: Boolean = false,
    val body: String = "",
    val read: String = "html",
    val browser: Boolean = false,
    val wait: String = "",
    val next: String = "",
) : Block

// Makes a list of things from the parts that repeat, each with its own fields.
@Serializable
@SerialName("list")
data class MakeList(
    override val id: String = newId(),
    override val on: Boolean = true,
    val css: String = "",
    val fields: List<FieldRead> = emptyList(),
) : Block

// Makes one object with fields, such as the details of a title.
@Serializable
@SerialName("object")
data class MakeObject(override val id: String = newId(), override val on: Boolean = true, val fields: List<FieldRead> = emptyList()) : Block

// Makes a plain list of values, such as the picture addresses of a chapter.
@Serializable
@SerialName("values")
data class MakeValues(override val id: String = newId(), override val on: Boolean = true, val read: FieldRead = FieldRead("value")) : Block

// Keeps only the items that pass a test.
@Serializable
@SerialName("keep")
data class Keep(
    override val id: String = newId(),
    override val on: Boolean = true,
    val field: String = "",
    val test: String = "filled",
    val value: String = "",
) : Block

// Your own JavaScript. It gets v, the value so far, $ the last page, and input, and returns the new value.
@Serializable
@SerialName("script")
data class Script(override val id: String = newId(), override val on: Boolean = true, val code: String = "return v;") : Block

// How one field is read: a selector or JSON path from the item, what to take from it, and the fixes after.
@Serializable
data class FieldRead(
    val name: String,
    val css: String = "",
    val take: String = "text",
    val attr: String = "",
    val many: Boolean = false,
    val fixes: List<Fix> = emptyList(),
)

// One change to a value after it is read.
@Serializable
data class Fix(val kind: String, val a: String = "", val b: String = "")

object FixKinds {
    val all: List<Pair<String, String>> = listOf(
        "absolute" to "Full address",
        "path" to "Address path only",
        "number" to "First number",
        "regex" to "Regex match",
        "replace" to "Replace",
        "after" to "Text after",
        "before" to "Text before",
        "prefix" to "Put in front",
        "date" to "Date to time",
        "status" to "Status word",
        "json" to "Parse JSON",
    )

    fun title(kind: String): String = all.firstOrNull { it.first == kind }?.second ?: kind

    fun needs(kind: String): Int = when (kind) {
        "regex", "after", "before", "prefix" -> 1
        "replace" -> 2
        else -> 0
    }
}

object Takes {
    val page: List<Pair<String, String>> = listOf(
        "text" to "Text",
        "own" to "Own text",
        "link" to "Link",
        "image" to "Picture",
        "attr" to "Attribute",
        "html" to "HTML",
    )
}

fun newId(): String = UUID.randomUUID().toString().take(8)

val BlockJson: Json = Json {
    prettyPrint = true
    ignoreUnknownKeys = true
    encodeDefaults = false
    classDiscriminator = "block"
}
