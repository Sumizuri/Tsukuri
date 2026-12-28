package com.notakari.tsukuri.core

import com.notakari.hashiri.check.Outcome
import com.notakari.hashiri.check.SourceReport
import com.notakari.hashiri.files.*
import com.notakari.tsukuri.system.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// One finished run over a repository.
@Serializable
data class RunRecord(
    val startedAt: Long,
    val finishedAt: Long,
    val repo: String,
    val parallel: Int,
    val full: Boolean,
    val reports: List<SourceReport>,
    val stopped: Boolean = false,
    val partial: Boolean = false,
)

// How a source changed since the run before.
enum class Change(val label: String) {
    NewlyBroken("newly broken"),
    StillBroken("still broken"),
    Fixed("fixed"),
    Flaky("flaky"),
    Warn("warning"),
    Working("working"),
    New("first run"),
}

// Saved runs, newest first, and how two runs differ.
object History {
    private val json = Json { ignoreUnknownKeys = true }
    private const val Keep = 60

    fun save(record: RunRecord) {
        File(AppPaths.runs, "${record.startedAt}.json").writeText(json.encodeToString(RunRecord.serializer(), record))
        AppPaths.runs.listFiles { f -> f.extension == "json" }?.sortedByDescending { it.name }?.drop(Keep)?.forEach { it.delete() }
    }

    // Each saved run read once, then again only when its file changes, since every screen asks for them.
    private val read = HashMap<String, Pair<Long, RunRecord?>>()
    private val lock = Lock()

    private fun recordOf(file: File): RunRecord? {
        val stamp = file.lastModified() xor file.length()
        lock.hold { read[file.name] }?.takeIf { it.first == stamp }?.let { return it.second }
        val record = runCatching { json.decodeFromString(RunRecord.serializer(), file.readText()) }.getOrNull()
        lock.hold { read[file.name] = stamp to record }
        return record
    }

    // Tells every saved run where its repository is now.
    fun follow(now: (String) -> String) = list().forEach { record ->
        val repo = now(record.repo)
        if (repo != record.repo) save(record.copy(repo = repo))
    }

    fun list(repo: String? = null): List<RunRecord> {
        val files = AppPaths.runs.listFiles { f -> f.extension == "json" }.orEmpty()
        lock.hold { if (read.size > files.size) read.keys.retainAll(files.map { it.name }.toSet()) }
        return files.sortedByDescending { it.name }.mapNotNull(::recordOf).filter { repo == null || it.repo == repo }
    }

    fun last(repo: String): RunRecord? = list(repo).firstOrNull { !it.partial && !it.stopped }

    fun change(now: SourceReport, before: SourceReport?): Change {
        val broken = now.outcome == Outcome.Fail
        return when {
            broken && before == null -> Change.New
            broken && before!!.outcome == Outcome.Fail -> Change.StillBroken
            broken -> Change.NewlyBroken
            before?.outcome == Outcome.Fail -> Change.Fixed
            now.attempts > 1 -> Change.Flaky
            now.outcome == Outcome.Warn -> Change.Warn
            else -> Change.Working
        }
    }

    fun changes(now: List<SourceReport>, before: RunRecord?): Map<String, Change> {
        val old = before?.reports?.associateBy { it.sourceId }.orEmpty()
        return now.associate { it.sourceId to change(it, old[it.sourceId]) }
    }
}
