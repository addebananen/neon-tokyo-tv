package com.lumera.app.youtube

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Neon Tokyo OS: how long one's evenings with YouTube are, by the day of the week, from what was
 * watched on this TV and when ([LocalResume]). After six of them Home leads with something that fits
 * in one like tonight's, says so ("Thursday, about 40 min"), and "Play something" deals such first.
 * It takes nothing away: what is longer still stands in the rows (looks critic round 76, "it knows me").
 */
internal object YtUsual {
    /** One evening like this one: its [day] by name, and about how many minutes. */
    data class Evening(val day: String, val minutes: Int) {
        val word: String get() = "$day, about " + if (minutes >= 90) "${minutes / 60}" + (if (minutes % 60 >= 30) "\u00BD" else "") + " h" else "$minutes min"
        val ms: Long get() = minutes * MINUTE
        /** Whether [v] fills such an evening without running over: at least a third of it. */
        fun fits(v: YtVideo): Boolean = v.durationMs in ms / 3..ms + ms / 8
    }

    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE
    private const val DAY = 24 * HOUR
    /** An evening runs from five in the afternoon till four in the night. */
    private const val FROM = 17
    private const val TO = 4
    private const val WEEKS = 8
    const val ENOUGH = 6

    /** What an evening's length is rounded to. */
    private val STEPS = listOf(20, 30, 40, 60, 90, 120, 150, 180)

    /** The evening [t] falls in, as a day's number (null: it isn't evening). The night's hours are the day before's. */
    private fun evening(t: Long, zone: TimeZone): Long? {
        val local = t + zone.getOffset(t)
        val hour = (Math.floorMod(local, DAY) / HOUR).toInt()
        return if (hour >= FROM) Math.floorDiv(local, DAY) else if (hour < TO) Math.floorDiv(local, DAY) - 1 else null
    }

    /**
     * [now]'s evening as they usually are, of what was [seen]: when each was last watched, and how much
     * of it. Its own day of the week when there are three of those, else all of them together. Null by
     * day, and until there are [ENOUGH].
     */
    fun of(seen: List<Pair<Long, Long>>, now: Long, zone: TimeZone = TimeZone.getDefault()): Evening? {
        val tonight = evening(now, zone) ?: return null
        val by = HashMap<Long, Long>()
        seen.forEach { (at, ms) ->
            if (at !in now - WEEKS * 7 * DAY..now || ms <= 0L) return@forEach
            evening(at, zone)?.takeIf { it < tonight }?.let { by.merge(it, minOf(ms, 4 * HOUR), Long::plus) }
        }
        // (a glance isn't an evening)
        val all = by.filterValues { it >= 10 * MINUTE }
        if (all.size < ENOUGH) return null
        val same = all.filterKeys { Math.floorMod(it - tonight, 7L) == 0L }.values
        val of = (if (same.size >= 3) same else all.values).sorted()
        val middle = of[of.size / 2] / MINUTE
        val minutes = STEPS.minBy { kotlin.math.abs(it - middle) }
        return Evening(SimpleDateFormat("EEEE", Locale.ENGLISH).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(tonight * DAY + 12 * HOUR)), minutes)
    }
}
