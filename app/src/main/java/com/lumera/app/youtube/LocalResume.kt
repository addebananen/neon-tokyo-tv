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
    private const val DONE = "done"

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

    /** The last 300 videos seen to their end here (function critic round 16: let go, they counted as never seen). */
    private val finished = LinkedHashSet<String>()

    /** [id] seen to its end: its place let go, kept among the finished. */
    @Synchronized fun finish(id: String) {
        load()
        places.remove(id)
        finished.remove(id)
        finished.add(id)
        while (finished.size > 300) finished.remove(finished.first())
        persist()
        version.value++
    }

    /** Begun or seen to the end on this box. */
    @Synchronized fun seen(id: String): Boolean {
        load()
        return places.containsKey(id) || id in finished
    }

    private fun load() {
        if (loaded) return
        loaded = true
        val prefs = app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE) ?: return
        prefs.getString(DONE, null)?.split(',')?.filter { it.isNotBlank() }?.let { finished.addAll(it) }
        val raw = prefs.getString(KEY, null) ?: return
        raw.split(',').forEach { part ->
            val at = part.lastIndexOf(':')
            if (at > 0) part.substring(at + 1).toLongOrNull()?.let { places[part.substring(0, at)] = it }
        }
    }

    private fun persist() {
        val text = places.entries.joinToString(",") { "${it.key}:${it.value}" }
        runCatching { app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString(KEY, text)?.putString(DONE, finished.joinToString(","))?.apply() }
    }
}
