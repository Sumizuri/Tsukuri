package com.notakari.tsukuri.core.blocks

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

// What came back from a picked page: a click (a right click asks for every choice), a choice from the pop-up, or Skip.
sealed interface PickEvent {
    data class Clicked(val print: Fingerprint, val menu: Boolean) : PickEvent

    data class Chose(val index: Int) : PickEvent

    data object Skip : PickEvent

    companion object {
        fun parse(o: JsonObject): PickEvent {
            (o["choose"] as? JsonPrimitive)?.intOrNull?.let { return Chose(it) }
            if ((o["skip"] as? JsonPrimitive)?.booleanOrNull == true) return Skip
            fun s(key: String) = (o[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
            return Clicked(Fingerprint(s("tag"), s("id"), s("cls"), s("text"), s("href"), s("src")), (o["menu"] as? JsonPrimitive)?.booleanOrNull == true)
        }
    }
}

// What Tsukuri tells the page: the pop-up of choices, the current question, or a short answer after a click.
object PickUpdate {
    fun menu(suggestions: List<Suggestion>, note: String?): JsonObject = buildJsonObject {
        put("note", note.orEmpty())
        put("list", buildJsonArray { suggestions.forEach { s -> add(buildJsonObject { put("title", s.title); put("sample", s.sample.firstOrNull().orEmpty().take(120)) }) } })
    }

    fun ask(prompt: String?): JsonObject = buildJsonObject { put("ask", prompt.orEmpty()) }

    fun say(text: String, ok: Boolean): JsonObject = buildJsonObject {
        put("say", text)
        put("ok", ok)
    }
}

// A place where the person clicks parts of a page: the page inside Tsukuri, their own web browser, or the site window of the helper.
interface PickWindow {
    val open: Boolean

    suspend fun open(url: String, html: String)

    suspend fun poll(): List<PickEvent>

    suspend fun update(message: JsonObject)

    // Waits until the window is closed.
    suspend fun closed()

    suspend fun close()
}
