package com.lumera.app.assist

import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

// (a word's edge, spelled out: what \\b takes for a letter differs between Java and Android, and å, ä, ö are none to the one)
private const val EDGE = "(?:(?<![\\p{L}\\p{N}])(?=[\\p{L}\\p{N}])|(?<=[\\p{L}\\p{N}])(?![\\p{L}\\p{N}]))"
private val made = java.util.concurrent.ConcurrentHashMap<String, Regex>()

/** [s] as a pattern, made once, its \\b an edge between letters of any alphabet. */
internal fun re(s: String): Regex = made.getOrPut(s) { Regex(s.replace("\\b", EDGE)) }

/**
 * How long and when, as people say it, in Swedish and English: "tio minuter", "en och en halv
 * timme", "half an hour", "halv åtta", "fem i halv tre", "på fredag klockan två", "tomorrow at
 * ten". Works on the sentence's words ([words]) and tells which of them it used, so what is left
 * is what the sentence is about.
 */
object SpokenTime {
    /** [value], said by the words [from] until [to]. */
    data class Found<T>(val value: T, val from: Int, val to: Int)

    /** A day, and an hour when one was said ([timed]). */
    data class Moment(val at: ZonedDateTime, val timed: Boolean)

    private val joined = listOf(
        re("\\b(?:tv|t v)[:' ]?n\\b") to "tvn", re("\\btv (?:in|en|and|än) (?=om\\b)") to "tvn ", re("\\bigenom (?=\\S+ (?:min|sek|tim))") to "om ", re("\\binom (?=\\S+ (?:min|sek|tim))") to "om ", re("\\bpc[:' ]n\\b") to "pcn", re("\\bi morgon\\b") to "imorgon", re("\\bi dag\\b") to "idag", re("\\bi kväll\\b") to "ikväll",
        re("\\bi natt\\b") to "inatt", re("\\bi över ?morgon\\b") to "övermorgon", re("\\bi eftermiddag\\b") to "eftermiddag",
        re("\\bo'clock\\b") to "oclock", re("\\bp\\.m\\.?") to "pm", re("\\ba\\.m\\.?") to "am",
        re("\\bday after tomorrow\\b") to "övermorgon", re("\\bkl\\.") to "kl "
    )
    private val clockDots = re("\\b([01]?\\d|2[0-3])[.:]([0-5]\\d)\\b")
    private val junk = Regex("[^\\p{L}\\p{N}:+%'&]+")
    // (said as one word: "tiominuterstimer", "10-minuters", "femminuters")
    private val glued = Regex("^(\\p{L}+?|\\d+)(minut|sekund|timm|hour|minute|second)(ars?|ers?|es?|s|en|erna)?(timer|timern|alarm|alarmet|larm)?$")

    /** The sentence as plain lower-case words: marks gone, "i morgon" one word, "10.30" an hour. */
    fun words(text: String): List<String> {
        var s = " " + text.lowercase().replace('’', '\'') + " "
        joined.forEach { (from, to) -> s = s.replace(from, to) }
        s = s.replace(clockDots) { "${it.groupValues[1]}:${it.groupValues[2]}" }.replace(Regex(":(?!\\d)"), " ").replace("%", " procent ")
        return s.replace(junk, " ").trim().split(' ').filter { it.isNotBlank() }.flatMap { w ->
            val m = glued.find(w)
            if (m != null && (m.groupValues[1].toIntOrNull() != null || small[m.groupValues[1]] != null || compound(m.groupValues[1]) != null))
                listOf(m.groupValues[1], m.groupValues[2] + if (m.groupValues[2] == "timm") "ar" else "er") + listOf(m.groupValues[4]).filter { it.isNotEmpty() }
            else listOf(w)
        }
    }

