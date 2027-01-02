package com.lumera.app.assist

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/** How the mouth stands at one moment. [wide]: -1 drawn together to a small ring, 1 pulled out to the sides. */
internal class MouthShape(var open: Float = 0f, var wide: Float = 0f, var press: Float = 0f, var teeth: Float = 0f, var tongue: Float = 0f)

/**
 * What its mouth does while it says one sentence, a hundred times a second: read off the very sound
 * that is played ([LipEar] finds where in it each letter is said), so m, b and p close, o draws
 * together and i pulls out on the moment they are heard.
 */
internal class Lips(private val x: ByteArray) {
    val seconds get() = x.size / EACH / 100f
    fun pack() = x
    /** The same from its [n]th hundredth on. */
    fun from(n: Int) = Lips(x.copyOfRange((n * EACH).coerceAtMost(x.size), x.size))
    /** The mouth [t] seconds in, into [m]. */
    fun at(t: Float, m: MouthShape) {
        val n = x.size / EACH; val f = t * 100f
        if (n == 0 || f < 0f || f > n + 4) { m.open = 0f; m.wide = 0f; m.press = 0f; m.teeth = 0f; m.tongue = 0f; return }
        val i = f.toInt().coerceIn(0, n - 1); val j = (i + 1).coerceAtMost(n - 1); val k = (f - i).coerceIn(0f, 1f)
        fun v(c: Int) = (x[i * EACH + c] * (1 - k) + x[j * EACH + c] * k) / 100f
        m.open = v(0); m.wide = v(1); m.press = v(2); m.teeth = v(3); m.tongue = v(4)
    }

    /** A letter's sound, from one hundredth to another. */
    internal class Said(val sound: Char, val from: Int, val to: Int)

    /** Where the first sound begins, in hundredths; what is before it is only air. */
    var begins = 0

