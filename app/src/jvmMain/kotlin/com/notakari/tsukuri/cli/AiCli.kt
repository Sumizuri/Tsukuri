package com.notakari.tsukuri.cli

import com.notakari.tsukuri.cli.mcp.Guide
import com.notakari.tsukuri.cli.mcp.Mcp
import com.notakari.tsukuri.core.AiClient
import com.notakari.tsukuri.core.AiSetup
import java.io.File

// tsukuri ai and tsukuri guide: add Tsukuri to AI apps and read what they read.
object AiCli {
    val help = """
        |  tsukuri ai list                            AI apps found here and whether Tsukuri is added
        |  tsukuri ai add <app> [--file <config>]     add Tsukuri to an AI app's MCP list, keeping a .bak
        |  tsukuri ai remove <app> [--file <config>]  take it out again
        |  tsukuri ai test                            start the MCP server and count its tools
        |  tsukuri ai tools                           every MCP tool and whether it is on
        |  tsukuri guide [topic]                      the guide AI tools read: workflow, format, api, example, checks, blocks
    """.trimMargin()

    fun guide(args: List<String>): Int {
        val topic = args.firstOrNull()
        if (topic == null) {
            Guide.topics.forEach { (name, about) -> println("${name.padEnd(8)} $about") }
            return 0
        }
        println(Guide.topic(topic))
        return 0
    }

    fun run(args: List<String>): Int {
        val file = args.indexOf("--file").takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }?.let(::File)
        val words = args.filterIndexed { i, a -> !a.startsWith("--") && args.getOrNull(i - 1) != "--file" }
        return when (words.firstOrNull()) {
            "list", null -> {
                AiClient.entries.forEach { c ->
                    val state = when {
                        runCatching { c.added() }.getOrDefault(false) -> if (runCatching { c.current() }.getOrDefault(false)) "added" else "old path"
                        c.installed() -> "found"
                        else -> "not found"
                    }
                    println("${c.id.padEnd(14)} ${state.padEnd(10)} ${c.file?.path ?: "claude mcp add"}")
                }
                0
            }
            "add" -> change(words, file) { c, f -> c.add(f ?: c.file) }
            "remove" -> change(words, file) { c, f -> c.remove(f ?: c.file) }
            "test" -> {
                println(AiSetup.test())
                0
            }
            "tools" -> {
                Mcp.tools.forEach { t -> println("${t.name.padEnd(20)} ${(if (t.need.allowed) "on" else "off").padEnd(4)} ${t.title}") }
                0
            }
            else -> throw IllegalArgumentException("Unknown ai command ${words.first()}. Run tsukuri help.")
        }
    }

    private fun change(words: List<String>, file: File?, work: (AiClient, File?) -> String): Int {
        val client = AiClient.of(words.getOrNull(1) ?: throw IllegalArgumentException("Name an app: ${AiClient.entries.joinToString { it.id }}"))
        return try {
            println(work(client, file))
            0
        } catch (error: IllegalStateException) {
            System.err.println(error.message)
            1
        }
    }
}
