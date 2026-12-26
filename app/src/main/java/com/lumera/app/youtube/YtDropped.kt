package com.lumera.app.youtube

import android.content.Context
import org.json.JSONObject

/**
 * Neon Tokyo OS: the cards turned down ([HomeRows.dropped]), kept on this TV for two months: they
 * were remembered only until the app closed, and "Not interested" on Friday was back on Saturday
 * (gap critic, 25 Dec).
 */
internal object YtDropped {
    const val PREFS = "yt_dropped"
    private const val KEY = "d"
    private const val KEEP_MS = 60L * 24 * 3_600_000
    private const val MAX = 800

    @Volatile private var app: Context? = null
    private var kept: LinkedHashMap<String, Long> = LinkedHashMap()

    fun init(context: Context) {
        if (app != null || !com.lumera.app.os.NeonOs.active) return
        app = context.applicationContext
        read()
    }

    /** Another's from now on ([YtGuest]). */
    fun turned() { HomeRows.dropped.clear(); read() }

    @Synchronized private fun read() {
        val ctx = app ?: return
        // (a time still to come is the clock's fault, not the card's: a box starts on an old date and
        // threw them all away before the network set it; resilience critic, 25 Dec)
        val now = System.currentTimeMillis()
        kept = runCatching {
            val o = JSONObject(YtGuest.prefs(ctx, PREFS).getString(KEY, "{}") ?: "{}")
            o.keys().asSequence().map { it to o.optLong(it) }.filter { now - it.second < KEEP_MS }.sortedBy { it.second }.toMap(LinkedHashMap())
        }.getOrDefault(LinkedHashMap())
        HomeRows.dropped += kept.keys
    }

    @Synchronized fun put(id: String) {
        HomeRows.dropped += id
        kept.remove(id)
        kept[id] = System.currentTimeMillis()
        while (kept.size > MAX) kept.remove(kept.keys.first())
        write()
    }

    @Synchronized fun take(ids: Collection<String>) {
        HomeRows.dropped -= ids.toSet()
        if (kept.keys.removeAll(ids.toSet())) write()
    }

    private fun write() {
        val ctx = app ?: return
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(KEY, JSONObject().apply { kept.forEach { (k, v) -> put(k, v) } }.toString()).apply() }
    }
}
