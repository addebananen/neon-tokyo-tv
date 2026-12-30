package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import org.json.JSONArray

/**
 * Neon Tokyo OS: which shelves a signed-out Home stands on tonight. They were four of twelve fixed
 * searches, the same three evenings in turn whatever was watched here. The two watched from the most
 * lately come back, asked for more closely than by their name alone, and the others come in turn
 * (critic of finding something to watch, 27 Dec). Nothing changes places within an evening.
 */
internal object YtShelves {
    const val PREFS = "yt_shelves"
    private const val KEY = "o"
    /** What was opened longer ago than this says nothing any more, in days. */
    private const val DAYS = 45
    private const val MAX = 120
    /** One video watched to its end, or two begun: that shelf is liked. */
    private const val LIKED = 3

    /** Something opened from [shelf]; [worth]: 0 left at once, 2 watched some of, 3 to its end. */
    internal data class Opened(val shelf: String, val id: String, val day: Int, val worth: Int = 0)

    @Volatile private var app: Context? = null
    private var kept: List<Opened>? = null
    private var liked: List<String>? = null
    private var likedOn = 0

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    /** Another's from now on ([YtGuest]). */
    @Synchronized fun turned() { kept = null; liked = null }

    /** The history let go of: what one likes was read from it. */
    @Synchronized fun clear() { kept = emptyList(); liked = null; write() }

    /** [id] opened from the shelf called [title] ("Nature", or a closer one of it: "Nature · The ocean"). */
    @Synchronized fun opened(title: String?, id: String) {
        val shelf = title?.substringBefore(DOT)?.trim()?.let { if (it == CONCERTS) LIVE else it }?.takeIf { it in ALL_NAMES } ?: return
        if (app?.let { YtSettings.get(it).keepHistory } == false) return
        val today = YtPassed.evening(System.currentTimeMillis())
        kept = (read().filterNot { it.id == id && it.shelf == shelf } + Opened(shelf, id, today)).takeLast(MAX)
        write()
    }

    /** [id] taken out of the history, or marked as not watched: it says nothing of what one likes. */
    @Synchronized fun forget(id: String) {
        val l = read()
        if (l.none { it.id == id }) return
        kept = l.filterNot { it.id == id }
        write()
    }

    /** A row's [title] as the shelf it is: "Nature" for "Nature \u00B7 The ocean", another each evening; other rows by their own. */
    fun shelf(title: String): String = title.substringBefore(DOT).let { if (it in ALL_NAMES) it else title }

    /** [n] of [all] (what YouTube is asked, and the shelf's name) for tonight. */
    fun tonight(all: List<Pair<String, String>>, n: Int): List<Pair<String, String>> {
        val today = YtPassed.evening(System.currentTimeMillis())
        val best = synchronized(this) { liked?.takeIf { likedOn == today } } ?: run {
            // (how much of each was watched, as the TV knows it now; kept, as its own memory is shorter. Asked
            // with nothing held here: the history, let go of, takes hold of the two the other way round)
            val was = synchronized(this) { read() }
            val now = was.filter { today - it.day in 0..DAYS }.map { o -> o.copy(worth = maxOf(o.worth, if (LocalResume.done(o.id)) 3 else if (LocalResume.seen(o.id)) 2 else 0)) }
            // (up to the evening before: what is watched tonight changes nothing until tomorrow)
            val l = liked(now.filter { it.day < today })
            synchronized(this) {
                // (something opened, or all let go of, meanwhile: that goes first)
                if (kept === was) { if (now != was) { kept = now; write() }; liked = l; likedOn = today }
            }
            if (l.isNotEmpty()) Log.i("NeonYouTube", "shelves: watched the most from ${l.joinToString()}")
            l
        }
        return pick(all, best, n, today) { name -> com.lumera.app.youtube.ui.SUBJECTS.firstOrNull { it.name == if (name == LIVE) CONCERTS else name }?.shelves?.firstOrNull() }
    }

    /** The shelves watched from, the most first. */
    internal fun liked(of: List<Opened>): List<String> =
        of.groupBy { it.shelf }.mapValues { (_, l) -> l.sumOf { it.worth } to l.maxOf { it.day } }.filter { it.value.first >= LIKED }
            .toList().sortedWith(compareBy({ -it.second.first }, { -it.second.second }, { it.first })).map { it.first }

    /**
     * Half of [n] from those [liked], the first of them first, the rest of [all] in turn. One liked is asked
     * for [closer] (a shelf's name and its search) three evenings of four, as itself the fourth.
     */
    internal fun pick(all: List<Pair<String, String>>, liked: List<String>, n: Int, evening: Int, closer: (String) -> Pair<String, String>?): List<Pair<String, String>> {
        val best = liked.mapNotNull { name -> all.firstOrNull { it.second == name } }.take(n / 2)
        val rest = all - best.toSet()
        return best.map { (query, name) ->
            val c = if (Math.floorMod(evening, 4) == 0) null else closer(name)
            if (c == null) query to name else c.second to name + DOT + c.first
        } + YtPassed.turn(rest, n - best.size, evening)
    }

    private fun read(): List<Opened> = kept ?: runCatching {
        val a = JSONArray(app?.let { YtGuest.prefs(it, PREFS).getString(KEY, null) } ?: "[]")
        (0 until a.length()).map { i -> a.getJSONArray(i).let { Opened(it.getString(0), it.getString(1), it.getInt(2), it.getInt(3)) } }
    }.getOrDefault(emptyList()).also { kept = it }

    private fun write() {
        val ctx = app ?: return
        val a = JSONArray().apply { kept.orEmpty().forEach { o -> put(JSONArray().put(o.shelf).put(o.id).put(o.day).put(o.worth)) } }
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(KEY, a.toString()).apply() }
    }

    private const val DOT = " \u00B7 "
    /** The one shelf Explore calls something else. */
    private const val LIVE = "Live performances"
    private const val CONCERTS = "Concerts"

    /** What Home is made of signed out, by searches, each four in a row of different kinds. */
    val ALL = listOf(
        "official music video" to "Music videos", "official trailer" to "Trailers", "gaming highlights" to "Gaming", "nature documentary 4k" to "Nature",
        "live concert" to LIVE, "tech review" to "Tech", "football highlights" to "Football", "travel documentary 4k" to "Travel",
        "stand up comedy" to "Comedy", "science explained" to "Science", "cooking recipe" to "Cooking", "ice hockey highlights" to "Ice hockey",
        "history documentary" to "History", "car restoration" to "Cars", "space documentary" to "Space", "relaxing scenery 4k" to "Calm"
    )
    private val ALL_NAMES = ALL.map { it.second }.toSet()
}
