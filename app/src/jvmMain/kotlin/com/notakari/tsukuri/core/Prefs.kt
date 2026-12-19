package com.notakari.tsukuri.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Everything the user sets in Tsukuri, saved as one JSON file.
@Serializable
data class Prefs(
    val recent: List<String> = emptyList(),
    val parallel: Int = 8,
    val fullCheckAll: Boolean = true,
    val retryFailed: Boolean = true,
    val scheduleOn: Boolean = false,
    val scheduleHours: Int = 6,
    val keepInTray: Boolean = true,
    val noticeBroken: Boolean = true,
    val noticeFixed: Boolean = true,
    val ntfyUrl: String = "",
    val discordWebhook: String = "",
    val watchFile: Boolean = true,
    val keepRequests: Int = 3000,
    val userAgent: String = "",
    val sourceTimeoutSeconds: Int = 300,
    val callTimeoutSeconds: Int = 60,
    val useBrowser: Boolean = true,
    val webHelper: String = "",
    val autocomplete: Boolean = true,
    val autoClose: Boolean = true,
    val fileWords: Boolean = true,
    val tabSize: Int = 2,
    val autoSaveSeconds: Int = 0,
    val startScreen: String = "Start",
    val uiScale: Int = 100,
    val textScale: Int = 100,
    val uiFont: String = "",
    val codeFont: String = "",
    val codeSize: Int = 13,
    val lastRepo: String? = null,
    val lastSource: String? = null,
    val actLike: String = "sumizuri",
    val workspaceRoot: String = "",
    // What AI tools may do through MCP. Reading and running is always allowed.
    val mcpWrite: Boolean = true,
    val mcpGit: Boolean = false,
    val mcpDelete: Boolean = false,
)

// Where downloaded repositories go when nothing else was picked.
val Prefs.repoFolder: java.io.File
    get() = workspaceRoot.ifBlank { null }?.let { java.io.File(it) } ?: java.io.File(System.getProperty("user.home"), "Tsukuri")

// Loads and saves the preferences, and lets screens follow changes.
object PrefsStore {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
    private val state = MutableStateFlow(read())
    val prefs: StateFlow<Prefs> = state.asStateFlow()
    val now: Prefs get() = state.value

    // Set by the hidden warm-up run, which may run beside the open app and must never write over its settings.
    @Volatile var readOnly: Boolean = false

    fun update(change: (Prefs) -> Prefs) {
        val next = change(state.value)
        state.value = next
        if (readOnly) return
        AppPaths.prefs.writeText(json.encodeToString(Prefs.serializer(), next))
    }

    fun remember(path: String) = update { p -> p.copy(recent = (listOf(path) + p.recent.filter { it != path }).take(8)) }

    private fun read(): Prefs = runCatching { json.decodeFromString(Prefs.serializer(), AppPaths.prefs.readText()) }.getOrElse { Prefs() }
}
