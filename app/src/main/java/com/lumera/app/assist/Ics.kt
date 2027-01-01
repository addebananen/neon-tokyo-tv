package com.lumera.app.assist

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** Something in a calendar. [day]: the whole day, no hour. */
data class Event(val uid: String, val title: String, val from: ZonedDateTime, val to: ZonedDateTime, val day: Boolean = false, val place: String? = null, val free: Boolean = false)

/**
 * Reads a calendar as Outlook, Google and iCloud publish it (RFC 5545): the events between two
 * days, those that come again each on its own day, a moved one where it was moved to, a deleted
 * one not at all. Only what the box needs; what it does not understand it leaves out.
 */
object Ics {
    private class Prop(val name: String, val params: Map<String, String>, val value: String)

    fun read(text: String, from: LocalDate, until: LocalDate, zone: ZoneId): List<Event> {
        val zones = HashMap<String, ZoneId>()
        val out = ArrayList<Event>()
        val single = HashMap<String, HashSet<Long>>()
        class Raw(val p: List<Prop>) { fun one(n: String) = p.firstOrNull { it.name == n }; fun all(n: String) = p.filter { it.name == n } }
        val events = ArrayList<Raw>()
        var open: ArrayList<Prop>? = null
        var deep = 0
        // (the zones it brings itself: what Outlook calls a place the box has never heard of)
        var zone0: ArrayList<Prop>? = null
        for (l in lines(text)) {
            val p = prop(l) ?: continue
            if (p.name == "BEGIN" && p.value == "VTIMEZONE") { zone0 = ArrayList(); continue }
            if (p.name == "END" && p.value == "VTIMEZONE") { zone0?.let { z -> z.firstOrNull { it.name == "TZID" }?.value?.let { id -> (zoneOf(id) ?: runCatching { told(z) }.getOrNull())?.let { zones[id] = it } } }; zone0 = null; continue }
            if (zone0 != null) { zone0.add(p); continue }
            when {
                p.name == "BEGIN" && p.value == "VEVENT" -> { open = ArrayList(); deep = 0 }
                open != null && p.name == "BEGIN" -> deep++
                open != null && p.name == "END" && p.value != "VEVENT" -> deep--
                p.name == "END" && p.value == "VEVENT" -> { open?.let { events += Raw(it) }; open = null }
                // (an alarm inside an event has words of its own)
                open != null && deep == 0 -> open.add(p)
            }
            if (events.size > MOST) break
        }
        fun at(p: Prop, v: String = p.value): Pair<ZonedDateTime, Boolean>? = runCatching {
            if (v.length == 8 || p.params["VALUE"] == "DATE") return@runCatching LocalDate.of(v.substring(0, 4).toInt(), v.substring(4, 6).toInt(), v.substring(6, 8).toInt()).atStartOfDay(zone) to true
            val t = LocalDateTime.of(v.substring(0, 4).toInt(), v.substring(4, 6).toInt(), v.substring(6, 8).toInt(), v.substring(9, 11).toInt(), v.substring(11, 13).toInt(), v.substring(13, 15).toIntOrNull() ?: 0)
            val z = if (v.endsWith("Z")) ZoneOffset.UTC else p.params["TZID"]?.let { id -> zones.getOrPut(id) { zoneOf(id) ?: zone } } ?: zone
            t.atZone(z) to false
        }.getOrNull()

        // the ones moved or changed on their own: their first place is taken from the row they belong to
        for (e in events) {
            val id = e.one("UID")?.value ?: continue
            e.one("RECURRENCE-ID")?.let { r -> at(r)?.let { (t, _) -> single.getOrPut(id) { HashSet() } += t.toEpochSecond() } }
        }
        val first = from.atStartOfDay(zone); val last = until.plusDays(1).atStartOfDay(zone)
        for (e in events) {
            if (e.one("STATUS")?.value.equals("CANCELLED", true)) continue
            val id = e.one("UID")?.value ?: ""
            val (start, day) = e.one("DTSTART")?.let { at(it) } ?: continue
            val long: Duration = e.one("DTEND")?.let { at(it) }?.let { Duration.between(start, it.first) } ?: e.one("DURATION")?.let { runCatching { Duration.parse(it.value.removePrefix("+")) }.getOrNull() } ?: if (day) Duration.ofDays(1) else Duration.ZERO
            val title = words(e.one("SUMMARY")?.value).ifBlank { null } ?: continue
            val place = words(e.one("LOCATION")?.value).ifBlank { null }?.takeIf { !it.startsWith("http") }
            val free = e.one("TRANSP")?.value.equals("TRANSPARENT", true) || e.one("X-MICROSOFT-CDO-BUSYSTATUS")?.value.equals("FREE", true)
            fun put(s: ZonedDateTime) {
                val l = s.withZoneSameInstant(zone)
                val end = if (day) s.toLocalDate().plusDays(maxOf(1, long.toDays())).atStartOfDay(zone) else l.plus(long)
                if (l.isBefore(last) && (end.isAfter(first) || l == first)) out += Event(id, title, l, end, day, place, free)
            }
            val rule = e.one("RRULE")?.value
            if (rule == null || e.one("RECURRENCE-ID") != null) { put(start); continue }
            val gone = HashSet<Long>()
            for (x in e.all("EXDATE")) for (v in x.value.split(',')) at(x, v.trim())?.let { gone += it.first.toEpochSecond() }
            val moved = single[id].orEmpty()
            for (s in again(rule, start, last) { v -> at(Prop("UNTIL", if (v.length == 8) mapOf("VALUE" to "DATE") else emptyMap(), v))?.first }) {
                if (s.plus(long).isBefore(first)) continue
                val k = s.toEpochSecond()
                if (k !in gone && k !in moved) put(s)
            }
        }
        return out.distinctBy { Triple(it.uid, it.from.toEpochSecond(), it.title) }.sortedWith(compareBy({ it.from.toEpochSecond() }, { it.title }))
    }

