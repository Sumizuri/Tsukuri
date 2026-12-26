package com.notakari.tsukuri.core.auto

import com.notakari.tsukuri.core.blocks.Block
import com.notakari.tsukuri.core.blocks.BlockSource
import com.notakari.tsukuri.core.blocks.Method

// One thing that was checked about a method. A failed must means the method does not work.
class Proof(val ok: Boolean, val text: String, val must: Boolean = false)

// Another way to read the same thing, for when the first choice was wrong.
class Option(val title: String, val sample: List<String>, val chain: List<Block>)

// How one method came out: what was checked, how sure it is from 0 to 100, and the other ways that were found.
class Part(val method: Method, val proofs: List<Proof>, val options: List<Option> = emptyList()) {
    val works: Boolean = proofs.isNotEmpty() && proofs.none { it.must && !it.ok }

    val sure: Int = when {
        !works -> 0
        else -> proofs.filter { it.ok }.sumOf(::weight) * 100 / proofs.sumOf(::weight)
    }

    private fun weight(proof: Proof): Int = if (proof.must) 3 else 1

    fun with(options: List<Option>) = Part(method, proofs, options)
}

// What came out of walking a site: a whole source and how each part of it did.
class SiteReport(val source: BlockSource, val parts: List<Part>, val novel: Boolean, val how: String, val pages: Int, val millis: Long, val problem: String? = null, val known: Remembered? = null, val check: String? = null, val listing: Listing? = null) {
    // The genres and orders come on top, so a source works without them.
    val works: Boolean get() = source.needed().all { m -> part(m)?.works == true }

    val video: Boolean get() = Method.Videos in source.needed()

    // The same report with one part read in another of the ways that were found.
    fun with(method: Method, option: Option) = SiteReport(
        source.withChain(method, option.chain), parts.map { if (it.method == method) Part(method, listOf(Proof(true, "Picked by you: ${option.title}")), it.options) else it }, novel, how, pages, millis, listing = listing,
    )

    fun part(method: Method): Part? = parts.firstOrNull { it.method == method }
}

// One line of the walk while it runs.
class WalkNote(val text: String, val state: State) {
    enum class State { Looking, Found, Missing }
}
