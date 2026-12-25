package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

/**
 * Neon Tokyo OS: the evening "Play something" dealt ([HomeLead.something]), kept with how far it
 * came, so Home offers to go on with it: "Go on: 4 of 15" (function critic round 45: Back at the
 * third video, or the box turned off, and the rest of the evening was gone).
 */
internal object YtEvening {
    /** The card's id for going on with it. */
    const val CARD = "neon-evening"
    private const val PREFS = "yt_evening"
    /** An evening is one: two days on, another is dealt. */
    private const val LASTS_MS = 48 * 3_600_000L

    /** What is left of it: [run] whole, [at] the one to go on with. */
    class Left(val run: List<YtVideo>, val at: Int)

    @Volatile private var app: Context? = null
    @Volatile private var run: List<YtVideo>? = null
    @Volatile private var since = 0L

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    @Synchronized fun begin(videos: List<YtVideo>) {
        run = videos
        since = System.currentTimeMillis()
        val ctx = app ?: return
        runCatching {
            val o = JSONObject().put("at", since).put("run", JSONArray().apply { videos.forEach { put(KeptPages.toJson(it)) } })
            YtGuest.prefs(ctx, PREFS).edit().putString("run", o.toString()).apply()
        }.onFailure { Log.w("NeonYouTube", "evening: could not be kept", it) }
    }

    @Synchronized private fun load(): List<YtVideo> {
        run?.let { return it }
        val ctx = app ?: return emptyList()
        val kept = runCatching {
            YtGuest.prefs(ctx, PREFS).getString("run", null)?.let { JSONObject(it) }?.let { o ->
                since = o.optLong("at")
                o.getJSONArray("run").let { a -> (0 until a.length()).mapNotNull { KeptPages.fromJson(a.getJSONObject(it)) } }
            }
        }.getOrNull().orEmpty()
        run = kept
        return kept
    }

    /** What is left of the evening (null: none was dealt lately, or it was seen to its end). */
    fun left(now: Long = System.currentTimeMillis()): Left? {
        val r = load()
        if (r.size < 2 || now - since !in 0..LASTS_MS) return null
        return place(r.map { it.id }, { LocalResume.seen(it) }, { LocalResume.done(it) }, { LocalResume.whenSeen(it) })?.let { Left(r, it) }
    }

    /**
     * Which of [ids] to go on with: the one last watched ([whenSeen]: one further on may have been
     * picked before it), or the next not seen to its end once it was (null: none was begun, or none is left).
     */
    internal fun place(ids: List<String>, seen: (String) -> Boolean, done: (String) -> Boolean, whenSeen: (String) -> Long = { 0L }): Int? {
        val last = ids.indices.filter { seen(ids[it]) }.maxWithOrNull(compareBy({ whenSeen(ids[it]) }, { it })) ?: return null
        return (last..ids.lastIndex).firstOrNull { !done(ids[it]) }
    }

    /** Another's from now on, read when next asked for ([YtGuest]). */
    @Synchronized fun turned() { run = null; since = 0L }
}
