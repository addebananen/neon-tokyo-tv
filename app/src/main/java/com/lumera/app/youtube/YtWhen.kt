package com.lumera.app.youtube

import com.liskovsoft.mediaserviceinterfaces.data.SearchOptions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Neon Tokyo OS: the times on YouTube's cards read as times: how long ago a video came out, when
 * one still to come begins, and what is left of one begun. From them Subscriptions is laid out as
 * an evening paper, the history by its days, and Home by how long one has (critic of finding
 * something to watch, 26 Dec: a premiere's card said only UPCOMING, and what was new since last
 * time stood among all the rest).
 */
internal object YtWhen {
    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE
    private const val DAY = 24 * HOUR

    private val AGO = Regex("""(\d+)\s*(seconds?|s|minutes?|mins?|min|hours?|h|days?|d|weeks?|w|months?|mo|years?|y)\s+ago""", RegexOption.IGNORE_CASE)

    /** How many of which unit [v]'s card says it came out ago (null: it doesn't say). */
    private fun age(v: YtVideo): Pair<Long, Long>? {
        val m = AGO.find(v.subtitle) ?: AGO.find(v.channel) ?: return if (v.subtitle.contains("just now", ignoreCase = true)) 0L to MINUTE else null
        val n = m.groupValues[1].toLongOrNull() ?: return null
        val unit = m.groupValues[2].lowercase()
        return n to when {
            unit.startsWith("mo") -> 30 * DAY
            unit.startsWith("s") -> 1_000L
            unit.startsWith("m") -> MINUTE
            unit.startsWith("h") -> HOUR
            unit.startsWith("d") -> DAY
            unit.startsWith("w") -> 7 * DAY
            else -> 365 * DAY
        }
    }

    /** How long ago [v] came out, as its card says it, at the least (null: it doesn't say). */
    fun ago(v: YtVideo): Long? = age(v)?.let { (n, unit) -> n * unit }

    /** ... and at the most: "1 day ago" is said until it has been two. */
    fun atMost(v: YtVideo): Long? = age(v)?.let { (n, unit) -> (n + 1) * unit }

    private val US = Regex("""(\d{1,2})/(\d{1,2})/(\d{2,4}),?\s+(\d{1,2})[:.](\d{2})\s*([AP])\.?M""", RegexOption.IGNORE_CASE)
    private val ISO = Regex("""(\d{4})-(\d{2})-(\d{2}),?\s+(\d{1,2})[:.](\d{2})""")

    /** When [v], still to come, begins, as its card says it (null: it doesn't say). */
    fun starts(v: YtVideo, zone: TimeZone = TimeZone.getDefault()): Long? {
        val said = v.subtitle.replace('\u202F', ' ').replace('\u00A0', ' ')
        fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long? =
            if (month !in 1..12 || day !in 1..31 || hour !in 0..23 || minute !in 0..59) null
            else java.util.Calendar.getInstance(zone, Locale.ENGLISH).apply { clear(); set(if (year < 100) 2000 + year else year, month - 1, day, hour, minute) }.timeInMillis
        US.find(said)?.let { m ->
            val (month, day, year, h, min, half) = m.destructured
            return at(year.toInt(), month.toInt(), day.toInt(), h.toInt() % 12 + (if (half.equals("P", ignoreCase = true)) 12 else 0), min.toInt())
        }
        ISO.find(said)?.let { m ->
            val (year, month, day, h, min) = m.destructured
            return at(year.toInt(), month.toInt(), day.toInt(), h.toInt(), min.toInt())
        }
        return null
    }

    /** ... as its badge says it: "Starts 20:00", "Tomorrow 20:00", "Sat 20:00", "3 Jan 20:00"; null once it should have begun. */
    fun startsWord(at: Long, now: Long = System.currentTimeMillis(), zone: TimeZone = TimeZone.getDefault()): String? {
        if (at < now - 10 * MINUTE) return null
        fun format(p: String) = SimpleDateFormat(p, Locale.ENGLISH).apply { timeZone = zone }.format(Date(at))
        fun day(t: Long) = Math.floorDiv(t + zone.getOffset(t), DAY)
        return when (day(at) - day(now)) {
            0L -> "Starts ${format("HH:mm")}"
            1L -> "Tomorrow ${format("HH:mm")}"
            in 2L..6L -> format("EEE HH:mm")
            else -> format("d MMM HH:mm")
        }
    }

