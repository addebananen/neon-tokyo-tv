package com.lumera.app.livetv

/**
 * When a recording is, in the guide's words: "Tonight" (still to come today from 17:00), "Today"
 * (before it, or already past),
 * "Tomorrow", "Yesterday", the weekday within the week, else [far] ("Thu 31 Dec").
 */
// [lateNight]: tomorrow's small hours (to 05:00) are tonight's, "Tonight 00:17": at 21:30
// "Tomorrow 00:17" read as tomorrow evening, critic film round 40
internal fun osDayWord(at: Long, now: Long, far: java.text.SimpleDateFormat, zone: java.util.TimeZone = java.util.TimeZone.getDefault(), lateNight: Boolean = true): String {
    val day = { t: Long -> java.util.Calendar.getInstance(zone).apply { timeInMillis = t; set(java.util.Calendar.HOUR_OF_DAY, 12); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis }
    val gap = Math.round((day(at) - day(now)) / 86_400_000.0).toInt()
    val hour = java.util.Calendar.getInstance(zone).apply { timeInMillis = at }.get(java.util.Calendar.HOUR_OF_DAY)
    return when {
        // (the small hours are today's: "Tonight 02:13" beside "Today 05:13" in one list read as
        // two days, critic film round 29)
        // (and "Tonight" only for what is still to come: a kept recording from 19:07 said
        // "Tonight" where Watched lately said "Today" of the same evening, critic film round 39)
        gap == 0 -> if (hour >= 17 && at >= now) "Tonight" else "Today"
        gap == 1 && lateNight && hour < 5 -> "Tonight"
        gap == 1 -> "Tomorrow"
        gap == -1 -> "Yesterday"
        gap in -6..6 -> java.text.SimpleDateFormat("EEE", java.util.Locale.ENGLISH).apply { timeZone = zone }.format(java.util.Date(at))
        else -> far.apply { timeZone = zone }.format(java.util.Date(at))
    }
}

/** The day of [at] when it is not [now]'s ("Tomorrow", "Sat"), else null: the guide moved on past midnight says it. */
internal fun osOtherDayWord(at: Long, now: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): String? =
    osDayWord(at, now, java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.ENGLISH), zone, lateNight = false).takeUnless { it == "Today" || it == "Tonight" }

/**
 * The guide's own day word for [at]: as [osOtherDayWord], but tomorrow's small hours (to 05:00)
 * are "Tonight", as Coming up, Recordings and the menus say them: the ruler's "Tomorrow · from
 * 00:00" stood beside "Tonight 01:28" for the same hours, critic film round 41.
 */
internal fun osGuideDayWord(at: Long, now: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): String? {
    val other = osOtherDayWord(at, now, zone)
    if (other != "Tomorrow") return other
    return if (osDayWord(at, now, java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.ENGLISH), zone) == "Tonight") "Tonight" else other
}

/** A place in a recording as a clock: "12:30", "1:02:30". */
internal fun clockOf(ms: Long): String {
    val s = (ms / 1000L).coerceAtLeast(0L)
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(java.util.Locale.ROOT, h, m, sec) else "%d:%02d".format(java.util.Locale.ROOT, m, sec)
}
