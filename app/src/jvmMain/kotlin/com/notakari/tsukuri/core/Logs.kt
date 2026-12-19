package com.notakari.tsukuri.core

import com.notakari.hashiri.net.Exchange
import com.notakari.hashiri.net.ExchangeListener
import com.notakari.hashiri.runtime.LogLine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

// The console lines of the sources run from the screens, newest last.
class ConsoleLog(private val keep: Int = 2000) {
    private val state = MutableStateFlow<List<LogLine>>(emptyList())
    val lines: StateFlow<List<LogLine>> = state.asStateFlow()

    fun add(line: LogLine) = state.update { (it + line).takeLast(keep) }

    fun clear() {
        state.value = emptyList()
    }
}

// Every request the sources sent from the screens, newest last.
class NetworkLog : ExchangeListener {
    private val state = MutableStateFlow<List<Exchange>>(emptyList())
    val exchanges: StateFlow<List<Exchange>> = state.asStateFlow()

    override fun onExchange(exchange: Exchange) = state.update { (it + exchange).takeLast(PrefsStore.now.keepRequests.coerceAtLeast(100)) }

    fun clear() {
        state.value = emptyList()
    }
}
