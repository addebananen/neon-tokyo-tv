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
internal data class EveningPick(val title: String, val part: String?, val minutes: Int, val sure: Boolean, val progress: Float, val art: String?, val entry: ContinueEntry? = null, /** From the watchlist: not begun, so OK opens its page. */ val saved: Boolean = false) {
    val key: String get() = entry?.let { "${it.type}:${it.id}" } ?: title
    val series: Boolean get() = entry?.type == "series"
    /** A whole one of it, from how much of it is left: what the episode after it takes. */
    val whole: Int get() = if (sure && progress in 0.02f..0.95f) (minutes / (1f - progress)).roundToInt().coerceIn(minutes, 180) else minutes
}

/** The evening from [now] on: what could fill it, and what is already in it. */
internal data class Evening(val now: Long, val picks: List<EveningPick>, val match: Pair<Long, String>? = null, val bed: Long? = null) {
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

    /** Them by when they end, the first first: lines that grow row by row (round 64). */
    val byEnd: List<EveningPick> get() = picks.sortedBy { it.minutes }

    /** Where the [n]th episode in a row ends (1 the one begun). */
    fun end(pick: EveningPick, n: Int): Long = end(pick) + (n - 1).coerceAtLeast(0) * pick.whole * MIN

    /** How many of a series there is time for before [bed], six at the most; 0 when not even the one begun. */
    fun before(pick: EveningPick, bed: Long): Int = (0..5).takeWhile { end(pick, it + 1) <= bed }.count()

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
                // (nor so near that its number gives way to "Now": a tick with no hour under it, h19)
                .filter { it.second in 0.125f..0.965f }
        }

    /** Where midnight falls on it, if it does. */
    val midnight: Long? get() = Calendar.getInstance().apply { timeInMillis = now; add(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis.takeIf { it < now + span }

    /** With nothing begun, what the evening has room for all the same. */
    fun orAny(): Evening = if (match != null) this else withAny()

    /** The same with a match on: what else there would be time for ([EveningPlan]). */
    fun withAny(): Evening = if (picks.isNotEmpty()) this else copy(picks = listOf(
        EveningPick(ANY[0], null, 115, false, 0f, null), EveningPick(ANY[1], null, 50, false, 0f, null)
    ))

    companion object {
        /** What an evening has room for with nothing begun and nothing saved. */
        val ANY = listOf("A film", "An episode")

        /** The evening [entries] (what a profile is in the middle of) make from [now]. */
        fun of(entries: List<ContinueEntry>, now: Long, match: Pair<Long, String>? = null, saved: List<ContinueEntry> = emptyList()): Evening = Evening(
            now,
            // (what is begun comes first; what one has saved fills the evening up to three)
            (entries.take(4) + saved.take((3 - entries.size).coerceAtLeast(0))).mapIndexed { i, e ->
                val known = (e.leftMs / MIN).toInt()
                EveningPick(
                    e.name, episodeLabel(e),
                    // (a next episode not begun has no length yet: an hour less a little for an episode, two for a film)
                    if (known > 0) known else if (e.type == "series") 50 else 115,
                    known > 0, e.progress, e.background ?: e.poster, e, saved = i >= minOf(entries.size, 4)
                )
            },
            match?.takeIf { it.first in now - 2 * HOUR..now + 6 * HOUR }
        )
    }
}

/** When the house goes to bed, minutes into the day, turned in quarters from half past eight to four in the morning. */
internal object Bedtime {
    const val FIRST = 23 * 60 + 30
    const val STEP = 15
    private const val EARLIEST = 20 * 60 + 30
    private const val LATEST = 28 * 60

    fun turned(minutes: Int, step: Int): Int {
        val from = if (minutes < 12 * 60) minutes + 24 * 60 else minutes
        return (from + step * STEP).coerceIn(EARLIEST, LATEST) % (24 * 60)
    }

    /** The next time it is [minutes] by the wall's clock after [now], or null while that is further off than an evening ([within]). */
    fun next(minutes: Int, now: Long, within: Long = 9 * HOUR): Long? {
        val at = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, minutes / 60); set(Calendar.MINUTE, minutes % 60); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now) add(Calendar.DAY_OF_MONTH, 1)
        }.timeInMillis
        return at.takeIf { it - now <= within }
    }

    /** "49 min before bed", "1 h 10 min past bedtime", "Right at bedtime". */
    fun words(end: Long, bed: Long): String {
        val gap = Math.round((bed - end) / MIN.toDouble())
        val n = kotlin.math.abs(gap)
        val long = if (n < 60) "$n min" else if (n % 60 == 0L) "${n / 60} h" else "${n / 60} h ${n % 60} min"
        return if (n <= 5) "right at bedtime" else if (gap > 0) "$long before bed" else "$long past bedtime"
    }
}

// ---- Countdown ----

/** A day to look forward to: [days] left (0 today, below 0 gone by), [share] of the wait already behind. */
internal data class Countdown(val name: String, val day: Long, val days: Int, val share: Float, val yearly: Boolean, val now: Long) {
    val date: String get() = SimpleDateFormat("EEE d MMM", Locale.ENGLISH).apply { timeZone = UTC }.format(day * DAY)

