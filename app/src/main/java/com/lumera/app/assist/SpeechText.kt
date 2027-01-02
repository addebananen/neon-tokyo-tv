package com.lumera.app.assist

import java.util.Random

/**
 * What may be said to the box: the ways to say things (assets/assist/phrases.txt, Swedish,
 * English and the two in one sentence) with this box's own names put in, the films, games, apps,
 * lamps and the calendar's words. The ears lean on it while they listen ([SpeechLm]), so "jag
 * vill se Blade Runner" is not heard as "you will see", the fault of every ear that first makes
 * up its mind which language it is in.
 */
class SpeechText(lines: List<String>, private val names: Map<String, List<String>>) {
    private val phrases: List<String> = run {
        val groups = lines.filter { it.startsWith("@") && it.indexOf(" (") == it.indexOf(' ') && DEFINED.matches(it) }
        val said = groups.associate { it.substringBefore(' ') to it.substringAfter(' ') }
        lines.filter { it !in groups && it.isNotBlank() && it[0] != '#' }.map { l -> GROUP.replace(l) { m -> Regex.escapeReplacement(said[m.value] ?: "").replace("\\", "") } }
    }
    private val r = Random(1)
    private fun <T> pick(l: List<T>): T = l[r.nextInt(l.size)]

    private fun number(n: Int, en: Boolean = false): String {
        if (r.nextFloat() < 0.35f) return n.toString()
        return if (n <= 20) (if (en) EN else SV)[n] else (if (en) TEN_EN else TEN_SV)[n] ?: n.toString()
    }

