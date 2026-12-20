package com.lumera.app.os

import java.text.Normalizer

/**
 * Neon Tokyo OS: how the one search matches a name (an app, a game) to what was typed, the same
 * way everywhere. Case, accents and marks don't count ("pokemon" finds "Pokémon", "zelda link"
 * finds "The Legend of Zelda: A Link to the Past"). The best fits come first: the name starts
 * with it, then every word typed starts a word of the name. The middle of a word finds nothing
 * ("flix" is not Netflix), as the app line has always had it.
 */
object OneSearch {
    private val marks = Regex("\\p{Mn}+")
    private val gaps = Regex("[^\\p{L}\\p{N}]+")

    /** "Pokémon: Let's Go!" -> ["pokemon", "let", "s", "go"]. */
    internal fun words(text: String): List<String> =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "").lowercase().split(gaps).filter { it.isNotEmpty() }

    /** How well [name] fits [query]: 0 best, 1 next, null not at all. Under two letters nothing fits. */
    fun fit(name: String, query: String): Int? {
        val q = words(query)
        if (q.joinToString("").length < 2) return null
        val n = words(name)
        if (n.isEmpty()) return null
        val whole = n.joinToString(" ")
        val typed = q.joinToString(" ")
        if (whole.startsWith(typed)) return 0
        // Each word typed starts one of the name's words, in the order typed
        var from = 0
        val inOrder = q.all { w ->
            val at = (from until n.size).firstOrNull { n[it].startsWith(w) } ?: return@all false
            from = at + 1
            true
        }
        return if (inOrder) 1 else null
    }

    /** The items that fit [query], best first (a shorter name first among equals), at most [most]. */
    fun <T> best(items: List<T>, query: String, most: Int, name: (T) -> String): List<T> =
        items.mapNotNull { item -> fit(name(item), query)?.let { it to item } }
            .sortedWith(compareBy({ it.first }, { name(it.second).length }))
            .map { it.second }
            .distinctBy { name(it).lowercase() }
            .take(most)
}
