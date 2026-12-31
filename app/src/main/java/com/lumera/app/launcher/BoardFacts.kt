package com.lumera.app.launcher

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.PI
import com.lumera.app.domain.ContinueEntry

// What Home's widgets say, worked out from what they are given and nothing else (BoardRead.kt reads it).

private const val MIN = 60_000L
private const val HOUR = 60 * MIN
private const val DAY = 24 * HOUR

/** "22:41", in [zone]. */
internal fun boardClock(at: Long, zone: TimeZone = TimeZone.getDefault()): String =
    SimpleDateFormat("HH:mm", Locale.ROOT).apply { timeZone = zone }.format(at)

/** How long ago, in as few words as it takes. */
internal fun boardAgo(at: Long, now: Long): String {
    val gone = now - at
    return when {
        gone < 2 * MIN -> "just now"
        gone < HOUR -> "${gone / MIN} min ago"
        gone < 5 * HOUR -> "${gone / HOUR} h ago"
        dayOf(at) == dayOf(now) -> "today ${boardClock(at)}"
        dayOf(at) == dayOf(now) - 1 -> "yesterday"
        gone < 6 * DAY -> SimpleDateFormat("EEEE", Locale.ENGLISH).format(at)
        gone < 45 * DAY -> "${(gone / (7 * DAY)).coerceAtLeast(1)} w ago"
        else -> SimpleDateFormat("MMMM", Locale.ENGLISH).format(at)
    }
}

/** Days since 1970 by the wall's own calendar, so a day is a day over a change of the clocks too. */
internal fun dayOf(at: Long, zone: TimeZone = TimeZone.getDefault()): Long = Math.floorDiv(at + zone.getOffset(at), DAY)

// ---- Tonight ----

/** One thing the evening could be: [minutes] of it left, so it ends [Evening.end]; [sure] when its length is known. */
internal data class EveningPick(val title: String, val part: String?, val minutes: Int, val sure: Boolean, val progress: Float, val art: String?, val entry: ContinueEntry? = null)

/** The evening from [now] on: what could fill it, and what is already in it. */
internal data class Evening(val now: Long, val picks: List<EveningPick>, val match: Pair<Long, String>? = null) {
    fun end(pick: EveningPick): Long = now + pick.minutes * MIN

    /** "22:41", or "about 22:40" where the length is a guess. */
    fun endWords(pick: EveningPick): String = if (pick.sure) boardClock(end(pick)) else "about ${boardClock((end(pick) + 5 * MIN) / (10 * MIN) * (10 * MIN))}"

    /** How much of the evening is drawn: to a little past the latest end, three hours at the least and seven at most. */
    val span: Long
        get() {
            val far = (picks.take(3).map { it.minutes * MIN } + listOfNotNull(match?.let { it.first - now }?.takeIf { it in 0..6 * HOUR })).maxOrNull() ?: 0L
            return (far + 35 * MIN).coerceIn(3 * HOUR, 7 * HOUR)
        }

    fun share(at: Long): Float = ((at - now).toFloat() / span).coerceIn(0f, 1f)

    /** The whole hours on it, each with its place along the line. */
    val hours: List<Pair<String, Float>>
        get() {
            val zone = TimeZone.getDefault().getOffset(now)
            val first = Math.floorDiv(now + zone, HOUR) * HOUR + HOUR - zone
            // (every other hour once there are more than five)
            val step = if (span > 5 * HOUR) 2 else 1
            return generateSequence(first) { it + HOUR }.takeWhile { it < now + span }.toList()
                .filterIndexed { i, _ -> i % step == 0 }
                .map { SimpleDateFormat("HH", Locale.ROOT).format(it) to share(it) }
                // (none against the line's own start and end, where "Now" and the last words stand)
                .filter { it.second in 0.07f..0.965f }
        }

