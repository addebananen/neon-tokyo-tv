package com.lumera.app.assist

import java.text.Normalizer

/**
 * Which name was meant by what was heard. The ears write a name they do not know the way it
 * sounds in the language spoken ("inte ställar" for Interstellar, "äldenring" for Elden Ring), so
 * names are compared by their letters and by their sound, spaces not counted, and an English
 * vowel a Swede hears as another is a small slip, not a whole one.
 */
object SoundAlike {
    data class Hit<T>(val item: T, val score: Float)

    private val marks = Regex("\\p{Mn}+")
    private val gaps = Regex("[^a-z0-9]+")
    private val roman = mapOf("ii" to "2", "iii" to "3", "iv" to "4", "vi" to "6", "vii" to "7", "viii" to "8", "ix" to "9", "xi" to "11", "xii" to "12", "xiii" to "13", "xiv" to "14", "xv" to "15", "xvi" to "16")
    private val said = listOf(
        "ett" to "1", "one" to "1", "två" to "2", "two" to "2", "tre" to "3", "three" to "3", "fyra" to "4", "four" to "4", "fem" to "5", "five" to "5", "sex" to "6", "six" to "6",
        "sju" to "7", "seven" to "7", "åtta" to "8", "eight" to "8", "nio" to "9", "nine" to "9", "tio" to "10", "ten" to "10"
    ).toMap()
    private val small = setOf("the", "a", "an", "den", "det", "de", "en", "ett", "filmen", "serien", "spelet", "film", "series", "movie", "game", "part", "del")

    private fun tokens(text: String): List<String> {
        val t = text.lowercase().replace("&", " and ").replace("å", "å")
        return t.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.map { w -> said[w] ?: roman[w] ?: w }.flatMap { w ->
            // ("2049" said as "twenty forty nine" is left to the sound; "tjugotjugo" too)
            listOf(fold(w))
        }.filter { it.isNotEmpty() }
    }

    private fun fold(w: String): String =
        Normalizer.normalize(w.replace('ø', 'o').replace("æ", "ae").replace("ß", "ss"), Normalizer.Form.NFD).replace(marks, "").replace(gaps, "")

    /** How it sounds, in few letters. */
    internal fun sound(word: String): String {
        var s = word
        listOf(
            "stj" to "S", "sch" to "S", "skj" to "S", "sh" to "S", "sj" to "S", "tion" to "Son", "ch" to "S", "ph" to "f", "gh" to "", "wh" to "v", "ck" to "k", "qu" to "kv", "th" to "t",
            "x" to "ks", "z" to "s", "w" to "v", "q" to "k", "oo" to "u", "ee" to "i", "ea" to "i", "ie" to "i", "ou" to "u", "ai" to "e", "ay" to "e", "ey" to "i", "y" to "i", "dg" to "j"
        ).forEach { (a, b) -> s = s.replace(a, b) }
        s = s.replace(Regex("c(?=[eiy])"), "s").replace('c', 'k').replace(Regex("(.)\\1+"), "$1")
        return if (s.length > 3) s.removeSuffix("e") else s
    }

    private const val VOWELS = "aeiou"
    private val near = listOf("dt", "bp", "gk", "vf", "sS", "mn", "gj", "kS", "lr").flatMap { listOf(it[0] to it[1], it[1] to it[0]) }.toSet()

    private fun swap(a: Char, b: Char): Float = when {
        a == b -> 0f
        a in VOWELS && b in VOWELS -> 0.45f
        (a to b) in near -> 0.5f
        else -> 1f
    }

    private fun slips(a: String, b: String): Float {
        val d = FloatArray(b.length + 1)
        for (j in 1..b.length) d[j] = d[j - 1] + if (b[j - 1] in VOWELS) 0.7f else 1f
        for (i in 1..a.length) {
            var diagonal = d[0]
            val out = if (a[i - 1] in VOWELS) 0.7f else 1f
            d[0] += out
            for (j in 1..b.length) {
                val up = d[j]
                d[j] = minOf(d[j] + out, d[j - 1] + if (b[j - 1] in VOWELS) 0.7f else 1f, diagonal + swap(a[i - 1], b[j - 1]))
                diagonal = up
            }
        }
        return d[b.length]
    }

    private fun alike(a: String, b: String): Float = if (a.isEmpty() || b.isEmpty()) 0f else 1f - slips(a, b) / maxOf(a.length, b.length)

    /** A name ready to be compared: itself, and without what comes after a colon or its "The". */
    class Name internal constructor(internal val forms: List<Triple<String, String, Float>>)

    fun name(text: String): Name {
        val whole = tokens(text)
        val short = whole.filterNot { it in small }.ifEmpty { whole }
        val head = tokens(text.substringBefore(": ").substringBefore(" - ").substringBefore(" – ").substringBefore(" ("))
        val tail = text.substringAfter(": ", "").let(::tokens).filterNot { it in small }
        // ("2049" is said "twenty forty nine", and written so by the ears)
        val years = text.split(' ').let { w -> if (w.any { SpeechText.year(it) != null }) tokens(w.joinToString(" ") { SpeechText.year(it) ?: it }) else null }
        return Name(listOfNotNull(
            whole to 1f,
            years?.let { it to 1f },
            (short to 0.99f).takeIf { short != whole },
            (head.filterNot { it in small }.ifEmpty { head } to 0.95f).takeIf { head != whole && head.isNotEmpty() },
            (tail to 0.9f).takeIf { tail.joinToString("").length >= 6 }
        ).map { (t, w) -> Triple(t.joinToString(""), t.joinToString("") { sound(it) }, w) }.distinct())
    }

    /** 0..1, how well [name] fits what was heard. */
    fun fit(name: Name, heard: Name): Float {
        var best = 0f
        for ((a, sa, wa) in name.forms) for ((b, sb, wb) in heard.forms.take(3)) {
            // (too different in length to be worth the work: thousands of names a sentence)
            val longest = maxOf(a.length, b.length)
            if (kotlin.math.abs(a.length - b.length) > longest * 0.45f) continue
            best = maxOf(best, maxOf(alike(a, b), alike(sa, sb) * 0.98f) * wa * wb)
            if (best >= 0.999f) return best
        }
        return best
    }

    /** What a score must reach: a short name has to be nearer, or "Up" and "It" answer to everything. */
    fun enough(heard: String): Float = when (tokens(heard).joinToString("").length) {
        in 0..3 -> 0.95f
        in 4..5 -> 0.84f
        in 6..8 -> 0.78f
        else -> 0.72f
    }

    /** The best of [items] for what was heard, or null when none is near enough; [worth] breaks a near tie (0..1). */
    fun <T> best(items: Iterable<T>, heard: String, worth: (T) -> Float = { 0f }, name: (T) -> String): Hit<T>? = hits(items, heard, worth, name).firstOrNull()

    fun <T> hits(items: Iterable<T>, heard: String, worth: (T) -> Float = { 0f }, name: (T) -> String): List<Hit<T>> {
        if (heard.isBlank()) return emptyList()
        val h = name(heard)
        val floor = enough(heard)
        return items.mapNotNull { item -> fit(name(name(item)), h).takeIf { it >= floor }?.let { Hit(item, it) } }
            .sortedByDescending { it.score + 0.03f * worth(it.item) }
    }
}
