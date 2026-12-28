package com.notakari.tsukuri.core

import com.notakari.hashiri.files.*
import com.notakari.hashiri.jar.JarInfo
import com.notakari.hashiri.jar.JarSignature
import com.notakari.hashiri.net.Transport
import com.notakari.tsukuri.system.*
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// How an extension of a list stands next to what is already here.
enum class Standing(val title: String) {
    New("New"),
    Update("Updates"),
    Here("Installed"),
}

// Gets extensions of a list, one or all of them, and knows which ones are already in the Tsukuri folder.
object Installs {
    private const val AtOnce = 4
    private const val Tries = 3

    // So many failures one after another mean the list is down or wants a rest, so asking on helps nobody.
    private const val GiveUp = 10

    class Own(val file: File, val version: String)

    // What is here of a list, by package. The newest counts when there are more, and any folder will do.
    fun own(items: List<ListedExtension>): Map<String, Own> {
        val names = items.associate { safeName(it.packageName) to it.packageName }
        val found = HashMap<String, Own>()
        Shelves.look().items.filter { it.kind == Kind.Extension }.forEach { kept ->
            val stem = kept.file.nameWithoutExtension
            val cut = stem.indices.reversed().firstOrNull { stem[it] == '-' && stem.substring(0, it) in names }
            val name = names[if (cut == null) stem else stem.substring(0, cut)] ?: return@forEach
            val version = if (cut == null) ListedExtension.OneFile else stem.substring(cut + 1)
            val other = found[name]
            if (other == null || compare(version, other.version) > 0) found[name] = Own(kept.file, version)
        }
        return found
    }

    fun standing(item: ListedExtension, own: Own?): Standing = when {
        own == null -> Standing.New
        own.version == safeName(item.version) || compare(own.version, item.version) >= 0 -> Standing.Here
        else -> Standing.Update
    }

    // Downloads one, or gives the file that is already here. A newer version takes the place of the older file, in whatever folder that is.
    suspend fun get(transport: Transport, item: ListedExtension, signer: String?, own: Own?): File {
        if (own != null && own.file.isFile && standing(item, own) == Standing.Here) return own.file
        val folder = own?.file?.parentFile ?: Shelves.folder(Kind.Extension)
        // Another download may make the folder at the same moment, so it is looked at once more.
        check(folder.isDirectory || folder.mkdirs() || folder.isDirectory) { "The folder ${folder.name} could not be made" }
        val bytes = download(transport, checked(item.jarUrl)) ?: error("${item.name} could not be downloaded")
        verify(item, bytes, signer)
        val file = File(folder, item.fileName)
        // A download that stops half way never takes the place of a whole file.
        val fresh = folder.unfinished()
        try {
            fresh.writeBytes(bytes)
            fresh.moveOver(file)
        } finally {
            fresh.delete()
        }
        if (own != null && own.file.absoluteFile != file.absoluteFile) {
            Shelves.follow(own.file.absoluteFile, file.absoluteFile)
            own.file.delete()
        }
        return file
    }

    // Gets many, a few at once. One that fails does not stop the others, but a long row of failures does.
    suspend fun getAll(transport: Transport, items: List<ListedExtension>, signer: String?, own: Map<String, Own>, each: suspend (ListedExtension, Result<File>) -> Unit) {
        val lock = Mutex()
        var next = 0
        var failed = 0
        coroutineScope {
            repeat(AtOnce) {
                launch {
                    while (true) {
                        val item = lock.withLock { if (failed >= GiveUp) null else items.getOrNull(next++) } ?: break
                        val result = runCatching { get(transport, item, signer, own[item.packageName]) }
                        (result.exceptionOrNull() as? CancellationException)?.let { throw it }
                        lock.withLock {
                            failed = if (result.isSuccess) 0 else failed + 1
                            each(item, result)
                        }
                    }
                }
            }
        }
        check(failed < GiveUp) { "$GiveUp failed one after another, so the rest was not asked for. The site may want a rest. Try again later." }
    }

    private suspend fun download(transport: Transport, url: String): ByteArray? {
        repeat(Tries) { turn ->
            if (turn > 0) delay(1500L * turn)
            RepoFetch.bytes(transport, url)?.let { return it }
        }
        return null
    }

    // The file has to be an extension, and signed by the key the list names. Whether that key is trusted is asked when it is opened.
    private fun verify(item: ListedExtension, bytes: ByteArray, signer: String?) {
        JarInfo.read(bytes)
        if (signer == null || !PrefsStore.now.checkSigners) return
        check(signer in JarSignature.signers(bytes)) { "${item.name} is signed by another key than the list names, so it was not kept" }
    }

    // Without https anybody on the way could change a file. This computer itself is fine.
    internal fun checked(url: String): String {
        val host = hostOf(url) ?: error("\"$url\" is not an address")
        check(url.startsWith("https://") || (url.startsWith("http://") && host in setOf("localhost", "127.0.0.1"))) { "The address has to start with https" }
        return url
    }

    // Compares the numbers in two versions one after another.
    private fun compare(one: String, other: String): Int {
        val a = numbers(one)
        val b = numbers(other)
        for (at in 0 until maxOf(a.size, b.size)) {
            val order = (a.getOrNull(at) ?: 0L).compareTo(b.getOrNull(at) ?: 0L)
            if (order != 0) return order
        }
        return 0
    }

    private fun numbers(version: String): List<Long> = version.split(Regex("[^0-9]+")).mapNotNull { it.toLongOrNull() }
}
