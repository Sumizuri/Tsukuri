package com.notakari.tsukuri.core

import com.notakari.hashiri.runtime.EngineHost
import com.notakari.hashiri.runtime.LogLine
import com.notakari.hashiri.runtime.PageJob
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonPrimitive

// What every source gets from Tsukuri: saved settings and state, and a console that the screens can show.
class TsukuriHost(private val console: ConsoleLog?) : EngineHost {
    // A multi select is kept as a JSON list and handed over the way the chosen app does it.
    override fun setting(sourceId: String, key: String): String? {
        val value = SourceStore.setting(sourceId, key) ?: return null
        if (!value.startsWith("[") || PrefsStore.now.actLike != "sumizuri") return value
        val list = runCatching { Json.parseToJsonElement(value) as JsonArray }.getOrNull() ?: return value
        return list.joinToString(",") { it.jsonPrimitive.content }
    }

    override suspend fun store(sourceId: String, key: String, json: String) = SourceStore.store(sourceId, key, json)

    override suspend fun retrieve(sourceId: String, key: String): String? = SourceStore.stored(sourceId, key)

    override suspend fun runPage(sourceId: String, job: PageJob): Result<String> =
        Result.failure(UnsupportedOperationException("executeInWebView is not in Tsukuri yet, so this part needs the app"))

    override fun log(line: LogLine) {
        console?.add(line)
    }
}
