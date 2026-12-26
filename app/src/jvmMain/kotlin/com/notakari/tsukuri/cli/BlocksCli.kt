package com.notakari.tsukuri.cli

import com.notakari.hashiri.net.HostRules
import com.notakari.hashiri.net.HttpRequest
import com.notakari.hashiri.net.SourceHttp
import com.notakari.tsukuri.core.Engine
import com.notakari.tsukuri.core.blocks.BlockCode
import com.notakari.tsukuri.core.blocks.BlockFiles
import com.notakari.tsukuri.core.blocks.BlockRunner
import com.notakari.tsukuri.core.blocks.BlockSource
import com.notakari.tsukuri.core.blocks.Method
import com.notakari.tsukuri.core.blocks.PagePick
import com.notakari.tsukuri.core.blocks.Pick
import com.notakari.tsukuri.core.blocks.Sample
import com.notakari.tsukuri.core.blocks.Suggest
import com.notakari.tsukuri.core.blocks.Templates
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import java.io.File

// tsukuri blocks: make, run and write block sources from a terminal or an AI tool.
object BlocksCli {
    private val pretty = Json { prettyPrint = true }

    val help: String = """
        |  tsukuri blocks new <folder> <site> [--template auto|plain|madara|themesia|json]
        |  tsukuri blocks auto <site> [--into <folder> | --repo <folder> [--category <name>]] [--json]
        |                                          read a site by itself and make its blocks, in a repository with its entry
        |  tsukuri blocks repair <folder> [--apply]    find what stopped working and mend it
        |  tsukuri blocks run <folder> browse [feed] | search <words> [--genre <id>] | details <id> | chapters <id> | pages <id> <chapter>
        |                                          genres | sorts | videos <id> <episode> | genre <id> [feed] | sort <id> [feed]
        |  tsukuri blocks code <folder>              print the index.js the blocks make
        |  tsukuri blocks write <folder>             write index.js from blocks.json
        |  tsukuri blocks suggest <url> <search|details|chapters|pages|genres|videos> <text on the page>
    """.trimMargin()

