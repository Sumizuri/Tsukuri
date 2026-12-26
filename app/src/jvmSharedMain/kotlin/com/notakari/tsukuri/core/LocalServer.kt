package com.notakari.tsukuri.core

import java.io.BufferedInputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

// A tiny web server that only this device can reach, for the page parts are picked on.
class LocalServer(private val answer: (Asked) -> Reply) {
    class Asked(val method: String, val path: String, val query: String, val body: ByteArray)

    class Reply(val type: String, val bytes: ByteArray, val status: Int = 200) {
        constructor(type: String, text: String, status: Int = 200) : this(type, text.toByteArray(), status)
    }

    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val workers = Executors.newFixedThreadPool(8) { work -> Thread(work, "tsukuri-page").apply { isDaemon = true } }
    val port: Int get() = socket.localPort

    init {
        Thread({ accept() }, "tsukuri-pages").apply { isDaemon = true }.start()
    }

    fun close() {
        runCatching { socket.close() }
        workers.shutdownNow()
    }

    private fun accept() {
        while (!socket.isClosed) {
            val caller = runCatching { socket.accept() }.getOrNull() ?: break
            runCatching { workers.execute { caller.use { runCatching { serve(it) } } } }.onFailure { caller.close() }
        }
    }

    private fun serve(caller: Socket) {
        caller.soTimeout = 15_000
        val input = BufferedInputStream(caller.getInputStream())
        val first = line(input)?.split(' ') ?: return
        if (first.size < 2) return
        var length = 0
        while (true) {
            val header = line(input) ?: return
            if (header.isEmpty()) break
            if (header.startsWith("content-length:", ignoreCase = true)) length = header.substringAfter(':').trim().toIntOrNull() ?: 0
        }
        if (length !in 0..MostBody) return
        val body = ByteArray(length)
        var at = 0
        while (at < length) {
            val read = input.read(body, at, length - at)
            if (read < 0) return
            at += read
        }
        val reply = runCatching { answer(Asked(first[0], first[1].substringBefore('?'), first[1].substringAfter('?', ""), body)) }
            .getOrElse { Reply("text/plain", "failed", 500) }
        val head = "HTTP/1.1 ${reply.status} ${if (reply.status < 400) "OK" else "Error"}\r\nContent-Type: ${reply.type}\r\n" +
            "Content-Length: ${reply.bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
        caller.getOutputStream().apply {
            write(head.toByteArray())
            write(reply.bytes)
            flush()
        }
    }

    private fun line(input: InputStream): String? {
        val out = StringBuilder()
        while (out.length < 16_000) {
            val c = input.read()
            if (c < 0) return null
            if (c == '\n'.code) return out.toString().trimEnd('\r')
            out.append(c.toChar())
        }
        return null
    }

    private companion object {
        const val MostBody = 4_000_000
    }
}
