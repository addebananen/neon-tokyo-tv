package com.lumera.app.os

/**
 * The OS speaks English everywhere (Adrian, 2026-12-16); the Google TV app keeps its Swedish.
 * NeonOs.active is a build constant, so each call folds to one string; the English with its
 * apostrophes typeset (didn’t, apps’).
 */
fun osEn(sv: String, en: String): String = if (NeonOs.active) en.replace('\'', '\u2019') else sv

private val BoxWord = Regex("""\b([Tt]he |[Aa] |[Yy]our |[Tt]his )?[Bb]ox(es|’s|'s)?\b""")

/**
 * The OS's words for the SK3 ("the box") said as the TV in the Google TV app's OS look
 * (NeonOs.lite): "Restart the box" on a TCL is "Restart the TV". The SK3 keeps its own words.
 */
fun osTv(text: String): String = if (!NeonOs.lite) text else BoxWord.replace(text) { m ->
    val tail = when (m.groupValues[2]) { "es" -> "s"; "" -> ""; else -> "’s" }
    m.groupValues[1] + "TV" + tail
}

/**
 * A row or list name in the OS's own words: "films", never "movies" (a catalog's own name,
 * "Popular movies", stood over "Film" facts and the search's "Popular films", critic film round 3).
 */
fun osListName(name: String): String = if (!NeonOs.active) name else name
    .replace(Regex("""\bMovies\b"""), "Films")
    .replace(Regex("""\bmovies\b"""), "films")
    .replace(Regex("""\bMovie\b"""), "Film")
    .replace(Regex("""\bmovie\b"""), "film")

/**
 * One clock for the whole OS (critic 2026-12-17: Home said 16:44, the player 4:44 PM, YouTube 9:24):
 * always 24 hours, 16:44, as the Today row, the forecast and the hockey times already write it
 * (Neon Tokyo OS is set in Sweden; an English UI with a European clock).
 */
@Suppress("UNUSED_PARAMETER")
fun osClock(context: android.content.Context, millis: Long = System.currentTimeMillis()): String =
    java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(java.util.Date(millis))

/** One date for the whole OS: "Thursday 17 December", day before month, as the panels write "Thu 17 Dec". */
fun osDate(millis: Long = System.currentTimeMillis()): String =
    java.text.SimpleDateFormat("EEEE d MMMM", java.util.Locale.ENGLISH).format(java.util.Date(millis))

/**
 * A line of prose that never ends on one short word alone on its last line (a widow): the last
 * two words are held together by a no-break space. Short lines and long last words are left as
 * they are (round 32 found widows under the theme picker's names and in Settings' notes).
 */
fun String.noWidow(): String {
    val at = lastIndexOf(' ')
    if (at <= 0 || length - at > 13 || count { it == ' ' } < 4) return this
    return substring(0, at) + '\u00A0' + substring(at + 1)
}