    private val SOON = Regex("""^\s*(scheduled|premieres?|premi\u00E4r|starts?|live in|planerad|schemalagd)\b""", RegexOption.IGNORE_CASE)

    /** A card's line of facts without when it begins, which its badge says. */
    fun withoutStart(line: String): String = line.split(" \u2022 ").filterNot { SOON.containsMatchIn(it) || US.containsMatchIn(it) || ISO.containsMatchIn(it) }.joinToString(" \u2022 ")

    // ── Subscriptions, as an evening paper ──

    /** What the paper calls what came out since [since]: "New since Tuesday", "New since 14:05". */
    fun since(since: Long, now: Long, zone: TimeZone = TimeZone.getDefault()): String {
        fun format(p: String) = SimpleDateFormat(p, Locale.ENGLISH).apply { timeZone = zone }.format(Date(since))
        fun day(t: Long) = Math.floorDiv(t + zone.getOffset(t), DAY)
        return "New since " + when (day(now) - day(since)) {
            0L -> format("HH:mm")
            1L -> "yesterday"
            in 2L..6L -> format("EEEE")
            else -> format("d MMM")
        }
    }

    /** [items] with at most [each] of one channel's until every channel has had its: one that puts up ten a day filled the row alone. */
    fun spread(items: List<YtVideo>, each: Int = 2): List<YtVideo> {
        val by = HashMap<String, Int>()
        val (first, rest) = items.partition { v -> by.merge(v.channelId ?: v.channel, 1, Int::plus)!! <= each }
        return first + rest
    }

    const val LIVE = "Live and soon"
    const val WEEK = "New this week"
    const val EARLIER = "Earlier"
    /** ... with nothing new over it. */
    const val LATEST = "Latest from your channels"
    const val SHORTS = "Shorts from your channels"

    /**
     * What the followed channels put up, in the order one would read it: what is on now and what
     * begins within a day, what came since [since] (0: no time before is known, then the last
     * week's), then all the rest, what has been seen last, and their Shorts apart. Everything keeps
     * its order within its part, but for the new, which stand newest first where their cards say when.
     * New is only what came after [since] even if it is as old as its card allows ([earliest]): what was
     * already there at the last look was called new again the next evening. Nor is what a channel had
     * put up when its own pile of them was [opened] ([fold]).
     */
    fun paper(items: List<YtVideo>, since: Long, now: Long, seen: (YtVideo) -> Boolean, came: (YtVideo) -> Long? = { v -> ago(v)?.let { now - it } }, earliest: (YtVideo) -> Long? = { v -> atMost(v)?.let { now - it } }, opened: (YtVideo) -> Long = { 0L }, zone: TimeZone = TimeZone.getDefault()): List<Pair<String, List<YtVideo>>> {
        val all = items.distinctBy { it.key }
        // (one or two are no row of their own: they stay among the rest)
        val shorts = all.filter { it.isShorts }.takeIf { it.size >= 3 }.orEmpty()
        val videos = if (shorts.isEmpty()) all else all.filterNot { it.isShorts }
        val soon = videos.filter { it.isUpcoming }.map { it to starts(it, zone) }.filter { (_, at) -> at == null || at < now + DAY }.sortedBy { it.second ?: Long.MAX_VALUE }.map { it.first }
        val live = videos.filter { it.isLive } + soon
        val left = videos.filterNot { v -> v.isLive || v.isUpcoming }
        val from = if (since > 0L) since else now - 7 * DAY
        val fresh = left.filter { v -> !seen(v) && ((if (since > 0L || opened(v) > 0L) earliest(v) else came(v)) ?: 0L) > maxOf(from, opened(v)) }.sortedByDescending { came(it) }.let { spread(it) }
        val news = fresh.mapTo(HashSet()) { it.key }
        val (old, rest) = left.filterNot { it.key in news }.partition(seen)
        // (what begins later than tomorrow waits after what can be watched, and the rest is every channel's in
        // turn, as the new is: one that put up twelve last week had the first two rows of it; critic, 27 Dec)
        val later = videos.filter { it.isUpcoming && it !in soon }
        return listOf(
            LIVE to live,
            (if (since > 0L) since(since, now, zone) else WEEK) to fresh,
            (if (fresh.isEmpty()) LATEST else EARLIER) to spread(rest) + later + old,
            SHORTS to shorts
        ).filter { it.second.isNotEmpty() }
    }