    /** Every time of a row until [last], from its first. */
    private fun again(rule: String, start: ZonedDateTime, last: ZonedDateTime, time: (String) -> ZonedDateTime?): Sequence<ZonedDateTime> {
        val r = rule.split(';').associate { it.substringBefore('=').uppercase() to it.substringAfter('=', "") }
        val every = (r["INTERVAL"]?.toLongOrNull() ?: 1).coerceAtLeast(1)
        val count = r["COUNT"]?.toIntOrNull()
        val until = r["UNTIL"]?.let(time)?.let { if (r["UNTIL"]!!.length == 8) it.plusDays(1).minusSeconds(1) else it }
        val days = r["BYDAY"]?.split(',')?.mapNotNull { d -> DAYS[d.takeLast(2)]?.let { (d.dropLast(2).toIntOrNull() ?: 0) to it } }.orEmpty()
        val monthDays = r["BYMONTHDAY"]?.split(',')?.mapNotNull { it.toIntOrNull() }.orEmpty()
        val months = r["BYMONTH"]?.split(',')?.mapNotNull { it.toIntOrNull() }.orEmpty()
        val pos = r["BYSETPOS"]?.split(',')?.mapNotNull { it.toIntOrNull() }.orEmpty()
        val t = start.toLocalTime(); val z = start.zone; val d0 = start.toLocalDate()
        val week = DAYS[r["WKST"]] ?: DayOfWeek.MONDAY

        fun inMonth(m: LocalDate): List<LocalDate> {
            val l = when {
                monthDays.isNotEmpty() -> monthDays.mapNotNull { n -> val k = if (n < 0) m.lengthOfMonth() + 1 + n else n; if (k in 1..m.lengthOfMonth()) m.withDayOfMonth(k) else null }.filter { d -> days.isEmpty() || days.any { it.second == d.dayOfWeek } }
                days.isNotEmpty() -> days.flatMap { (n, d) ->
                    val all = generateSequence(m.withDayOfMonth(1).with(TemporalAdjusters.nextOrSame(d))) { it.plusWeeks(1) }.takeWhile { it.month == m.month }.toList()
                    if (n == 0) all else listOfNotNull(if (n > 0) all.getOrNull(n - 1) else all.getOrNull(all.size + n))
                }
                d0.dayOfMonth <= m.lengthOfMonth() -> listOf(m.withDayOfMonth(d0.dayOfMonth))
                else -> emptyList()
            }.distinct().sorted()
            return if (pos.isEmpty()) l else pos.mapNotNull { p -> if (p > 0) l.getOrNull(p - 1) else l.getOrNull(l.size + p) }.sorted()
        }

        val dates: Sequence<LocalDate> = when (r["FREQ"]?.uppercase()) {
            "DAILY" -> generateSequence(d0) { it.plusDays(every) }.filter { d -> (days.isEmpty() || days.any { it.second == d.dayOfWeek }) && (months.isEmpty() || d.monthValue in months) }
            "WEEKLY" -> {
                val from = d0.with(TemporalAdjusters.previousOrSame(week))
                val on = (days.map { it.second }.ifEmpty { listOf(d0.dayOfWeek) }).map { ((it.value - week.value + 7) % 7).toLong() }.sorted()
                generateSequence(from) { it.plusWeeks(every) }.flatMap { w -> on.asSequence().map { w.plusDays(it) } }
            }
            "MONTHLY" -> generateSequence(d0.withDayOfMonth(1)) { it.plusMonths(every) }.flatMap { inMonth(it).asSequence() }
            "YEARLY" -> generateSequence(d0.withDayOfMonth(1)) { it.plusYears(every) }.flatMap { y ->
                if (months.isEmpty() && days.isEmpty() && monthDays.isEmpty()) (if (d0.dayOfMonth <= y.lengthOfMonth()) sequenceOf(y.withDayOfMonth(d0.dayOfMonth)) else emptySequence())
                else months.ifEmpty { listOf(d0.monthValue) }.sorted().asSequence().flatMap { inMonth(y.withMonth(it)).asSequence() }
            }
            else -> sequenceOf(d0)
        }
        // (a row may have begun years ago: ten thousand steps are all of them, and never a loop without an end)
        var n = 0
        return dates.take(20_000).filter { !it.isBefore(d0) }.map { it.atTime(t).atZone(z) }
            .takeWhile { !it.isAfter(last) && (until == null || !it.isAfter(until)) && (count == null || n++ < count) }
    }

