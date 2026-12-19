package com.notakari.tsukuri.setup

import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter

// The log of the setup, in the temporary folder, so a failed install can be looked into.
internal object SetupLog {
    val file = File(System.getProperty("java.io.tmpdir"), "tsukuri-setup.log")
    private val clock = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")

    private fun write(level: String, tag: String, text: String, error: Throwable? = null) {
        val line = "${LocalTime.now().format(clock)} $level $tag: $text" + (error?.let { "\n" + it.stackTraceToString() } ?: "")
        try {
            synchronized(this) { file.appendText(line + "\n") }
        } catch (_: Exception) {
        }
    }

    fun info(tag: String, text: String) = write("info", tag, text)

    fun warn(tag: String, text: String) = write("warn", tag, text)

    fun error(tag: String, text: String, error: Throwable? = null) = write("error", tag, text, error)
}
