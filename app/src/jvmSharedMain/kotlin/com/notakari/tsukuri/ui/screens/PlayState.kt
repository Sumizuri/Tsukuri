package com.notakari.tsukuri.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.notakari.hashiri.runtime.CallResult
import com.notakari.hashiri.shape.Issue
import com.notakari.hashiri.shape.ShapeCheck
import com.notakari.tsukuri.core.SourceSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

// The calls the Playground can make, in the order an app makes them.
enum class PlayMethod(val label: String, val js: String) {
    Browse("Browse feeds", "getSearchResults"),
    Search("Search", "getSearchResults"),
    Genres("Genres", "getSearchTags"),
    Details("Details", "getMangaDetails"),
    Chapters("Chapters", "getChapters"),
    Open("Pages", "getChapterDetails"),
    Videos("Videos", "getVideos"),
    Dates("Chapter dates", "getChapterDates"),
    Custom("Any method", ""),
}

// One answer shown in the Playground.
data class PlayResult(val method: PlayMethod, val call: CallResult, val issues: List<Issue>, val referer: String? = null)

// What the Playground remembers while the person moves between screens.
class PlayState {
    var method by mutableStateOf(PlayMethod.Browse)
    var feeds by mutableStateOf<List<Pair<String, String>>>(emptyList())
    var feed by mutableStateOf("")
    var query by mutableStateOf("")
    var genre by mutableStateOf<String?>(null)
    var mangaId by mutableStateOf("")
    var chapterId by mutableStateOf("")
    var metadata by mutableStateOf<JsonObject?>(null)
    var custom by mutableStateOf("")
    var customArgs by mutableStateOf("[]")
    var result by mutableStateOf<PlayResult?>(null)
    var busy by mutableStateOf(false)
    var view by mutableStateOf(0)
    var referer by mutableStateOf<String?>(null)
    private var job: Job? = null

    fun loadFeeds(scope: CoroutineScope, session: SourceSession) = scope.launch {
        val got = session.call("getSourceFeeds", emptyList()) as? CallResult.Value ?: return@launch
        feeds = (got.value as? JsonArray).orEmpty().mapNotNull { item ->
            val o = item as? JsonObject ?: return@mapNotNull null
            val id = (o["id"] as? JsonPrimitive)?.content ?: return@mapNotNull null
            id to ((o["name"] as? JsonPrimitive)?.content ?: id)
        }
        if (feed.isEmpty() || feeds.none { it.first == feed }) feed = feeds.firstOrNull()?.first ?: ""
    }

    fun run(scope: CoroutineScope, session: SourceSession, picked: PlayMethod = method, nextPage: Boolean = false) {
        job?.cancel()
        method = picked
        job = scope.launch {
            busy = true
            val name = if (picked == PlayMethod.Custom) custom else picked.js
            val args = runCatching { args(picked, nextPage) }.getOrElse {
                result = PlayResult(picked, CallResult.Failure(name, "The arguments are not valid JSON: ${it.message}", null, 0), emptyList())
                busy = false
                return@launch
            }
            val call = session.call(name, args)
            val issues = (call as? CallResult.Value)?.let { shape(picked, it, session.source.entry.isProse) }.orEmpty()
            if (call is CallResult.Value && picked in listOf(PlayMethod.Browse, PlayMethod.Search)) {
                metadata = (call.value as? JsonObject)?.get("metadata") as? JsonObject
            }
            if (call is CallResult.Value && picked == PlayMethod.Open) {
                referer = ((call.value as? JsonObject)?.get("referer") as? JsonPrimitive)?.content
            }
            result = PlayResult(picked, call, issues, referer)
            busy = false
        }
    }

    private fun args(picked: PlayMethod, nextPage: Boolean): List<JsonElement> = when (picked) {
        PlayMethod.Browse, PlayMethod.Search -> {
            val request = buildJsonObject {
                if (picked == PlayMethod.Search && query.isNotBlank()) put("title", query)
                put("feed", if (picked == PlayMethod.Search || genre != null) "recent" else feed.ifEmpty { "recent" })
                genre?.let { g -> put("includedTags", buildJsonArray { add(buildJsonObject { put("id", g); put("label", g) }) }) }
            }
            val page = if (nextPage) metadata else null
            listOfNotNull(request, page)
        }
        PlayMethod.Genres -> emptyList()
        PlayMethod.Details, PlayMethod.Chapters, PlayMethod.Dates -> listOf(JsonPrimitive(mangaId))
        PlayMethod.Open, PlayMethod.Videos -> listOf(JsonPrimitive(mangaId), JsonPrimitive(chapterId))
        PlayMethod.Custom -> (Json.parseToJsonElement(customArgs.ifBlank { "[]" }) as JsonArray).toList()
    }

    private fun shape(picked: PlayMethod, value: CallResult.Value, prose: Boolean): List<Issue> = when (picked) {
        PlayMethod.Browse, PlayMethod.Search -> ShapeCheck.searchResults(value.value)
        PlayMethod.Genres -> ShapeCheck.tags(value.value)
        PlayMethod.Details -> ShapeCheck.details(value.value)
        PlayMethod.Chapters -> ShapeCheck.chapters(value.value)
        PlayMethod.Open -> ShapeCheck.chapterDetails(value.value, prose)
        PlayMethod.Videos -> ShapeCheck.videos(value.value)
        else -> emptyList()
    }

    fun text(o: JsonElement?, key: String): String? = ((o as? JsonObject)?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

    fun number(o: JsonElement?, key: String): String? = ((o as? JsonObject)?.get(key) as? JsonPrimitive)?.takeIf { !it.isString }?.jsonPrimitive?.content
}