    private val DAYS = mapOf("MO" to DayOfWeek.MONDAY, "TU" to DayOfWeek.TUESDAY, "WE" to DayOfWeek.WEDNESDAY, "TH" to DayOfWeek.THURSDAY, "FR" to DayOfWeek.FRIDAY, "SA" to DayOfWeek.SATURDAY, "SU" to DayOfWeek.SUNDAY)

    /** Long lines are broken with a space first on the next. */
    private fun lines(t: String): Sequence<String> = sequence {
        var l: StringBuilder? = null
        for (x in t.lineSequence()) {
            val s = x.trimEnd('\r')
            if (s.startsWith(' ') || s.startsWith('\t')) { l?.append(s, 1, s.length); continue }
            l?.let { yield(it.toString()) }
            l = StringBuilder(s)
        }
        l?.let { yield(it.toString()) }
    }

    private fun prop(l: String): Prop? {
        var quoted = false
        var colon = -1
        for (i in l.indices) { if (l[i] == '"') quoted = !quoted else if (l[i] == ':' && !quoted) { colon = i; break } }
        if (colon <= 0) return null
        val head = l.substring(0, colon).split(Regex(";(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)"))
        return Prop(head[0].uppercase(), head.drop(1).associate { it.substringBefore('=').uppercase() to it.substringAfter('=', "").trim('"') }, l.substring(colon + 1).trim())
    }

