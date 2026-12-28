package com.notakari.tsukuri.core

class PageAsk(val method: String, val path: String, val query: String, val body: ByteArray)

class PageReply(val type: String, val bytes: ByteArray, val status: Int = 200) {
    constructor(type: String, text: String, status: Int = 200) : this(type, text.encodeToByteArray(), status)
}

// A tiny web server that only this device can reach, for the page parts are picked on.
expect class LocalServer(answer: (PageAsk) -> PageReply) {
    val port: Int

    fun close()
}
