package com.lumera.app.jam

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

/**
 * How much of the neck's help a song still needs. A song played well gets less of it, one thing at a
 * time: first the fret numbers go, then the root to come, last all but the two strings. Nothing is said
 * about it. Two roots missed after each other, or two let pass, and it all comes back, until the next
 * whole round. Only numbers, no Android.
 */
internal class LetGo(clean: Int = 0) {
    /** Whole rounds of the song with every root played, less those that went wrong since. */
    var clean = clean
        private set
    private var lost = 0
    /** The help is back for now. */
    var back = false
        private set
    val stage: Int get() = if (back) 0 else stageOf(clean)

    /** A whole round of roots. */
    fun round() { clean = (clean + 1).coerceAtMost(MOST); lost = 0; back = false }
    fun met() { lost = 0 }
    /** A chord went by without its root; [played]: something else was (not only listened to). */
    fun missed(played: Boolean) {
        if (++lost < 2) return
        if (played && !back) clean = (clean - 1).coerceAtLeast(0)
        back = true
    }

    companion object {
        /** The whole rounds each step takes. */
        val STEPS = intArrayOf(3, 7, 12)
        private const val MOST = 15
        fun stageOf(clean: Int) = STEPS.count { clean >= it }
    }
}

/** A song the player has played along to: what it is, how long, its round of chords and the roots that sit. */
internal data class JamTune(
    val id: String, val title: String, val by: String, val cover: String,
    val ms: Long = 0L, val at: Long = 0L, val best: Int = 0, val clean: Int = 0,
    val chords: List<Pair<Int, Int>> = emptyList(),
    /** Each root (0 = C): how often it was played as it came, and how often it came. */
    val roots: Map<Int, Pair<Int, Int>> = emptyMap(),
    /** Whole rounds played while the record left its own bass out. */
    val led: Int = 0,
) {
    /** This root is known: played most of the times it comes, or the whole round played right over and over (the
     *  line over it then says they know what comes: the two said different things, critic 24). */
    fun knows(root: Int): Boolean = clean >= LetGo.STEPS[1] || roots[root]?.let { (got, of) -> got >= 6 && got >= of * 0.8f } == true
    val stage: Int get() = LetGo.stageOf(clean)
}

/**
 * The player's own songs: what they have played along to on YouTube gathers by itself, and each can be
 * put on again from Bass Dojo with its roots under it. The box's own, as the instrument is. Main thread only.
 */
internal object JamSongs {
    /** The latest first. */
    var all by mutableStateOf<List<JamTune>>(emptyList())
        private set
    /** What plays now: in [all] only once it has been played along to for a while. */
    private var now: JamTune? = null
    private var changed = false
    private var app: Context? = null
    private const val MOST = 60
    private const val JOINS_MS = 45_000L

    fun init(c: Context) {
        if (app != null) return
        app = c.applicationContext
        Jam.onEngine {
            val read = runCatching { parse(prefs()?.getString("all", null)) }.getOrDefault(emptyList())
            val gone = prefs()?.getString("out", null)?.split(',')?.filter { it.isNotEmpty() }.orEmpty()
            val strings = prefs()?.getString("guitar", null)?.split(',')?.mapNotNull { p -> p.substringAfterLast(':').toIntOrNull()?.let { p.substringBeforeLast(':') to it } }.orEmpty()
            android.os.Handler(android.os.Looper.getMainLooper()).post { out.addAll(0, gone); for ((k, v) in strings) guitar.putIfAbsent(k, v) }
            if (read.isNotEmpty()) android.os.Handler(android.os.Looper.getMainLooper()).post { if (all.isEmpty()) all = read; now = now?.let { n -> all.firstOrNull { it.id == n.id } ?: n } }
        }
    }

    private fun prefs() = app?.getSharedPreferences("neon_os_songs", Context.MODE_PRIVATE)

    /** The songs taken out of the page: they don't come back by themselves. */
    private val out = ArrayList<String>()
    /** The whole rounds played on the guitar: the page is the bass's, but the guitar's neck lets go too. */
    private val guitar = LinkedHashMap<String, Int>()

    /** How many whole rounds of it have been played on this instrument. */
    fun cleanOf(id: String?, onGuitar: Boolean): Int = if (onGuitar) guitar[id] ?: 0 else of(id)?.clean ?: 0

    fun takeOut(t: JamTune) { all = all.filter { it.id != t.id }; out.remove(t.id); out.add(t.id); if (out.size > 200) out.removeAt(0); store() }
    /** Taken out by mistake: where it stood. */
    fun putBack(t: JamTune, at: Int) { out.remove(t.id); all = all.filter { it.id != t.id }.let { it.take(at) + t + it.drop(at) }; store() }

    fun of(id: String?): JamTune? = id?.let { i -> now?.takeIf { it.id == i } ?: all.firstOrNull { it.id == i } }

