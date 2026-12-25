package com.lumera.app.youtube

import android.content.Context
import org.json.JSONObject

/**
 * Neon Tokyo OS: how each channel is watched on this TV: the speed picked over one of its videos and
 * the subtitles' language ("" for off), taken up again when its next video starts (gap critic, 25
 * Dec: a talk show always seen at 1.5x and a foreign channel always with subtitles were set by hand
 * every evening, and the speed followed on into the next channel's film).
 */
internal object YtHabits {
    const val PREFS = "yt_habits"
    private const val KEY = "h"
    private const val MAX = 200

    @Volatile private var app: Context? = null
    /** Channel id to its speed ("s") and language ("c"), the last changed last. */
    private var kept: LinkedHashMap<String, Habit>? = null
    /** [langAt]: when the language was last picked by hand (a speed picked since says nothing of it). */
    private data class Habit(val speed: Float?, val lang: String?, val langAt: Long = 0L)

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    /** Another's from now on ([YtGuest]). */
    @Synchronized fun turned() { kept = null }

    private fun all(): LinkedHashMap<String, Habit> = kept ?: LinkedHashMap<String, Habit>().also { m ->
        app?.let { ctx ->
            runCatching {
                val o = JSONObject(YtGuest.prefs(ctx, PREFS).getString(KEY, "{}") ?: "{}")
                o.keys().forEach { k -> o.getJSONObject(k).let { h -> m[k] = Habit(h.optDouble("s", 0.0).toFloat().takeIf { it > 0f }, if (h.has("c")) h.getString("c") else null, h.optLong("t", 0L)) } }
            }
        }
        kept = m
    }

    @Synchronized fun speedOf(channel: String?): Float? = channel?.let { all()[it]?.speed }
    @Synchronized fun captionsOf(channel: String?): String? = channel?.let { all()[it]?.lang }

    /** [channel]'s videos are seen at [speed] from now on; 1 is no habit. */
    @Synchronized fun speed(channel: String?, speed: Float) = change(channel) { it.copy(speed = speed.takeIf { s -> s != 1f }) }

    /** [channel]'s videos are seen with subtitles in [lang] from now on ("": without). */
    @Synchronized fun captions(channel: String?, lang: String) = change(channel) { it.copy(lang = lang, langAt = System.currentTimeMillis()) }

    /** What the two channels last set by hand were both set to (null: they differ, or there is but one). */
    @Synchronized fun agreed(): String? = all().values.filter { it.lang != null }.sortedBy { it.langAt }.map { it.lang }.takeLast(2).takeIf { it.size == 2 && it[0] == it[1] }?.first()

    private fun change(channel: String?, to: (Habit) -> Habit) {
        val id = channel?.takeIf { it.isNotBlank() } ?: return
        val m = all()
        val was = m[id] ?: Habit(null, null)
        val now = to(was)
        if (now == was) return
        m.remove(id)
        if (now.speed != null || now.lang != null) m[id] = now
        while (m.size > MAX) m.remove(m.keys.first())
        val ctx = app ?: return
        val o = JSONObject()
        m.forEach { (k, h) -> o.put(k, JSONObject().apply { h.speed?.let { put("s", it.toDouble()) }; h.lang?.let { put("c", it); put("t", h.langAt) } }) }
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(KEY, o.toString()).apply() }
    }
}
