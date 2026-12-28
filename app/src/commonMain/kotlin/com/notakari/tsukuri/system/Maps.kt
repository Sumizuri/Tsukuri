package com.notakari.tsukuri.system

// Puts a value where there is none yet.
fun <K, V> MutableMap<K, V>.keepFirst(key: K, value: V) {
    if (key !in this) put(key, value)
}

fun <K> MutableMap<K, Int>.count(key: K, more: Int = 1) {
    put(key, (get(key) ?: 0) + more)
}