    /** Another song plays ([id] null: none). */
    fun plays(id: String?, title: String, by: String, cover: String) {
        keep()
        now = if (id.isNullOrEmpty()) null else (all.firstOrNull { it.id == id } ?: JamTune(id, title, by, cover)).let { t ->
            t.copy(title = title.ifBlank { t.title }, by = by.ifBlank { t.by }, cover = cover.ifBlank { t.cover })
        }
    }

    /** Its name or its cover came after it. */
    fun named(title: String, by: String, cover: String) {
        val t = now ?: return
        if ((title.isBlank() || title == t.title) && (cover.isBlank() || cover == t.cover)) return
        now = t.copy(title = title.ifBlank { t.title }, by = by.ifBlank { t.by }, cover = cover.ifBlank { t.cover })
        changed = true
    }

    /** It was played along to for [more] ms. */
    fun played(more: Long) { change { it.copy(ms = it.ms + more) } }
    /** A root came and was played, or not. */
    fun root(pc: Int, met: Boolean) = change { t -> val (g, o) = t.roots[pc] ?: (0 to 0); t.copy(roots = t.roots + (pc to fade(g + if (met) 1 else 0, o + 1))) }
    /** A whole round as the song's own bass. */
    fun led() = change { it.copy(led = it.led + 1) }
    fun row(n: Int) { if (n > (now?.best ?: 0)) change { it.copy(best = n) } }
    fun clean(n: Int, onGuitar: Boolean) {
        if (!onGuitar) { if (n != now?.clean) change { it.copy(clean = n) }; return }
        val id = now?.id ?: return
        if (guitar[id] == n) return
        guitar.remove(id); guitar[id] = n
        if (guitar.size > MOST) guitar.remove(guitar.keys.first())
        val line = guitar.entries.joinToString(",") { "${it.key}:${it.value}" }
        Jam.onEngine { prefs()?.edit()?.putString("guitar", line)?.apply() }
    }
    /** The round it goes in, told from its key's own chord where that is in it ([home]), else as it was first heard. */
    fun chords(c: List<Pair<Int, Int>>, home: Int = -1) {
        val had = now?.chords ?: return
        if (c.isEmpty()) return
        val from = c.indexOfFirst { it.first == home }.coerceAtLeast(0)
        val told = c.drop(from) + c.take(from)
        if (had.size == c.size && (home < 0 || had[0].first == home || c.none { it.first == home }) && c.indices.any { c.drop(it) + c.take(it) == had }) return
        change { it.copy(chords = told) }
    }

    /** (the last forty times count: what sat badly in spring says little in autumn) */
    private fun fade(got: Int, of: Int) = if (of <= 40) got to of else (got * 20 / of) to 20

    private inline fun change(how: (JamTune) -> JamTune) {
        val t = now ?: return
        now = how(t)
        changed = true
        if (now!!.ms - (all.firstOrNull { it.id == t.id }?.ms ?: 0L) >= 30_000L) keep()
    }

    /** What is known of the song now goes with the others, once it has been played along to. */
    fun keep() {
        val t = now ?: return
        if (!changed || (t.ms < JOINS_MS && t.best < 8) || t.id in out) return
        changed = false
        now = t.copy(at = System.currentTimeMillis())
        all = (listOf(now!!) + all.filter { it.id != t.id }).take(MOST)
        store()
    }

    private fun store() {
        if (posed) return
        val line = write(all); val gone = out.joinToString(",")
        Jam.onEngine { prefs()?.edit()?.putString("all", line)?.putString("out", gone)?.apply() }
    }
    private var posed = false

    private fun write(l: List<JamTune>) = JSONArray().also { a ->
        for (t in l) a.put(JSONObject().put("id", t.id).put("t", t.title).put("b", t.by).put("c", t.cover).put("ms", t.ms).put("at", t.at).put("n", t.best).put("k", t.clean).put("l", t.led)
            .put("ch", t.chords.joinToString(",") { "${it.first}:${it.second}" }).put("r", t.roots.entries.joinToString(",") { "${it.key}:${it.value.first}:${it.value.second}" }))
    }.toString()

    private fun parse(s: String?): List<JamTune> {
        val a = JSONArray(s ?: return emptyList())
        fun nums(v: String, n: Int) = v.split(',').mapNotNull { p -> p.split(':').mapNotNull { it.toIntOrNull() }.takeIf { it.size == n } }
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            JamTune(id, o.optString("t"), o.optString("b"), o.optString("c"), o.optLong("ms"), o.optLong("at"), o.optInt("n"), o.optInt("k"),
                nums(o.optString("ch"), 2).map { it[0] to it[1] }, nums(o.optString("r"), 3).associate { it[0] to (it[1] to it[2]) }, o.optInt("l"))
        }
    }

    /** For pictures alone: a handful of songs at different stages, or none. Nothing is kept. */
    fun debug(l: List<JamTune>) { posed = true; out.clear(); all = l; now = null; changed = false }
}

/** "4 min", "2 h 10 min". */
internal fun longOf(ms: Long): String { val m = (ms / 60_000L).coerceAtLeast(1L); return if (m < 60L) "$m min" else if (m % 60L == 0L) "${m / 60L} h" else "${m / 60L} h ${m % 60L} min" }
