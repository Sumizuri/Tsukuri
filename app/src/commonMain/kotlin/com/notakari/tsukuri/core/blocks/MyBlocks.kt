package com.notakari.tsukuri.core.blocks

import com.notakari.hashiri.files.*
import com.notakari.tsukuri.core.AppPaths
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

// Blocks a person kept under a name, to put into any source.
@Serializable
data class KeptBlocks(val name: String, val blocks: List<Block>)

object MyBlocks {
    private val file: File get() = File(AppPaths.root, "my-blocks.json")
    private var held: List<KeptBlocks>? = null

    fun all(): List<KeptBlocks> = held ?: runCatching { BlockJson.decodeFromString(ListSerializer(KeptBlocks.serializer()), file.readText()) }.getOrDefault(emptyList()).also { held = it }

    fun keep(name: String, blocks: List<Block>) = write(all().filter { it.name != name } + KeptBlocks(name, blocks))

    fun remove(name: String) = write(all().filter { it.name != name })

    private fun write(list: List<KeptBlocks>) {
        held = list
        file.writeText(BlockJson.encodeToString(ListSerializer(KeptBlocks.serializer()), list))
    }
}
