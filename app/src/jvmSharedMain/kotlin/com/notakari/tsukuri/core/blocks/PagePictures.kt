package com.notakari.tsukuri.core.blocks

import com.notakari.tsukuri.core.Platform
import com.notakari.tsukuri.core.Web

// Fetches the pictures of a picked page for the page view: with the site as referer, and WebP or AVIF turned into PNG, which the view cannot show.
object PagePictures {
    class Picture(val type: String, val bytes: ByteArray)

    private const val Agent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0 Safari/537.36"
    private val cache = object : LinkedHashMap<String, Picture>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Picture>?) = size > 300
    }

    fun get(address: String, referer: String): Picture? {
        synchronized(cache) { cache[address] }?.let { return it }
        val answer = runCatching { Web.get(address, mapOf("User-Agent" to Agent, "Referer" to referer, "Accept" to "image/avif,image/webp,image/png,image/*,*/*;q=0.8")) }.getOrNull() ?: return null
        if (!answer.ok) return null
        val bytes = answer.bytes
        val type = answer.type
        val picture = if (!Platform.showsEveryPicture && needsTurning(type, bytes)) turn(bytes) ?: return null else Picture(type.ifBlank { "image/jpeg" }, bytes)
        synchronized(cache) { cache[address] = picture }
        return picture
    }

    private fun needsTurning(type: String, b: ByteArray): Boolean {
        val webp = b.size > 12 && b[0] == 'R'.code.toByte() && b[8] == 'W'.code.toByte() && b[9] == 'E'.code.toByte()
        val avif = b.size > 12 && String(b, 4, 8, Charsets.ISO_8859_1).let { it.startsWith("ftypavi") || it.startsWith("ftypheic") }
        return webp || avif || "webp" in type || "avif" in type
    }

    private fun turn(bytes: ByteArray): Picture? = Platform.asPng(bytes)?.let { Picture("image/png", it) }
}
