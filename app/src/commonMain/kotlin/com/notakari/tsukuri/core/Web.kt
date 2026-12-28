package com.notakari.tsukuri.core

// Small requests outside of sources: notices, and the pictures of a page that is picked from.
object Web {
    class Got(val status: Int, val type: String, val bytes: ByteArray) {
        val ok: Boolean get() = status in 200..299
    }

    fun get(url: String, headers: Map<String, String> = emptyMap()): Got = webSend(url, headers, null)

    fun post(url: String, body: String, headers: Map<String, String> = emptyMap()): Got = webSend(url, headers, body)
}

// Waits until the answer is there, so it is only called where waiting is fine.
internal expect fun webSend(url: String, headers: Map<String, String>, body: String?): Web.Got
