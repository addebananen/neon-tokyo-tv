package com.lumera.app.data

import android.os.SystemClock

/**
 * What was looked up lately: the [most] entries used last, each for [forMs] at the longest. The
 * box's process runs for weeks, where a plain map kept every title, person and song ever opened,
 * and kept them as they were the first time (a series' new season never came until a restart).
 */
class RecentCache<K : Any, V : Any>(
    private val most: Int,
    private val forMs: Long,
    private val clock: () -> Long = { SystemClock.elapsedRealtime() }
) {
    private class Kept<V>(val value: V, val at: Long)

    private val map = object : LinkedHashMap<K, Kept<V>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, Kept<V>>?): Boolean = size > most
    }

    @Synchronized
    operator fun get(key: K): V? {
        val kept = map[key] ?: return null
        if (clock() - kept.at < forMs) return kept.value
        map.remove(key)
        return null
    }

    @Synchronized
    operator fun set(key: K, value: V) {
        map[key] = Kept(value, clock())
    }

    @Synchronized
    fun clear() = map.clear()

    companion object {
        const val HOUR_MS = 60 * 60_000L
    }
}
