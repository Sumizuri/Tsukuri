package com.notakari.tsukuri.core

import java.net.HttpURLConnection
import java.net.URI

internal actual fun webSend(url: String, headers: Map<String, String>, body: String?): Web.Got {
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
        return Web.Got(status, call.contentType.orEmpty().lowercase(), bytes)
    } finally {
        call.disconnect()
    }
}
