package com.lumera.app.os

/**
 * Finding a game by what was typed, for the game view's Search (plain Kotlin, no Android): a name
 * that starts so first, then one whose words start with the words typed, then its initials
 * ("smw" for Super Mario World, "loz" for The Legend of Zelda), then one that holds it anywhere.
 */
object GameFind {
    /** [s] as names are matched: lower case, accents off, every mark a space ("Pokémon: Red" → "pokemon red"). */
    fun plain(s: String): String {
        val bare = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(MARKS, "")
        return bare.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").trim().replace(SPACES, " ")
    }

    /** How well [title] answers [typed], lower first (0 to 3), or null where it doesn't. */
    fun rank(title: String, typed: String): Int? {
        val q = plain(typed)
        if (q.isEmpty()) return 0
        val t = plain(title)
        if (t.startsWith(q)) return 0
        val words = t.split(' ')
        if (q.split(' ').all { part -> words.any { it.startsWith(part) } }) return 1
        if (q.length >= 3 && ' ' !in q && q in words.joinToString("") { it.take(1) }) return 2
        if (q.replace(" ", "") in t.replace(" ", "")) return 3
        return null
    }

    /** The items of [items] whose [title] answers [typed], the best first, then by name; every one by name for nothing typed. */
    fun <T> find(items: List<T>, typed: String, title: (T) -> String): List<T> =
        items.mapNotNull { item -> rank(title(item), typed)?.let { r -> Triple(item, r, plain(title(item))) } }
            .sortedWith(compareBy({ it.second }, { it.third }))
            .map { it.first }

    private val MARKS = Regex("\\p{M}+")
    private val SPACES = Regex(" +")
}
