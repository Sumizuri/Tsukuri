package com.notakari.tsukuri.core.auto

import com.notakari.tsukuri.core.blocks.Block
import com.notakari.tsukuri.core.blocks.Dig
import com.notakari.tsukuri.core.blocks.Fetch
import com.notakari.tsukuri.core.blocks.FieldRead
import com.notakari.tsukuri.core.blocks.Fix
import com.notakari.tsukuri.core.blocks.MakeObject
import com.notakari.tsukuri.core.blocks.Save
import com.notakari.tsukuri.system.formDecoded
import kotlinx.serialization.json.JsonObject

// A search that wants a key the site hands out with each page, and the blocks that fetch a fresh one first.
class Keyed(val url: String, val body: String, val before: List<Block>)

object SearchKeys {
    private val key = Regex("(?i)(?<=[?&]|^)([\\w-]*(?:nonce|token|csrf|security)[\\w-]*)=([^&{}]{6,})")

    // Nothing when the search has no such key. The key is looked for in the plain front page.
    fun find(front: SitePage, home: String, url: String, body: String): Keyed? {
        val (name, value) = (key.find(url.substringAfter('?', "")) ?: key.find(body))?.let { it.groupValues[1] to formDecoded(it.groupValues[2]) } ?: return null
        val load = Fetch(url = home)
        val put = { text: String, saved: String -> text.replace(Regex("(?<=[?&]|^)" + Regex.escape(name) + "=[^&]*")) { "$name={saved.$saved}" } }
        field(front, name, value)?.let { read -> return Keyed(put(url, "key.is"), put(body, "key.is"), listOf(load, MakeObject(fields = listOf(read)), Save(name = "key"))) }
        front.doc.select("script").forEach { script ->
            JsonLook.starts(script.data()).forEach { (mark, data) ->
                val path = (data as? JsonObject)?.let { JsonLook.flat(it) }?.entries?.firstOrNull { it.value == value }?.key
                if (path != null) return Keyed(put(url, "key"), put(body, "key"), listOf(load, Dig(mark = mark, path = path), Save(name = "key")))
            }
        }
        return null
    }

    // The part of the page that has the key: a hidden field, or an address in an attribute.
    private fun field(front: SitePage, name: String, value: String): FieldRead? {
        front.doc.select("input[name], meta[name]").forEach { e ->
            val attr = if (e.tagName() == "meta") "content" else "value"
            if (e.attr(attr) == value) return FieldRead("is", "${e.tagName()}[name=\"${e.attr("name")}\"]", "attr", attr)
        }
        front.doc.getAllElements().forEach { e ->
            e.attributes().firstOrNull { "$name=$value" in it.value && Regex("[\\w-]+").matches(it.key) }?.let { a ->
                return FieldRead("is", "[${a.key}*=\"$name=\"]", "attr", a.key, fixes = listOf(Fix("regex", "$name=([^&\"']+)")))
            }
        }
        return null
    }
}
