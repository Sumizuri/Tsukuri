package com.notakari.tsukuri.system

// Keeps the things asked for last, and lets go of the oldest when there are too many. Any thread can use it.
class Recent<K, V>(private val most: Int) {
    private val held = LinkedHashMap<K, V>()
    private val lock = Lock()

    operator fun get(key: K): V? = lock.hold {
        val value = held.remove(key) ?: return null
        held[key] = value
        value
    }

    operator fun set(key: K, value: V) = lock.hold {
        held.remove(key)
        held[key] = value
        while (held.size > most) held.remove(held.keys.first())
    }

    fun all(): Map<K, V> = lock.hold { LinkedHashMap(held) }

    fun clear() = lock.hold { held.clear() }
}
