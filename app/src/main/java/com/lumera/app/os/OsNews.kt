package com.lumera.app.os

/**
 * Neon Tokyo OS: what a version brought, said as one tells a friend, for Earlier versions. A
 * release's other notes are the commits' own words, and those are written to who builds it.
 *
 * At a turn that leads to a release: write [NOW] anew (one line, under 150 characters, no full
 * stop; neon-os.yml puts it first in the release's notes, and leaves it out if the release before
 * said the very same).
 */
object OsNews {
    const val NOW = "Bluey, who listens and answers, a guided start, games on a lit shelf, and the film on your phone's lock screen"

    /** The line in a release's notes that holds it. */
    const val MARK = "In it: "

    // (the three that went out before their notes had it)
    private val before = mapOf(
        11050L to "The TV's sound in your phone, a door for your guests, and the week on Home as a street",
        10030L to "Your own photos on Home, an album when the box rests, and tickets for what you have seen",
        8940L to "Games that open like a channel, with music of their own, and this way back"
    )

    internal fun of(code: Long?, notes: List<String>): String? =
        notes.firstOrNull { it.startsWith(MARK) }?.removePrefix(MARK)?.trim()?.ifEmpty { null } ?: code?.let(before::get)
}