    private val small = mapOf(
        "noll" to 0, "zero" to 0, "en" to 1, "ett" to 1, "one" to 1, "a" to 1, "an" to 1, "två" to 2, "tva" to 2, "two" to 2, "tre" to 3, "three" to 3,
        "fyra" to 4, "four" to 4, "fem" to 5, "five" to 5, "sex" to 6, "six" to 6, "sju" to 7, "seven" to 7, "åtta" to 8, "eight" to 8,
        "nio" to 9, "nine" to 9, "tio" to 10, "ten" to 10, "elva" to 11, "eleven" to 11, "tolv" to 12, "twelve" to 12, "tretton" to 13,
        "thirteen" to 13, "fjorton" to 14, "fourteen" to 14, "femton" to 15, "fifteen" to 15, "sexton" to 16, "sixteen" to 16, "sjutton" to 17,
        "seventeen" to 17, "arton" to 18, "eighteen" to 18, "nitton" to 19, "nineteen" to 19
    )
    private val tens = mapOf(
        "tjugo" to 20, "tjugi" to 20, "twenty" to 20, "trettio" to 30, "tretti" to 30, "thirty" to 30, "fyrtio" to 40, "förtio" to 40, "forty" to 40,
        "femtio" to 50, "fifty" to 50, "sextio" to 60, "sixty" to 60, "sjuttio" to 70, "seventy" to 70, "åttio" to 80, "eighty" to 80, "nittio" to 90, "ninety" to 90
    )

    /** "tjugofem" in one word. */
    private fun compound(w: String): Int? = tens[w] ?: tens.entries.firstOrNull { (t, _) -> w.length > t.length && w.startsWith(t) }?.let { (t, v) ->
        small[w.removePrefix(t).trimStart('-')]?.takeIf { it in 1..9 }?.plus(v)
    }

    /** A whole number at [i], with how many words it took. */
    fun number(w: List<String>, i: Int): Pair<Int, Int>? {
        val one = w.getOrNull(i) ?: return null
        one.toIntOrNull()?.let { return it to 1 }
        if (one == "ett" && w.getOrNull(i + 1) == "par" || one == "a" && w.getOrNull(i + 1) == "couple") return 2 to if (w.getOrNull(i + 2) == "of") 3 else 2
        if (one == "hundra" || one == "hundred") return 100 to 1
        small[one]?.let { return if (w.getOrNull(i + 1) in setOf("hundra", "hundred")) it * 100 to 2 else it to 1 }
        val ten = compound(one) ?: return null
        val unit = if (ten % 10 == 0) small[w.getOrNull(i + 1)]?.takeIf { it in 1..9 && w[i + 1] !in setOf("a", "an", "en") } else null
        return if (unit != null) ten + unit to 2 else ten to 1
    }

    private const val SECOND = 1_000L
    private const val MINUTE = 60_000L
    private const val HOUR = 3_600_000L
    private const val DAY = 24 * HOUR

    private fun unit(w: String?): Long? = when {
        w == null -> null
        w == "s" || w.startsWith("sekund") || w.startsWith("second") || w == "sek" || w == "sec" -> SECOND
        w == "min" || w == "mins" || w.startsWith("minut") -> MINUTE
        w == "h" || w == "tim" || w.startsWith("timm") || w.startsWith("hour") -> HOUR
        w == "dag" || w == "dagar" || w == "dygn" || w == "day" || w == "days" -> DAY
        w == "vecka" || w == "veckor" || w == "week" || w == "weeks" -> 7 * DAY
        else -> null
    }

    private val and = setOf("och", "and", "å", "o")

    /** One length at [i]: "tio minuter", "en halvtimme", "en och en halv timme", "three quarters of an hour". */
    private fun piece(w: List<String>, i: Int): Pair<Long, Int>? {
        fun at(k: Int) = w.getOrNull(i + k)
        val halves = setOf("halv", "halvt", "half")
        if (at(0) in setOf("halvtimme", "halvtimmes")) return 30 * MINUTE to 1
        if (at(0) in setOf("en", "a") && at(1) in setOf("halvtimme", "halvtimmes")) return 30 * MINUTE to 2
        if (at(0) in setOf("trekvart")) return 45 * MINUTE to if (unit(at(1)) == HOUR) 2 else 1
        // (a half or a quarter of what follows)
        val lead = if (at(0) in setOf("en", "ett", "a", "an")) 1 else 0
        if (at(lead) in halves) {
            var k = lead + 1
            if (at(k) in setOf("a", "an")) k++
            unit(at(k))?.let { return it / 2 to k + 1 }
            return null
        }
        if (at(lead) in setOf("kvart", "kvarts", "quarter")) {
            var k = lead + 1
            if (at(k) == "of") k++
            if (at(k) in setOf("a", "an")) k++
            // (never "kvart över sju": that is an hour, not a length)
            if (at(k) in setOf("över", "i", "past", "to")) return null
            return 15 * MINUTE to if (unit(at(k)) == HOUR) k + 1 else lead + 1
        }
        val (n, used) = number(w, i) ?: return null
        var k = used
        if (n == 3 && at(k) in setOf("kvart", "kvarts", "quarters")) {
            k++
            if (at(k) == "of") k++
            if (at(k) in setOf("a", "an")) k++
            return 45 * MINUTE to if (unit(at(k)) == HOUR) k + 1 else used + 1
        }
        // "en och en halv timme", "two and a half hours"
        if (at(k) in and && at(k + 1) in setOf("en", "ett", "a") && at(k + 2) in halves && unit(at(k + 3)) != null) return (unit(at(k + 3))!! * (n + 0.5)).toLong() to k + 4
        val u = unit(at(k)) ?: return null
        return n * u to k + 1
    }

