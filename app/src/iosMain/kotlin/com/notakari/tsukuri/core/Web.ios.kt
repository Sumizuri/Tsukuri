package com.notakari.tsukuri.core

import com.notakari.hashiri.net.HttpRequest
import com.notakari.hashiri.net.resolveUrl
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

private const val MostHops = 5

internal actual fun webSend(url: String, headers: Map<String, String>, body: String?): Web.Got = runBlocking {
    withTimeout(30.seconds) {
        AppTransport().use { network ->
            var address = url
            var answer = network.send(HttpRequest(address, if (body == null) "GET" else "POST", headers, body))
            var hops = 0
            while (body == null && answer.status in 300..399 && hops++ < MostHops) {
                address = resolveUrl(address, answer.headers["location"] ?: break)
                answer = network.send(HttpRequest(address, headers = headers))
            }
            Web.Got(answer.status, answer.headers["content-type"].orEmpty().lowercase(), answer.body)
        }
    }
}
