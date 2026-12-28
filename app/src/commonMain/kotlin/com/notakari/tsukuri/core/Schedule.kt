package com.notakari.tsukuri.core

import com.notakari.hashiri.files.*
import com.notakari.hashiri.nowMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// Runs Check all on the last opened repository every few hours while Tsukuri is open or in the tray.
class Schedule(private val checks: CheckAll) {
    private val next = MutableStateFlow<Long?>(null)
    val nextRun: StateFlow<Long?> = next.asStateFlow()

    fun start(scope: CoroutineScope) = scope.launch {
        while (isActive) {
            val prefs = PrefsStore.now
            val repo = prefs.lastRepo?.let(::File)?.takeIf { it.isDirectory }
            if (!prefs.scheduleOn || repo == null) {
                next.value = null
                delay(15_000)
                continue
            }
            val gap = prefs.scheduleHours.coerceIn(1, 168) * 3_600_000L
            val last = History.last(repo.absolutePath)?.startedAt ?: 0L
            val due = if (last == 0L) (next.value ?: (nowMillis() + 60_000)) else last + gap
            next.value = due
            if (nowMillis() >= due && !checks.run.value.running) {
                runCatching { Engine.open(repo) }.getOrNull()?.let { opened -> checks.start(repo.absolutePath, opened.sources)?.join() }
            }
            delay(30_000)
        }
    }
}
