package com.notakari.tsukuri.system

import kotlin.math.roundToLong
import kotlinx.coroutines.CoroutineDispatcher

// Where slow work runs, such as reading files.
expect val Background: CoroutineDispatcher

// Where work runs that calls itself very deep, such as reading a big page.
expect val DeepWork: CoroutineDispatcher

// True when a page went deeper than the system allows.
expect fun tooDeep(stop: Throwable): Boolean

// Lets one thread in at a time, and the same one again when it already is inside.
expect class Lock() {
    fun lock()
    fun unlock()
}

inline fun <T> Lock.hold(work: () -> T): T {
    lock()
    try {
        return work()
    } finally {
        unlock()
    }
}

// A time in the zone of this device, in a pattern such as yyyy-MM-dd HH:mm. Names of days follow its language.
expect fun timeText(millis: Long, pattern: String): String

// The English name of a language by its short code.
expect fun languageName(code: String): String

// The first part of a page address between the slashes, or null when it has none.
expect fun hostOf(url: String): String?

expect fun unzip(bytes: ByteArray): Sequence<Unzipped>

class Unzipped(val name: String, val bytes: ByteArray) {
    val isDirectory: Boolean get() = name.endsWith("/")
}

// The bytes a gzip file holds, refused when they are more than allowed.
expect fun gunzip(bytes: ByteArray, most: Int): ByteArray

fun oneDecimal(value: Double): String = (value * 10).roundToLong().let { "${it / 10}.${it % 10}" }
