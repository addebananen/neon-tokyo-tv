package com.lumera.app.assist

import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** How the box says times and lengths aloud and on the island, in the language it was asked in. */
object AssistWords {
    private val sv = "noll en två tre fyra fem sex sju åtta nio tio elva tolv tretton fjorton femton sexton sjutton arton nitton tjugo".split(' ')
    private val svTens = listOf("", "", "tjugo", "trettio", "fyrtio", "femtio", "sextio", "sjuttio", "åttio", "nittio")
    private val en = "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty".split(' ')
    private val enTens = listOf("", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")

    /** [n] as it is read: the voice says words better than digits. */
    fun number(n: Int, swedish: Boolean): String = when {
        n < 0 -> (if (swedish) "minus " else "minus ") + number(-n, swedish)
        n <= 20 -> (if (swedish) sv else en)[n]
        n < 100 -> if (swedish) svTens[n / 10] + (if (n % 10 == 0) "" else sv[n % 10].let { if (it == "en") "ett" else it }) else enTens[n / 10] + (if (n % 10 == 0) "" else " " + en[n % 10])
        else -> n.toString()
    }

    /** "tio minuter", "en timme och tjugo minuter", "an hour and a half". */
    fun length(ms: Long, swedish: Boolean): String {
        val s = (ms / 1000f).roundToInt()
        if (s < 60) return number(s, swedish) + if (swedish) (if (s == 1) " sekund" else " sekunder") else if (s == 1) " second" else " seconds"
        val m = (s + 30) / 60
        if (s < 600 && s % 60 != 0) {
            val (a, b) = s / 60 to s % 60
            return length(a * 60_000L, swedish) + (if (swedish) " och " else " and ") + length(b * 1000L, swedish)
        }
        if (m < 60) return number(m, swedish) + if (swedish) (if (m == 1) " minut" else " minuter") else if (m == 1) " minute" else " minutes"
        val h = m / 60; val r = m % 60
        if (h >= 48) return number(h / 24, swedish) + if (swedish) " dagar" else " days"
        val hours = if (swedish) number(h, true) + (if (h == 1) " timme" else " timmar") else if (h == 1) "an hour" else number(h, false) + " hours"
        return when (r) {
            0 -> hours
            30 -> if (swedish) number(h, true) + " och en halv timme" else "$hours and a half"
            else -> hours + (if (swedish) " och " else " and ") + length(r * 60_000L, swedish)
        }
    }

    /** On the island: "9:42", "1:04:10". */
    fun left(ms: Long): String {
        val s = ((ms + 999) / 1000).coerceAtLeast(0)
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    /** "12 min", "3 h", "1 h 20 min": short, for a notice. */
    fun short(ms: Long): String {
        val m = ((ms + 30_000) / 60_000).coerceAtLeast(0)
        return if (m < 60) "$m min" else if (m % 60 == 0L || m >= 600) "${m / 60} h" else "${m / 60} h ${m % 60} min"
    }

    fun clock(t: ZonedDateTime): String = "%d:%02d".format(t.hour, t.minute)

    /** The hour as it is said: "halv åtta", "kvart över tre", "seven thirty". */
    fun clockSaid(t: ZonedDateTime, swedish: Boolean): String {
        val h = t.hour; val m = t.minute
        if (!swedish) return number(if (h % 12 == 0) 12 else h % 12, false) + (if (m == 0) "" else if (m < 10) " oh " + number(m, false) else " " + number(m, false)) + if (h < 12) " a.m." else " p.m."
        fun hour(x: Int) = number(if (x % 12 == 0) 12 else x % 12, true).let { if (it == "en") "ett" else it }
        return when (m) {
            0 -> hour(h)
            15 -> "kvart över " + hour(h)
            30 -> "halv " + hour(h + 1)
            45 -> "kvart i " + hour(h + 1)
            5, 10, 20 -> number(m, true) + " över " + hour(h)
            40, 50, 55 -> number(60 - m, true) + " i " + hour(h + 1)
            else -> number(h, true).let { if (it == "en") "ett" else it } + " och " + number(m, true)
        }
    }

    /** "idag", "imorgon", "på fredag", "den 14 mars". */
    fun day(d: LocalDate, today: LocalDate, swedish: Boolean): String {
        val l = if (swedish) Locale("sv") else Locale.ENGLISH
        return when (val n = d.toEpochDay() - today.toEpochDay()) {
            0L -> if (swedish) "idag" else "today"
            1L -> if (swedish) "imorgon" else "tomorrow"
            in 2L..6L -> (if (swedish) "på " else "on ") + d.dayOfWeek.getDisplayName(TextStyle.FULL, l)
            else -> if (n == -1L) (if (swedish) "igår" else "yesterday") else if (swedish) "den ${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.FULL, l)}" else "on ${d.month.getDisplayName(TextStyle.FULL, l)} ${d.dayOfMonth}"
        }
    }

    /** "varje dag", "på vardagar", "varje måndag och onsdag". */
    fun days(d: Set<Int>, swedish: Boolean): String {
        val l = if (swedish) Locale("sv") else Locale.ENGLISH
        if (d.any { it >= 200 }) return if (swedish) "varannan dag" else "every other day"
        d.firstOrNull { it > 100 }?.let { n -> return if (swedish) "den ${n - 100} varje månad" else "every month on the ${n - 100}" }
        return when (d) {
            (1..7).toSet() -> if (swedish) "varje dag" else "every day"
            (1..5).toSet() -> if (swedish) "på vardagar" else "on weekdays"
            setOf(6, 7) -> if (swedish) "på helger" else "on weekends"
            else -> (if (swedish) "varje " else "every ") + d.sorted().map { java.time.DayOfWeek.of(it).getDisplayName(TextStyle.FULL, l) }.let { n -> if (n.size < 2) n.joinToString() else n.dropLast(1).joinToString(", ") + (if (swedish) " och " else " and ") + n.last() }
        }
    }

    fun up(s: String): String = s.replaceFirstChar { it.uppercase() }

    /** What a timer is for, as a name: "ägg" -> "Äggen". */
    fun forWhat(label: String?): String? = label?.trim()?.takeIf { it.isNotEmpty() }?.let { up(DEFINITE[it.lowercase()] ?: it) }
    private val DEFINITE = mapOf("ägg" to "äggen", "pasta" to "pastan", "ris" to "riset", "te" to "teet", "pizza" to "pizzan", "kaffe" to "kaffet", "tvätt" to "tvätten", "potatis" to "potatisen", "kyckling" to "kycklingen", "bröd" to "brödet", "kaka" to "kakan", "egg" to "eggs")
    /** "Äggen är klara", "Pastan är klar", "The eggs are ready". */
    fun done(label: String?, swedish: Boolean): String {
        val w = forWhat(label) ?: return if (swedish) "Tiden är ute" else "Time's up"
        val l = w.lowercase()
        if (swedish) return when {
            l in setOf("äggen", "potatisarna", "kakorna", "bullarna", "nudlarna", "kläderna") || l.endsWith("arna") || l.endsWith("orna") || l.endsWith("erna") -> "$w är klara"
            l.endsWith("et") -> "$w är klart"
            l.endsWith("en") || l.endsWith("an") || l.endsWith("n") && l.length > 4 -> "$w är klar"
            else -> w
        }
        return if (l.endsWith("s") && !l.endsWith("ss")) "The $l are ready" else if (l.split(' ').size == 1) "The $l is ready" else w
    }
}
