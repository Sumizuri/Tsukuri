package com.notakari.tsukuri.core

import com.notakari.tsukuri.system.Background
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import platform.posix.AF_INET
import platform.posix.SOCK_STREAM
import platform.posix.SOL_SOCKET
import platform.posix.SO_NOSIGPIPE
import platform.posix.SO_RCVTIMEO
import platform.posix.accept
import platform.posix.bind
import platform.posix.getsockname
import platform.posix.listen
import platform.posix.recv
import platform.posix.send
import platform.posix.setsockopt
import platform.posix.sockaddr_in
import platform.posix.socket
import platform.posix.socklen_tVar
import platform.posix.timeval

@OptIn(ExperimentalForeignApi::class)
actual class LocalServer actual constructor(private val answer: (PageAsk) -> PageReply) {
    private val scope = CoroutineScope(SupervisorJob() + Background)
    private val door = socket(AF_INET, SOCK_STREAM, 0)

    actual val port: Int = memScoped {
        check(door >= 0) { "The page server did not start" }
        val place = alloc<sockaddr_in>()
        place.sin_len = sizeOf<sockaddr_in>().convert()
        place.sin_family = AF_INET.convert()
        place.sin_port = 0u
        place.sin_addr.s_addr = swapped(Loopback)
        val size = alloc<socklen_tVar>()
        size.value = sizeOf<sockaddr_in>().convert()
        val ready = bind(door, place.ptr.reinterpret(), size.value) == 0 && listen(door, 50) == 0 && getsockname(door, place.ptr.reinterpret(), size.ptr) == 0
        check(ready) { "The page server did not start" }
        val number = place.sin_port.toInt()
        ((number and 255) shl 8) or (number shr 8)
    }

    init {
        scope.launch {
            while (true) {
                val caller = accept(door, null, null)
                if (caller < 0) break
                launch {
                    try {
                        ready(caller)
                        runCatching { serve(caller) }
                    } finally {
                        platform.posix.close(caller)
                    }
                }
            }
        }
    }

    actual fun close() {
        platform.posix.shutdown(door, platform.posix.SHUT_RDWR)
        platform.posix.close(door)
        scope.cancel()
    }

    // A page that goes away early must not end the app, and one that says nothing is let go.
    private fun ready(caller: Int) = memScoped {
        val on = alloc<kotlinx.cinterop.IntVar>()
        on.value = 1
        setsockopt(caller, SOL_SOCKET, SO_NOSIGPIPE, on.ptr, sizeOf<kotlinx.cinterop.IntVar>().convert())
        val limit = alloc<timeval>()
        limit.tv_sec = 15
        limit.tv_usec = 0
        setsockopt(caller, SOL_SOCKET, SO_RCVTIMEO, limit.ptr, sizeOf<timeval>().convert())
    }

    private fun serve(caller: Int) {
        var got = ByteArray(0)
        var head = -1
        while (head < 0) {
            got += read(caller) ?: return
            head = end(got)
            if (head < 0 && got.size > MostHead) return
        }
        val lines = got.decodeToString(0, head).split("\r\n")
        val first = lines[0].split(' ')
        if (first.size < 2) return
        val length = lines.firstOrNull { it.startsWith("content-length:", ignoreCase = true) }?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
        if (length !in 0..MostBody) return
        var body = got.copyOfRange(head + 4, got.size)
        while (body.size < length) body += read(caller) ?: return
        val reply = runCatching { answer(PageAsk(first[0], first[1].substringBefore('?'), first[1].substringAfter('?', ""), body.copyOf(length))) }
            .getOrElse { PageReply("text/plain", "failed", 500) }
        val start = "HTTP/1.1 ${reply.status} ${if (reply.status < 400) "OK" else "Error"}\r\nContent-Type: ${reply.type}\r\n" +
            "Content-Length: ${reply.bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
        write(caller, start.encodeToByteArray() + reply.bytes)
    }

    private fun end(bytes: ByteArray): Int = (0..bytes.size - 4).firstOrNull { at -> bytes[at] == Return && bytes[at + 1] == Line && bytes[at + 2] == Return && bytes[at + 3] == Line } ?: -1

    private fun read(caller: Int): ByteArray? {
        val piece = ByteArray(16 * 1024)
        val count = piece.usePinned { recv(caller, it.addressOf(0), piece.size.convert(), 0) }.toInt()
        return if (count <= 0) null else piece.copyOf(count)
    }

    private fun write(caller: Int, bytes: ByteArray) = bytes.usePinned { from ->
        var at = 0
        while (at < bytes.size) {
            val count = send(caller, from.addressOf(at), (bytes.size - at).convert(), 0).toInt()
            if (count <= 0) break
            at += count
        }
    }

    private companion object {
        const val MostBody = 4_000_000
        const val MostHead = 64_000
        const val Loopback = 0x7f000001u
        const val Return = '\r'.code.toByte()
        const val Line = '\n'.code.toByte()

        // The network writes numbers the other way round.
        fun swapped(value: UInt): UInt = ((value and 255u) shl 24) or ((value and 0xff00u) shl 8) or ((value shr 8) and 0xff00u) or (value shr 24)
    }
}
