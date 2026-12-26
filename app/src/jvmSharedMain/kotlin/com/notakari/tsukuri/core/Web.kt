package com.notakari.tsukuri.core

import java.net.HttpURLConnection
import java.net.URI

// Small requests outside of sources: notices, and the pictures of a page that is picked from.
object Web {
    class Got(val status: Int, val type: String, val bytes: ByteArray) {
        val ok: Boolean get() = status in 200..299
    }

    fun get(url: String, headers: Map<String, String> = emptyMap()): Got = send(url, headers, null)

    fun post(url: String, body: String, headers: Map<String, String> = emptyMap()): Got = send(url, headers, body)

    private fun send(url: String, headers: Map<String, String>, body: String?): Got {
        val call = URI(url).toURL().openConnection() as HttpURLConnection
        try {
            call.connectTimeout = 10_000
            call.readTimeout = 20_000
            headers.forEach { (name, value) -> call.setRequestProperty(name, value) }
            if (body != null) {
                call.requestMethod = "POST"
                call.doOutput = true
                call.outputStream.use { it.write(body.toByteArray()) }
            }
            val status = call.responseCode
            val bytes = (if (status < 400) call.inputStream else call.errorStream)?.use { it.readBytes() } ?: ByteArray(0)
            return Got(status, call.contentType.orEmpty().lowercase(), bytes)
        } finally {
            call.disconnect()
        }
    }
}
