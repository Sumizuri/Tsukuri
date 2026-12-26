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
    // True when the site gives its pictures only to requests that say they come from it.
    val referer: Boolean = false,
    // These three are only written when they have blocks: the genres to filter by, the orders of the list, and the videos of an episode.
    val genres: List<Block> = emptyList(),
    val sorts: List<Block> = emptyList(),
    val videos: List<Block> = emptyList(),
    // What is taken out of a cover's address to get the big picture, for a reader who asks for high quality covers.
    val bigCover: String = "",
) {
    // The methods this source cannot do without. An episode is played, so its pages do not matter.
    fun needed(): List<Method> = listOf(Method.Search, Method.Details, Method.Chapters, if (videos.any { it.on }) Method.Videos else Method.Pages)

    // Those and the ones on top that have blocks.
    fun used(): List<Method> = needed() + listOf(Method.Genres, Method.Sorts).filter { m -> chain(m).any { it.on } }

    fun chain(method: Method): List<Block> = when (method) {
        Method.Search -> search
        Method.Details -> details
        Method.Chapters -> chapters
        Method.Pages -> pages
        Method.Genres -> genres
        Method.Sorts -> sorts
        Method.Videos -> videos
    }

    fun withChain(method: Method, blocks: List<Block>): BlockSource = when (method) {
        Method.Search -> copy(search = blocks)
        Method.Details -> copy(details = blocks)
        Method.Chapters -> copy(chapters = blocks)
        Method.Pages -> copy(pages = blocks)
        Method.Genres -> copy(genres = blocks)
        Method.Sorts -> copy(sorts = blocks)
        Method.Videos -> copy(videos = blocks)
    }
}

// One feed of the browse page. Its path goes where {feed} is written in an address.
@Serializable
data class Feed(val id: String, val name: String, val path: String = "")

// The methods the apps call, what each one gets, and the shape it must give back. The optional ones are left out of a source that has no blocks for them.
enum class Method(val title: String, val js: String, val inputs: String, val optional: Boolean = false) {
    Search("Search and browse", "getSearchResults", "{query} {page} {feed} {genre} {sort}"),
    Details("Details", "getMangaDetails", "{id}"),
    Chapters("Chapters", "getChapters", "{id}"),
    Pages("Pages", "getChapterDetails", "{id} {chapter}"),
    Genres("Genres", "getSearchTags", "", true),
    Sorts("Sorting", "getSortOptions", "", true),
    Videos("Videos", "getVideos", "{id} {chapter}", true),
    ;

    companion object {
        // The four every reading source has.
        val main: List<Method> = entries.filterNot { it.optional }
    }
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
        is Prose -> copy(on = on)
        is Dig -> copy(on = on)
        is Visit -> copy(on = on)
        is Arrange -> copy(on = on)
        is Save -> copy(on = on)
        is Combine -> copy(on = on)
        is Choose -> copy(on = on)
        is Unscramble -> copy(on = on)
        is Given -> copy(on = on)
        is Streams -> copy(on = on)
    }
}

// Gets a page. Search uses emptyUrl when there is no search text, so browse and search can differ. With all it follows the next page and joins the pages into one.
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
    val all: Boolean = false,
    val limit: Int = 20,
    // More headers for the request, one on each line, like Referer: {base}/
    val headers: String = "",
    // The addresses of a search that are used when a genre or an order was picked and there is no search text.
    val genreUrl: String = "",
    val sortUrl: String = "",
) : Block {
    fun addresses(): List<String> = listOf(url, emptyUrl, genreUrl, sortUrl).filter { it.isNotBlank() }
}

// Makes a list of things from the parts that repeat, each with its own fields.
@Serializable
@SerialName("list")
data class MakeList(
    override val id: String = newId(),
    override val on: Boolean = true,
    val css: String = "",
    val fields: List<FieldRead> = emptyList(),
    val or: List<String> = emptyList(),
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

// How one field is read: a selector or JSON path from the item, what to take from it, and the fixes after. The ones in or are tried in turn when the first gives nothing. With fields of its own it reads a small object from each match, such as a related title.
@Serializable
data class FieldRead(
    val name: String,
    val css: String = "",
    val take: String = "text",
    val attr: String = "",
    val many: Boolean = false,
    val fixes: List<Fix> = emptyList(),
    val or: List<String> = emptyList(),
    val fields: List<FieldRead> = emptyList(),
)

// One change to a value after it is read.
@Serializable
data class Fix(val kind: String, val a: String = "", val b: String = "")

object FixKinds {
    val all: List<Pair<String, String>> = listOf(
        "absolute" to "Full address",
        "path" to "Address path only",
        "number" to "First number",
        "chapter" to "Chapter number",
        "regex" to "Regex match",
        "replace" to "Replace",
        "after" to "Text after",
        "before" to "Text before",
        "split" to "Split into a list",
        "prefix" to "Put in front",
        "fill" to "Fill into a text",
        "date" to "Date to time",
        "status" to "Status word",
        "count" to "Count like 1.2K",
        "length" to "Length to seconds",
        "age" to "Age rating",
        "json" to "Parse JSON",
        "times" to "Multiply by",
        "param" to "Part of the address",
        "decode" to "Decode an address",
        "base64" to "Decode base64",
        "lower" to "Small letters",
    )

    fun title(kind: String): String = all.firstOrNull { it.first == kind }?.second ?: kind

    fun needs(kind: String): Int = when (kind) {
        "regex", "after", "before", "split", "prefix", "fill", "times", "param" -> 1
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
