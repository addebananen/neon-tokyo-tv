package com.lumera.app.youtube

import android.content.Context

/**
 * Neon Tokyo OS: where each of the last 200 videos watched on this box was left, kept on the box.
 *
 * Signed out, YouTube keeps no place to go on from, so a long video opened again began at 0:00
 * (function critic round 12). The player saves here as it saves to YouTube, a video seen to its end
 * is let go, and a video YouTube gives no place for goes on from here.
 */
internal object LocalResume {
    private const val PREFS = "yt_local_resume"
    private const val KEY = "v"
    private const val MAX = 200

    @Volatile private var app: Context? = null

    /** Counts each change, for cards that show the place to read it again (function critic round 13). */
    val version = kotlinx.coroutines.flow.MutableStateFlow(0)
    private val places = LinkedHashMap<String, Long>()
    private var loaded = false

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    @Synchronized fun put(id: String, posMs: Long) {
        load()
        places.remove(id)
        places[id] = posMs
        while (places.size > MAX) places.remove(places.keys.first())
        persist()
        version.value++
    }

    @Synchronized fun remove(id: String) {
        load()
        if (places.remove(id) != null) { persist(); version.value++ }
    }

    @Synchronized fun get(id: String): Long? {
        load()
        return places[id]
    }

    private fun load() {
        if (loaded) return
        loaded = true
        val raw = app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.getString(KEY, null) ?: return
        raw.split(',').forEach { part ->
            val at = part.lastIndexOf(':')
            if (at > 0) part.substring(at + 1).toLongOrNull()?.let { places[part.substring(0, at)] = it }
        }
    }

    private fun persist() {
        val text = places.entries.joinToString(",") { "${it.key}:${it.value}" }
        runCatching { app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString(KEY, text)?.apply() }
    }
}
