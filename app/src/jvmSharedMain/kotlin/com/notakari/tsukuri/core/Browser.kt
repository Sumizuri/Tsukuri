package com.notakari.tsukuri.core

import com.notakari.hashiri.browser.BrowserBroker
import com.notakari.hashiri.browser.BrowserLog

// The one hidden browser every screen, the command line and MCP share.
object Browser {
    private const val Keep = 300

    private val kept = ArrayDeque<String>()

    init {
        BrowserLog.sink = ::note
    }

    val broker: BrowserBroker? get() = BrowserSystem.broker

    val missing: String? get() = BrowserSystem.missing

    // The latest lines the browser wrote, oldest first.
    fun lines(): List<String> = synchronized(kept) { kept.toList() }

    private fun note(text: String) {
        synchronized(kept) {
            kept.addLast(text)
            while (kept.size > Keep) kept.removeFirst()
        }
    }
}