    /** The first length said, its parts added up: "en timme och tio minuter", "an hour and a half". */
    fun length(w: List<String>): Found<Long>? {
        for (i in w.indices) {
            val (first, used) = piece(w, i) ?: continue
            var sum = first
            var to = i + used
            while (true) {
                val k = if (w.getOrNull(to) in and) to + 1 else to
                // "en timme och en halv", "an hour and a half": half of the one just said
                if (k > to && w.getOrNull(k) in setOf("en", "ett", "a") && w.getOrNull(k + 1) in setOf("halv", "half") && unit(w.getOrNull(k + 2)) == null) {
                    sum += (unit(w[to - 1]) ?: HOUR) / 2; to = k + 2; break
                }
                if (k > to && w.getOrNull(k) in setOf("en", "a") && w.getOrNull(k + 1) in setOf("kvart", "quarter")) { sum += 15 * MINUTE; to = k + 2; break }
                val next = piece(w, k) ?: break
                sum += next.first; to = k + next.second
            }
            return Found(sum, i, to)
        }
        return null
    }

    private val days = mapOf(
        "måndag" to 1, "monday" to 1, "tisdag" to 2, "tuesday" to 2, "onsdag" to 3, "wednesday" to 3, "torsdag" to 4, "thursday" to 4,
        "fredag" to 5, "friday" to 5, "lördag" to 6, "saturday" to 6, "söndag" to 7, "sunday" to 7
    )
    private val months = listOf("januari|january", "februari|february", "mars|march", "april", "maj|may", "juni|june", "juli|july", "augusti|august", "september", "oktober|october", "november", "december")
        .mapIndexed { i, s -> s.split('|').associateWith { i + 1 } }.fold(emptyMap<String, Int>()) { a, b -> a + b }
    private val ordinals = listOf(
        "första|first", "andra|second", "tredje|third", "fjärde|fourth", "femte|fifth", "sjätte|sixth", "sjunde|seventh", "åttonde|eighth", "nionde|ninth", "tionde|tenth",
        "elfte|eleventh", "tolfte|twelfth", "trettonde|thirteenth", "fjortonde|fourteenth", "femtonde|fifteenth", "sextonde|sixteenth", "sjuttonde|seventeenth", "artonde|eighteenth",
        "nittonde|nineteenth", "tjugonde|twentieth", "tjugoförsta", "tjugoandra", "tjugotredje", "tjugofjärde", "tjugofemte", "tjugosjätte", "tjugosjunde", "tjugoåttonde", "tjugonionde", "trettionde|thirtieth", "trettioförsta"
    ).mapIndexed { i, s -> s.split('|').associateWith { i + 1 } }.fold(emptyMap<String, Int>()) { a, b -> a + b }

    private fun dayOfWeek(w: String?): Int? = w?.let { days[it] ?: days[it.removeSuffix("s")] ?: days[it.removeSuffix("en")] }

