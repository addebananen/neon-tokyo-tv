package com.lumera.app.assist

/**
 * How likely the next letter is after the ones before it, learned in a second from the sentences
 * the box knows ([SpeechText]). By letters, not words, so it does not matter in which pieces the
 * ears write a word, and a word it never saw costs only a little ([floor]).
 *
 * Counts of every run of up to [ORDER] letters in one flat table (no object per entry: a million
 * of them), smoothed from the short runs to the long ones (Witten-Bell).
 */
class SpeechLm(lines: List<String>) {
    private var mask: Int
    private var keys: LongArray
    private var count: IntArray
    private var kinds: ShortArray
    var size = 0; private set

    init {
        var bits = 18
        keys = LongArray(1 shl bits); count = IntArray(1 shl bits); kinds = ShortArray(1 shl bits); mask = (1 shl bits) - 1
        for (l in lines) {
            val x = "^$l$"
            for (i in 1 until x.length) {
                // (the run before this letter, grown backwards, and the same with the letter on it)
                var before = 0L; var with = x[i].code.toLong() + 1; var power = B
                for (n in 0 until ORDER) {
                    if (n > i) break
                    if (n > 0) { val c = x[i - n].code.toLong() + 1; before += c * POW[n - 1]; with += c * power; power *= B }
                    val g = at(key(with, n + 1))
                    val isNew = count[g] == 0
                    count[g]++
                    val h = at(key(before, n) xor CONTEXT)
                    count[h]++
                    if (isNew && kinds[h] < Short.MAX_VALUE) kinds[h]++
                    if (size * 10 > keys.size * 6) { bits++; grow(bits) }
                }
            }
        }
    }

    private fun key(h: Long, n: Int): Long { var k = (h + n * -0x61c8864680b583ebL); k = (k xor (k ushr 30)) * -0x40a7b892e31b1a47L; k = (k xor (k ushr 27)) * -0x6b2fb644ecceee15L; k = k xor (k ushr 31); return if (k == 0L) 1L else k }

    /** Where [k] is, or will be. */
    private fun at(k: Long): Int {
        var i = (k ushr 7).toInt() and mask
        while (true) {
            val x = keys[i]
            if (x == k) return i
            if (x == 0L) { keys[i] = k; size++; return i }
            i = (i + 1) and mask
        }
    }

    private fun find(k: Long): Int {
        var i = (k ushr 7).toInt() and mask
        while (true) { val x = keys[i]; if (x == k) return i; if (x == 0L) return -1; i = (i + 1) and mask }
    }

    private fun grow(bits: Int) {
        val ok = keys; val oc = count; val ou = kinds
        keys = LongArray(1 shl bits); count = IntArray(1 shl bits); kinds = ShortArray(1 shl bits); mask = (1 shl bits) - 1; size = 0
        for (i in ok.indices) if (ok[i] != 0L) { val j = at(ok[i]); count[j] = oc[i]; kinds[j] = ou[i] }
    }

    /** log p([next] | [text]), [text] begun with '^'. */
    fun score(text: CharSequence, next: Char): Float {
        var q = FLOOR
        var before = 0L; var with = next.code.toLong() + 1; var power = B
        val len = text.length
        for (n in 0 until ORDER) {
            if (n > len) break
            if (n > 0) { val c = text[len - n].code.toLong() + 1; before += c * POW[n - 1]; with += c * power; power *= B }
            val h = find(key(before, n) xor CONTEXT)
            if (h < 0) break
            val g = find(key(with, n + 1))
            val u = kinds[h].toDouble()
            q = ((if (g < 0) 0 else count[g]) + u * q) / (count[h] + u)
        }
        return kotlin.math.ln(q).toFloat()
    }

    private companion object {
        const val ORDER = 9
        const val FLOOR = 1.0 / 60
        const val B = 0x5851F42D4C957F2DL
        const val CONTEXT = 0x2545F4914F6CDD1DL
        val POW = LongArray(ORDER + 1).also { it[0] = 1; for (i in 1..ORDER) it[i] = it[i - 1] * B }
    }
}
