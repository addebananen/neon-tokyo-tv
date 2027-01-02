package com.lumera.app.assist

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Finds where in a spoken sentence each of its sounds is: it knows what is said and how each sound
 * sounds in this voice ([table], learned from the voice itself), and lays the one along the other the
 * way that fits best. A few hundredths of a second of work for a sentence, before it is heard.
 */
internal class LipEar(private val table: FloatArray) {
    /** One place on the way through the sentence. */
    private class Node(val slot: Int, val sound: Char, val state: Int, val stays: Boolean, val first: Boolean, val last: Boolean) { var from = IntArray(0); var cost = FloatArray(0)
        /** What another hundredth of it costs: a pause is a pause, not a long t. */
        val stay = if (sound == QUIET || sound == BREATH) 0f else if (sound in "pbtdkg") (if (first) 0.9f else 0.7f) else if (sound in "aäeiyoåuö") 0.15f else if (sound in "sSf") 0.25f else 0.55f }

    /** Where in [x] (at [rate]) each sound of [text] is, in hundredths of a second; null where the two can't be told together. */
    fun hear(x: FloatArray, rate: Int, text: String, swedish: Boolean): List<Lips.Said>? = features(x, rate)?.let { align(it, LipLetters.of(text, swedish)) }

    /** How the lips go for [said] in [x], which will be played [small] times as fast. */
    fun lips(said: List<Lips.Said>, x: FloatArray, rate: Int, small: Float = 1f): Lips {
        val n = (x.size * 100L / rate / small).toInt(); val step = rate / 100f * small
        val loud = FloatArray(n) { i -> var s = 0f; val c = (i * step).toInt(); for (k in c until min(x.size, c + step.toInt())) s += x[k] * x[k]; s }
        val most = (loud.maxOrNull() ?: 0f) + 1e-9f; for (i in loud.indices) loud[i] = (1f + 0.18f * ln(loud[i] / most + 1e-6f)).coerceIn(0f, 1f)
        fun p(t: Int) = (t / small).roundToInt().coerceIn(0, n)
        val s = said.map { Lips.Said(it.sound, p(it.from), p(it.to)) }
        return Lips.of(s, n, loud).also { it.begins = s.firstOrNull { q -> q.sound != QUIET }?.from ?: 0 }
    }

    fun align(f: Array<FloatArray>, slots: List<LipLetters.Slot>, tell: ((state: Int, frame: Int) -> Unit)? = null): List<Lips.Said>? {
        val n = f.size; if (n < 4 || slots.size < 2) return null
        val nodes = ArrayList<Node>()
        // (ends of every slot, with what it costs to have left out those after it)
        var ends: List<Pair<Int, Float>> = listOf(-1 to 0f)
        for ((i, s) in slots.withIndex()) {
            val these = ArrayList<Pair<Int, Float>>()
            for (c in s.either) {
                val st = STATES[c] ?: continue; val least = least(c)
                var before = -1
                for (k in 0 until maxOf(st.size, least)) {
                    val state = st[if (st.size == 1) 0 else k.coerceAtMost(st.lastIndex)]
                    val node = Node(i, c, state, stays = if (st.size == 1) k == least - 1 else true, first = k == 0, last = k == maxOf(st.size, least) - 1)
                    if (k == 0) { node.from = IntArray(ends.size) { ends[it].first }; node.cost = FloatArray(ends.size) { ends[it].second } } else { node.from = intArrayOf(before); node.cost = floatArrayOf(0f) }
                    nodes += node; before = nodes.lastIndex
                }
                these += before to 0f
            }
            val skip = if (s.gap) 0f else if (s.may) 2f else if (s.either[0] in "aäeiyoåuö@") 40f else 22f
            ends = these + ends.map { it.first to it.second + skip }.filter { it.second < 60f }
        }
        val fits = Array(n) { t -> FloatArray(COUNT) { far(f[t], it) } }
        val m = nodes.size; var was = FloatArray(m) { INF }; var now = FloatArray(m); val back = Array(n) { ShortArray(m) }
        for (t in 0 until n) {
            for (j in 0 until m) {
                val node = nodes[j]; var best = INF; var by = -2
                if (t > 0 && node.stays) { val c = was[j] + node.stay; if (c < best) { best = c; by = j } }
                for (k in node.from.indices) { val p = node.from[k]; val c = if (p < 0) (if (t == 0) node.cost[k] else INF) else if (t == 0) INF else was[p] + node.cost[k]; if (c < best) { best = c; by = p } }
                now[j] = if (best >= INF) INF else best + fits[t][node.state]; back[t][j] = by.toShort()
            }
            val x = was; was = now; now = x
        }
        var at = -1; var best = INF
        for ((p, c) in ends) if (p >= 0 && was[p] + c < best) { best = was[p] + c; at = p }
        if (at < 0) return null
        val out = ArrayList<Lips.Said>(); var to = n; var t = n - 1
        while (t >= 0) {
            val node = nodes[at]; tell?.invoke(node.state, t)
            val p = back[t][at].toInt()
            if (p != at && (node.first || p < 0)) { out += Lips.Said(if (node.sound == BREATH) QUIET else node.sound, t, to); to = t }
            if (p < 0) break
            at = p; t--
        }
        return out.reversed()
    }

    private fun far(x: FloatArray, s: Int): Float { val o = s * WIDE * 2; var c = 0f; for (d in 0 until WIDE) { val v = table[o + WIDE + d]; val e = x[d] - table[o + d]; c += e * e / v + ln(v) }; return c * 0.5f }