    /** The day said, and which words said it. A bare weekday is the next one that comes. */
    internal fun day(w: List<String>, today: LocalDate): Found<LocalDate>? {
        for (i in w.indices) {
            val from = if (w.getOrNull(i - 1) in setOf("på", "on", "this", "nu")) i - 1 else i
            when (w[i]) {
                "idag", "today", "ikväll", "tonight", "eftermiddag" -> return Found(today, if (w[i] == "eftermiddag") from else i, i + 1)
                "inatt" -> return Found(today, i, i + 1)
                "imorgon", "tomorrow", "imorron" -> return Found(today.plusDays(1), i, i + 1)
                "övermorgon" -> return Found(today.plusDays(2), i, i + 1)
            }
            dayOfWeek(w[i])?.let { d ->
                val near = today.plusDays(((d - today.dayOfWeek.value + 7) % 7).toLong().let { if (it == 0L) 7L else it })
                val next = w.getOrNull(i - 1) in setOf("nästa", "next")
                // ("nästa fredag" said on a Tuesday is next week's, not the one in three days)
                val sameWeek = near.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR) == today.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR)
                return Found(if (next && sameWeek) near.plusDays(7) else near, if (next) (if (w.getOrNull(i - 2) in setOf("på", "on")) i - 2 else i - 1) else from, i + 1)
            }
            // "den tredje februari", "3 februari", "den femte"
            val n = ordinals[w[i]] ?: w[i].removeSuffix(":e").removeSuffix(":a").removeSuffix("th").removeSuffix("st").removeSuffix("nd").removeSuffix("rd").toIntOrNull()?.takeIf { it in 1..31 }
            if (n != null) {
                val k = if (w.getOrNull(i + 1) == "of") i + 2 else i + 1
                val month = months[w.getOrNull(k)]
                val lead = w.getOrNull(i - 1) in setOf("den", "the")
                if (month != null || lead && ordinals[w[i]] != null) {
                    var start = if (lead) i - 1 else i
                    if (w.getOrNull(start - 1) in setOf("på", "on")) start--
                    val made = runCatching {
                        if (month != null) LocalDate.of(today.year, month, n).let { if (it.isBefore(today)) it.plusYears(1) else it }
                        else today.withDayOfMonth(1).let { first -> if (n >= today.dayOfMonth) first.withDayOfMonth(n) else first.plusMonths(1).withDayOfMonth(n) }
                    }.getOrNull()
                    if (made != null) return Found(made, start, if (month != null) k + 1 else i + 1)
                }
            }
            months[w[i]]?.let { m ->
                val d = w.getOrNull(i + 1)?.let { ordinals[it] ?: it.filter(Char::isDigit).toIntOrNull() }?.takeIf { it in 1..31 } ?: return@let
                runCatching { LocalDate.of(today.year, m, d) }.getOrNull()?.let { return Found(if (it.isBefore(today)) it.plusYears(1) else it, from, i + 2) }
            }
        }
        return null
    }

    /** Hour and minute as said, before morning or evening is settled; [sure] when it can only be one of them. */
    private data class Clock(val h: Int, val m: Int, val sure: Boolean)

    private val clockWord = setOf("klockan", "klocka", "kl", "at", "klock")

    /** [loose]: "på", "till" and "for" lead to an hour too ("ställ alarmet på sju"). */
    private fun clock(w: List<String>, loose: Boolean = false): Found<Clock>? {
        for (i in w.indices) {
            val led = w.getOrNull(i - 1).let { it in clockWord || loose && it in setOf("på", "till", "for", "to") }
            val from = if (led) (if (w.getOrNull(i - 2) in setOf("till", "until", "vid")) i - 2 else i - 1) else i
            fun hour(k: Int): Pair<Int, Int>? = number(w, k)?.takeIf { it.first in 0..24 && w[k] !in setOf("a", "an", "en") && (w[k] != "ett" && w[k] != "one" || w.getOrNull(k - 1) in clockWord || w.getOrNull(k - 1) in setOf("halv", "över", "i", "past", "to")) }
            Regex("^(\\d{1,2}):(\\d{2})$").find(w[i])?.let { m ->
                val h = m.groupValues[1].toInt()
                return Found(Clock(h % 24, m.groupValues[2].toInt(), h !in 1..12 || m.groupValues[1].length == 2 && m.groupValues[1][0] == '0'), from, i + 1)
            }
            when (w[i]) {
                "noon" -> return Found(Clock(12, 0, true), from, i + 1)
                "midnight", "midnatt" -> return Found(Clock(0, 0, true), from, i + 1)
            }
            // "halv åtta" is half an hour before, "half past seven" after
            if (w[i] == "halv") hour(i + 1)?.let { (h, u) -> return Found(Clock((h + 23) % 24, 30, h > 12), from, i + 1 + u) }
            if (w[i] == "half" && w.getOrNull(i + 1) == "past") hour(i + 2)?.let { (h, u) -> return Found(Clock(h % 24, 30, h > 12), from, i + 2 + u) }
            // "kvart över sju", "tio i åtta", "fem i halv tre", "twenty past six"
            val q = if (w[i] in setOf("kvart", "quarter")) 15 to 1 else number(w, i)?.takeIf { it.first in 1..29 && w[i] !in setOf("a", "an", "en") }
            if (q != null) {
                var k = i + q.second
                if (w.getOrNull(k) in setOf("minuter", "minutes")) k++
                val sign = when (w.getOrNull(k)) { "över", "past" -> 1; "i", "to" -> -1; else -> 0 }
                if (sign != 0) {
                    val half = w.getOrNull(k + 1) == "halv"
                    hour(if (half) k + 2 else k + 1)?.let { (h, u) ->
                        val t = ((h * 60 - (if (half) 30 else 0) + sign * q.first) + 24 * 60) % (24 * 60)
                        return Found(Clock(t / 60, t % 60, h > 12), if (w.getOrNull(i - 1) == "a") i - 1 else from, (if (half) k + 2 else k + 1) + u)
                    }
                }
            }
            val (h, u) = hour(i) ?: continue
            // "seven thirty", "klockan tio och trettio", "7 pm", "ten oclock"
            var k = i + u
            val after = w.getOrNull(k)
            val minute = (if (led && after in and) number(w, k + 1)?.let { it.first to it.second + 1 } else if (led || h <= 12) number(w, k) else null)?.takeIf { it.first in 1..59 && (it.first >= 10 || w.getOrNull(k) == "noll") && unit(w.getOrNull(k + it.second)) == null }
            val half = after in setOf("pm", "am", "oclock")
            if (!led && !half && (minute == null || minute.first !in setOf(10, 15, 20, 30, 40, 45, 50))) continue
            if (unit(after) != null) continue
            if (minute != null) k += minute.second
            val tail = w.getOrNull(k)
            if (tail == "oclock") k++
            val ampm = w.getOrNull(k)
            return when (ampm) {
                "pm" -> Found(Clock(if (h % 12 == 0) 12 else h % 12 + 12, minute?.first ?: 0, true), from, k + 1)
                "am" -> Found(Clock(h % 12, minute?.first ?: 0, true), from, k + 1)
                else -> Found(Clock(h % 24, minute?.first ?: 0, h > 12 || h == 0), from, k)
            }
        }
        return null
    }

    private enum class Part { Morning, Day, Evening, Night }

    private fun part(w: List<String>): Found<Part>? {
        for (i in w.indices) {
            val p = when (w[i]) {
                "bitti", "morgonen", "morning", "förmiddagen", "förmiddag" -> Part.Morning
                "eftermiddag", "eftermiddagen", "afternoon" -> Part.Day
                "ikväll", "kvällen", "kväll", "evening", "tonight" -> Part.Evening
                "inatt", "natten", "night" -> Part.Night
                else -> null
            } ?: continue
            var from = i
            while (from > 0 && w[from - 1] in setOf("på", "in", "the", "this", "at", "till")) from--
            return Found(p, from, i + 1)
        }
        return null
    }

    /**
     * When: a day, an hour, or both, or a length from now ("om två timmar"). An hour said without
     * morning or evening is the next one that comes; [wake] prefers the morning's.
     */
    fun moment(w: List<String>, now: ZonedDateTime, wake: Boolean = false, loose: Boolean = false): Found<Moment>? {
        for (i in w.indices) if (w[i] == "om" || w[i] == "in") {
            val l = length(w.drop(i + 1))?.takeIf { it.from == 0 } ?: continue
            val rest = clock(w)
            val whole = l.value % DAY == 0L
            if (whole) {
                val d = now.toLocalDate().plusDays(l.value / DAY)
                val at = rest?.let { settle(it.value, d, now, part(w)?.value, wake) } ?: d.atTime(9, 0).atZone(now.zone)
                return Found(Moment(at, rest != null), i, maxOf(i + 1 + l.to, rest?.takeIf { it.from >= i + 1 + l.to }?.to ?: 0))
            }
            return Found(Moment(now.plus(l.value, ChronoUnit.MILLIS), true), i, i + 1 + l.to)
        }
        val d = day(w, now.toLocalDate())
        val c = clock(w, loose)
        val p = part(w)
        if (d == null && c == null) return null
        val at = if (c != null) settle(c.value, d?.value, now, p?.value, wake)
        else d!!.value.atTime(when (p?.value) { Part.Morning -> 8; Part.Day -> 14; Part.Evening -> 19; Part.Night -> 22; else -> 9 }, 0).atZone(now.zone)
        val spans = listOfNotNull(d?.let { it.from to it.to }, c?.let { it.from to it.to }, p?.let { it.from to it.to }).sortedBy { it.first }
        // (the words used are one stretch when they stand together; what lies between them is kept by [without])
        return Found(Moment(at, c != null), spans.minOf { it.first }, spans.maxOf { it.second })
    }

    private fun settle(c: Clock, day: LocalDate?, now: ZonedDateTime, part: Part?, wake: Boolean): ZonedDateTime {
        val zone = now.zone
        fun on(d: LocalDate, h: Int) = d.atTime(h % 24, c.m).atZone(zone)
        val late = (c.h % 12) + 12
        if (c.sure) return if (day != null) on(day, c.h) else on(now.toLocalDate(), c.h).let { if (it.isAfter(now)) it else on(now.toLocalDate().plusDays(1), c.h) }
        val h = when (part) {
            Part.Morning -> c.h % 12
            Part.Day, Part.Evening -> late
            Part.Night -> if (c.h % 12 >= 9) late else c.h % 12
            null -> null
        }
        if (day != null) {
            if (h != null) return on(if (part == Part.Night && h < 9) day.plusDays(1) else day, h)
            if (day == now.toLocalDate()) return listOf(on(day, if (c.h == 12) 12 else c.h), on(day, late)).firstOrNull { it.isAfter(now) } ?: on(day, late)
            // (another day: what one would mean by it: "klockan två" is the afternoon, "klockan åtta" the morning)
            return on(day, if (wake) c.h % 12 else if (c.h == 12) 12 else if (c.h in 1..6) late else c.h)
        }
        if (h != null) return on(now.toLocalDate(), h).let { if (it.isAfter(now)) it else on(now.toLocalDate().plusDays(1), h) }
        if (wake) return on(now.toLocalDate(), c.h % 12).let { if (it.isAfter(now)) it else on(now.toLocalDate().plusDays(1), c.h % 12) }
        return listOf(on(now.toLocalDate(), c.h % 12), on(now.toLocalDate(), late), on(now.toLocalDate().plusDays(1), c.h % 12)).first { it.isAfter(now) }
    }

    /** The words without those that said the day, the hour and the part of the day. */
    fun withoutMoment(w: List<String>, now: ZonedDateTime, loose: Boolean = false): List<String> {
        for (i in w.indices) if (w[i] == "om" || w[i] == "in") {
            val l = length(w.drop(i + 1))?.takeIf { it.from == 0 } ?: continue
            val left = w.take(i) + w.drop(i + 1 + l.to)
            return if (l.value % DAY == 0L) clock(left)?.let { left.take(it.from) + left.drop(it.to) } ?: left else left
        }
        var left = w
        listOf<(List<String>) -> Found<*>?>({ clock(it, loose) }, { day(it, now.toLocalDate()) }, { part(it) }).forEach { f -> f(left)?.let { left = left.take(it.from) + left.drop(it.to) } }
        return left
    }

    /** "10 min", "1 h 05", "45 s": what is left, as short as it is said. Never "0 min" while something is left. */
    fun short(ms: Long): String {
        val s = (ms + 999) / 1000
        return when {
            s < 60 -> "$s s"
            s < 3600 -> "${(s + 59) / 60} min"
            s < 86_400 -> ((s + 59) / 60).let { all -> if (all % 60 == 0L) "${all / 60} h" else "${all / 60} h ${all % 60} min" }
            else -> "${(s + 43_200) / 86_400} d"
        }
    }
}
