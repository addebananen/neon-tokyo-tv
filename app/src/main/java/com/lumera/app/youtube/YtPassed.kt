package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import org.json.JSONObject

/**
 * Neon Tokyo OS: what Home has shown and no one opened. A card among the first of its row on three
 * evenings goes last in it for two weeks, and a pick that led one evening doesn't lead the next
 * (gap critic, 25 Dec: the same card asked every evening for a week). An evening begins at five in
 * the morning, and nothing moves within one.
 */
internal object YtPassed {
    const val PREFS = "yt_passed"
    private const val KEY = "p"
    private const val LED = "l"
    /** This many evenings passed over, and a card goes last. */
    const val EVENINGS = 3
    /** For this many days. */
    const val DAYS = 14
    private const val MAX = 1500
    private const val ROWS = "r"

    /** Seen on [before] evenings before [day], the last one it was seen on. */
    internal data class Seen(val before: Int, val day: Int)

    @Volatile private var app: Context? = null
    private var kept: LinkedHashMap<String, Seen>? = null
    /** The rows seen on evenings and never gone along; before = [SAID]: told of once, never again. */
    private var rows: LinkedHashMap<String, Seen>? = null
    private const val SAID = 1_000
    /** CI hook: every row counts as passed over. */
    @Volatile var rowForTest = false
    /** What led, and the evening it did. */
    private var led: LinkedHashMap<String, Int>? = null

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    /** Another's from now on ([YtGuest]). */
    @Synchronized fun turned() { kept = null; led = null; rows = null }

    /** The evening [ms] (wall clock) belongs to, counted in days. */
    internal fun evening(ms: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): Int =
        Math.floorDiv(ms + zone.getOffset(ms) - 5 * 3_600_000L, 24 * 3_600_000L).toInt()

    /** [was] seen on [today] too. */
    internal fun after(was: Seen?, today: Int): Seen = when {
        was == null || today - was.day > DAYS || today < was.day -> Seen(0, today)
        was.day == today -> was
        else -> Seen(was.before + 1, today)
    }

    /** Whether a card seen so goes last on [today]. */
    internal fun over(s: Seen?, today: Int): Boolean =
        s != null && today - s.day in 0..DAYS && (if (s.day == today) s.before else s.before + 1) >= EVENINGS

    private fun today() = evening(System.currentTimeMillis())

    private fun read() {
        if (kept != null) return
        val a = LinkedHashMap<String, Seen>()
        val b = LinkedHashMap<String, Int>()
        app?.let { ctx ->
            val prefs = YtGuest.prefs(ctx, PREFS)
            runCatching { JSONObject(prefs.getString(KEY, "{}") ?: "{}").let { o -> o.keys().forEach { k -> o.getString(k).split(':').let { a[k] = Seen(it[0].toInt(), it[1].toInt()) } } } }
            runCatching { JSONObject(prefs.getString(LED, "{}") ?: "{}").let { o -> o.keys().forEach { k -> b[k] = o.getInt(k) } } }
        }
        kept = a
        led = b
    }

    /** These stood on the screen for a moment. */
    @Synchronized fun shown(videos: List<YtVideo>) {
        if (videos.isEmpty()) return
        read()
        val m = kept ?: return
        val today = today()
        var new = false
        for (v in videos) {
            if (!v.playable || v.isShorts || v.isLive) continue
            val was = m[v.id]
            if (was?.day == today) continue
            m.remove(v.id)
            m[v.id] = after(was, today)
            new = true
        }
        if (!new) return
        m.entries.removeAll { today - it.value.day > DAYS }
        while (m.size > MAX) m.remove(m.keys.first())
        write(KEY, JSONObject().apply { m.forEach { (k, s) -> put(k, "${s.before}:${s.day}") } })
    }

    private fun readRows(): LinkedHashMap<String, Seen> = rows ?: LinkedHashMap<String, Seen>().also { a ->
        app?.let { ctx -> runCatching { JSONObject(YtGuest.prefs(ctx, PREFS).getString(ROWS, "{}") ?: "{}").let { o -> o.keys().forEach { k -> o.getString(k).split(':').let { a[k] = Seen(it[0].toInt(), it[1].toInt()) } } } } }
        rows = a
    }

    private fun keepRows(m: Map<String, Seen>) = write(ROWS, JSONObject().apply { m.entries.toList().takeLast(200).forEach { (k, s) -> put(k, "${s.before}:${s.day}") } })

    /** The rows by these names stood on the screen for a moment. */
    @Synchronized fun rowsShown(names: List<String>) {
        val m = readRows()
        val today = today()
        var new = false
        for (n in names) {
            val was = m[n]
            if (n.isEmpty() || was?.day == today || (was?.before ?: 0) >= SAID) continue
            m[n] = after(was, today)
            new = true
        }
        if (new) keepRows(m)
    }

    /** Gone along, or something in it opened: a row one uses; nothing is asked of it for another three evenings. */
    @Synchronized fun rowUsed(name: String) {
        val m = readRows()
        val was = m[name] ?: return
        if (was.before == 0 || was.before >= SAID) return
        m[name] = Seen(0, today())
        keepRows(m)
    }

    /** Whether the row by this [name] has stood there three evenings with no one going along it, and has not been told of. */
    @Synchronized fun rowAsks(name: String): Boolean = name.isNotEmpty() && readRows()[name].let { s -> (s?.before ?: 0) < SAID && (rowForTest || over(s, today())) }

    @Synchronized fun rowTold(name: String) {
        readRows()[name] = Seen(SAID, today())
        keepRows(readRows())
        Log.i("NeonYouTube", "mine: told that \"$name\" can be moved or left out")
    }

    /** [id] leads Home this evening. */
    @Synchronized fun leads(id: String) {
        read()
        val m = led ?: return
        val today = today()
        if (m[id] == today) return
        m[id] = today
        m.entries.removeAll { today - it.value > DAYS }
        write(LED, JSONObject().apply { m.forEach { (k, d) -> put(k, d) } })
    }

    /** [id] led on an evening before this one, not long ago. */
    @Synchronized fun led(id: String): Boolean { read(); return led?.get(id)?.let { today() - it in 1..DAYS } == true }

    /** [rows] with the cards passed over for three evenings last in theirs, the others in their order. */
    @Synchronized fun last(rows: List<YtRow>): List<YtRow> {
        if (!com.lumera.app.os.NeonOs.active) return rows
        read()
        val m = kept?.takeIf { it.isNotEmpty() } ?: return rows
        val today = today()
        return rows.map { r ->
            if (HomeRows.isShorts(r)) return@map r
            val (over, rest) = r.items.partition { over(m[it.id], today) && !LocalResume.seen(it.id) }
            if (over.isEmpty() || rest.isEmpty()) r else r.copy(items = rest + over)
        }
    }

    /** [n] of [all], others each evening until all have been. */
    fun <T> tonight(all: List<T>, n: Int, evening: Int = today()): List<T> = turn(all, n, evening)
    internal fun <T> turn(all: List<T>, n: Int, evening: Int): List<T> {
        val groups = (all.size / n).coerceAtLeast(1)
        return all.drop(Math.floorMod(evening, groups) * n).take(n)
    }

    private fun write(key: String, o: JSONObject) {
        val ctx = app ?: return
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(key, o.toString()).apply() }
    }
}
