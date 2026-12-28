package com.notakari.tsukuri.core

import com.notakari.hashiri.check.Outcome
import com.notakari.hashiri.check.SourceReport
import com.notakari.hashiri.repo.LocalSource
import com.notakari.tsukuri.system.*

// One group of filters on the Sources page, and the values a source has in it.
class Facet(val key: String, val title: String, val valuesOf: (LocalSource, SourceReport?) -> List<String>)

// The ways a source list can be cut, sorted and searched.
object SourceFilter {
    val facets: List<Facet> = listOf(
        Facet("category", "Category") { s, _ -> listOf(categoryOf(s)) },
        Facet("kind", "Kind") { s, _ -> listOf(kindOf(s.entry.medium)) },
        Facet("language", "Language") { s, _ -> listOf(s.entry.language?.ifBlank { null } ?: "none") },
        Facet("result", "Last check") { _, r -> listOf(resultOf(r)) },
        Facet("rating", "Rating") { s, _ -> listOf(if (s.entry.contentRating == "adult") "Adult" else "Safe") },
        Facet("features", "Features") { s, _ -> s.entry.capabilities.map(::nice) },
        Facet("setup", "Setup") { s, _ -> setupOf(s).map(::nice) },
    )

    val sorts: List<String> = listOf("Name", "Last check", "Category", "Language", "Version")

    fun nice(value: String): String = value.replaceFirstChar { it.uppercase() }

    fun categoryOf(s: LocalSource): String = nice(s.category ?: "no folder")

    // The pill a source line shows for where it sits: its folder, or its kind when the folder says nothing about it.
    fun placeOf(s: LocalSource): String {
        val folder = s.category ?: return kindOf(s.entry.medium)
        return if (folder == "mixed") kindOf(s.entry.medium) else nice(folder)
    }

    fun kindOf(medium: String): String = when (medium) {
        "comics" -> "Comics"
        "novel" -> "Novels"
        "anime" -> "Video"
        "both" -> "Comics and novels"
        else -> medium
    }

    fun resultOf(report: SourceReport?): String = when (report?.outcome) {
        null -> "Not checked"
        Outcome.Fail -> "Broken"
        Outcome.Warn -> "Warning"
        else -> "Working"
    }

    private fun setupOf(s: LocalSource): List<String> = buildList {
        if (s.file == null) add("no index.js")
        if (s.entry.settingsSchema.isNotEmpty()) add("has settings")
        if (s.entry.hosts == null) add("no hosts list") else add("hosts list")
        if (s.entry.sha256 == null) add("no sha256")
        if (s.entry.iconUrl.isNullOrBlank()) add("no icon")
        s.entry.status?.let { add("marked $it") }
        s.entry.tags.forEach { add("tag $it") }
    }

    // Sources that match the search words and, in every group, at least one picked value.
    fun apply(
        sources: List<LocalSource>,
        reports: Map<String, SourceReport>,
        words: String,
        picked: Map<String, Set<String>>,
        except: String? = null,
    ): List<LocalSource> {
        val find = words.lowercase().split(' ').filter { it.isNotBlank() }
        return sources.filter { s ->
            val hay = "${s.entry.id} ${s.entry.name} ${s.entry.website.orEmpty()} ${s.entry.description.orEmpty()}".lowercase()
            find.all { it in hay } && facets.all { facet ->
                val want = picked[facet.key].orEmpty()
                facet.key == except || want.isEmpty() || facet.valuesOf(s, reports[s.entry.id]).any { it in want }
            }
        }
    }

    // How many sources have each value of a group, counted with the other groups applied.
    fun counts(
        facet: Facet,
        sources: List<LocalSource>,
        reports: Map<String, SourceReport>,
        words: String,
        picked: Map<String, Set<String>>,
    ): List<Pair<String, Int>> {
        val inGroup = apply(sources, reports, words, picked, except = facet.key)
        val all = sources.flatMap { s -> facet.valuesOf(s, reports[s.entry.id]) }.distinct()
        val counted = inGroup.flatMap { s -> facet.valuesOf(s, reports[s.entry.id]) }.groupingBy { it }.eachCount()
        return all.map { it to (counted[it] ?: 0) }.sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
    }

    fun sort(list: List<LocalSource>, by: String, reports: Map<String, SourceReport>): List<LocalSource> = when (by) {
        "Last check" -> list.sortedWith(compareBy({ rank(reports[it.entry.id]) }, { it.entry.name.lowercase() }))
        "Category" -> list.sortedWith(compareBy({ it.category.orEmpty() }, { it.entry.name.lowercase() }))
        "Language" -> list.sortedWith(compareBy({ it.entry.language.orEmpty() }, { it.entry.name.lowercase() }))
        "Version" -> list.sortedWith(compareByDescending<LocalSource> { versionKey(it.entry.version) }.thenBy { it.entry.name.lowercase() })
        else -> list.sortedBy { it.entry.name.lowercase() }
    }

    // The newest report of every source across the saved runs of a repository.
    fun latestReports(repo: String): Map<String, SourceReport> {
        val out = HashMap<String, SourceReport>()
        History.list(repo).forEach { record -> record.reports.forEach { out.keepFirst(it.sourceId, it) } }
        return out
    }

    private fun rank(report: SourceReport?): Int = when (report?.outcome) {
        Outcome.Fail -> 0
        Outcome.Warn -> 1
        null -> 2
        else -> 3
    }

    private fun versionKey(version: String): String =
        version.split('.', '-').joinToString(".") { part -> part.toIntOrNull()?.let { it.toString().padStart(6, '0') } ?: part }
}
