package com.notakari.tsukuri.ui.blocks

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.notakari.tsukuri.core.Browser
import com.notakari.tsukuri.core.auto.Auto
import com.notakari.tsukuri.core.auto.Remembered
import com.notakari.tsukuri.core.auto.RepairReport
import com.notakari.tsukuri.core.auto.SiteReport
import com.notakari.tsukuri.core.auto.WalkNote
import com.notakari.tsukuri.core.blocks.BlockRunner
import com.notakari.tsukuri.core.blocks.BlockSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// One reading of a site or one repair while it runs, with its notes and what came out.
class AutoState(private val scope: CoroutineScope) {
    val notes = mutableStateListOf<WalkNote>()
    var running by mutableStateOf(false)
        private set
    var report by mutableStateOf<SiteReport?>(null)
    var repair by mutableStateOf<RepairReport?>(null)
    var failed by mutableStateOf<String?>(null)
    // True while a person passes a bot check on the site.
    var passing by mutableStateOf(false)
        private set
    private var again: (() -> Unit)? = null
    private var job: Job? = null

    fun read(address: String, runner: BlockRunner, done: (SiteReport) -> Unit = {}) {
        again = { read(address, runner, done) }
        start { report = withContext(Dispatchers.IO) { Auto.walk(address, runner, ::note) }.also(done) }
    }

    // Shows the site to the person, and reads it again once they are through.
    fun pass(url: String) {
        val broker = Browser.broker ?: return
        if (passing) return
        passing = true
        scope.launch {
            try {
                broker.solve(url)
                again?.invoke()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                failed = error.message ?: error.toString()
            } finally {
                passing = false
            }
        }
    }

    fun mend(source: BlockSource, known: Remembered?, runner: BlockRunner) = start {
        repair = withContext(Dispatchers.IO) { Auto.repair(source, known, runner, ::note) }
    }

    private fun note(note: WalkNote) {
        scope.launch {
            // A search that ended is told by what it found, so its line goes away.
            if (notes.lastOrNull()?.state == WalkNote.State.Looking) notes.removeAt(notes.lastIndex)
            notes += note
        }
    }

    private fun start(work: suspend () -> Unit) {
        job?.cancel()
        clear()
        running = true
        job = scope.launch {
            try {
                work()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                failed = error.message ?: error.toString()
            } finally {
                running = false
            }
        }
    }

    fun stop() {
        job?.cancel()
        running = false
    }

    fun clear() {
        notes.clear()
        report = null
        repair = null
        failed = null
    }
}