    private fun words(s: String?): String = s.orEmpty().replace("\\n", " ").replace("\\N", " ").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\").replace(Regex("\\s+"), " ").trim()

    /** A zone by what the calendar says of it: how far from Greenwich in winter and summer, and when it turns. */
    private fun told(p: List<Prop>): ZoneId? {
        class Part(val summer: Boolean) { var to: ZoneOffset? = null; var month = 0; var from = "" }
        val parts = ArrayList<Part>()
        for (x in p) when (x.name) {
            "BEGIN" -> if (x.value == "STANDARD" || x.value == "DAYLIGHT") parts += Part(x.value == "DAYLIGHT")
            "TZOFFSETTO" -> parts.lastOrNull()?.to = ZoneOffset.of(x.value.let { v -> v.take(3) + ":" + v.drop(3).take(2) })
            "DTSTART" -> parts.lastOrNull()?.let { it.from = x.value; if (it.month == 0) it.month = x.value.substring(4, 6).toInt() }
            "RRULE" -> Regex("BYMONTH=(\\d+)").find(x.value)?.let { parts.lastOrNull()?.month = it.groupValues[1].toInt() }
        }
        val plain = parts.filter { !it.summer && it.to != null }.maxByOrNull { it.from }?.to ?: return null
        val summer = parts.filter { it.summer && it.to != null }.maxByOrNull { it.from }?.takeIf { it.to != plain } ?: return plain
        val year = LocalDate.now().year
        fun LocalDate.at(z: ZoneId) = z.rules.getOffset(atTime(12, 0))
        // (a place that keeps the same hours: the month before it turns and the month after)
        val turns = LocalDate.of(year, summer.month, 1)
        return ZoneId.getAvailableZoneIds().asSequence().filter { '/' in it && !it.startsWith("Etc") && !it.startsWith("SystemV") }.sorted().map { ZoneId.of(it) }
            .firstOrNull { z -> turns.at(z) == plain && turns.plusMonths(1).plusDays(5).at(z) == summer.to && parts.filter { !it.summer }.maxByOrNull { it.from }!!.month.let { m -> LocalDate.of(year, m, 1).at(z) == summer.to && LocalDate.of(year, m, 1).plusMonths(1).plusDays(5).at(z) == plain } } ?: plain
    }

    /** Outlook names its zones in Windows' own words. */
    private fun zoneOf(id: String): ZoneId? = runCatching { ZoneId.of(id) }.getOrNull() ?: WINDOWS[id]?.let { ZoneId.of(it) } ?: id.substringAfterLast('/', "").takeIf { it.isNotEmpty() }?.let { c -> ZoneId.getAvailableZoneIds().firstOrNull { it.endsWith("/$c") } }?.let { ZoneId.of(it) }
    private val WINDOWS = mapOf(
        "W. Europe Standard Time" to "Europe/Berlin", "Central European Standard Time" to "Europe/Warsaw", "Romance Standard Time" to "Europe/Paris", "Central Europe Standard Time" to "Europe/Budapest", "GMT Standard Time" to "Europe/London", "FLE Standard Time" to "Europe/Helsinki",
        "E. Europe Standard Time" to "Europe/Chisinau", "GTB Standard Time" to "Europe/Bucharest", "Turkey Standard Time" to "Europe/Istanbul", "Russian Standard Time" to "Europe/Moscow", "Greenwich Standard Time" to "Atlantic/Reykjavik", "UTC" to "UTC", "Eastern Standard Time" to "America/New_York",
        "Central Standard Time" to "America/Chicago", "Mountain Standard Time" to "America/Denver", "Pacific Standard Time" to "America/Los_Angeles", "India Standard Time" to "Asia/Kolkata", "China Standard Time" to "Asia/Shanghai", "Tokyo Standard Time" to "Asia/Tokyo", "AUS Eastern Standard Time" to "Australia/Sydney"
    )
    private const val MOST = 20_000
}
