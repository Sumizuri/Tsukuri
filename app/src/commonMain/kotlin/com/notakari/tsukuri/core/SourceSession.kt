package com.notakari.tsukuri.core

import com.notakari.hashiri.files.*
import com.notakari.hashiri.nowMillis
import com.notakari.hashiri.repo.LocalSource
import com.notakari.hashiri.runtime.CallResult
import com.notakari.hashiri.runtime.EvalResult
import com.notakari.hashiri.source.Answer
import com.notakari.hashiri.source.InkstoneSource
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
    private var opened: InkstoneSource? = null
    private var loadedStamp = 0L
    private val state = MutableStateFlow<LoadState>(LoadState.Idle)
    val load: StateFlow<LoadState> = state.asStateFlow()

    val fileStamp: Long get() = source.file?.lastModified() ?: 0L

    val changedOnDisk: Boolean get() = opened != null && fileStamp != loadedStamp

    suspend fun call(method: String, args: List<JsonElement>): CallResult {
        val js = ready() ?: return CallResult.Failure(method, (state.value as? LoadState.Broken)?.message ?: "not loaded", null, 0)
        return js.call(method, args)
    }

    suspend fun evaluate(line: String): EvalResult {
        val js = ready()?.runtime ?: return EvalResult(false, (state.value as? LoadState.Broken)?.message ?: "not loaded", null)
        return js.evaluate(line)
    }

    suspend fun reload() = lock.withLock {
        opened?.close()
        opened = null
        loadLocked()
    }

    fun close() {
        opened?.close()
        opened = null
        transport.close()
    }

    // The source as an app gets it, loaded again when its file changed.
    suspend fun ready(): InkstoneSource? = lock.withLock {
        val current = opened
        if (current != null && !current.runtime.closed && fileStamp == loadedStamp) return@withLock current
        current?.close()
        opened = null
        loadLocked()
    }

    private suspend fun loadLocked(): InkstoneSource? {
        val body = source.body(Extensions.signers()) ?: return null.also { state.value = LoadState.Broken("${source.file?.name ?: "index.js"} is missing", null) }
        state.value = LoadState.Loading
        loadedStamp = fileStamp
        return when (val made = InkstoneSource.open(source.entry, body, Engine.options(transport, console, network))) {
            is Answer.Ok -> made.value.also {
                it.runtime.evaluate("globalThis.source = __hs_source")
                opened = it
                state.value = LoadState.Ready(it.runtime.methods, nowMillis())
            }
            is Answer.Problem -> {
                state.value = LoadState.Broken(made.message, made.stack)
                null
            }
        }
    }
}
