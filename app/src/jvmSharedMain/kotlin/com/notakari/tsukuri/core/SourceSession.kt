package com.notakari.tsukuri.core

import com.notakari.hashiri.repo.LocalSource
import com.notakari.hashiri.runtime.CallResult
import com.notakari.hashiri.runtime.EvalResult
import com.notakari.hashiri.runtime.SourceLoadException
import com.notakari.hashiri.runtime.SourceRuntime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonElement

// How the loaded copy of a source stands.
sealed interface LoadState {
    data object Idle : LoadState

    data object Loading : LoadState

    data class Ready(val methods: List<String>, val loadedAt: Long) : LoadState

    data class Broken(val message: String, val stack: String?) : LoadState
}

// One source kept loaded for the Playground and the console, loaded again when its file changes.
class SourceSession(val source: LocalSource, private val console: ConsoleLog, private val network: NetworkLog) {
    private val lock = Mutex()
    private val transport = Engine.transport()
    private var runtime: SourceRuntime? = null
    private var loadedStamp = 0L
    private val state = MutableStateFlow<LoadState>(LoadState.Idle)
    val load: StateFlow<LoadState> = state.asStateFlow()

    val fileStamp: Long get() = source.file?.lastModified() ?: 0L

    val changedOnDisk: Boolean get() = runtime != null && fileStamp != loadedStamp

    suspend fun call(method: String, args: List<JsonElement>): CallResult {
        val js = ready() ?: return CallResult.Failure(method, (state.value as? LoadState.Broken)?.message ?: "not loaded", null, 0)
        return js.call(method, args)
    }

    suspend fun evaluate(line: String): EvalResult {
        val js = ready() ?: return EvalResult(false, (state.value as? LoadState.Broken)?.message ?: "not loaded", null)
        return js.evaluate(line)
    }

    suspend fun reload() = lock.withLock {
        runtime?.close()
        runtime = null
        loadLocked()
    }

    fun close() {
        runtime?.close()
        runtime = null
        transport.close()
    }

    private suspend fun ready(): SourceRuntime? = lock.withLock {
        val current = runtime
        if (current != null && !current.closed && fileStamp == loadedStamp) return@withLock current
        current?.close()
        runtime = null
        loadLocked()
    }

    private suspend fun loadLocked(): SourceRuntime? {
        val code = source.code ?: return null.also { state.value = LoadState.Broken("index.js is missing", null) }
        state.value = LoadState.Loading
        loadedStamp = fileStamp
        return try {
            SourceRuntime.load(source.entry.id, code, source.entry.hosts, Engine.options(transport, console, network)).also {
                it.evaluate("globalThis.source = __hs_source")
                runtime = it
                state.value = LoadState.Ready(it.methods, System.currentTimeMillis())
            }
        } catch (error: SourceLoadException) {
            state.value = LoadState.Broken(error.message ?: "the file did not load", error.stack)
            null
        }
    }
}
