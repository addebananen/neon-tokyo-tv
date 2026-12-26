package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import org.json.JSONObject

/**
 * Neon Tokyo OS: the bookmark in a record: an album or a long playlist heard in its order and left
 * partway keeps which of its songs it was at, so its page says "Go on from 7" and its card "7 of 12"
 * (critic of an evening with music, 26 Dec, round 2: only the music as a whole was gone back to, and a
 * record left for another was begun from its first song again).
 */
internal object YtMarks {
    const val PREFS = "yt_marks"
    private const val KEY = "marks"
    private const val MAX = 60
    private const val KEEP_MS = 90L * 24 * 3_600_000
    /** Shorter ones, a single and its other side, are simply played. */
    private const val LEAST = 4

    /** Which song ([song], the [at]th from 1) of how many ([of]) it was left at. */
    data class Mark(val at: Int, val of: Int, val song: String, val on: Long)

    @Volatile private var app: Context? = null
    @Volatile private var kept: Map<String, Mark>? = null
    /** Counts up as a mark moves, for the cards and pages that show one. */
    val news = kotlinx.coroutines.flow.MutableStateFlow(0)
    /** The song heard last and the page it was heard on. */
    private var last: Pair<String, Int>? = null

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    fun turned() { kept = null; last = null; news.value++ }

    /**
     * The mark once the [i]th (from 0) of [songs] has been heard, [before] it the one heard on the same
     * page, if any, [picked] when it was begun from that page: none at the first song or the last. It
     * moves with two songs in a row, or to one begun from the page past it: a single one met in a
     * radio, or taken from before the mark, leaves it where it is.
     */
    internal fun moved(was: Mark?, songs: List<String>, i: Int, before: Int?, picked: Boolean, now: Long): Mark? = when {
        i !in songs.indices || songs.size < LEAST -> was
        before != i - 1 && (!picked || i == songs.lastIndex || was != null && i + 1 < was.at) -> was
        i == 0 || i == songs.lastIndex -> null
        else -> Mark(i + 1, songs.size, songs[i], now)
    }

    /** [song] was heard as part of the page [id], whose songs are [songs], in their order; [picked]: the first since it was begun there. */
    @Synchronized fun heard(id: String, songs: List<String>, song: String, picked: Boolean) {
        val i = songs.indexOf(song)
        if (i < 0) return
        val before = last?.takeIf { it.first == id }?.second
        last = id to i
        val was = all()[id]
        val now = moved(was, songs, i, before, picked, System.currentTimeMillis())
        if (now == was) return
        val l = LinkedHashMap(all()).apply { remove(id); if (now != null) put(id, now) }
        while (l.size > MAX) l.remove(l.keys.first())
        keep(l)
        Log.i("NeonYouTube", "mark: $id ${if (now == null) "taken out" else "at ${now.at} of ${now.of}"}")
    }

    /** Where the page [id] was left (null: it wasn't, or it was heard to its end). */
    fun of(id: String): Mark? = all()[id]?.takeIf { System.currentTimeMillis() - it.on < KEEP_MS }

    /** All that was heard is let go ([MusicListens.clearHeard]). */
    @Synchronized fun clear() { last = null; keep(emptyMap()) }

    @Synchronized private fun all(): Map<String, Mark> = kept ?: runCatching {
        val o = JSONObject(prefs()?.getString(KEY, "{}") ?: "{}")
        o.keys().asSequence().mapNotNull { k -> o.optJSONObject(k)?.let { m -> k to Mark(m.optInt("n"), m.optInt("of"), m.optString("s"), m.optLong("t")) } }.sortedBy { it.second.on }.toMap()
    }.getOrDefault(emptyMap()).also { if (app != null) kept = it }

    private fun keep(l: Map<String, Mark>) {
        kept = l
        val o = JSONObject()
        l.forEach { (k, m) -> o.put(k, JSONObject().put("n", m.at).put("of", m.of).put("s", m.song).put("t", m.on)) }
        runCatching { prefs()?.edit()?.putString(KEY, o.toString())?.apply() }
        news.value++
    }

    private fun prefs() = app?.let { YtGuest.prefs(it, PREFS) }
}
