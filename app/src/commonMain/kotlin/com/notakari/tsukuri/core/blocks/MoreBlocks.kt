package com.notakari.tsukuri.core.blocks

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// The text of a novel chapter: every paragraph inside a part of the page, without the parts named in drop.
@Serializable
@SerialName("text")
data class Prose(
    override val id: String = newId(),
    override val on: Boolean = true,
    val css: String = "",
    val or: List<String> = emptyList(),
    val drop: String = "",
) : Block

// Digs data out of the scripts of a page: the JSON that starts after a mark, or every address that has a piece of text.
@Serializable
@SerialName("dig")
data class Dig(
    override val id: String = newId(),
    override val on: Boolean = true,
    val kind: String = "json",
    val mark: String = "",
    val path: String = "",
) : Block

// Opens the address of every item and adds what it reads there to that item.
@Serializable
@SerialName("visit")
data class Visit(
    override val id: String = newId(),
    override val on: Boolean = true,
    val url: String = "{value.id}",
    val read: String = "html",
    val limit: Int = 20,
    val fields: List<FieldRead> = emptyList(),
) : Block

// Puts a list in another order, or turns it around.
@Serializable
@SerialName("arrange")
data class Arrange(override val id: String = newId(), override val on: Boolean = true, val how: String = "reverse", val field: String = "") : Block

// Remembers the value under a name, for {saved.name} in addresses and for the Combine block. It can go back to the page after.
@Serializable
@SerialName("save")
data class Save(override val id: String = newId(), override val on: Boolean = true, val name: String = "kept", val back: Boolean = false) : Block

// Puts a remembered value and the value so far together: one list after the other, or the fields of both.
@Serializable
@SerialName("combine")
data class Combine(override val id: String = newId(), override val on: Boolean = true, val name: String = "kept", val how: String = "add", val key: String = "") : Block

// Runs one chain of blocks when a test is true, and another one when it is not.
@Serializable
@SerialName("choose")
data class Choose(
    override val id: String = newId(),
    override val on: Boolean = true,
    val test: String = "empty",
    val value: String = "",
    val then: List<Block> = emptyList(),
    val other: List<Block> = emptyList(),
) : Block

// Tells the app how to put cut up pages back together: how many tiles, and which tile goes where.
@Serializable
@SerialName("unscramble")
data class Unscramble(
    override val id: String = newId(),
    override val on: Boolean = true,
    val cols: Int = 5,
    val rows: Int = 5,
    val order: String = "",
) : Block

// One choice a person can make, such as a genre or an order of the list.
@Serializable
data class Pick(val id: String, val label: String)

// Choices written by hand, for genres and orders the site does not list on a page.
@Serializable
@SerialName("given")
data class Given(override val id: String = newId(), override val on: Boolean = true, val picks: List<Pick> = emptyList()) : Block

// Finds the videos of an episode: in the page and its scripts, in the players it frames, and in the servers css points at.
@Serializable
@SerialName("streams")
data class Streams(
    override val id: String = newId(),
    override val on: Boolean = true,
    val css: String = "",
    // How many players inside players are opened.
    val depth: Int = 2,
    // Hands over the address of a player when no video was found in it, for the few apps that can open one.
    val embeds: Boolean = true,
    // Opens the players in the hidden browser and presses play when nothing was found in their code.
    val press: Boolean = false,
) : Block

// The names and choices the screens show for the blocks above.
object BlockWords {
    val arrange: List<Pair<String, String>> = listOf(
        "reverse" to "turn around",
        "high" to "highest first",
        "low" to "lowest first",
        "az" to "A to Z",
        "count" to "Number them, newest first",
    )

    val tests: List<Pair<String, String>> = listOf(
        "empty" to "nothing was found so far",
        "has" to "the page has this part",
        "query" to "there is a search text",
        "genre" to "a genre was picked, with no search text",
        "sort" to "an order was picked, with no search text",
        "contains" to "the value has this text",
    )

    val combine: List<Pair<String, String>> = listOf(
        "add" to "one list after the other",
        "fields" to "the fields of both",
    )

    val dig: List<Pair<String, String>> = listOf(
        "json" to "JSON after a mark",
        "addresses" to "Addresses with a text",
    )
}

// A copy of a block with new ids, so it can stand beside the first one.
fun Block.fresh(): Block = when (this) {
    is Choose -> copy(id = newId(), then = then.map { it.fresh() }, other = other.map { it.fresh() })
    else -> named(newId())
}

private fun Block.named(id: String): Block = when (this) {
    is Fetch -> copy(id = id)
    is MakeList -> copy(id = id)
    is MakeObject -> copy(id = id)
    is MakeValues -> copy(id = id)
    is Keep -> copy(id = id)
    is Script -> copy(id = id)
    is Prose -> copy(id = id)
    is Dig -> copy(id = id)
    is Visit -> copy(id = id)
    is Arrange -> copy(id = id)
    is Save -> copy(id = id)
    is Combine -> copy(id = id)
    is Choose -> copy(id = id, then = then.map { it.named(id) }, other = other.map { it.named(id) })
    is Unscramble -> copy(id = id)
    is Given -> copy(id = id)
    is Streams -> copy(id = id)
}

// True when two chains do the same, whatever the ids of their blocks are.
fun sameBlocks(a: List<Block>, b: List<Block>): Boolean = a.map { it.named("") } == b.map { it.named("") }
