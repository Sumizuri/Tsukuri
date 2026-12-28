package com.notakari.tsukuri.system

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.URI
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.locks.ReentrantLock
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

actual val Background: CoroutineDispatcher get() = Dispatchers.IO

actual val DeepWork: CoroutineDispatcher get() = Dispatchers.IO

actual fun tooDeep(stop: Throwable): Boolean = stop is StackOverflowError

actual typealias Lock = ReentrantLock

actual fun timeText(millis: Long, pattern: String): String = DateTimeFormatter.ofPattern(pattern).format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

actual fun languageName(code: String): String = Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH)

actual fun hostOf(url: String): String? = runCatching { URI(url).host }.getOrNull()

actual fun unzip(bytes: ByteArray): Sequence<Unzipped> = sequence {
    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            yield(Unzipped(entry.name, if (entry.isDirectory) ByteArray(0) else zip.readBytes()))
        }
    }
}

actual fun gunzip(bytes: ByteArray, most: Int): ByteArray {
    val out = ByteArrayOutputStream()
    GZIPInputStream(ByteArrayInputStream(bytes)).use { from ->
        val piece = ByteArray(64 * 1024)
        while (true) {
            val size = from.read(piece)
            if (size < 0) break
            out.write(piece, 0, size)
            check(out.size() <= most) { "This file is too large" }
        }
    }
    return out.toByteArray()
}