    /** What the card of a channel's many new ones is known by ([fold]). */
    const val FOLD = "neon-fold:"

    /**
     * [fresh] with a channel's new ones as one card once there are more than [most] of them ("8 new
     * videos"), where its newest stood, and what each such card holds, the oldest first: one that put
     * up eight since Tuesday had two rows of an evening's paper (critic of finding something to watch,
     * 27 Dec). A paper with one channel in it alone stays as it is.
     */
    fun fold(fresh: List<YtVideo>, most: Int = 3): Pair<List<YtVideo>, Map<String, List<YtVideo>>> {
        val many = fresh.filter { !it.channelId.isNullOrBlank() }.groupBy { it.channelId!! }.filterValues { it.size > most }
        if (many.isEmpty() || fresh.distinctBy { it.channelId ?: it.channel }.size < 2) return fresh to emptyMap()
        val done = HashSet<String>()
        val out = fresh.mapNotNull { v ->
            val l = many[v.channelId] ?: return@mapNotNull v
            if (!done.add(v.channelId!!)) return@mapNotNull null
            YtVideo.bare(FOLD + v.channelId).copy(
                title = "${l.size} new videos", channel = bylineName(v.channel), channelId = v.channelId, thumb = v.thumb ?: "https://i.ytimg.com/vi/${v.id}/hqdefault.jpg",
                subtitle = "the oldest first", badge = "${l.size} NEW", kind = YtVideo.Kind.Playlist
            )
        }
        return out to many.map { (id, l) -> FOLD + id to l.asReversed().toList() }.toMap()
    }

    /**
     * Subscriptions' [rows] with the next [page] of them (after [from]) laid under the paper: the last row filled to
     * six, then rows of six, what has been seen last, their Shorts in the Shorts' own row. It was
     * poured into the last row as it came, a row of forty (critic of finding something to watch, 27 Dec).
     */
    fun grown(rows: List<YtRow>, from: com.liskovsoft.mediaserviceinterfaces.data.MediaGroup?, page: YtRow, seen: (YtVideo) -> Boolean): List<YtRow> {
        val i = if (from == null) -1 else rows.indexOfFirst { it.raw === from }
        if (i < 0) return rows
        val had = rows.flatMapTo(HashSet()) { r -> r.items.map { it.key } }
        val shortsAt = rows.indexOfFirst { it.title == SHORTS && it.raw == null }
        val (tall, wide) = page.items.filter { it.key !in had }.distinctBy { it.key }.partition { it.isShorts && shortsAt >= 0 }
        val more = wide.partition(seen).let { (old, rest) -> spread(rest) + old }
        val last = rows[i]
        val fill = (6 - last.items.size).coerceIn(0, more.size)
        val under = more.drop(fill).chunked(6).map { YtRow("", it, null, last.type) }
        // (its key was its name and first card while the list went on from it: kept, for the focus in it)
        val whole = last.copy(items = last.items + more.take(fill), raw = null, seat = last.seat ?: "${last.title}|${last.items.firstOrNull()?.key.orEmpty()}")
        val laid = (listOf(whole) + under).let { l -> l.dropLast(1) + l.last().copy(raw = page.raw) }
        return rows.mapIndexed { n, r -> if (n == shortsAt && tall.isNotEmpty()) r.copy(items = r.items + tall) else r }.let { l -> l.take(i) + laid + l.drop(i + 1) }
    }

    // ── The history, by its days ──