    fun run(args: List<String>): Int {
        val template = args.indexOf("--template").takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }
        val words = args.filterIndexed { i, a -> !a.startsWith("--") && args.getOrNull(i - 1) !in setOf("--template", "--genre") }
        val genre = args.indexOf("--genre").takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }
        return when (words.firstOrNull()) {
            "new" -> new(index(words, 1), words.getOrNull(2) ?: return fail("Give the site address"), template ?: "auto")
            "code" -> println(BlockCode.write(load(index(words, 1)))).let { 0 }
            "write" -> index(words, 1).let { BlockFiles.save(it, load(it)); println("Wrote ${it.path}"); 0 }
            "run" -> runMethod(index(words, 1), words.drop(2), genre)
            "auto" -> AutoCli.run(args.drop(1))
            "repair" -> AutoCli.repair(index(words, 1), "--apply" in args)
            "suggest" -> suggest(words.drop(1))
            else -> println(help).let { 0 }
        }
    }

    private fun index(words: List<String>, at: Int): File {
        val path = File(words.getOrNull(at) ?: throw IllegalArgumentException("Give a source folder"))
        return if (path.name == "index.js") path.absoluteFile else File(path, "index.js").absoluteFile
    }

    private fun load(index: File): BlockSource = BlockFiles.read(index) ?: throw IllegalArgumentException("No blocks.json in ${index.parent}")

    private fun new(index: File, site: String, template: String): Int = runBlocking {
        if (BlockFiles.sidecar(index).exists()) return@runBlocking fail("${index.parent} already has blocks.json")
        val base = site.trimEnd('/')
        val id = if (template == "auto") Templates.detect(fetch(base).orEmpty()) else template
        val made = Templates.all.firstOrNull { it.id == id } ?: return@runBlocking fail("No template $id")
        BlockFiles.save(index, made.make(base))
        println("Made ${index.parent} from the ${made.title} template")
        0
    }

    private fun runMethod(index: File, words: List<String>, genre: String?): Int = runBlocking {
        val source = load(index)
        val (method, sample) = when (words.firstOrNull()) {
            "browse" -> Method.Search to Sample(feed = words.getOrNull(1).orEmpty())
            "search" -> Method.Search to Sample(query = words.drop(1).joinToString(" "), genres = listOfNotNull(genre).map { Pick(it, it) })
            "details" -> Method.Details to Sample(id = words.getOrNull(1).orEmpty())
            "chapters" -> Method.Chapters to Sample(id = words.getOrNull(1).orEmpty())
            "pages" -> Method.Pages to Sample(id = words.getOrNull(1).orEmpty(), chapter = words.getOrNull(2).orEmpty())
            "videos" -> Method.Videos to Sample(id = words.getOrNull(1).orEmpty(), chapter = words.getOrNull(2).orEmpty())
            "genres" -> Method.Genres to Sample()
            "sorts" -> Method.Sorts to Sample()
            "genre" -> Method.Search to Sample(feed = words.getOrNull(2).orEmpty(), genres = listOf(words.getOrNull(1).orEmpty().let { Pick(it, it) }))
            "sort" -> Method.Search to Sample(feed = words.getOrNull(2).orEmpty(), sort = words.getOrNull(1).orEmpty())
            else -> return@runBlocking fail("Say browse, search, details, chapters, pages, videos, genres, sorts, genre or sort")
        }
        val hosts = runCatching { Engine.open(index).sources.firstOrNull()?.entry?.hosts }.getOrNull()
        val out = BlockRunner(null, null).run(source, hosts, method, sample)
        source.chain(method).forEachIndexed { i, block ->
            val step = out.steps[i]
            val what = when {
                !block.on -> "off"
                step?.page != null -> "page ${step.page.status}, ${step.page.size / 1024} KB, ${step.page.title.take(60)}"
                step?.count != null -> "${step.count} items, first ${short(step.value)}"
                step != null -> short(step.value)
                out.failedAt == i -> "FAILED: ${out.error}"
                else -> "not reached"
            }
            println("${i + 1}. ${BlockCode.title(block).padEnd(22)} $what")
        }
        if (out.error != null && out.failedAt == null) println("FAILED: ${out.error}")
        out.result?.let { println(pretty.encodeToString(JsonElement.serializer(), it).lines().take(40).joinToString("\n")) }
        out.issues.forEach { println("${it.severity.name.lowercase()} ${it.path} ${it.message}") }
        println("${out.millis} ms")
        if (out.error != null || out.issues.any { it.severity.name == "Fail" }) 1 else 0
    }

    private fun suggest(words: List<String>): Int = runBlocking {
        val url = words.getOrNull(0) ?: return@runBlocking fail("Give a page address")
        val method = Method.entries.firstOrNull { it.name.equals(words.getOrNull(1), true) } ?: return@runBlocking fail("Say search, details, chapters, pages, genres or videos")
        val text = words.drop(2).joinToString(" ")
        val html = fetch(url) ?: return@runBlocking fail("Could not fetch $url")
        val doc = PagePick.parse(html, url)
        val element = PagePick.find(doc, text, list = method != Method.Details).firstOrNull() ?: return@runBlocking fail("No part of the page has the text \"$text\"")
        println("Found <${element.tagName()}> ${PagePick.first(doc, element)}")
        Suggest.forElement(doc, element, method, emptyList()).forEach { s ->
            println("- ${s.title}: ${s.detail}")
            s.sample.take(3).forEach { println("    $it") }
        }
        0
    }

    private suspend fun fetch(url: String): String? {
        val transport = Engine.transport()
        return try {
            SourceHttp("blocks", transport, HostRules(null)).send(HttpRequest(url)).data
        } catch (_: Exception) {
            null
        } finally {
            transport.close()
        }
    }

    private fun short(value: JsonElement?): String = value?.toString()?.take(160) ?: "nothing"

    private fun fail(message: String): Int {
        System.err.println(message)
        return 1
    }
}
