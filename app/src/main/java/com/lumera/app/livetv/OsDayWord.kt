package com.lumera.app.livetv

/**
 * When a recording is, in the guide's words: "Tonight" (still to come today from 17:00), "Today"
 * (before it, or already past), "This morning" / "This evening" (ahead of a small-hours now),
 * "Tomorrow", "Yesterday", the weekday within the week, else [far] ("Thu 31 Dec").
 */
// [lateNight]: by the TV day, 05:00 to 05:00: tomorrow's small hours are tonight's, "Tonight
// 00:17" (at 21:30 "Tomorrow 00:17" read as tomorrow evening, critic film round 40); false, the
// calendar's day
internal fun osDayWord(at: Long, now: Long, far: java.text.SimpleDateFormat, zone: java.util.TimeZone = java.util.TimeZone.getDefault(), lateNight: Boolean = true): String {
    val day = { t: Long -> java.util.Calendar.getInstance(zone).apply { timeInMillis = t; set(java.util.Calendar.HOUR_OF_DAY, 12); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis }
    val hourOf = { t: Long -> java.util.Calendar.getInstance(zone).apply { timeInMillis = t }.get(java.util.Calendar.HOUR_OF_DAY) }
    val hour = hourOf(at)
    if (lateNight) {
        // One TV day, 05:00 to 05:00, as a guide's: its small hours are tonight's whether said
        // before midnight or after it ("Tonight 01:08", "Earlier tonight 22:53"): past midnight
        // the calendar turned the same evening into "Yesterday 22:53" and "Today 01:08" while the
        // guide said "Tonight", critic film round 42
        val tvGap = Math.round((day(at - TV_DAY_TURN) - day(now - TV_DAY_TURN)) / 86_400_000.0).toInt()
        val night = hour >= 17 || hour < 5
        val small = hourOf(now) < 5
        return when {
            // (and "Tonight" only for what is still to come: a kept recording from 19:07 said
            // "Tonight" where Watched lately said "Today" of the same evening, critic film round 39)
            tvGap == 0 && night && at >= now -> "Tonight"
            tvGap == 0 && night && small -> "Earlier tonight"
            // (looking back from past 05:00, the calendar's own day: "Today 04:36" for a match on
            // air now, which "Yesterday 04:36" called a day gone, critic film round 47; the evening
            // before is "Last night")
            !small && at < now -> {
                val gap = Math.round((day(at) - day(now)) / 86_400_000.0).toInt()
                when {
                    gap == 0 -> "Today"
                    gap == -1 && hour >= 17 -> "Last night"
                    gap == -1 -> "Yesterday"
                    gap in -6..-2 -> java.text.SimpleDateFormat("EEE", java.util.Locale.ENGLISH).apply { timeZone = zone }.format(java.util.Date(at))
                    else -> far.apply { timeZone = zone }.format(java.util.Date(at))
                }
            }
            tvGap == 0 && small && at < now -> "Yesterday"
            tvGap == 0 -> "Today"
            // (ahead of a small-hours now, the calendar's own day: the morning about to come is
            // "This morning", not the next TV day's "Tomorrow": at 04:26 "Tomorrow 05:04" stood
            // beside "Starts in 38 min", critic film round 46)
            small && at >= now -> {
                val gap = Math.round((day(at) - day(now)) / 86_400_000.0).toInt()
                when {
                    gap == 0 && hour < 12 -> "This morning"
                    gap == 0 && hour < 17 -> "Today"
                    gap == 0 -> "This evening"
                    gap == 1 -> "Tomorrow"
                    gap in 2..6 -> java.text.SimpleDateFormat("EEE", java.util.Locale.ENGLISH).apply { timeZone = zone }.format(java.util.Date(at))
                    else -> far.apply { timeZone = zone }.format(java.util.Date(at))
                }
            }
            tvGap == 1 -> "Tomorrow"
            tvGap == -1 -> "Yesterday"
            tvGap in -6..6 -> java.text.SimpleDateFormat("EEE", java.util.Locale.ENGLISH).apply { timeZone = zone }.format(java.util.Date(at))
            else -> far.apply { timeZone = zone }.format(java.util.Date(at))
        }
    }
    // (the calendar's own day, for the guide moved on past midnight)
    val gap = Math.round((day(at) - day(now)) / 86_400_000.0).toInt()
    return when {
        gap == 0 -> if (hour >= 17 && at >= now) "Tonight" else "Today"
        gap == 1 -> "Tomorrow"
        gap == -1 -> "Yesterday"
        gap in -6..6 -> java.text.SimpleDateFormat("EEE", java.util.Locale.ENGLISH).apply { timeZone = zone }.format(java.util.Date(at))
        else -> far.apply { timeZone = zone }.format(java.util.Date(at))
    }
}

/** Where one TV day turns into the next: 05:00. */
private const val TV_DAY_TURN = 5 * 60 * 60_000L

/** The day of [at] when it is not [now]'s ("Tomorrow", "Sat"), else null: the guide moved on past midnight says it. */
internal fun osOtherDayWord(at: Long, now: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): String? =
    osDayWord(at, now, java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.ENGLISH), zone, lateNight = false).takeUnless { it == "Today" || it == "Tonight" }

/**
 * The guide's own day word for [at]: as [osOtherDayWord], but tomorrow's small hours (to 05:00)
 * are "Tonight", as Coming up, Recordings and the menus say them: the ruler's "Tomorrow · from
 * 00:00" stood beside "Tonight 01:28" for the same hours, critic film round 41.
 */
internal fun osGuideDayWord(at: Long, now: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): String? {
    val word = osDayWord(at, now, java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.ENGLISH), zone)
    val hour = java.util.Calendar.getInstance(zone).apply { timeInMillis = at }.get(java.util.Calendar.HOUR_OF_DAY)
    // (this evening's times stand alone, as before; its small hours say "Tonight")
    return when (word) {
        // (and the hours just ahead of a small-hours now: "Tomorrow · from 06:00" at 04:25,
        // critic film round 46)
        "Today", "Earlier tonight", "This morning", "This evening" -> null
        "Tonight" -> if (hour < 5) "Tonight" else null
        else -> word
    }
}

/** A place in a recording as a clock: "12:30", "1:02:30". */
/** Today's own word for an airing still to come: "This morning" while it is the small hours, else "Today". */
internal fun osTodayWord(at: Long, now: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): String =
    osDayWord(at, now, java.text.SimpleDateFormat("d MMM", java.util.Locale.ENGLISH), zone).takeIf { it == "This morning" } ?: "Today"

internal fun clockOf(ms: Long): String {
    val s = (ms / 1000L).coerceAtLeast(0L)
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(java.util.Locale.ROOT, h, m, sec) else "%d:%02d".format(java.util.Locale.ROOT, m, sec)
}
