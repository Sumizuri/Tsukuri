package com.notakari.tsukuri.core

import com.notakari.hashiri.files.*
import com.notakari.tsukuri.system.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

// The settings a person picked for each source and what each source saved with its state manager.
object SourceStore {
    private val json = Json { prettyPrint = true }
    private val table = MapSerializer(String.serializer(), String.serializer())
    private val lock = Lock()
    private val settings = HashMap<String, MutableStateFlow<Map<String, String>>>()
    private val states = HashMap<String, MutableStateFlow<Map<String, String>>>()

    fun settingsOf(id: String): StateFlow<Map<String, String>> = lock.hold { flow(settings, id, "settings.json").asStateFlow() }

    fun stateOf(id: String): StateFlow<Map<String, String>> = lock.hold { flow(states, id, "state.json").asStateFlow() }

    fun setting(id: String, key: String): String? = settingsOf(id).value[key]

    fun setSetting(id: String, key: String, value: String?) = lock.hold { change(settings, id, "settings.json", key, value) }

    fun stored(id: String, key: String): String? = stateOf(id).value[key]

    fun store(id: String, key: String, value: String?) = lock.hold { change(states, id, "state.json", key, value) }

    fun clearState(id: String) = lock.hold {
        flow(states, id, "state.json").value = emptyMap()
        file(id, "state.json").delete()
        Unit
    }

    private fun flow(map: HashMap<String, MutableStateFlow<Map<String, String>>>, id: String, name: String) =
        map.getOrPut(id) { MutableStateFlow(read(file(id, name))) }

    private fun change(map: HashMap<String, MutableStateFlow<Map<String, String>>>, id: String, name: String, key: String, value: String?) {
        val target = flow(map, id, name)
        val next = if (value == null) target.value - key else target.value + (key to value)
        target.value = next
        val out = file(id, name)
        out.parentFile?.mkdirs()
        out.writeText(json.encodeToString(table, next))
    }

    private fun read(file: File): Map<String, String> = runCatching { json.decodeFromString(table, file.readText()) }.getOrElse { emptyMap() }

    private fun file(id: String, name: String) = File(AppPaths.sourceData, "${id.replace(Regex("[^A-Za-z0-9._-]"), "_")}/$name")
}