    /** What the day itself is called on its own day, and the words under it. */
    val hails: String get() = when (name) { "New Year" -> "Happy New Year"; "Christmas", "Christmas Eve" -> "Merry Christmas"; else -> name }
    val says: String get() = if (name == "New Year") SimpleDateFormat("'The first day of' yyyy", Locale.ENGLISH).apply { timeZone = UTC }.format(day * DAY) else "Today"

    /** The number and what it counts, as OK turns them: days, weeks, hours. */
    fun count(turn: Int): Pair<String, String> {
        if (days <= 0) return (if (days == 0) "Today" else "${-days}") to (if (days == 0) "" else if (days == -1) "day since" else "days since")
        return when (turn % 3) {
            1 -> if (days >= 14) "${days / 7}" to "weeks${if (days % 7 > 0) " and ${days % 7} ${if (days % 7 == 1) "day" else "days"}" else ""} to" else hours()
            2 -> if (days >= 14) hours() else "$days" to (if (days == 1) "day to" else "days to")
            // (its last evening is told in hours and minutes: "1 day to" stood there until midnight)
            else -> last() ?: ("$days" to (if (days == 1) "day to" else "days to"))
        }
    }

    private val left: Long get() = day * DAY - TimeZone.getDefault().getOffset(now) - now

    /** "5:47 hours to", "47 min to", once under twelve hours are left. */
    private fun last(): Pair<String, String>? = when {
        left !in 1 until 12 * HOUR -> null
        left < HOUR -> "${(left + MIN - 1) / MIN}" to "min to"
        else -> "${left / HOUR}:${"%02d".format(Locale.ROOT, left % HOUR / MIN)}" to "hours to"
    }

    private fun hours(): Pair<String, String> {
        last()?.let { return it }
        val left = (left / HOUR).coerceAtLeast(1)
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
        fun feast(today: Long): Pair<String, Long> = feasts(today).first()

        /** Each of them the next time it comes, the nearest first. */
        fun feasts(today: Long): List<Pair<String, Long>> {
            val y = parts(today).first
            return (y..y + 1).flatMap { year ->
                listOf(
                    "New Year" to dayOf(year, 1, 1),
                    "Walpurgis Night" to dayOf(year, 4, 30),
                    // (Midsummer's Eve is the Friday between the 19th and the 25th of June)
                    "Midsummer" to (19..25).map { dayOf(year, 6, it) }.first { Math.floorMod(it + 3, 7L) == 4L },
                    "Halloween" to dayOf(year, 10, 31),
                    "Christmas Eve" to dayOf(year, 12, 24)
                )
            }.filter { it.second >= today }.distinctBy { it.first }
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

    /** The hour of its day, 0 to 23. */
    val hour: Int get() = Calendar.getInstance(city.timeZone).run { timeInMillis = at; get(Calendar.HOUR_OF_DAY) }

    /** Whoever lives there is up, by the clock alone. */
    val awake: Boolean get() = hour in 7..22

    /** What the hour there means to somebody who thinks of ringing. */
    val callWords: String
        get() = when (hour) {
            in 23..23, in 0..5 -> "Asleep by now"
            6 -> "Soon awake"
            in 7..8 -> "Just up"
            in 9..20 -> "A good time to call"
            else -> "Getting late there"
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

// ---- Weather ----

/**
 * The weather to show at [now]: as read, while that is fresh; read a good while ago, what it was
 * to be this hour, and a word on when it was read ("read 08:12").
 */
internal fun Forecast.standing(now: Long): Pair<Forecast, String?> {
    val age = now - this.now.at
    if (age < 100 * MIN) return this to null
    val hour = hours.lastOrNull { it.at <= now && now - it.at < HOUR }
    val since = "read ${if (dayOf(this.now.at) == dayOf(now)) boardClock(this.now.at) else boardAgo(this.now.at, now)}"
    return (if (hour == null) this else copy(now = this.now.copy(celsius = hour.celsius, kind = hour.kind, day = hour.day))) to since
}

// ---- Note ----

/** A few words left on the board: by whom and when, and for whom ([to], null for everyone) and since when they have [read] it (0: not yet). */
internal data class BoardNote(val words: String, val who: HomeProfile?, val at: Long, val to: HomeProfile? = null, val read: Long = 0L,
    /** What it answers, when it is an answer. */
    val re: String? = null
) {
    /** The line under the words as the one on Home reads it, [mine] when it was written to them: from or for whom, when, and whether it is read. */
    fun under(now: Long, mine: Boolean): String = when {
        mine -> listOfNotNull(who?.name?.let { if (re != null) "$it, to \u201C${if (re.length > 26) re.take(24).trimEnd() + "\u2026" else re}\u201D" else "From $it" }, boardAgo(at, now)).joinToString(" \u00B7 ")
        to != null && read > 0L -> "${to.name} read it ${boardAgo(read, now)}"
        to != null -> "For ${to.name} \u00B7 ${boardAgo(at, now)}"
        else -> listOfNotNull(who?.name, boardAgo(at, now)).joinToString(" \u00B7 ")
    }
}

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
