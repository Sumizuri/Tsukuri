package com.notakari.tsukuri.system

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.NSLocaleIdentifier
import platform.Foundation.NSRecursiveLock
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.zlib.ZLIB_VERSION
import platform.zlib.Z_BUF_ERROR
import platform.zlib.Z_NO_FLUSH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2_
import platform.zlib.z_stream

actual val Background: CoroutineDispatcher get() = Dispatchers.IO

actual val DeepWork: CoroutineDispatcher get() = DeepThread

// A stack that runs full ends the app on iPhone, so there is nothing to catch here.
actual fun tooDeep(stop: Throwable): Boolean = false

actual class Lock {
    private val under = NSRecursiveLock()

    actual fun lock() = under.lock()

    actual fun unlock() = under.unlock()
}

actual fun timeText(millis: Long, pattern: String): String =
    NSDateFormatter().apply { dateFormat = pattern }.stringFromDate(NSDate.dateWithTimeIntervalSince1970(millis / 1000.0))

actual fun languageName(code: String): String = NSLocale(localeIdentifier = "en").displayNameForKey(NSLocaleIdentifier, code) ?: code

actual fun hostOf(url: String): String? = addressOf(url)?.authority?.substringAfterLast('@')?.substringBefore(':')?.ifEmpty { null }

actual fun gunzip(bytes: ByteArray, most: Int): ByteArray = inflated(bytes, 0, bytes.size, GzipWindow, most)

private const val GzipWindow = 15 + 16
private const val BareWindow = -15
private const val MostUnzipped = 256 * 1024 * 1024

// The list at the end of a zip names every file with the place where it starts.
actual fun unzip(bytes: ByteArray): Sequence<Unzipped> = sequence {
    val end = (bytes.size - 22 downTo 0).firstOrNull { number(bytes, it, 4) == 0x06054b50 } ?: error("This is not a zip")
    var at = number(bytes, end + 16, 4)
    repeat(number(bytes, end + 10, 2)) {
        check(number(bytes, at, 4) == 0x02014b50) { "The zip is damaged" }
        val packed = number(bytes, at + 10, 2)
        val size = number(bytes, at + 20, 4)
        val named = number(bytes, at + 28, 2)
        val name = bytes.decodeToString(at + 46, at + 46 + named)
        val start = number(bytes, at + 42, 4)
        val from = start + 30 + number(bytes, start + 26, 2) + number(bytes, start + 28, 2)
        val content = when {
            name.endsWith("/") -> ByteArray(0)
            packed == 0 -> bytes.copyOfRange(from, from + size)
            packed == 8 -> inflated(bytes, from, size, BareWindow, MostUnzipped)
            else -> error("$name is packed in a way that is not known here")
        }
        yield(Unzipped(name, content))
        at += 46 + named + number(bytes, at + 30, 2) + number(bytes, at + 32, 2)
    }
}

private fun number(bytes: ByteArray, at: Int, size: Int): Int {
    var out = 0
    for (i in 0 until size) out = out or ((bytes[at + i].toInt() and 255) shl (8 * i))
    return out
}

@OptIn(ExperimentalForeignApi::class)
private fun inflated(bytes: ByteArray, from: Int, length: Int, window: Int, most: Int): ByteArray {
    if (length == 0) return ByteArray(0)
    require(from >= 0 && length > 0 && from + length <= bytes.size) { "The packed file is cut off" }
    val pieces = ArrayList<ByteArray>()
    var total = 0
    memScoped {
        val stream = alloc<z_stream>()
        check(inflateInit2_(stream.ptr, window, ZLIB_VERSION, sizeOf<z_stream>().convert()) == Z_OK) { "zlib did not start" }
        try {
            bytes.usePinned { input ->
                stream.next_in = input.addressOf(from).reinterpret()
                stream.avail_in = length.convert()
                val piece = ByteArray(64 * 1024)
                piece.usePinned { output ->
                    while (true) {
                        stream.next_out = output.addressOf(0).reinterpret()
                        stream.avail_out = piece.size.convert()
                        val state = inflate(stream.ptr, Z_NO_FLUSH)
                        check(state == Z_OK || state == Z_STREAM_END || state == Z_BUF_ERROR) { "The packed file is damaged" }
                        val count = piece.size - stream.avail_out.toInt()
                        if (count > 0) pieces += piece.copyOf(count)
                        total += count
                        check(total <= most) { "This file is too large" }
                        if (state != Z_OK) break
                    }
                }
            }
        } finally {
            inflateEnd(stream.ptr)
        }
    }
    val out = ByteArray(total)
    var at = 0
    for (piece in pieces) {
        piece.copyInto(out, at)
        at += piece.size
    }
    return out
}
