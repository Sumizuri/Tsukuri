package com.notakari.tsukuri.system

// Text the way a form puts it into an address: a space becomes a plus.
fun formEncoded(text: String): String = buildString {
    for (byte in text.encodeToByteArray()) {
        val c = (byte.toInt() and 255).toChar()
        when {
            c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in ".-*_" -> append(c)
            c == ' ' -> append('+')
            else -> append('%').append(Digits[c.code shr 4]).append(Digits[c.code and 15])
        }
    }
}

fun formDecoded(text: String): String {
    if ('%' !in text && '+' !in text) return text
    val out = StringBuilder()
    var at = 0
    while (at < text.length) {
        if (text[at] != '%') {
            out.append(if (text[at] == '+') ' ' else text[at])
            at++
            continue
        }
        val bytes = ArrayList<Byte>()
        while (at < text.length && text[at] == '%') {
            require(at + 2 < text.length) { "the address ends inside a sign" }
            bytes += requireNotNull(text.substring(at + 1, at + 3).toIntOrNull(16)) { "the address holds a broken sign" }.toByte()
            at += 3
        }
        out.append(bytes.toByteArray().decodeToString())
    }
    return out.toString()
}

private const val Digits = "0123456789ABCDEF"

// An address in its parts, each as it was written.
class Address(val scheme: String, val authority: String, val path: String, val query: String)

private val addressShape = Regex("([A-Za-z][A-Za-z0-9+.-]*)://([^/?#\\s]*)([^?#\\s]*)(?:\\?([^#\\s]*))?(?:#\\S*)?")

fun addressOf(text: String): Address? = addressShape.matchEntire(text)?.let { Address(it.groupValues[1], it.groupValues[2], it.groupValues[3], it.groupValues[4]) }
