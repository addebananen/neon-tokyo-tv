package com.lumera.app.os

/** The last time a game was played, as its kept pictures tell it (plain Kotlin, no Android). */
object GameEvenings {
    /** Pictures this far apart (ms) are of two different times. */
    private const val APART = 4 * 3_600_000L

    /** Of [at] (when each was kept), the [most] latest of the last time together, the oldest of them first, as places in [at]. */
    fun last(at: List<Long>, most: Int = 3): List<Int> {
        val order = at.indices.sortedByDescending { at[it] }
        val run = order.zipWithNext().takeWhile { (a, b) -> at[a] - at[b] < APART }.map { it.second }
        return (order.take(1) + run).take(most).reversed()
    }

    /** "This evening", "Yesterday afternoon", "Tuesday evening", "12 Dec": when that was ([zoneOffsetMs]: the box's time zone). A night belongs to the evening before it. */
    fun said(at: Long, now: Long, zoneOffsetMs: Long = 0L): String {
        val day = 86_400_000L
        val local = at + zoneOffsetMs
        val hour = Math.floorMod(local, day) / 3_600_000L
        val part = when (hour) { in 5..11 -> "morning"; in 12..16 -> "afternoon"; else -> "evening" }
        fun dayOf(t: Long) = Math.floorDiv(t + zoneOffsetMs - 5 * 3_600_000L, day)
        val that = dayOf(at)
        return when (dayOf(now) - that) {
            in Long.MIN_VALUE..0L -> "This $part"
            1L -> "Yesterday $part"
            in 2L..6L -> "${listOf("Thursday", "Friday", "Saturday", "Sunday", "Monday", "Tuesday", "Wednesday")[Math.floorMod(that, 7L).toInt()]} $part"
            else -> RetroSaveFiles.whenSaid(at, now + 7 * day, zoneOffsetMs)
        }
    }
}
