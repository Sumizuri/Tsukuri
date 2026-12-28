package com.notakari.tsukuri.core

import com.notakari.hashiri.check.Outcome
import com.notakari.tsukuri.system.timeText

// Writes a run as Markdown, ready to paste into an issue or a chat.
object Report {
    fun markdown(state: RunState): String = buildString {
        val reports = state.rows.mapNotNull { it.report }
        val broken = reports.count { it.outcome == Outcome.Fail }
        appendLine("# Source check, ${timeText(state.startedAt, "yyyy-MM-dd HH:mm")}")
        appendLine()
        appendLine("${reports.size - broken} working, $broken broken, ${(state.finishedAt - state.startedAt) / 1000} s")
        val groups = state.rows.filter { it.report != null && it.report.outcome != Outcome.Pass }.groupBy { it.change ?: Change.Working }
        for (change in Change.entries) {
            val rows = groups[change] ?: continue
            appendLine()
            appendLine("## ${change.label.replaceFirstChar { it.uppercase() }} (${rows.size})")
            appendLine()
            rows.sortedBy { it.entry.id }.forEach { row -> appendLine("- **${row.entry.id}** ${row.entry.version}: ${row.report!!.summary}") }
        }
    }
}