    companion object {
        private const val EACH = 5
        /** How each sound is made with the lips: open, wide, teeth, tongue, and how much it insists on its opening and on its width. */
        private val MADE: Map<Char, FloatArray> = mapOf(
            'a' to f(1.00f, 0.15f, 0f, 0f, 1f, 0.7f), 'ä' to f(0.78f, 0.40f, 0f, 0f, 1f, 0.8f), 'e' to f(0.50f, 0.60f, 0.15f, 0f, 1f, 0.9f), 'i' to f(0.30f, 1.00f, 0.30f, 0f, 1f, 1.1f),
            'y' to f(0.28f, -0.60f, 0f, 0f, 1f, 1.2f), 'o' to f(0.30f, -1.00f, 0f, 0f, 1f, 1.3f), 'å' to f(0.62f, -0.62f, 0f, 0f, 1f, 1.2f), 'u' to f(0.26f, -0.85f, 0f, 0f, 1f, 1.3f),
            'ö' to f(0.50f, -0.55f, 0f, 0f, 1f, 1.1f), '@' to f(0.38f, 0.05f, 0f, 0f, 0.7f, 0.4f),
            'p' to f(0f, 0f, 0f, 0f, 1.2f, 0.15f), 'b' to f(0f, 0f, 0f, 0f, 1.2f, 0.15f), 'm' to f(0f, 0f, 0f, 0f, 1.2f, 0.15f),
            'f' to f(0.10f, 0.15f, 1f, 0f, 1.3f, 0.4f), 'v' to f(0.10f, 0.10f, 0.9f, 0f, 1.2f, 0.4f), 'w' to f(0.14f, -1.00f, 0f, 0f, 1.1f, 1.3f),
            't' to f(0.20f, 0.10f, 0.35f, 0.4f, 0.6f, 0.15f), 'd' to f(0.22f, 0.10f, 0.25f, 0.5f, 0.6f, 0.15f), 'n' to f(0.22f, 0.10f, 0.15f, 0.7f, 0.6f, 0.15f), 'l' to f(0.36f, 0.10f, 0f, 1f, 0.7f, 0.2f),
            'r' to f(0.30f, 0f, 0.1f, 0.3f, 0.5f, 0.2f), 's' to f(0.13f, 0.40f, 0.9f, 0f, 1.0f, 0.5f), 'S' to f(0.20f, -0.65f, 0.6f, 0f, 1.0f, 1.0f), 'T' to f(0.22f, 0.10f, 0.4f, 1f, 0.9f, 0.3f),
            'k' to f(0.30f, 0f, 0f, 0f, 0.4f, 0.1f), 'g' to f(0.30f, 0f, 0f, 0f, 0.4f, 0.1f), 'N' to f(0.28f, 0f, 0f, 0f, 0.4f, 0.1f), 'h' to f(0.45f, 0f, 0f, 0f, 0.15f, 0.05f), 'j' to f(0.22f, 0.60f, 0.2f, 0f, 0.6f, 0.6f),
            LipEar.QUIET to f(0f, 0f, 0f, 0f, 0.8f, 0.3f)
        )
        private fun f(vararg x: Float) = x
        private fun shuts(c: Char) = c == 'p' || c == 'b' || c == 'm'

        /**
         * The mouth's way through [said], [n] hundredths of a second in all. Each sound pulls at it the
         * harder the nearer it is, as in a mouth that speaks: the lips are round for the o before it is
         * heard. [loud]: how loud it is there, 0..1: what is stressed opens wider.
         */
        fun of(said: List<Said>, n: Int, loud: FloatArray): Lips {
            val x = ByteArray(n * EACH); val b = FloatArray(EACH); val w = FloatArray(EACH)
            var first = 0
            for (i in 0 until n) {
                b.fill(0f); w.fill(0f)
                while (first < said.size && said[first].to < i - 22) first++
                var j = first
                while (j < said.size && said[j].from < i + 26) {
                    val q = said[j++]; val m = MADE[q.sound] ?: continue
                    // (the lips set off earlier than they let go)
                    val off = when { i < q.from -> (q.from - i) / 1.0f; i >= q.to -> (i - q.to + 1) / 0.9f; else -> 0f }
                    val quiet = q.sound == LipEar.QUIET
                    val longer = ((q.to - q.from) / 8f).coerceIn(0.55f, 1.2f)
                    val near = exp(-off / 3.4f) * longer; val far = exp(-off / 5.2f) * longer
                    fun to(c: Int, v: Float, k: Float) { b[c] += v * k; w[c] += k }
                    val strong = if (quiet || m[0] < 0.4f) 1f else { var l = 0f; for (t in q.from until q.to.coerceAtMost(loud.size)) l = maxOf(l, loud[t]); 0.62f + 0.48f * l }
                    to(0, (if (quiet && q.to - q.from < 9) 0.10f else m[0]) * strong, near * near * m[4]); to(1, m[1], far * m[5]); to(3, m[2], near * near); to(4, m[3], near * near)
                }
                // what closes is closed: three frames of a film at the least, on the moment
                var shut = 0f
                for (k in first until j) { val q = said[k]; if (shuts(q.sound)) { val mid = (q.from + q.to) / 2f; val half = maxOf((q.to - q.from) / 2f - 0.5f, 1.8f); shut = maxOf(shut, (1f - (abs(i - mid) - half) / 1.9f).coerceIn(0f, 1f)) } }
                shut = shut * shut * (3 - 2 * shut)
                fun at(c: Int) = if (w[c] < 1e-5f) 0f else b[c] / w[c]
                fun put(c: Int, v: Float) { x[i * EACH + c] = (v * 100f).roundToInt().coerceIn(-100, 110).toByte() }
                put(0, at(0) * (1 - shut)); put(1, at(1)); put(2, shut); put(3, at(3) * (1 - shut)); put(4, at(4) * (1 - shut))
            }
            return Lips(x)
        }
    }
}

/** From letters to the sounds they stand for, as far as lips can tell them apart: several where it may be either. */
internal object LipLetters {
    /** One sound of a word: what it may be; [may]: it may not be said at all. */
    internal class Slot(val either: String, val may: Boolean = false, val gap: Boolean = false)

