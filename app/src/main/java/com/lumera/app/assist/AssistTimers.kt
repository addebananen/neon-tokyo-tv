package com.lumera.app.assist

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lumera.app.os.prefsOf
import org.json.JSONArray
import org.json.JSONObject

/**
 * What the box was asked to tell of: the eggs in ten minutes, a wake-up, something to remember.
 * Kept on the box, so a restart forgets nothing. The island shows them ([AssistIsland]), the
 * overlay service's clock calls [due].
 */
internal object AssistTimers {
    /** [Do]: a wish kept until its hour ("släck lampan om tio minuter"), its words in [One.label]. */
    enum class Kind { Timer, Alarm, Remind, Do }

    /** [days]: it comes again on these days of the week (1 Monday); [lit]: the lamps come up with it. */
    data class One(val id: Long, val kind: Kind, val label: String?, val at: Long, val from: Long, val swedish: Boolean, val days: Set<Int> = emptySet(), val lit: Boolean = false,
        /** Days of it that were said to be left out. */ val out: Set<Long> = emptySet(),
        /** It is for when what plays is over: looked at again as it falls, should that have been paused. */ val atEnd: Boolean = false) {
        fun left(now: Long) = (at - now).coerceAtLeast(0)
        fun share(now: Long) = if (at <= from) 0f else ((at - now).toFloat() / (at - from)).coerceIn(0f, 1f)
    }

    /** All that wait, the next first. */
    var all by mutableStateOf<List<One>>(emptyList())
        private set
    private var loaded = false
    /** Told when one comes or goes: the clock looks again. */
    @Volatile var onChange: (() -> Unit)? = null

    /** One waits (asked from the keys' own thread). */
    @Volatile var any = false
        private set

    val timers get() = all.filter { it.kind == Kind.Timer }

    fun load(c: Context) {
        if (loaded) return
        loaded = true
        all = read(c.prefsOf(PREFS).getString(KEY, null))
        any = all.isNotEmpty()
    }

    internal fun read(text: String?): List<One> = runCatching {
        val a = JSONArray(text ?: return emptyList())
        (0 until a.length()).map { i -> a.getJSONObject(i).let { o -> One(o.getLong("id"), Kind.valueOf(o.getString("k")), o.optString("l").ifEmpty { null }, o.getLong("at"), o.getLong("from"), o.optBoolean("sv", true), o.optString("d").split(',').mapNotNull { it.toIntOrNull() }.toSet(), o.optBoolean("lit"), o.optString("o").split(',').mapNotNull { it.toLongOrNull() }.toSet(), o.optBoolean("end")) } }.sortedBy { it.at }
    }.getOrDefault(emptyList())

    internal fun write(l: List<One>): String = JSONArray().apply { l.forEach { t -> put(JSONObject().put("id", t.id).put("k", t.kind.name).put("l", t.label ?: "").put("at", t.at).put("from", t.from).put("sv", t.swedish).apply { if (t.days.isNotEmpty()) put("d", t.days.sorted().joinToString(",")); if (t.lit) put("lit", true); if (t.out.isNotEmpty()) put("o", t.out.joinToString(",")); if (t.atEnd) put("end", true) }) } }.toString()

    private fun set(c: Context, l: List<One>) {
        all = l.sortedBy { it.at }.take(MOST)
        any = all.isNotEmpty()
        c.prefsOf(PREFS).edit().putString(KEY, write(all)).apply()
        onChange?.invoke()
    }

    fun add(c: Context, kind: Kind, label: String?, at: Long, swedish: Boolean, now: Long = System.currentTimeMillis(), days: Set<Int> = emptySet(), lit: Boolean = false, atEnd: Boolean = false): One {
        load(c)
        val t = One((all.maxOfOrNull { it.id } ?: 0L) + 1, kind, label, at, now, swedish, days, lit, atEnd = atEnd)
        set(c, all + t)
        return t
    }

    /** As they were: what was taken away comes back. */
    fun back(c: Context, l: List<One>) { load(c); set(c, all.filter { x -> l.none { it.id == x.id } } + l) }

    fun take(c: Context, ids: Collection<Long>) { load(c); if (all.any { it.id in ids }) set(c, all.filter { it.id !in ids }) }

    /** It rings on [day]. */
    fun rings(t: One, day: java.time.LocalDate): Boolean {
        val zone = java.time.ZoneId.systemDefault(); val at = java.time.Instant.ofEpochMilli(t.at).atZone(zone)
        if (t.days.isEmpty()) return at.toLocalDate() == day
        return day.toEpochDay() !in t.out && !day.isBefore(at.toLocalDate()) && SpokenTime.nextOn(at, t.days, day.atStartOfDay(zone).minusSeconds(1)).toLocalDate() == day
    }

    /** One that comes again and again, left out on [day] only. */
    fun without(c: Context, id: Long, day: java.time.LocalDate): One? {
        load(c)
        val t = all.firstOrNull { it.id == id } ?: return null
        val n = after(t.copy(out = t.out + day.toEpochDay()), java.time.Instant.ofEpochMilli(t.at - 1).atZone(java.time.ZoneId.systemDefault()))
        set(c, all.map { if (it.id == id) n else it })
        return n
    }

    /** The next time of [t] after [now], past the days it is left out; the ones gone by are forgotten. */
    private fun after(t: One, now: java.time.ZonedDateTime): One {
        var at = SpokenTime.nextOn(java.time.Instant.ofEpochMilli(t.at).atZone(now.zone), t.days, now)
        var n = 0
        while (at.toLocalDate().toEpochDay() in t.out && n++ < 60) at = SpokenTime.nextOn(at, t.days, at)
        return t.copy(at = at.toInstant().toEpochMilli(), out = t.out.filter { it >= now.toLocalDate().toEpochDay() }.toSet())
    }

    /** What the next one is given more of; the whole grows with it, so the water does not jump. */
    fun more(c: Context, id: Long, ms: Long): One? {
        load(c)
        val t = all.firstOrNull { it.id == id } ?: return null
        val n = t.copy(at = t.at + ms, from = minOf(t.from, System.currentTimeMillis()))
        set(c, all.map { if (it.id == id) n else it })
        return n
    }

    /** Those whose time has come, taken out. */
    fun due(c: Context, now: Long): List<One> {
        load(c)
        val d = all.filter { it.at <= now }
        if (d.isNotEmpty()) {
            val zone = java.time.ZoneId.systemDefault(); val t = java.time.Instant.ofEpochMilli(now).atZone(zone)
            var id = all.maxOf { it.id }
            val again = d.filter { it.days.isNotEmpty() }.map { after(it, t).copy(id = ++id, from = now) }
            set(c, all - d.toSet() + again)
        }
        return d
    }

    private const val PREFS = "neon_assist_timers"
    private const val KEY = "all"
    private const val MOST = 24
}