    /** Where midnight falls on it, if it does. */
    val midnight: Long? get() = Calendar.getInstance().apply { timeInMillis = now; add(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis.takeIf { it < now + span }

    /** With nothing begun, what the evening has room for all the same. */
    fun orAny(): Evening = if (picks.isNotEmpty() || match != null) this else copy(picks = listOf(
        EveningPick("A film", null, 115, false, 0f, null), EveningPick("An episode", null, 50, false, 0f, null)
    ))

    companion object {
        /** The evening [entries] (what a profile is in the middle of) make from [now]. */
        fun of(entries: List<ContinueEntry>, now: Long, match: Pair<Long, String>? = null): Evening = Evening(
            now,
            entries.take(3).map { e ->
                val known = (e.leftMs / MIN).toInt()
                EveningPick(
                    e.name, episodeLabel(e),
                    // (a next episode not begun has no length yet: an hour less a little for an episode, two for a film)
                    if (known > 0) known else if (e.type == "series") 50 else 115,
                    known > 0, e.progress, e.background ?: e.poster, e
                )
            },
            match?.takeIf { it.first in now - 2 * HOUR..now + 6 * HOUR }
        )
    }
}

// ---- Countdown ----

/** A day to look forward to: [days] left (0 today, below 0 gone by), [share] of the wait already behind. */
internal data class Countdown(val name: String, val day: Long, val days: Int, val share: Float, val yearly: Boolean, val now: Long) {
    val date: String get() = SimpleDateFormat("EEE d MMM", Locale.ENGLISH).apply { timeZone = UTC }.format(day * DAY)

    /** The number and what it counts, as OK turns them: days, weeks, hours. */
    fun count(turn: Int): Pair<String, String> {
        if (days <= 0) return (if (days == 0) "Today" else "${-days}") to (if (days == 0) "" else if (days == -1) "day since" else "days since")
        return when (turn % 3) {
            1 -> if (days >= 14) "${days / 7}" to "weeks${if (days % 7 > 0) " and ${days % 7} ${if (days % 7 == 1) "day" else "days"}" else ""} to" else hours()
            2 -> if (days >= 14) hours() else "$days" to (if (days == 1) "day to" else "days to")
            else -> "$days" to (if (days == 1) "day to" else "days to")
        }
    }

    private fun hours(): Pair<String, String> {
        val zone = TimeZone.getDefault()
        val left = ((day * DAY - zone.getOffset(now) - now) / HOUR).coerceAtLeast(1)
        return "%,d".format(Locale.ROOT, left).replace(',', '\u2009') to (if (left == 1L) "hour to" else "hours to")
    }

    /** The stops on the way: the months between, or the weeks when it is near, each with its place on the line. */
    fun stops(from: Long): List<Pair<String, Float>> {
        val whole = (day - from).coerceAtLeast(1)
        val c = Calendar.getInstance(UTC)
        if (whole > 70) {
            c.timeInMillis = from * DAY
            c.set(Calendar.DAY_OF_MONTH, 1)
            val name = SimpleDateFormat("MMM", Locale.ENGLISH).apply { timeZone = UTC }
            return generateSequence { c.add(Calendar.MONTH, 1); (c.timeInMillis / DAY).takeIf { it < day } }.toList()
                .map { name.format(it * DAY) to (it - from).toFloat() / whole }
        }
        return (1..(whole / 7).toInt()).map { "" to it * 7f / whole }.filter { it.second < 0.985f }
    }

    companion object {
        val UTC: TimeZone = TimeZone.getTimeZone("UTC")

        /** The day number of [y]-[m]-[d] (m from 1); a day the month doesn't have is its last. */
        fun dayOf(y: Int, m: Int, d: Int): Long = Calendar.getInstance(UTC).run {
            clear(); set(y, m - 1, 1)
            set(Calendar.DAY_OF_MONTH, d.coerceIn(1, getActualMaximum(Calendar.DAY_OF_MONTH)))
            timeInMillis / DAY
        }

        fun parts(day: Long): Triple<Int, Int, Int> = Calendar.getInstance(UTC).run {
            timeInMillis = day * DAY
            Triple(get(Calendar.YEAR), get(Calendar.MONTH) + 1, get(Calendar.DAY_OF_MONTH))
        }

        /**
         * What a countdown told [opts] says at [now]: "day" (its day number), "since" (the day it was
         * put up), "name", "yearly". One never told a day counts to the next day everyone waits for.
         */
        fun of(opts: Map<String, String>, now: Long): Countdown {
            val today = dayOf(now)
            val told = opts["day"]?.toLongOrNull()
            val yearly = opts["yearly"] == "1" || told == null
            val (name, day) = if (told == null) feast(today) else (opts["name"] ?: "The day") to (if (yearly) nextYearly(told, today) else told)
            // (a year's wait is counted from the last time, one put up lately from that day)
            val from = opts["since"]?.toLongOrNull()?.takeIf { it in day - 366 until day } ?: (day - if (told == null) 60 else 100)
            val share = ((today - from).toFloat() / (day - from).coerceAtLeast(1)).coerceIn(0f, 1f)
            return Countdown(name, day, (day - today).toInt(), share, yearly, now)
        }

        fun from(opts: Map<String, String>, c: Countdown): Long = opts["since"]?.toLongOrNull()?.takeIf { it in c.day - 366 until c.day } ?: (c.day - if (opts["day"] == null) 60 else 100)

        private fun nextYearly(told: Long, today: Long): Long {
            val (_, m, d) = parts(told)
            val y = parts(today).first
            return dayOf(y, m, d).takeIf { it >= today } ?: dayOf(y + 1, m, d)
        }

        /** The next of the days most of the country waits for. */
        fun feast(today: Long): Pair<String, Long> {
            val y = parts(today).first
            return (y..y + 1).flatMap { year ->
                listOf(
                    "New Year" to dayOf(year, 1, 1),
                    "Valborg" to dayOf(year, 4, 30),
                    // (Midsummer's Eve is the Friday between the 19th and the 25th of June)
                    "Midsummer" to (19..25).map { dayOf(year, 6, it) }.first { Math.floorMod(it + 3, 7L) == 4L },
                    "Halloween" to dayOf(year, 10, 31),
                    "Christmas Eve" to dayOf(year, 12, 24)
                )
            }.first { it.second >= today }
        }
    }
}

// ---- Everyone ----

/** What [who] watched last. */
internal data class Seen(val who: HomeProfile, val title: String, val part: String?, val at: Long, val now: Boolean = false, val art: String? = null, val type: String = "", val id: String = "", val profileId: Int = -1)

// ---- City ----

/** A city to look in on, with what stands against its sky. */
internal enum class BoardCity(val key: String, val title: String, val zone: String, val lat: Double, val lon: Double) {
    Tokyo("tokyo", "Tokyo", "Asia/Tokyo", 35.66, 139.75),
    Paris("paris", "Paris", "Europe/Paris", 48.86, 2.29),
    NewYork("newyork", "New York", "America/New_York", 40.75, -73.99),
    London("london", "London", "Europe/London", 51.50, -0.12),
    Sydney("sydney", "Sydney", "Australia/Sydney", -33.86, 151.21),
    Reykjavik("reykjavik", "Reykjavik", "Atlantic/Reykjavik", 64.14, -21.93),
    Dubai("dubai", "Dubai", "Asia/Dubai", 25.20, 55.27),
    SanFrancisco("sanfrancisco", "San Francisco", "America/Los_Angeles", 37.82, -122.48);

    val timeZone: TimeZone get() = TimeZone.getTimeZone(zone)

    companion object { fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Tokyo }
}

/** A city now: how high its sun stands ([sun], degrees over the horizon) and how its clock stands to this one's. */
internal data class CityNow(val city: BoardCity, val at: Long, val sun: Double, val rising: Boolean, val here: TimeZone = TimeZone.getDefault()) {
    val clock: String get() = boardClock(at, city.timeZone)
    val hoursAhead: Double get() = (city.timeZone.getOffset(at) - here.getOffset(at)) / 3_600_000.0

    /** "8 hours ahead", "9 hours behind", "Same time as here". */
    val gapWords: String
        get() {
            val h = kotlin.math.abs(hoursAhead)
            if (h < 0.01) return "Same time as here"
            val n = if (h % 1.0 == 0.0) "${h.toInt()}" else "%.1f".format(Locale.ROOT, h)
            return "$n ${if (h == 1.0) "hour" else "hours"} ${if (hoursAhead > 0) "ahead" else "behind"}"
        }

    /** "tomorrow" or "yesterday" where its day is another than this one. */
    val dayWords: String?
        get() = when (dayOf(at, city.timeZone) - dayOf(at, here)) { 1L -> "tomorrow"; -1L -> "yesterday"; else -> null }

    /** The sea's own look for the light it has ([com.lumera.app.launcher.glass.DeepBlueTide]). */
    val look: String
        get() = when {
            sun > 9 -> "day"
            sun > 0 -> if (rising) "dawn" else "golden"
            sun > -6 -> if (rising) "dawn" else "dusk"
            sun > -13 -> if (rising) "predawn" else "dusk"
            else -> "night"
        }

    /** What the light is like there, in a word or two. */
    val light: String
        get() = when {
            sun > 9 -> if (rising) "Morning sun".takeIf { sun < 25 } ?: "Daylight" else "Daylight"
            sun > 0 -> if (rising) "Early sun" else "Golden hour"
            sun > -6 -> if (rising) "Sunrise" else "Sunset"
            sun > -13 -> if (rising) "Before dawn" else "Dusk"
            else -> "Night"
        }

    companion object {
        fun of(city: BoardCity, at: Long, here: TimeZone = TimeZone.getDefault()): CityNow {
            val sun = sunHeight(at, city.lat, city.lon)
            return CityNow(city, at, sun, sunHeight(at + 10 * MIN, city.lat, city.lon) >= sun, here)
        }
    }
}

/** How high the sun stands at [at] over [lat], [lon], in degrees (within half a degree). */
internal fun sunHeight(at: Long, lat: Double, lon: Double): Double {
    val days = at / 86_400_000.0
    val year = Calendar.getInstance(Countdown.UTC).run { timeInMillis = at; get(Calendar.DAY_OF_YEAR) }
    val g = 2 * PI / 365 * (year - 1 + (days % 1.0) - 0.5)
    val eq = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
    val decl = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) + 0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
    val minutes = (days % 1.0) * 1440 + eq + 4 * lon
    val angle = Math.toRadians(minutes / 4 - 180)
    val la = Math.toRadians(lat)
    return Math.toDegrees(asin(sin(la) * sin(decl) + cos(la) * cos(decl) * cos(angle)))
}

/** A sky's three colours, top, middle and at the horizon, with the sun [sun] degrees up; the evening's warmer than the morning's. */
internal fun skyColours(sun: Double, rising: Boolean): List<Color> {
    val low = if (rising) Color(0xFFFFB9A8) else Color(0xFFFF9A62)
    val keys = listOf(
        -18.0 to listOf(Color(0xFF070B24), Color(0xFF0E1740), Color(0xFF1C2A5E)),
        -10.0 to listOf(Color(0xFF0C1540), Color(0xFF1F2F6E), Color(0xFF4B4E94)),
        -4.0 to listOf(Color(0xFF1C2C66), Color(0xFF6B4C8C), low),
        2.0 to listOf(Color(0xFF3563A8), Color(0xFF9C86B4), Color(0xFFFFC48A)),
        10.0 to listOf(Color(0xFF3D86CC), Color(0xFF86B9E0), Color(0xFFE9DCC8)),
        30.0 to listOf(Color(0xFF2F7FCB), Color(0xFF69AEE2), Color(0xFFBFE0F4))
    )
    if (sun <= keys.first().first) return keys.first().second
    if (sun >= keys.last().first) return keys.last().second
    val i = keys.indexOfLast { it.first <= sun }
    val f = ((sun - keys[i].first) / (keys[i + 1].first - keys[i].first)).toFloat()
    return (0..2).map { lerp(keys[i].second[it], keys[i + 1].second[it], f) }
}

// ---- Note ----

/** A few words left on the board: by whom ([who] a profile's id) and when. */
internal data class BoardNote(val words: String, val who: HomeProfile?, val at: Long)

/** The size a note's words are written in: as large as [words] still has room for in the widget. */
internal fun noteSize(words: String, size: BoardSize): Float {
    val n = words.length
    return when (size) {
        BoardSize.Small -> if (n <= 18) 18f else if (n <= 40) 15.5f else 14f
        BoardSize.Wide -> if (n <= 30) 22f else 17f
        BoardSize.Large -> if (n <= 24) 38f else if (n <= 60) 30f else if (n <= 110) 24f else 20f
    }
}

/** "80 %" of a lamp, or "Off". */
internal fun lampWords(light: HomeLight): String = if (!light.reachable) "No answer" else if (!light.on) "Off" else "${(light.brightness * 100).roundToInt()} %"
