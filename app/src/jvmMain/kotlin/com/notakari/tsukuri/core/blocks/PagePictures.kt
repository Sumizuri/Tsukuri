package com.notakari.tsukuri.core.blocks

import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

// Fetches the pictures of a picked page for the page view: with the site as referer, and WebP or AVIF turned into PNG, which the view cannot show.
object PagePictures {
    class Picture(val type: String, val bytes: ByteArray)

    private val client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(10)).build()
    private const val Agent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0 Safari/537.36"
    private val cache = object : LinkedHashMap<String, Picture>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Picture>?) = size > 300
    }

    fun get(address: String, referer: String): Picture? {
        synchronized(cache) { cache[address] }?.let { return it }
        val request = HttpRequest.newBuilder(URI(address)).timeout(Duration.ofSeconds(20))
            .header("User-Agent", Agent).header("Referer", referer).header("Accept", "image/avif,image/webp,image/png,image/*,*/*;q=0.8").build()
        val answer = runCatching { client.send(request, HttpResponse.BodyHandlers.ofByteArray()) }.getOrNull() ?: return null
        if (answer.statusCode() !in 200..299) return null
        val bytes = answer.body()
        val type = answer.headers().firstValue("Content-Type").orElse("").lowercase()
        val picture = if (needsTurning(type, bytes)) turn(bytes) ?: return null else Picture(type.ifBlank { "image/jpeg" }, bytes)
        synchronized(cache) { cache[address] = picture }
        return picture
    }

    private fun needsTurning(type: String, b: ByteArray): Boolean {
        val webp = b.size > 12 && b[0] == 'R'.code.toByte() && b[8] == 'W'.code.toByte() && b[9] == 'E'.code.toByte()
        val avif = b.size > 12 && String(b, 4, 8, Charsets.ISO_8859_1).let { it.startsWith("ftypavi") || it.startsWith("ftypheic") }
        return webp || avif || "webp" in type || "avif" in type
    }

    private fun turn(bytes: ByteArray): Picture? = runCatching {
        Image.makeFromEncoded(bytes).use { image -> image.encodeToData(EncodedImageFormat.PNG)?.bytes }
    }.getOrNull()?.let { Picture("image/png", it) }
}
