package com.notakari.tsukuri.cli

import com.notakari.tsukuri.core.Engine
import com.notakari.tsukuri.core.ExtensionList
import com.notakari.tsukuri.core.Installs
import com.notakari.tsukuri.core.Standing
import kotlinx.coroutines.runBlocking

// Lists what an extension list offers, or gets all of it that matches.
object ExtensionCli {
    val help = """
        |  tsukuri extensions <link to a list> [--find <words>] [--lang en] [--no-adult] [--install]
        |                                          show what a list of extensions offers, or install all that match""".trimMargin()

    fun run(url: String, find: String?, language: String?, adult: Boolean, install: Boolean): Int = runBlocking {
        Engine.transport().use { net ->
            val list = ExtensionList.read(net, url)
            val items = list.matching(find.orEmpty(), language, adult)
            val own = Installs.own(list.items)
            val open = items.filter { Installs.standing(it, own[it.packageName]) != Standing.Here }
            if (!install) {
                items.forEach { println("${Installs.standing(it, own[it.packageName]).title.padEnd(10)} ${it.version.padEnd(9)} ${it.languages.take(4).joinToString(",").padEnd(14)} ${it.name}") }
                println("${items.size} of ${list.items.size} in ${list.name}, ${open.size} to install or update")
                return@runBlocking 0
            }
            var at = 0
            var failed = 0
            try {
                Installs.getAll(net, open, list.signer, own) { item, result ->
                    at++
                    result.onFailure { failed++ }
                    println("$at of ${open.size}  ${item.name}" + result.fold({ "" }, { "  FAILED: ${it.message}" }))
                }
            } catch (error: IllegalStateException) {
                println(error.message)
            }
            println("${at - failed} installed, $failed failed, ${items.size - open.size} were here already")
            if (failed > 0) 1 else 0
        }
    }
}
