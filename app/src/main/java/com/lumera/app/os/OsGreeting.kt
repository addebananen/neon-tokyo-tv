package com.lumera.app.os

import java.util.Calendar

/**
 * The one greeting the OS says: the wake intro's sign and the first-run welcome's title both
 * come from here, so they can't disagree (round 30: the wake said "Good evening" at 04:58 and
 * the welcome, a minute later, "Good morning").
 *
 * A few days of the year it greets the day itself; otherwise the hour, with a winter afternoon
 * after sunset already an evening. From eleven to five it says what it sees, "Up late": good night
 * is a goodbye, and the TV has just come on (round 63 read "Good evening" at 02:38).
 */
object OsGreeting {
    /** How long a greeting just said stays the one the welcome repeats. */
    private const val HOLD_MS = 15 * 60_000L

    @Volatile private var said: String? = null
    @Volatile private var saidAt = 0L

    /** The greeting for this moment, in sentence case ("Good evening"). */
    fun now(at: Calendar = Calendar.getInstance(), sunset: () -> Double = ::sunsetHour): String {
        val hour = at.get(Calendar.HOUR_OF_DAY)
        val month = at.get(Calendar.MONTH)
        val day = at.get(Calendar.DAY_OF_MONTH)
        return when {
            month == Calendar.DECEMBER && day in 24..26 -> "Merry Christmas"
            month == Calendar.DECEMBER && day == 31 && hour >= 18 -> "New Year\u2019s Eve"
            month == Calendar.JANUARY && day == 1 -> "Happy New Year"
            // Midsummer Eve: the Friday from 19 to 25 June
            month == Calendar.JUNE && day in 19..25 &&
                at.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY -> "Happy Midsummer"
            hour in 5..11 -> "Good morning"
            // (once the sun has set, a winter afternoon from four is an evening: round 22 read
            // "Good afternoon" over "Clear night" at 17:25; a look held for a test has no sunset)
            hour in 16..17 && runCatching {
                val set = sunset()
                set > 12.0 && hour + at.get(Calendar.MINUTE) / 60.0 > set
            }.getOrDefault(false) -> "Good evening"
            hour in 12..17 -> "Good afternoon"
            hour in 18..22 -> "Good evening"
            else -> "Up late"
        }
    }

    /**
     * The wake says its greeting, to [name] when it knows who wakes it ("Good evening, Adrian"):
     * kept, so the welcome after it says the same.
     */
    fun say(name: String? = null): String = now().let { if (name.isNullOrBlank()) it else "$it, $name" }
        .also { said = it; saidAt = System.currentTimeMillis() }

    /** The greeting the wake said a moment ago, else this moment's. */
    fun again(): String {
        val kept = said
        val age = System.currentTimeMillis() - saidAt
        return if (kept != null && age in 0..HOLD_MS) kept else now()
    }

    private fun sunsetHour(): Double = com.lumera.app.launcher.glass.DeepBlueTide.turn().set
}
