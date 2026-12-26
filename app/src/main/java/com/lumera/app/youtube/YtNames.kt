package com.lumera.app.youtube

/** What YouTube marks a card with: never a channel's name. */
private val CARD_MARKS = setOf("CC", "4K", "8K", "HD", "HDR", "LIVE", "NEW", "VR180", "360\u00B0")

/**
 * Neon Tokyo OS: the channel's name alone from a search, live or browse item whose "author" is
 * the whole byline ("Name • 1.2M views • 3 days ago"): the views and age went into the player's
 * header, History and the artist lookups as the name (function critic round 35). Parts after the
 * first are dropped only when they carry a number, so a name with a dot of its own stays whole.
 */
internal fun bylineName(author: String): String {
    val all = author.unmarked().split(" \u2022 ", " \u00B7 ", "\u2022", " | ").map { it.trim() }.filter { it.isNotEmpty() }
    // (what a card is marked with stands before the name in some answers: a show's page was "CC"'s; critics, round 47)
    val parts = all.dropWhile { it in CARD_MARKS }
    if (parts.size < 2) return if (parts.size == all.size) author else parts.firstOrNull().orEmpty()
    // (and its @handle, or the name said once more: Home led with "Name • @name", run 766's m-132)
    return if (parts.drop(1).all { p -> p.any { it.isDigit() } || p.startsWith("@") || p.equals(parts.first(), true) || p.contains("watching", true) || p.contains("ago", true) }) parts.first() else if (parts.size == all.size) author else parts.joinToString(" \u2022 ")
}

/**
 * Neon Tokyo OS: a text without the unseen marks YouTube sets round a handle, for writing that
 * runs from right to left: with one before its @ a handle was not known as one.
 */
internal fun String.unmarked(): String = if (none(::isMark)) this else filterNot(::isMark)

private fun isMark(c: Char): Boolean = c in '\u200E'..'\u200F' || c in '\u202A'..'\u202E' || c in '\u2066'..'\u2069' || c == '\uFEFF'
