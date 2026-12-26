package com.notakari.tsukuri.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File

// The settings a person picked for each source and what each source saved with its state manager.
object SourceStore {
    private val json = Json { prettyPrint = true }
    private val table = MapSerializer(String.serializer(), String.serializer())
    private val settings = HashMap<String, MutableStateFlow<Map<String, String>>>()
    private val states = HashMap<String, MutableStateFlow<Map<String, String>>>()

    @Synchronized
    fun settingsOf(id: String): StateFlow<Map<String, String>> = flow(settings, id, "settings.json").asStateFlow()

    @Synchronized
    fun stateOf(id: String): StateFlow<Map<String, String>> = flow(states, id, "state.json").asStateFlow()

    fun setting(id: String, key: String): String? = settingsOf(id).value[key]

    @Synchronized
    fun setSetting(id: String, key: String, value: String?) = change(settings, id, "settings.json", key, value)

    fun stored(id: String, key: String): String? = stateOf(id).value[key]

    @Synchronized
    fun store(id: String, key: String, value: String?) = change(states, id, "state.json", key, value)

    @Synchronized
    fun clearState(id: String) {
        flow(states, id, "state.json").value = emptyMap()
        file(id, "state.json").delete()
    }

    private fun flow(map: HashMap<String, MutableStateFlow<Map<String, String>>>, id: String, name: String) =
        map.getOrPut(id) { MutableStateFlow(read(file(id, name))) }

    private fun change(map: HashMap<String, MutableStateFlow<Map<String, String>>>, id: String, name: String, key: String, value: String?) {
        val target = flow(map, id, name)
        val next = if (value == null) target.value - key else target.value + (key to value)
        target.value = next
        val out = file(id, name)
        out.parentFile.mkdirs()
        out.writeText(json.encodeToString(table, next))
    }

    private fun read(file: File): Map<String, String> = runCatching { json.decodeFromString(table, file.readText()) }.getOrElse { emptyMap() }

    private fun file(id: String, name: String) = File(AppPaths.sourceData, "${id.replace(Regex("[^A-Za-z0-9._-]"), "_")}/$name")
}
