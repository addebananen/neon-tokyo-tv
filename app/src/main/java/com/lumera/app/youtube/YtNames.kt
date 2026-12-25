package com.lumera.app.youtube

/**
 * Neon Tokyo OS: the channel's name alone from a search, live or browse item whose "author" is
 * the whole byline ("Name • 1.2M views • 3 days ago"): the views and age went into the player's
 * header, History and the artist lookups as the name (function critic round 35). Parts after the
 * first are dropped only when they carry a number, so a name with a dot of its own stays whole.
 */
internal fun bylineName(author: String): String {
    val parts = author.unmarked().split(" \u2022 ", " \u00B7 ", "\u2022", " | ").map { it.trim() }.filter { it.isNotEmpty() }
    if (parts.size < 2) return author
    // (and its @handle, or the name said once more: Home led with "Name • @name", run 766's m-132)
    return if (parts.drop(1).all { p -> p.any { it.isDigit() } || p.startsWith("@") || p.equals(parts.first(), true) || p.contains("watching", true) || p.contains("ago", true) }) parts.first() else author
}

/**
 * Neon Tokyo OS: a text without the unseen marks YouTube sets round a handle, for writing that
 * runs from right to left: with one before its @ a handle was not known as one.
 */
internal fun String.unmarked(): String = if (none(::isMark)) this else filterNot(::isMark)

private fun isMark(c: Char): Boolean = c in '\u200E'..'\u200F' || c in '\u202A'..'\u202E' || c in '\u2066'..'\u2069' || c == '\uFEFF'