    private fun length(): String {
        if (r.nextInt(4) == 0) return when (r.nextInt(6)) {
            0 -> "an hour"; 1 -> "half an hour"; 2 -> "two hours"; 3 -> "an hour and a half"; 4 -> number(pick(listOf(10, 15, 30)), true) + " seconds"
            else -> number(pick(listOf(1, 2, 3, 5, 7, 8, 10, 12, 15, 20, 25, 30, 40, 45, 60)), true) + " minutes"
        }
        return when (r.nextInt(14)) {
            0 -> "en timme"; 1 -> "en halvtimme"; 2 -> "en kvart"; 3 -> "två timmar"; 4 -> "en och en halv timme"; 5 -> "en timme och " + number(pick(listOf(10, 15, 20, 30))) + " minuter"
            6 -> number(pick(listOf(10, 15, 20, 30, 45))) + " sekunder"; 7 -> pick(listOf("ett par minuter", "tre timmar", "tre kvart"))
            else -> number(pick(listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 15, 20, 25, 30, 35, 40, 45, 50, 60, 90))) + if (r.nextInt(7) == 0) " min" else " minuter"
        }
    }

    private fun clock(): String {
        val h = 1 + r.nextInt(12)
        if (r.nextInt(4) == 0) return when (r.nextInt(3)) { 0 -> number(h, true) + pick(listOf(" pm", " am", "", " thirty", " fifteen")); 1 -> "half past " + EN[h]; else -> "quarter past " + EN[h] }
        return when (r.nextInt(8)) {
            0, 1 -> number(h); 2 -> "halv " + SV[h]; 3 -> "kvart över " + SV[h]; 4 -> "kvart i " + SV[h]; 5 -> "%d:%02d".format(6 + r.nextInt(18), pick(listOf(0, 15, 30, 45)))
            6 -> "tio i " + SV[h]; else -> number(h) + " och trettio"
        }
    }

    private fun made(phrase: String, slot: String? = null, name: String? = null): String {
        var p = phrase
        while (true) {
            val b = p.indexOf(')')
            if (b < 0) break
            val a = p.lastIndexOf('(', b)
            p = p.substring(0, a) + pick(p.substring(a + 1, b).split('|')) + p.substring(b + 1)
        }
        return SLOT.replace(p) { m ->
            val k = m.groupValues[1]
            Regex.escapeReplacement(when {
                k == slot -> name!!
                k == "min" -> length()
                k == "n" -> number(pick(listOf(10, 20, 30, 40, 50, 60, 70, 80, 90, 100, 5, 15)))
                k == "clock" -> clock()
                else -> names[k]?.takeIf { it.isNotEmpty() }?.let { l -> pick(l).let { if (k in SPELLED) pick(spoken(it)) else it } } ?: ""
            }).replace("\\", "")
        }
    }

    /** The ways to say what has no name in it, a handful each: what [Nearby] compares with. */
    fun plainLines(): List<String> = phrases.filter { l -> SLOT.findAll(l).all { it.groupValues[1] in setOf("min", "n", "clock", "day", "room", "thing") } }.flatMap { p -> List(24) { made(p) } }.map(::plain).filter { it.length > 2 }.distinct()

    /** The sentences, as the ears write them: small letters, no marks. */
    fun lines(): List<String> {
        val out = ArrayList<String>(12_000)
        phrases.forEach { p -> repeat(EACH) { out += made(p) } }
        for ((slot, each) in listOf("film" to 8, "game" to 12, "app" to 8, "music" to 8, "event" to 6)) {
            val ways = phrases.filter { "{$slot}" in it }
            if (ways.isEmpty()) continue
            val all = names[slot].orEmpty()
            // (a library of thousands: each name said fewer ways, so the whole stays as quick to learn)
            val times = if (all.size > 800) maxOf(3, each * 800 / all.size) else each
            all.forEach { n -> val forms = if (slot in SPELLED) spoken(n) else listOf(n); repeat(times) { out += made(pick(ways), slot, pick(forms)) } }
        }
        return out.map(::plain).filter { it.isNotEmpty() }
    }

    companion object {
        private const val EACH = 60
        // ("@want (jag vill|...)": a group of its own, nothing after it)
        private val DEFINED = Regex("@\\w+ \\([^()]*\\)")
        private val GROUP = Regex("@\\w+")
        private val SLOT = Regex("\\{(\\w+)\\}")
        private val SPELLED = setOf("film", "game")
        private val SV = "noll ett två tre fyra fem sex sju åtta nio tio elva tolv tretton fjorton femton sexton sjutton arton nitton tjugo".split(' ')
        private val EN = "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty".split(' ')
        private val TEN_SV = mapOf(25 to "tjugofem", 30 to "trettio", 35 to "trettiofem", 40 to "fyrtio", 45 to "fyrtiofem", 50 to "femtio", 60 to "sextio", 70 to "sjuttio", 80 to "åttio", 90 to "nittio", 100 to "hundra")
        private val TEN_EN = mapOf(25 to "twenty five", 30 to "thirty", 35 to "thirty five", 40 to "forty", 45 to "forty five", 50 to "fifty", 60 to "sixty", 70 to "seventy", 80 to "eighty", 90 to "ninety", 100 to "a hundred")
        private val ROMAN = mapOf("II" to 2, "III" to 3, "IV" to 4, "V" to 5, "VI" to 6, "VII" to 7, "VIII" to 8, "IX" to 9, "XIII" to 13, "XV" to 15, "XVI" to 16)
        private val MARKS = Regex("[^\\p{L}\\p{N}' :]")
        private val GAPS = Regex("\\s+")

        fun plain(t: String): String = t.lowercase().replace("&", " and ").replace('’', '\'').replace(MARKS, " ").replace(": ", " ").replace(GAPS, " ").trim()

        internal fun year(w: String): String? {
            if (w.length != 4) return null
            val n = w.toIntOrNull()?.takeIf { it in 1100..2999 } ?: return null
            if (n in 2000..2009) return "two thousand" + if (n == 2000) "" else " and " + EN[n - 2000]
            fun two(k: Int) = if (k <= 20) EN[k] else listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")[k / 10 - 2] + if (k % 10 == 0) "" else " " + EN[k % 10]
            return two(n / 100) + " " + two(n % 100)
        }

        /** The ways a title is said: without what comes after its colon, without "The", its numbers in either language. */
        fun spoken(title: String): List<String> {
            val out = LinkedHashSet<String>()
            out += title
            if (": " in title) { out += title.substringBefore(": "); out += title.replace(": ", " ") }
            if (" - " in title) out += title.substringBefore(" - ")
            out.toList().forEach { if (it.startsWith("The ")) out += it.drop(4) }
            out.toList().forEach { t ->
                val w = t.split(' ')
                out += w.joinToString(" ") { x -> year(x) ?: (ROMAN[x] ?: x.toIntOrNull())?.let { n -> EN.getOrNull(n) } ?: x }
                out += w.joinToString(" ") { x -> (ROMAN[x] ?: x.toIntOrNull())?.let { n -> SV.getOrNull(n)?.takeIf { n > 0 } } ?: x }
            }
            return out.toList()
        }
    }
}
