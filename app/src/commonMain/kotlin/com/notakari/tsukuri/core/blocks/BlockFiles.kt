package com.notakari.tsukuri.core.blocks

import com.notakari.hashiri.files.*
import com.notakari.hashiri.nowMillis
import com.notakari.tsukuri.core.SourceFiles
import com.notakari.tsukuri.core.Workspaces

// blocks.json beside index.js: reading it, and writing both files together.
object BlockFiles {
    fun sidecar(index: File): File = File(index.parentFile, "blocks.json")

    fun read(index: File): BlockSource? {
        val file = sidecar(index).takeIf { it.isFile } ?: return null
        return runCatching { BlockJson.decodeFromString(BlockSource.serializer(), file.readText()) }.getOrNull()
    }

    // Takes blocks.json away, keeping a copy in Tsukuri's backups. index.js stays as it is.
    fun remove(index: File) {
        val file = sidecar(index).takeIf { it.isFile } ?: return
        file.copyTo(File(SourceFiles.backups, "${index.parentFile?.name}-${nowMillis()}-blocks.json"))
        file.delete()
    }

    // True when index.js was changed by hand after the blocks last wrote it.
    fun handEdited(index: File, source: BlockSource): Boolean =
        index.isFile && source.codeHash.isNotEmpty() && Workspaces.hash(index.readBytes()) != source.codeHash

    // Writes index.js from the blocks. A file the blocks did not write is copied to Tsukuri's backups first.
    fun save(index: File, source: BlockSource): BlockSource {
        val code = BlockCode.write(source)
        index.parentFile?.mkdirs()
        if (index.isFile && (!index.readText().startsWith(BlockCode.Header) || handEdited(index, source))) {
            index.copyTo(File(SourceFiles.backups, "${index.parentFile?.name}-${nowMillis()}-index.js"))
        }
        index.writeText(code)
        val saved = source.copy(codeHash = Workspaces.hash(code.encodeToByteArray()))
        sidecar(index).writeText(BlockJson.encodeToString(BlockSource.serializer(), saved) + "\n")
        return saved
    }
}