    private val SV = linkedMapOf(
        "och" to "å-k", "jag" to "j a -g", "det" to "d e", "de" to "d å-m", "dem" to "d å m", "är" to "äe -r", "mig" to "m äe j", "dig" to "d äe j", "sig" to "s äe j", "till" to "t i l", "god" to "g o -d", "hej" to "h äe j", "nej" to "n äe j", "med" to "m äe -d", "något" to "n å -g å t", "idag" to "i d a", "morgon" to "m å r å n", "imorgon" to "i m å r å n", "teve" to "t e v e", "tv" to "t e v e", "bluey" to "b l o i", "blui" to "b l o i", "movie" to "m o v i", "choklad" to "S å k l a d")
    private val EN = linkedMapOf(
        "the" to "T @i", "a" to "@e", "i" to "a i", "i'm" to "a i m", "i'll" to "a i l", "you" to "j o", "you're" to "j å r", "your" to "j å -r", "to" to "t o@", "two" to "t o", "too" to "t o", "do" to "d o", "of" to "@å v", "one" to "w @ n", "are" to "a -r", "was" to "w @å s", "were" to "w ö", "what" to "w @å t", "dude" to "d o d", "bought" to "b å t", "thought" to "T å t", "through" to "T r o", "though" to "T @å o", "enough" to "i n @ f", "tough" to "t @ f", "laugh" to "l äa f", "who" to "h o", "how" to "h a o", "now" to "n a o", "have" to "h ä v", "done" to "d @ n", "come" to "k @ m", "some" to "s @ m", "there" to "T äe -r", "where" to "w äe -r", "they" to "T e i", "their" to "T äe -r", "work" to "w ö k", "could" to "k o d", "would" to "w o d", "should" to "S o d", "say" to "s e i", "says" to "s e s", "eyes" to "a i s", "eight" to "e i t", "minute" to "m i n i t", "minutes" to "m i n i t s", "bluey" to "b l o i", "movie" to "m o v i", "down" to "d a o n", "out" to "a o t", "about" to "@ b a o t", "day" to "d e i", "today" to "t @o d e i", "again" to "@ g e n", "computer" to "k @ m p j o t @", "sure" to "S å", "here" to "h i -r", "my" to "m a i", "by" to "b a i", "why" to "w a i", "be" to "b i", "me" to "m i", "we" to "w i", "he" to "h i", "she" to "S i", "go" to "g @å o", "so" to "s @å o", "no" to "n @å o", "know" to "n @å o", "knew" to "n j o", "find" to "f a i n d", "night" to "n a i t", "friday" to "f r a i d e i", "beautiful" to "b j o t i f o l", "give" to "g i v", "live" to "l i v", "love" to "l @ v", "put" to "p o t", "pull" to "p o l", "full" to "f o l", "off" to "å f", "on" to "å n")
    // (longest first; a dash: may be left out)
    private val SVR = listOf(
        "skj" to "S", "stj" to "S", "sch" to "S", "tion" to "S o n", "sion" to "S o n", "ckj" to "k j", "ng" to "N -g", "nk" to "N k", "sj" to "S", "tj" to "S", "kj" to "S", "ch" to "S", "sh" to "S", "hj" to "j", "lj" to "l j", "gj" to "j", "dj" to "j", "ck" to "k", "ph" to "f", "th" to "t", "qu" to "k v", "rs" to "-r sS", "rd" to "-r d", "rt" to "-r t", "rn" to "-r n", "rl" to "-r l", "au" to "a u", "ou" to "o", "ee" to "i", "oo" to "o", "eu" to "e u", "x" to "k s", "z" to "s", "w" to "v", "q" to "k", "é" to "e")
    private val ENR = listOf(
        "tion" to "S @ n", "sion" to "S @ n", "ture" to "S @", "ould" to "o d", "ough" to "å o", "augh" to "å", "eigh" to "e i", "igh" to "a i", "tch" to "t S", "dge" to "d S", "sch" to "s k", "all" to "å l", "alk" to "å k", "ange" to "e i n S", "are" to "äe -r", "ear" to "iä -r", "eer" to "i -r", "air" to "äe -r", "ore" to "å -r", "our" to "aå o@ -r", "oor" to "å -r", "ai" to "e i", "ay" to "e i", "ey" to "ie", "ea" to "ie", "ee" to "i", "ie" to "ia", "oa" to "@å o", "oe" to "@å o", "oi" to "å i", "oy" to "å i", "oo" to "o", "ou" to "ao o@", "ow" to "a@å o", "au" to "å", "aw" to "å", "ew" to "jo o", "ue" to "o", "ui" to "oi", "ar" to "a -r", "er" to "@ö -r", "ir" to "ö -r", "ur" to "ö -r", "or" to "å@ -r", "ch" to "S", "sh" to "S", "th" to "T", "ph" to "f", "wh" to "w", "wr" to "r", "kn" to "n", "ck" to "k", "gh" to "-g", "ng" to "N -g", "nk" to "N k", "qu" to "k w", "x" to "k s", "z" to "s", "q" to "k")
    private val ONE_SV = mapOf('a' to "aä", 'e' to "eä@", 'i' to "i", 'o' to "oå", 'u' to "uö", 'y' to "y", 'å' to "å", 'ä' to "äe", 'ö' to "öo", 'c' to "ks", 'g' to "gj", 'k' to "kS")
    private val ONE_EN = mapOf('a' to "ä@ae", 'e' to "e@i", 'i' to "ia", 'o' to "å@o", 'u' to "@oj", 'y' to "ij", 'c' to "ks", 'g' to "gS", 'j' to "S", 's' to "sS")

