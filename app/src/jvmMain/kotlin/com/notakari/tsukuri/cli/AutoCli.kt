package com.notakari.tsukuri.cli

import com.notakari.tsukuri.core.auto.Auto
import com.notakari.tsukuri.core.auto.Memory
import com.notakari.tsukuri.core.auto.SiteReport
import com.notakari.tsukuri.core.auto.WalkNote
import com.notakari.tsukuri.core.blocks.BlockFiles
import com.notakari.tsukuri.core.blocks.BlockJson
import com.notakari.tsukuri.core.blocks.BlockSource
import com.notakari.tsukuri.core.blocks.NewFromSite
import com.notakari.hashiri.repo.RepoFolder
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

// tsukuri blocks auto: reads a whole site by itself and makes a source of blocks from it.
object AutoCli {

    fun run(args: List<String>): Int = runBlocking {
        val into = args.indexOf("--into").takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }
        val repo = args.indexOf("--repo").takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }?.let { RepoFolder(File(it).absoluteFile) }
        val category = args.indexOf("--category").takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }.orEmpty()
        val site = args.filterIndexed { i, a -> !a.startsWith("--") && args.getOrNull(i - 1) !in setOf("--into", "--repo", "--category") }.firstOrNull()
        val json = "--json" in args
        if (site == null) {
            println("Say which site to read: tsukuri blocks auto <site> [--into folder | --repo folder] [--json]")
            return@runBlocking 1
        }
        val index = into?.let { File(it, "index.js").absoluteFile }
        require(index == null || !BlockFiles.sidecar(index).exists()) { "${index!!.parent} already has blocks.json" }
        val report = Auto.walk(site) { note -> if (!json) println(line(note)) }
        if (json) println(encode(report)) else show(report)
        if (index != null && report.parts.any { it.works }) {
            BlockFiles.save(index, report.source)
            report.known?.let { Memory.keep(index, it) }
            if (!json) println("Wrote ${index.path}")
        }
        if (repo != null && report.parts.any { it.works }) {
            val made = NewFromSite.make(site, "", category, "comics", repo, ready = report.source, listing = report.listing)
            report.known?.let { Memory.keep(made.index, it) }
            if (!json) println("Added ${made.id} to ${repo.root.path}")
        }
        if (report.works) 0 else 1
    }

    // tsukuri blocks repair: says what stopped working and mends it when asked to.
    fun repair(index: File, apply: Boolean): Int = runBlocking {
        val source = requireNotNull(BlockFiles.read(index)) { "No blocks.json in ${index.parent}" }
        val report = Auto.repair(source, Memory.read(index)) { println(line(it)) }
        println()
        if (!report.broken) println("Nothing is broken")
        report.changes.forEach { println("changed  $it") }
        report.warning?.let { println("note     $it") }
        report.after.forEach { part -> if (!part.works) part.proofs.filter { !it.ok }.forEach { println("  ✕ ${part.method.title}: ${it.text}") } }
        if (report.changes.isNotEmpty() && apply) {
            BlockFiles.save(index, report.source)
            println("Wrote ${index.path}")
        } else if (report.changes.isNotEmpty()) {
            println("Nothing was written. Add --apply to keep these changes")
        }
        if (report.works && report.changes.isNotEmpty() && apply) report.seen?.let { Memory.of(report.source.base, it, Memory.read(index)?.word.orEmpty()) }?.let { Memory.keep(index, it) }
        if (report.works) 0 else 1
    }

    private fun line(note: WalkNote): String = when (note.state) {
        WalkNote.State.Looking -> "  … ${note.text}"
        WalkNote.State.Found -> "  ✓ ${note.text}"
        WalkNote.State.Missing -> "  ✕ ${note.text}"
    }

    private fun show(report: SiteReport) {
        println()
        report.problem?.let { println(it) }
        report.parts.forEach { part ->
            println("${part.method.title.padEnd(18)} ${if (part.works) "${part.sure}% sure" else "does not work"}")
            part.proofs.forEach { println("  ${if (it.ok) "✓" else "✕"} ${it.text}") }
            part.options.forEach { println("  or: ${it.title}") }
        }
        report.listing?.let { println("Listing: ${it.medium}, ${it.language}, ${it.rating}, ${it.capabilities.joinToString()}${if (it.bigCovers) ", big covers" else ""}") }
        println("Made ${report.how}, ${report.pages} pages loaded in ${report.millis / 1000} s${if (report.novel) ", a novel source" else ""}")
    }

    private fun encode(report: SiteReport): JsonElement = buildJsonObject {
        put("works", report.works)
        put("novel", report.novel)
        put("pages", report.pages)
        report.problem?.let { put("problem", it) }
        put("parts", buildJsonArray {
            report.parts.forEach { part ->
                add(buildJsonObject {
                    put("method", part.method.name.lowercase())
                    put("works", part.works)
                    put("sure", part.sure)
                    put("checks", buildJsonArray { part.proofs.forEach { add(JsonPrimitive((if (it.ok) "ok: " else "missing: ") + it.text)) } })
                })
            }
        })
        report.listing?.let { l ->
            put("listing", buildJsonObject {
                put("medium", l.medium); put("language", l.language); put("contentRating", l.rating); put("iconUrl", l.icon); put("description", l.description)
                put("capabilities", buildJsonArray { l.capabilities.forEach { add(JsonPrimitive(it)) } })
                put("coverQuality", l.bigCovers)
            })
        }
        put("blocks", BlockJson.encodeToJsonElement(BlockSource.serializer(), report.source))
    }
}
