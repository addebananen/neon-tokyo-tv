package com.lumera.app.livetv

/**
 * Neon Tokyo OS: a film's or series' next airing on the household's channels, by its name, so its
 * page can say "On TV Fri 21:00 · Cinema Blue" (the Apple TV app and Google TV join the guide to
 * the catalog, critic film round 33): on now or the soonest to come in the guide's hours.
 */
internal fun osTvAiring(
    channels: List<IptvChannel>,
    guide: Map<String, List<Programme>>,
    name: String,
    now: Long
): Pair<IptvChannel, Programme>? {
    val key = osTitleKey(name)
    if (key.length < 3) return null
    val first = key[0]
    var best: Pair<IptvChannel, Programme>? = null
    for (c in channels) {
        val shows = guide[c.epgId] ?: continue
        for (p in shows) {
            // (the soonest first, and its first letter before its whole name: a big service's guide
            // has hundreds of thousands of programmes)
            if (p.stop <= now || (best != null && p.start >= best.second.start)) continue
            if (!mayBegin(p.title, first) || osTitleKey(p.title) != key) continue
            best = c to p
        }
    }
    return best
}

/** Whether [title]'s [osTitleKey] can begin with [first]: a quick look, never no where the key would. */
internal fun mayBegin(title: String, first: Char): Boolean {
    for (ch in title) {
        val c = ch.lowercaseChar()
        if (c in 'a'..'z' || c in '0'..'9') return c == first
        if (c == '&') return first == 'a'
        // (a year first is left out of the key)
        if (c == '(') return true
    }
    return false
}

private val keyYear = Regex("""\((19|20)\d\d\)""")
private val keyBreaks = Regex("[^a-z0-9]+")

/** A name as two listings both write it: "Dune: Part Two" and "DUNE - Part Two (2024)" alike. */
internal fun osTitleKey(name: String): String =
    name.lowercase()
        .replace(keyYear, " ")
        .replace("&", " and ")
        .replace(keyBreaks, " ")
        .trim()

/** When an airing is, as a page says it: "21:00" today, "Tomorrow 21:00", "Fri 21:00". */
internal fun osAiringWhen(start: Long, now: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): String {
    val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).apply { timeZone = zone }.format(java.util.Date(start))
    // (by the TV day: "Tonight 00:17" as the page's Will record says it, not "Tomorrow 00:17",
    // critic film round 42)
    val day = osGuideDayWord(start, now, zone)
    return if (day == null) clock else "$day $clock"
}

/**
 * How long until an airing, as every menu's airing line ends: "in 38 min", "in 1 h 7 min", "in
 * 3 h"; null once it has begun or a day or more away, where its day says it (critic film round
 * 52: one menu said "in 39 min", two said nothing).
 */
/**
 * A countdown's words ("2 h 39 min", after "in ") stepped to the nearest half hour, "2½ h", where a
 * line has no room for the minutes: never more than 15 min off, where whole hours rounded down
 * read 39 min sooner than the exact one shown later (critic film round 57). Null when there are
 * no minutes to step ("38 min", "3 h").
 */
internal fun osHalfHours(words: String): String? {
    val m = Regex("""^(\d+) h (\d+) min$""").find(words) ?: return null
    val total = m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()
    val halves = (total + 15) / 30
    val h = halves / 2
    return if (halves % 2 == 1) "${h}\u00BD h" else "$h h"
}

internal fun osStartsIn(start: Long, now: Long): String? {
    if (start <= now) return null
    // (whole minutes up, as the time left is counted)
    val wait = ((start - now + 59_999L) / 60_000L).coerceAtLeast(1L)
    if (wait >= 24 * 60L) return null
    return if (wait >= 60L) "in ${wait / 60} h ${wait % 60} min".replace(" 0 min", "") else "in $wait min"
}

/**
 * [osStartsIn] as every line and head shows it: minutes under an hour, the nearest half hour above
 * it ("in 38 min", "in 1 h", "in 2½ h"). One countdown everywhere: the title page's record menu and
 * the channel menu's NEXT head still said "in 1 h 6 min" where Coming up, Recordings and the AGAIN
 * lines said halves, critic film round 61.
 */
internal fun osStartsInHalf(start: Long, now: Long): String? =
    osStartsIn(start, now)?.let { w -> "in " + w.removePrefix("in ").let { osHalfHours(it) ?: it } }
