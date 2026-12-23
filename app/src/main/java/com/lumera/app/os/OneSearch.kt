package com.lumera.app.os

import java.text.Normalizer

/**
 * Neon Tokyo OS: how the one search matches a name (an app, a game) to what was typed, the same
 * way everywhere. Case, accents and marks don't count ("pokemon" finds "Pokémon", "zelda link"
 * finds "The Legend of Zelda: A Link to the Past"). The best fits come first: the name starts
 * with it, then every word typed starts a word of the name, then the same with one slip in a
 * word of five letters or more ("netflx", "mraio kart": a letter missed, added, wrong or two
 * swapped, as thumbs on a phone and a remote's keyboard make them). The middle of a word finds
 * nothing ("flix" is not Netflix), as the app line has always had it.
 */
object OneSearch {
    private val marks = Regex("\\p{Mn}+")
    private val gaps = Regex("[^\\p{L}\\p{N}]+")

    /** "Pokémon: Let's Go!" -> ["pokemon", "let", "s", "go"]. */
    internal fun words(text: String): List<String> =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "").lowercase().split(gaps).filter { it.isNotEmpty() }

    // (a name's words folded once, not again on every letter typed: thousands of games and
    // channels, each through the Normalizer per letter, the speed critic, round 9)
    private val folded = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    private fun wordsOf(name: String): List<String> {
        folded[name]?.let { return it }
        if (folded.size > 16_384) folded.clear()
        return words(name).also { folded[name] = it }
    }

    /** How well [name] fits [query]: 0 best, 1 next, 2 with a slip, null not at all. Under two letters nothing fits. */
    fun fit(name: String, query: String): Int? = fitWords(name, words(query))

    private fun fitWords(name: String, q: List<String>): Int? {
        if (q.joinToString("").length < 2) return null
        val n = wordsOf(name)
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
        if (inOrder) return 1
        // The same, with one slip allowed in each word typed of five letters or more
        from = 0
        val nearly = q.all { w ->
            val at = (from until n.size).firstOrNull { n[it].startsWith(w) || (w.length >= 5 && startsNearly(n[it], w)) } ?: return@all false
            from = at + 1
            true
        }
        return if (nearly) 2 else null
    }

    /** Whether [word] starts with [typed] but for one slip: a letter missed, added, wrong, or two swapped. */
    internal fun startsNearly(word: String, typed: String): Boolean =
        (typed.length - 1..typed.length + 1).any { len -> len in 1..word.length && slips(word.substring(0, len), typed) <= 1 }

    /** Optimal string alignment distance (Damerau-Levenshtein without repeats), stopping early past 1. */
    private fun slips(a: String, b: String): Int {
        if (kotlin.math.abs(a.length - b.length) > 1) return 2
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            var v = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, d[i - 2][j - 2] + 1)
            d[i][j] = v
        }
        return d[a.length][b.length]
    }

    /**
     * The items that fit [query], best first (a shorter name first among equals), at most [most].
     * [alive] is asked every 256 items: false (a newer letter typed) ends it with nothing, so
     * quick typing on the phone does not stack up whole passes on the CPU.
     */
    fun <T> best(items: List<T>, query: String, most: Int, alive: () -> Boolean = { true }, name: (T) -> String): List<T> {
        val q = words(query)
        val hits = ArrayList<Pair<Int, T>>()
        for ((i, item) in items.withIndex()) {
            if (i and 255 == 255 && !alive()) return emptyList()
            fitWords(name(item), q)?.let { hits += it to item }
        }
        return hits.sortedWith(compareBy({ it.first }, { name(it.second).length }))
            .map { it.second }
            .distinctBy { name(it).lowercase() }
            .take(most)
    }
}