    /** The sounds of [text], word by word, with room for a breath between. */
    fun of(text: String, swedish: Boolean): List<Slot> {
        val out = ArrayList<Slot>(); gap(out)
        for (w0 in Regex("[\\p{L}'’]+|\\d+").findAll(text.lowercase())) {
            val w = w0.value.replace('’', '\'')
            if (w[0].isDigit()) { val n = w.toIntOrNull() ?: continue; for (p in spelled(n, swedish)) word(p, swedish, out) } else word(w, swedish, out)
        }
        return out
    }

    private fun spelled(n: Int, sv: Boolean): List<String> = when {
        n < 100 -> AssistWords.number(n, sv).split(' ')
        n < 1000 -> AssistWords.number(n / 100, sv).split(' ') + (if (sv) "hundra" else "hundred") + if (n % 100 == 0) emptyList() else spelled(n % 100, sv)
        n in 1100..1999 && sv || n in 1100..1999 || n in 2010..2099 && !sv -> AssistWords.number(n / 100, sv).split(' ') + (if (sv) "hundra" else "") .let { if (it.isEmpty()) emptyList() else listOf(it) } + if (n % 100 == 0) emptyList() else spelled(n % 100, sv)
        n < 100_000 -> spelled(n / 1000, sv) + (if (sv) "tusen" else "thousand") + if (n % 1000 == 0) emptyList() else spelled(n % 1000, sv)
        else -> emptyList()
    }

    private fun add(s: String, out: MutableList<Slot>) { for (p in s.split(' ', '-').let { s.replace("-", " -").split(' ') }) if (p.isNotEmpty()) { val may = p[0] == '-'; out += Slot(if (may) p.drop(1) else p, may) } }

    private fun word(w: String, sv: Boolean, out: MutableList<Slot>) {
        ((if (sv) SV else EN)[w])?.let { add(it, out) } ?: run {
            val s = w.replace("'", ""); var i = 0; val rules = if (sv) SVR else ENR; val one = if (sv) ONE_SV else ONE_EN
            while (i < s.length) {
                val c = s[i]
                val last = i == s.lastIndex
                if (!sv) {
                    // (an e at the end is only there for the vowel before it)
                    if (last && c == 'e' && s.length > 2) { i++; continue }
                    if (last && c == 'y' && s.length > 2) { add("i", out); i++; continue }
                    if (i == 0 && c == 'y') { add("j", out); i++; continue }
                    if (i + 2 == s.lastIndex && s[i + 2] == 'e' && c in "aiou" && s[i + 1] !in "aeiouyr") { add(when (c) { 'a' -> "e i"; 'i' -> "ai i"; 'o' -> "@åo o"; else -> "jo o" }, out); i++; continue }
                }
                val r = rules.firstOrNull { s.startsWith(it.first, i) && (sv || it.first != "are" || i > 0) }
                if (r != null) { add(r.second, out); i += r.first.length; continue }
                if (sv && c == 's' && s.startsWith("sk", i) && i + 2 < s.length && s[i + 2] in "eiyäö") { add("sS -k", out); i += 2; continue }
                val hard = sv && (c == 'k' || c == 'g') && !(i + 1 < s.length && s[i + 1] in "eiyäö")
                val mute = sv && c == 'h' && i > 0 && s[i - 1] !in "aeiouyåäö"
                if (!mute) add(if (hard) c.toString() else one[c] ?: c.toString(), out)
                i++
                // (written twice, said once)
                if (i < s.length && s[i] == c && c !in "aeiouyåäö") i++
            }
        }
        gap(out)
    }

    private fun gap(out: MutableList<Slot>) { for (c in charArrayOf(LipEar.BREATH, LipEar.QUIET, LipEar.BREATH)) out += Slot(c.toString(), may = true, gap = true) }
}
