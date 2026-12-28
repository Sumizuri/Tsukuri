package com.notakari.tsukuri.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.notakari.hashiri.runtime.CallResult
import com.notakari.hashiri.shape.Issue
import com.notakari.hashiri.shape.ShapeCheck
import com.notakari.hashiri.source.Feed
import com.notakari.hashiri.source.PageKey
import com.notakari.hashiri.source.TitleReader
import com.notakari.hashiri.source.valueOrNull
import com.notakari.tsukuri.core.SourceSession
import com.notakari.tsukuri.core.Tools
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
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

// One answer shown in the Playground, with what an app would say when it failed.
data class PlayResult(val method: PlayMethod, val call: CallResult, val issues: List<Issue>, val told: String? = null)

// What the Playground remembers while the person moves between screens.
class PlayState {
    var method by mutableStateOf(PlayMethod.Browse)
    var feeds by mutableStateOf<List<Feed>>(emptyList())
    var feed by mutableStateOf("")
    var query by mutableStateOf("")
    var genre by mutableStateOf<String?>(null)
    var mangaId by mutableStateOf("")
    var chapterId by mutableStateOf("")
    var next by mutableStateOf<PageKey?>(null)
    var custom by mutableStateOf("")
    var customArgs by mutableStateOf("[]")
    var result by mutableStateOf<PlayResult?>(null)
    var busy by mutableStateOf(false)
    var view by mutableStateOf(0)
    private var job: Job? = null

    fun loadFeeds(scope: CoroutineScope, session: SourceSession) = scope.launch {
        feeds = session.ready()?.feeds()?.valueOrNull() ?: return@launch
        if (feeds.none { it.id == feed }) feed = feeds.first().id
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
            val issues = (call as? CallResult.Value)?.let { shape(picked, it, session.source.entry.isProse, "getPageData" in session.ready()?.runtime?.methods.orEmpty()) }.orEmpty()
            if (call is CallResult.Value && picked in listOf(PlayMethod.Browse, PlayMethod.Search)) {
                next = runCatching { TitleReader.page(call.value).next }.getOrNull()
            }
            val told = (call as? CallResult.Failure)?.let { failure -> session.ready()?.explain(failure)?.let(Tools::told) }
            result = PlayResult(picked, call, issues, told)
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
            val page = if (nextPage) next else null
            listOfNotNull(request, page?.let { Json.parseToJsonElement(it.text) })
        }
        PlayMethod.Genres -> emptyList()
        PlayMethod.Details, PlayMethod.Chapters, PlayMethod.Dates -> listOf(JsonPrimitive(mangaId))
        PlayMethod.Open, PlayMethod.Videos -> listOf(JsonPrimitive(mangaId), JsonPrimitive(chapterId))
        PlayMethod.Custom -> (Json.parseToJsonElement(customArgs.ifBlank { "[]" }) as JsonArray).toList()
    }

    private fun shape(picked: PlayMethod, value: CallResult.Value, prose: Boolean, alone: Boolean): List<Issue> = when (picked) {
        PlayMethod.Browse, PlayMethod.Search -> ShapeCheck.searchResults(value.value)
        PlayMethod.Genres -> ShapeCheck.tags(value.value)
        PlayMethod.Details -> ShapeCheck.details(value.value)
        PlayMethod.Chapters -> ShapeCheck.chapters(value.value)
        PlayMethod.Open -> ShapeCheck.chapterDetails(value.value, prose, alone)
        PlayMethod.Videos -> ShapeCheck.videos(value.value)
        else -> emptyList()
    }
}
