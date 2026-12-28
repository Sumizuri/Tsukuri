package com.notakari.tsukuri.core

import com.notakari.hashiri.check.CheckDepth
import com.notakari.hashiri.check.CheckJob
import com.notakari.hashiri.check.CheckRunner
import com.notakari.hashiri.check.CheckStep
import com.notakari.hashiri.check.RunListener
import com.notakari.hashiri.check.RunSettings
import com.notakari.hashiri.check.SourceReport
import com.notakari.hashiri.nowMillis
import com.notakari.hashiri.repo.LocalSource
import com.notakari.hashiri.repo.SourceEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Where one source is in a run.
enum class RowStatus { Waiting, Running, Done }

// One row of the Check all table.
data class RunRow(
    val entry: SourceEntry,
    val status: RowStatus = RowStatus.Waiting,
    val step: String = "",
    val report: SourceReport? = null,
    val change: Change? = null,
)

// The live state of a run, or of the last one.
data class RunState(
    val repo: String = "",
    val running: Boolean = false,
    val rows: List<RunRow> = emptyList(),
    val startedAt: Long = 0,
    val finishedAt: Long = 0,
    val stopped: Boolean = false,
)

// Runs Check all from the screen, the schedule or the command line, saves it and sends alerts.
class CheckAll(private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)) {
    private val state = MutableStateFlow(RunState())
    val run: StateFlow<RunState> = state.asStateFlow()
    private var job: Job? = null

    fun showLast(repo: String) {
        if (state.value.running) return
        val last = History.list(repo).firstOrNull() ?: return state.update { RunState(repo = repo) }
        show(last)
    }

    fun show(last: RunRecord) {
        if (state.value.running) return
        val repo = last.repo
        val before = History.list(repo).firstOrNull { it.startedAt < last.startedAt && !it.partial && !it.stopped }
        val changes = History.changes(last.reports, before)
        val rows = last.reports.map { RunRow(entryOf(it), RowStatus.Done, report = it, change = changes[it.sourceId]) }
        state.value = RunState(repo, false, rows, last.startedAt, last.finishedAt, last.stopped)
    }

    // parallel and full set this run only. The command line and MCP pass them, so they never change the saved settings.
    fun start(repo: String, sources: List<LocalSource>, alerts: Boolean = true, partial: Boolean = false, parallel: Int? = null, full: Boolean? = null): Job? {
        if (state.value.running) return null
        val prefs = PrefsStore.now.let { p -> p.copy(parallel = (parallel ?: p.parallel).coerceIn(1, 32), fullCheckAll = full ?: p.fullCheckAll) }
        val before = History.last(repo)
        val started = nowMillis()
        state.value = RunState(repo, true, sources.map { RunRow(it.entry) }, started)
        return scope.launch {
            val transport = Engine.transport()
            val settings = RunSettings(
                parallel = prefs.parallel,
                depth = if (prefs.fullCheckAll) CheckDepth.Full else CheckDepth.Quick,
                retryFailed = prefs.retryFailed,
                sourceTimeoutMillis = prefs.sourceTimeoutSeconds.coerceIn(30, 1800) * 1000L,
            )
            val jobs = sources.map { CheckJob(it.entry, it.body(Extensions.signers()), it.hashMatches()) }
            try {
                CheckRunner({ Engine.options(transport) }, settings).run(jobs, listener(before))
            } finally {
                transport.close()
                withContext(NonCancellable) { finish(repo, before, prefs.parallel, prefs.fullCheckAll, alerts, partial) }
            }
        }.also { job = it }
    }

    fun stop() {
        job?.cancel()
    }

    private fun listener(before: RunRecord?) = object : RunListener {
        val old = before?.reports?.associateBy { it.sourceId }.orEmpty()

        override fun started(entry: SourceEntry) = row(entry.id) { it.copy(status = RowStatus.Running, step = "load") }

        override fun step(entry: SourceEntry, step: CheckStep) = row(entry.id) { it.copy(step = step.name) }

        override fun finished(report: SourceReport) =
            row(report.sourceId) { it.copy(status = RowStatus.Done, report = report, change = History.change(report, old[report.sourceId])) }
    }

    private fun row(id: String, change: (RunRow) -> RunRow) =
        state.update { s -> s.copy(rows = s.rows.map { if (it.entry.id == id) change(it) else it }) }

    private fun finish(repo: String, before: RunRecord?, parallel: Int, full: Boolean, alerts: Boolean, partial: Boolean) {
        val now = state.value
        val reports = now.rows.mapNotNull { it.report }
        val stopped = reports.size < now.rows.size
        val record = RunRecord(now.startedAt, nowMillis(), repo, parallel, full, reports, stopped, partial)
        if (reports.isNotEmpty()) {
            try {
                History.save(record)
            } catch (_: Exception) {
            }
        }
        state.update { it.copy(running = false, finishedAt = record.finishedAt, stopped = stopped) }
        if (alerts && !stopped && !partial) {
            val changes = History.changes(reports, before)
            Alerts.afterRun(changes, now.rows.associate { it.entry.id to it.entry.name })
        }
    }

    private fun entryOf(report: SourceReport) = SourceEntry(id = report.sourceId, name = report.name, version = report.version)
}
