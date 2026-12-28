package com.notakari.tsukuri.core

import com.notakari.hashiri.net.HttpRequest
import com.notakari.hashiri.net.KtorTransport
import com.notakari.hashiri.net.RawResponse
import com.notakari.hashiri.net.Transport

// The network of Tsukuri. A server at home may need the person's leave first, which new Android versions ask for.
class AppTransport : Transport, AutoCloseable {
    private val under = KtorTransport()

    override suspend fun send(request: HttpRequest): RawResponse {
        if (isHome(request.url)) Platform.allowHome()
        return under.send(request)
    }

    override fun close() = under.close()

    companion object {
        private val Private = Regex("10\\..+|192\\.168\\..+|172\\.(1[6-9]|2\\d|3[01])\\..+|169\\.254\\..+")

        // An address inside the home, never this device itself.
        fun isHome(url: String): Boolean {
            val host = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':').lowercase()
            if (host.isEmpty() || host == "localhost") return false
            return host.matches(Private) || host.endsWith(".local") || host.endsWith(".lan") || '.' !in host
        }
    }
}