    /** [items] as runs of one day each, by when each was [seenAt] (0: not known here, then its run has no name): the day and how many. */
    fun days(items: List<YtVideo>, seenAt: (String) -> Long, day: (Long) -> String): List<Pair<String?, Int>> {
        // (one seen again elsewhere stands where that was, with an older time here: it is as new as what
        // is under it, or a day came twice down the page; code critic round 63)
        val times = LongArray(items.size) { seenAt(items[it].id) }
        var newest = 0L
        for (i in times.indices.reversed()) if (times[i] > 0L) { newest = maxOf(newest, times[i]); times[i] = newest }
        val out = ArrayList<Pair<String?, Int>>()
        for (at in times) {
            // (one whose day isn't known stands with the one before it: the list is in its order)
            val name = if (at > 0L) day(at).replaceFirstChar { it.uppercase() } else out.lastOrNull()?.first
            if (out.isNotEmpty() && out.last().first == name) out[out.lastIndex] = name to out.last().second + 1 else out += name to 1
        }
        return out
    }

    // ── How long one has ──

    /** How long one has to watch: Home shows what fits, and "Play something" deals from it. */
    enum class Time(val word: String, val from: Long, val to: Long, val options: Int) {
        Any("Any length", 0L, Long.MAX_VALUE, 0),
        // (ten minutes at the least: "About 15 min" laid out videos of seven; function critic round 48)
        Quarter("About 15 min", 10 * MINUTE, 20 * MINUTE, SearchOptions.DURATION_BETWEEN_4_20),
        Half("About 30 min", 20 * MINUTE, 40 * MINUTE, SearchOptions.DURATION_OVER_20),
        Hour("An hour or more", 40 * MINUTE, Long.MAX_VALUE, SearchOptions.DURATION_OVER_20),
        Live("Live now", 0L, 0L, SearchOptions.FEATURE_LIVE);

        fun next(): Time = entries[(ordinal + 1) % entries.size]
    }

    /** What is left of [v] to watch: all of it, but for one begun. */
    fun left(v: YtVideo): Long = if (v.watchedPercent in 1..94) v.durationMs * (100 - v.watchedPercent) / 100 else v.durationMs

    fun fits(v: YtVideo, time: Time): Boolean = when {
        time == Time.Any -> true
        !v.playable || v.isShorts || v.isUpcoming -> false
        time == Time.Live -> v.isLive
        else -> !v.isLive && v.durationMs > 0L && left(v) in time.from until time.to
    }

    const val MORE = "More that fits"

    /**
     * Home's [rows] with only what fits in [time]: what was begun as its own row however few, rows
     * left with hardly any gathered in one at the end, and what is on air from all of them in one.
     */
    fun fitting(rows: List<YtRow>, time: Time): List<YtRow> {
        if (time == Time.Any) return rows
        if (time == Time.Live) return rows.flatMap { it.items }.filter { fits(it, time) }.distinctBy { it.id }.chunked(8)
            .mapIndexed { i, part -> YtRow(if (i == 0) time.word else "", part, null, 0) }
        val few = ArrayList<YtVideo>()
        val out = rows.mapNotNull { r ->
            val items = r.items.filter { fits(it, time) }
            if (items.size >= 3 || (items.isNotEmpty() && r.title == "Continue watching")) r.copy(items = items) else { few += items; null }
        }
        val shown = out.flatMapTo(HashSet()) { r -> r.items.map { it.id } }
        val rest = few.filterNot { it.id in shown }.distinctBy { it.id }
        return if (rest.isEmpty() || (rest.size < 3 && out.isNotEmpty())) out else out + YtRow(MORE, rest, null, 0)
    }

    /** ... and what stands beside them ([HomeExtras]), for what leads and for "Play something". */
    fun fitting(x: HomeExtras, time: Time): HomeExtras {
        if (time == Time.Any) return x
        fun YtRow.fit(): YtRow? = copy(items = items.filter { fits(it, time) }).takeIf { it.items.isNotEmpty() }
        return x.copy(resume = x.resume?.fit(), subs = x.subs?.fit(), live = x.live?.fit(), because = x.because.mapNotNull { it.fit() }, shorts = null, series = null)
    }
}