    companion object {
        const val QUIET = '_'
        /** The air between words, and after the last one. */
        const val BREATH = '~'
        private const val INF = 1e9f
        private const val BANDS = 26
        private const val CEPS = 12
        private const val MOVES = 7
        /** What is known of each hundredth: how loud, its colour, and how both change. */
        const val WIDE = CEPS + 1 + MOVES
        private const val SIZE = 1024
        /** A stop has a silence and then lets go: two places each. */
        val STATES: Map<Char, IntArray> = LinkedHashMap<Char, IntArray>().apply { var n = 0; for (c in "_~aäeiyoåuö@mfvwnlrsSTNhj") put(c, intArrayOf(n++)); for (c in "pbtdkg") put(c, intArrayOf(n++, n++)) }
        val COUNT = STATES.values.sumOf { it.size }
        private fun least(c: Char) = when (c) { in "aäeiyoåuö" -> 4; '@' -> 3; in "pbtdkg" -> 2; in "sSmfn" -> 3; '_', '~' -> 3; else -> 2 }

        private val turn = Array(2) { k -> FloatArray(SIZE / 2) { (if (k == 0) cos(2 * PI * it / SIZE) else -sin(2 * PI * it / SIZE)).toFloat() } }

        /** What is heard each hundredth of a second of [x] at [rate] (44 100: every second sample is enough). */
        fun features(x: FloatArray, rate: Int): Array<FloatArray>? {
            val half = rate > 32_000; val r = if (half) rate / 2 else rate; val n = if (half) x.size / 2 else x.size
            fun s(i: Int) = if (i < 0 || i >= n) 0f else if (half) (x[2 * i] + x[2 * i + 1]) * 0.5f else x[i]
            val frames = (n.toLong() * 100 / r).toInt(); if (frames < 4) return null
            val win = r / 40; val w = FloatArray(win) { (0.5 - 0.5 * cos(2 * PI * it / win)).toFloat() }
            fun mel(h: Double) = 2595 * log10(1 + h / 700)
            fun hz(m: Double) = 700 * (Math.pow(10.0, m / 2595) - 1)
            val edges = DoubleArray(BANDS + 2) { hz(mel(90.0) + (mel(9500.0) - mel(90.0)) * it / (BANDS + 1)) * SIZE / r }
            val re = FloatArray(SIZE); val im = FloatArray(SIZE); val e = FloatArray(BANDS)
            val out = Array(frames) { FloatArray(WIDE) }
            for (t in 0 until frames) {
                re.fill(0f); im.fill(0f); val from = (t * r / 100f + r / 200f).toInt() - win / 2
                for (i in 0 until win) re[i] = (s(from + i) - 0.95f * s(from + i - 1)) * w[i]
                spin(re, im)
                for (b in 0 until BANDS) { var a = 0.0; val lo = edges[b]; val mid = edges[b + 1]; val hi = edges[b + 2]; for (k in max(1, lo.toInt())..hi.toInt().coerceAtMost(SIZE / 2 - 1)) { val g = if (k.toDouble() < mid) (k - lo) / (mid - lo) else (hi - k) / (hi - mid); if (g > 0) a += g * (re[k] * re[k] + im[k] * im[k]) }; e[b] = ln(a + 1e-7).toFloat() }
                var all = 0f; for (v in e) all += v; out[t][0] = all / BANDS
                for (c in 1..CEPS) { var a = 0.0; for (b in 0 until BANDS) a += e[b] * cos(PI * c * (b + 0.5) / BANDS); out[t][c] = (a / sqrt(BANDS / 2.0)).toFloat() }
            }
            // against its own loudest and its own middle: whoever speaks, however loud
            val loudest = out.map { it[0] }.sorted()[(frames * 0.95f).toInt().coerceAtMost(frames - 1)]
            val mean = FloatArray(CEPS + 1); var k = 0
            for (o in out) if (o[0] > loudest - 5f) { k++; for (c in 1..CEPS) mean[c] += o[c] }
            for (o in out) { o[0] = (o[0] - loudest).coerceAtLeast(-9f); for (c in 1..CEPS) o[c] -= mean[c] / max(1, k) }
            for (t in 0 until frames) { val a = out[max(0, t - 2)]; val b = out[minOf(frames - 1, t + 2)]; for (c in 0 until MOVES) out[t][CEPS + 1 + c] = b[c] - a[c] }
            return out
        }

        private fun spin(re: FloatArray, im: FloatArray) {
            var j = 0
            for (i in 1 until SIZE) { var b = SIZE shr 1; while ((j and b) != 0) { j = j xor b; b = b shr 1 }; j = j or b; if (i < j) { val a = re[i]; re[i] = re[j]; re[j] = a; val c = im[i]; im[i] = im[j]; im[j] = c } }
            var l = 2
            while (l <= SIZE) { val h = l / 2; val st = SIZE / l
                var i = 0; while (i < SIZE) { for (k in 0 until h) { val c = turn[0][k * st]; val s = turn[1][k * st]; val a = re[i + k + h] * c - im[i + k + h] * s; val b = re[i + k + h] * s + im[i + k + h] * c; re[i + k + h] = re[i + k] - a; im[i + k + h] = im[i + k] - b; re[i + k] += a; im[i + k] += b }; i += l }
                l *= 2 }
        }
    }
}
