package com.notakari.tsukuri.core

import com.notakari.hashiri.files.*
import com.notakari.hashiri.jar.JarBody
import com.notakari.hashiri.jar.JarInfo
import com.notakari.hashiri.jar.JarOptions
import com.notakari.hashiri.jar.JarSignature
import com.notakari.hashiri.jar.Shelf
import com.notakari.hashiri.repo.LocalSource
import com.notakari.hashiri.runtime.SourceLoadException
import com.notakari.hashiri.source.SourceBody

// An extension that is signed and unchanged, but by a key nobody trusted here yet.
class StrangerException(val file: File, val info: JarInfo, val signers: Set<String>) :
    IllegalArgumentException("${info.name} is signed by a key you have not trusted yet: ${signers.joinToString()}. Open it in the Tsukuri window to decide.")

// Extensions made of Java code. They come as a JAR, and only run when a trusted key signed all of it, unless that check is off.
object Extensions {
    fun isJar(file: File): Boolean = file.extension.equals("jar", ignoreCase = true)

    fun signers(): Set<String> = PrefsStore.now.trustedSigners.keys

    fun trust(signers: Set<String>, name: String) = PrefsStore.update { p -> p.copy(trustedSigners = p.trustedSigners + signers.associateWith { name }) }

    fun forget(signer: String) = PrefsStore.update { p -> p.copy(trustedSigners = p.trustedSigners - signer) }

    // What a source runs from, whether it is a file of the format or an extension. Null when its file is missing.
    fun body(source: LocalSource): SourceBody? = if (source.isJar) source.file?.takeIf { it.isFile }?.let { body(it.readBytes()) } else source.body()

    private fun body(jar: ByteArray) = JarBody(jar, signers(), JarOptions(Platform.pictures, Kept, PrefsStore.now.checkSigners))

    // Lists the sources inside. Who signed it is known before any of its code runs.
    suspend fun open(file: File): Opened = try {
        require(file.isFile) { "${file.path} is not there any more" }
        val jar = file.readBytes()
        val info = JarInfo.read(jar)
        if (PrefsStore.now.checkSigners) {
            val found = JarSignature.signers(jar)
            if (found.none { it in signers() }) throw StrangerException(file, info, found)
        }
        val entries = Engine.transport().use { info.sources(body(jar), Engine.options(it)) }
        Opened(file, info.name, entries.map { LocalSource(it, file) }, null)
    } catch (error: SourceLoadException) {
        throw IllegalArgumentException("${file.name} was not started: ${error.message}", error)
    }

    // Keeps translated code for the next start. It runs as code, so it lives with Tsukuri's own data.
    object Kept : Shelf {
        private val folder: File get() = File(AppPaths.root, "extensions").apply { mkdirs() }

        override suspend fun read(name: String): ByteArray? = file(name).takeIf { it.isFile }?.readBytes()

        // Two runs may save at once, so each writes its own file first and then puts it in place.
        override suspend fun write(name: String, bytes: ByteArray) {
            val fresh = folder.unfinished()
            try {
                fresh.writeBytes(bytes)
                fresh.moveOver(file(name))
            } finally {
                fresh.delete()
            }
        }

        private fun file(name: String) = File(folder, "${safeName(name)}.bin")
    }
}

// A name from outside is never trusted as a path.
internal fun safeName(name: String): String = name.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('.').ifEmpty { "extension" }
