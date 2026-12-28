package com.notakari.tsukuri.core.blocks

import com.fleeksoft.ksoup.Ksoup
import com.notakari.hashiri.files.*
import com.notakari.hashiri.net.HostRules
import com.notakari.hashiri.net.HttpRequest
import com.notakari.hashiri.net.SourceHttp
import com.notakari.hashiri.repo.RepoFolder
import com.notakari.tsukuri.core.Engine
import com.notakari.tsukuri.core.Kind
import com.notakari.tsukuri.core.RepoTools
import com.notakari.tsukuri.core.Shelves
import com.notakari.tsukuri.core.auto.Listing
import com.notakari.tsukuri.core.repoFolder

// Makes a whole new block source from nothing but a site address: the folder, the entry and the blocks of the template that fits.
object NewFromSite {
    class Made(val index: File, val id: String, val template: String)

    // The site's start, whatever page of it was pasted.
    fun base(text: String): String {
        val t = text.trim().let { if ("://" in it) it else "https://$it" }
        val scheme = t.substringBefore("://")
        val host = t.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
        return "$scheme://$host"
    }

    fun host(base: String): String = base.substringAfter("://").removePrefix("www.")

    // The host without its port and ending. Numbers of a home server stay whole.
    private fun plain(base: String): String = host(base).substringBefore(':').let { h -> if (h.all { it.isDigit() || it == '.' }) h else h.substringBeforeLast('.') }

    fun idFor(base: String, taken: (String) -> Boolean): String {
        val stem = plain(base).replace('.', '-').lowercase().replace(Regex("[^a-z0-9_-]"), "").ifBlank { "site" }
        return generateSequence(1) { it + 1 }.map { if (it == 1) stem else "$stem$it" }.first { !taken(it) }
    }

    fun nameFor(base: String): String = plain(base).split('.', '-').joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }

    suspend fun detect(base: String): String = home(base)?.let(Templates::detect) ?: "plain"

    private suspend fun home(base: String): String? {
        val transport = Engine.transport()
        return try {
            SourceHttp("blocks", transport, HostRules(null)).send(HttpRequest(base)).data
        } catch (_: Exception) {
            null
        } finally {
            transport.close()
        }
    }

    // The blocks of the template that fits, with the site's own search address when the plain template is used.
    suspend fun blocks(base: String, template: String? = null): Pair<BlockSource, String> {
        val html = home(base)
        val picked = template ?: html?.let(Templates::detect) ?: "plain"
        var made = Templates.all.first { it.id == picked }.make(base)
        if (picked == "plain" && html != null) {
            SearchFinder.find(Ksoup.parse(html, base), base)?.let { url -> made = withSearch(made, url) }
        }
        return made to picked
    }

    fun withSearch(source: BlockSource, url: String): BlockSource {
        val chain = source.chain(Method.Search)
        val i = chain.indexOfFirst { it is Fetch }
        if (i < 0) return source
        return source.withChain(Method.Search, chain.toMutableList().also { it[i] = (chain[i] as Fetch).copy(url = url) })
    }

    // The full addresses the blocks load, for sites that keep their data on another name.
    private fun reads(source: BlockSource): List<String> =
        (Method.entries.flatMap { BlockCode.deep(source.chain(it)) }.filterIsInstance<Fetch>().flatMap { it.addresses() } + source.feeds.map { it.path }).filter { it.startsWith("http") }

    // In the open repository when there is one, with an entry in versioning.json, or else in a folder of its own.
    suspend fun make(site: String, name: String, category: String, medium: String, repo: RepoFolder?, template: String? = null, ready: BlockSource? = null, listing: Listing? = null): Made {
        val base = ready?.base ?: base(site)
        require(host(base).contains('.') || host(base).substringBefore(':') == "localhost") { "That does not look like a site address" }
        val (blocks, picked) = if (ready != null) ready to "auto" else blocks(base, template)
        val id = idFor(base) { taken -> repo?.source(taken) != null || (repo == null && File(Shelves.folder(Kind.Source), taken).exists()) }
        val index = if (repo != null) {
            RepoTools.create(repo, id, name.ifBlank { nameFor(base) }, base, category, listing?.medium ?: medium, listing?.language ?: "en", reads(blocks), listing ?: Listing(capabilities = Listing.abilities(blocks)))
        } else {
            File(Shelves.folder(Kind.Source), "$id/index.js")
        }
        index.delete()
        BlockFiles.save(index, blocks)
        if (repo != null) RepoTools.fixHashes(RepoFolder(repo.root), RepoFolder(repo.root).sources.filter { it.entry.id == id })
        return Made(index, id, picked)
    }
}
