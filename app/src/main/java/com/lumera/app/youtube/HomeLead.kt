package com.lumera.app.youtube

/**
 * Neon Tokyo OS: the one thing Home leads with, large: where one left off, the next episode, a
 * channel one follows live, its newest, or YouTube's first pick; and beside it "Play something",
 * a run of videos dealt from the page for an evening with nothing chosen (gap critic, 25 Dec: Home
 * read as an even grid of a hundred equal cards, with no answer to "what now?").
 */
internal object HomeLead {
    /** The card's id for "Play something". */
    const val SOMETHING = "neon-something"

    enum class Kind { Resume, Next, Live, New, Pick, Session, Mix, Disk, Shelf }

    /** [video] led with, [why] over its name and [facts] under it; [row]: where it came from. */
    data class Lead(
        val kind: Kind, val video: YtVideo, val why: String, val facts: String, val row: YtRow?,
        /** The music as it was left, a button beside a mix that leads before it. */
        val also: YtVideo? = null,
        /** Chosen to lead by hand ([YtMine.leadsHome]). */
        val hand: Boolean = false
    )

    private val FRESH = Regex("\\b(\\d+)\\s*(second|minute|min|hour|hr|h)s?\\b\\s*(ago)?|\\b(just now|today)\\b", RegexOption.IGNORE_CASE)
    private const val DAY = 24 * 3_600_000L
    /** What one left off, or the episode after it, leads for this long; then something newer does. */
    const val LATELY_MS = 4 * DAY
    /** An answer older than this has nothing "new" in it, and one older than [ON_AIR_MS] nothing live. */
    private const val NEWS_MS = 12 * 3_600_000L
    private const val ON_AIR_MS = 2 * 3_600_000L

    /**
     * What to lead with: [seenAt] tells when a video was last watched here (0: not known, taken as
     * lately), [seen] whether it was begun or seen here, [next] whether a card is an episode to come,
     * [led] whether a pick led another evening and was left alone.
     * Null: nothing that can lead.
     */
    fun pick(rows: List<YtRow>, extras: HomeExtras, now: Long, seenAt: (String) -> Long, seen: (String) -> Boolean, next: (YtVideo) -> Boolean, led: (String) -> Boolean = { false }, /** an evening like this one: what fits in it leads before what doesn't */ usual: YtUsual.Evening? = null): Lead? {
        fun ok(v: YtVideo) = v.playable && v.kind == YtVideo.Kind.Video && !v.isShorts && !v.isUpcoming && v.title.isNotBlank() && v.id.length == 11
        // (a frame kept out of a video, hung over the whole of Home: Play is there again; critic round 80)
        extras.chosen?.second?.takeIf { it.id.startsWith(YtFrames.CARD) }?.let { return Lead(Kind.New, it, "You kept this", it.channel, null, hand = true) }
        // (what one let lead Home, as long as it has something not begun here; critic round 77)
        extras.chosen?.let { (card, v) -> if (ok(v) && !seen(v.id)) return Lead(Kind.New, v, YtLists.nameOf(card), facts(v), null, hand = true) }
        extras.resume?.let { r ->
            // (the first that leads, not the row's first alone: one nearly over, or left days ago,
            // stood in the way of the episode after it; function critic round 45)
            r.items.filter { ok(it) && !it.isLive }.forEach { v ->
                val at = seenAt(v.id)
                if (next(v)) return Lead(Kind.Next, v, v.subtitle.ifBlank { "Next episode" }, listOf(named(v.channel), lasts(v)).filter { it.isNotEmpty() }.joinToString("  \u00B7  "), r)
                // (tried for half a minute and left is no more than that: it led the page for four days;
                // critic of finding something to watch, 26 Dec, round 2)
                val into = v.watchedPercent >= 10 || v.durationMs * v.watchedPercent / 100 >= 5 * 60_000L
                if (into && !YtLists.over(v.watchedPercent, v.durationMs) && (at == 0L || now - at < LATELY_MS)) return Lead(Kind.Resume, v, "Continue watching", listOf(who(v), left(v)).filter { it.isNotBlank() }.joinToString("  \u00B7  "), r)
            }
        }
        // (from last week's page off the disk, before a fresh one came, "3 hours ago" led as new)
        val age = if (extras.subsAt > 0L) now - extras.subsAt else 0L
        if (age < ON_AIR_MS) extras.subs?.items?.firstOrNull { ok(it) && it.isLive }?.let { return Lead(Kind.Live, it, "Live from your channels", who(it), extras.subs) }
        if (age < NEWS_MS) extras.subs?.items?.firstOrNull { ok(it) && !it.isLive && it.watchedPercent < 5 && !seen(it.id) && FRESH.containsMatchIn(it.subtitle) }?.let { return Lead(Kind.New, it, "New from your channels", facts(it), extras.subs) }
        // (signed out, what goes with the last video watched here comes before what everyone is shown)
        val own = if (extras.becauseFirst) extras.because else emptyList()
        // (one that led yesterday and was left alone doesn't ask again tonight, while there is another)
        val from = own + rows.filterNot { HomeRows.isShorts(it) }
        fun leads(v: YtVideo) = ok(v) && !v.isLive && v.watchedPercent < 5 && !seen(v.id) && v.durationMs >= 3 * 60_000L && !HomeRows.looksLikeMusic(v)
        // (among the first rows alone: what fits is no reason to fetch something from the page's foot)
        if (usual != null) from.take(4).forEach { r -> r.items.take(12).firstOrNull { leads(it) && !led(it.id) && usual.fits(it) }?.let { return Lead(Kind.Pick, it, usual.word, facts(it), r) } }
        for (again in listOf(false, true)) from.forEachIndexed { i, r ->
            r.items.firstOrNull { leads(it) && (again || !led(it.id)) }
                // (by its row's own name: "Popular now" stood over what a search for nature had found)
                // (but for the page's first row, whose name stands right under it: said twice; critic round 76)
                ?.let { return Lead(Kind.Pick, it, if (i == 0 && own.isEmpty() && !extras.becauseFirst) "Picked for you" else named(r, extras), facts(it), r) }
        }
        return null
    }

    private val EVERYTHING = Regex("^(recommended|rekommenderat|rekommenderas|home|hem|for you|f\u00F6r dig|videos|videor)$", RegexOption.IGNORE_CASE)
    /** A row of songs, by its name. */
    private val SONGS = Regex("\\b(music|musik|musikvideor|songs?|l\u00E5tar|concerts?|konserter|live performances|karaoke|mixes|mixar)\\b", RegexOption.IGNORE_CASE)

    /** What a card of [r] is there for: the row's name, unless it says nothing. */
    private fun named(r: YtRow, extras: HomeExtras): String = r.title.trim().let { t ->
        if (t.isEmpty() || EVERYTHING.matches(t)) (if (extras.becauseFirst) "Popular now" else "Picked for you") else t
    }

    /** The first stream on air in [rows], leading Home once only what is live was asked for ([YtWhen.Time.Live]). */
    fun onAir(rows: List<YtRow>): Lead? = rows.firstNotNullOfOrNull { r ->
        r.items.firstOrNull { it.playable && it.isLive && it.title.isNotBlank() && it.id.length == 11 }?.let { Lead(Kind.Live, it, "Live now", who(it), r) }
    }

    /**
     * What the music tab leads with: the music as it was left, while there is a way back to it
     * ([YtSession]), else "Your mix" ([MusicListens]), said to be this [hour]'s when the picks are;
     * a mood's own shelves lead with nothing. Left longer ago than this evening ([lately] false), the
     * mix made for now comes first and the way back stands beside it: half a song from last week met
     * whoever wanted something on at dinner (critic of an evening with music, 26 Dec).
     */
    fun music(rows: List<YtRow>, hour: String? = null, lately: Boolean = true, shelf: Boolean = false): Lead? {
        fun of(id: String): Pair<YtVideo, YtRow>? = rows.firstNotNullOfOrNull { r -> r.items.firstOrNull { it.id == id }?.let { it to r } }
        val left = of(YtSession.CARD)
        left?.takeIf { lately || of(MusicListens.MIX_ID) == null }?.let { (v, r) -> return Lead(Kind.Session, v.copy(title = v.title.removePrefix("Continue: ")), "Back to your music", v.subtitle, r) }
        of(MusicListens.MIX_ID)?.let { (v, r) ->
            val names = r.items.filter { it.id != v.id }.map { MusicListens.leadArtist(it.channel).trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(3)
            return Lead(Kind.Mix, v, hour ?: "Made for you", if (names.isEmpty()) "Endless, from what you play" else names.joinToString(", ") + " and more like them", r, also = left?.first)
        }
        // (nothing heard here yet: the page's own first playlist, under its shelf's name; a new listener's
        // page began with an even row of small sleeves: looks critic round 69)
        if (shelf) for (r in rows) {
            if (r.title.isBlank() || r.items.size < 3) continue
            val v = r.items.firstOrNull { it.kind == YtVideo.Kind.Playlist && !it.playable && it.id.startsWith("VL") && !it.thumb.isNullOrBlank() } ?: continue
            return Lead(Kind.Shelf, v, r.title.trim(), line(v), r)
        }
        return null
    }

    /**
     * With no network: the music as it was left ([left]) while its own song is whole on this TV
     * ([ready]), else the songs that are, all of [row]; never something that could only fail
     * (function critic round 46: the music tab led with a mix it couldn't play).
     */
    fun onDisk(row: YtRow, left: Lead?, ready: (String) -> Boolean): Lead {
        if (left?.kind == Kind.Session && ready(YtSession.now()?.song?.id.orEmpty())) return left
        val n = row.items.size
        val min = (row.items.sumOf { it.durationMs } + 30_000L) / 60_000L
        return Lead(Kind.Disk, YtVideo.bare(YtAhead.CARD, if (n == 1) "1 song is on this TV" else "$n songs are on this TV"), "Ready to play",
            (if (n == 1) "It plays" else "They play") + " without the internet" + if (min >= 2) "  \u00B7  about " + (if (min >= 90) "${(min + 30) / 60} h" else "$min min") else "", row)
    }

    /** A count with nothing said of what it counts ("22M"), as the cards' own lines have it; never a year. */
    private val COUNT = Regex("(?!(?:19|20)\\d\\d$)[\\d.,]+\\s?[KMB]?")

    private fun who(v: YtVideo): String = named(v.channel).ifBlank { v.subtitle.trim() }

    /** The name alone, without the "@handle" some cards carry after it. */
    private fun named(channel: String): String = channel.unmarked().split(Regex("\\s*[\u2022\u00B7]\\s*")).map { it.trim() }.let { l -> l.filterNot { it.startsWith("@") }.ifEmpty { l } }.filter { it.isNotEmpty() }.joinToString(" \u2022 ")

    /** Some lists give a line's parts apart by wide spaces, not dots: "Red Arcade   139K   12d ago" was read out so (run 857). */
    private val APART = Regex("\\s*\u2022\\s*|[\\s\\u00A0]{2,}|\\n")
    /** What marks a video, no part of what is said of it. */
    private val MARKS = setOf("CC", "4K", "8K", "HD", "HDR", "4K HDR", "8K HDR", "VR180", "360\u00B0")

    /** "Red Arcade · 1.8M views · 2y ago", as the cards under it say it. */
    internal fun line(v: YtVideo): String = HomeRows.cardLine(named(v.channel), v.subtitle.trim()).split(APART).map { it.trim() }.filter { it.isNotEmpty() && it.uppercase() !in MARKS }
        .mapIndexed { i, p -> HomeRows.shortAge(p).let { if (it != p) "$it ago" else if (i > 0 && COUNT.matches(p)) "$p views" else p } }.joinToString("  \u00B7  ")

    /** [line] with how long it is, or what is left of it, or when it begins: a card's facts said whole, over the rows. */
    internal fun facts(v: YtVideo): String {
        if (v.kind == YtVideo.Kind.Channel) return ""
        val dot = "  \u00B7  "
        val starts = if (v.isUpcoming) YtWhen.starts(v)?.let { YtWhen.startsWord(it) } else null
        val parts = line(v).split(dot).filterNot { starts != null && YtWhen.withoutStart(it).isBlank() }
        // (a record's own line names its singer again, with who else sings on it: once is enough)
        val once = if (parts.size > 1 && parts[0].isNotBlank() && parts[1].startsWith(parts[0], ignoreCase = true) && !parts[1].drop(parts[0].length).firstOrNull().let { it != null && it.isLetterOrDigit() }) parts.drop(1) else parts
        val long = starts ?: if (v.isLive || v.isUpcoming) "" else if (v.watchedPercent in 1..94) left(v) else lasts(v)
        return (once + long).filter { it.isNotBlank() }.joinToString(dot)
    }

    /** "24 min", how long [v] is ("" when it isn't known). */
    private fun lasts(v: YtVideo): String {
        val min = (v.durationMs + 30_000L) / 60_000L
        return if (v.durationMs <= 0L) "" else if (min < 1) "Under a minute" else if (min >= 60) hours(min) else "$min min"
    }

    /** "14 min left", from the length and how much was seen. */
    internal fun left(v: YtVideo): String {
        if (v.durationMs <= 0L) return ""
        val min = ((v.durationMs * (100 - v.watchedPercent.coerceIn(0, 100)) / 100) + 30_000L) / 60_000L
        return if (min < 1) "Almost done" else if (min >= 60) "${hours(min)} left" else "$min min left"
    }

    /** "1 h 5 min", and an hour to the minute "1 h", not "1 h 0 min". */
    private fun hours(min: Long): String = "${min / 60} h" + if (min % 60 == 0L) "" else " ${min % 60} min"

    /**
     * [rows], each with its key ([HomeRows.keys]), without the card that leads: standing large at the
     * top, it isn't said twice. The keys are the whole rows' own, so a row whose first card leads
     * (or no longer does) is the same row, and what is in focus in it stays.
     */
    fun rest(rows: List<YtRow>, lead: Lead?): List<Pair<String, YtRow>> {
        val keyed = HomeRows.keys(rows) zip rows
        if (lead == null) return keyed
        // (in every row that has it: it stood a second time two rows down; critic, 26 Dec, round 2)
        return keyed.mapNotNull { (k, r) ->
            if (r.items.none { it.id == lead.video.id }) k to r
            else r.copy(items = r.items.filterNot { it.id == lead.video.id }).takeIf { it.items.isNotEmpty() }?.let { k to it }
        }
    }

    /** Fewer cards than this are no row to open the page with. */
    private const val FEW = 3

    /**
     * [rows] under the card that leads, with what is left to go on with put where it belongs: the
     * series in a row of their own come into Continue watching while that is short (one show stood in
     * both, a card each), and a Continue watching still short of [FEW] waits under the first shelf of
     * something new: two cards alone took the first screen after the lead (critics of finding
     * something and of looks, 27 Dec). [held]: the row the focus is in, which is never moved from where
     * it stood among [was], the rows as they were last laid.
     */
    fun settled(rows: List<Pair<String, YtRow>>, held: String?, was: List<String> = emptyList()): List<Pair<String, YtRow>> {
        val going = rows.indexOfFirst { it.first == "resume" }
        if (going !in 0..1) return rows
        if (held == "resume") {
            // (as it was laid: in its place, with the series in it if they were)
            val at = was.indexOf("resume")
            if (at < 0) return rows
            val own = rows.firstOrNull { it.first == "series" }?.takeIf { "series" !in was }
            val (k, r) = rows[going]
            val mine = k to if (own == null) r else r.copy(items = (r.items + own.second.items).distinctBy { it.key })
            return rows.filterNot { it.first == "resume" || it === own }.toMutableList().also { l -> l.add(at.coerceAtMost(l.size), mine) }
        }
        val series = rows.indexOfFirst { it.first == "series" }
        val r = rows[going].second
        var out = rows
        if (series >= 0 && held != "series" && r.items.size < FEW) {
            fun plain(t: String) = OwnSearch.plain(t).replace(" ", "")
            val more = rows[series].second.items.filterNot { s ->
                r.items.any { v -> (v.channelId == null || s.channelId == null || v.channelId == s.channelId) && plain(s.title).let { it.isNotEmpty() && it in plain(v.title) } }
            }
            // (a short row of series alone; four and more are a row that says what it is)
            if (rows[series].second.items.size <= FEW) out = rows.mapIndexedNotNull { i, p -> if (i == series) null else if (i == going) p.first to r.copy(items = r.items + more) else p }
        }
        val at = out.indexOfFirst { it.first == "resume" }
        val now = out[at]
        if (now.second.items.size >= FEW) return out
        val shelf = out.withIndex().firstOrNull { (i, p) -> i > at && p.first != "series" && p.second.items.size >= FEW }?.index ?: return out
        return out.toMutableList().also { l -> l.removeAt(at); l.add(shelf, now) }
    }

    private const val HOLD_MS = 20 * 60_000L

    /**
     * Which of the two leads: [old] ([since] when), once a key was pressed ([touched]), stays while the
     * page fills in and freshens round it, so Play never comes to mean another video under the thumb;
     * until it has been watched ([seenAt]), is gone from [rows], or has led a good while.
     */
    fun keep(old: Lead?, since: Long, fresh: Lead?, rows: List<YtRow>, touched: Boolean, now: Long, onIt: Boolean = false, seenAt: (String) -> Long): Lead? {
        // (let lead, or let go again, by hand: that is what one came back to Home to see; it waited twenty minutes)
        if (old == null || fresh == null || !touched || fresh.video.id == old.video.id) return fresh
        // (but the newest of what was let lead never takes the place of the one read under the thumb; critic round 78)
        if (fresh.hand && old.hand && onIt && seenAt(old.video.id) <= since && fresh.why == old.why) return old
        if (fresh.hand || old.hand) return fresh
        return if (now - since < HOLD_MS && seenAt(old.video.id) <= since && rows.any { r -> r.items.any { it.id == old.video.id } }) old else fresh
    }

    /**
     * An evening dealt from the page, out of three piles in turn, so any three beside each other are
     * three answers: somebody one follows, what goes with the last videos watched, something else
     * (critic, 26 Dec, round 3: with many channels followed, deal after deal was the same kind). None
     * seen or begun, no songs, four minutes to an hour, one from a channel until the others have had
     * theirs. [order] deals each pile (a shuffle; the tests' own). [longest]: past an hour only when
     * that long was asked for ([YtWhen.Time]).
     */
    fun something(rows: List<YtRow>, extras: HomeExtras, seen: (String) -> Boolean, order: (List<YtVideo>) -> List<YtVideo> = { it.shuffled() }, longest: Long = 60 * 60_000L): List<YtVideo> {
        fun fits(v: YtVideo) = v.playable && v.kind == YtVideo.Kind.Video && !v.isShorts && !v.isLive && !v.isUpcoming &&
            v.durationMs in 4 * 60_000L..longest && v.watchedPercent < 5 && !seen(v.id) && !HomeRows.looksLikeMusic(v)
        val piles = listOf(
            extras.subs?.items.orEmpty().filter { fits(it) }.take(12),
            extras.because.flatMap { r -> r.items.filter { fits(it) }.take(6) },
            rows.filterNot { HomeRows.isShorts(it) || SONGS.containsMatchIn(it.title) }.take(10).flatMap { r -> r.items.filter { fits(it) }.take(5) }
        ).map { ArrayDeque(order(it.distinctBy { v -> v.id })) }
        val run = ArrayList<YtVideo>()
        val by = HashMap<String, Int>()
        fun who(v: YtVideo) = v.channelId ?: v.channel
        while (run.size < 15 && piles.any { it.isNotEmpty() }) for (at in piles.indices) {
            // (a pile that is out gives its turn to the next that isn't)
            val pile = (piles.drop(at) + piles.take(at)).firstOrNull { it.isNotEmpty() } ?: break
            val v = pile.minByOrNull { by[who(it)] ?: 0 } ?: break
            pile.remove(v)
            if (run.any { it.id == v.id }) continue
            by.merge(who(v), 1, Int::plus)
            run += v
        }
        return run.take(15)
    }

    /** Why [v] was dealt: whose it is, or the row it came from. */
    fun because(v: YtVideo, rows: List<YtRow>, extras: HomeExtras): String {
        fun YtRow.has() = items.any { it.id == v.id }
        extras.because.firstOrNull { it.has() }?.let { return it.title }
        if (extras.subs?.has() == true) return if (FRESH.containsMatchIn(v.subtitle)) "New from a channel you follow" else "From a channel you follow"
        return rows.firstOrNull { it.has() }?.let { named(it, extras) } ?: "Picked for you"
    }

    /** Where [id] stands in the evening dealt, as the player says it over its name. */
    fun place(evening: List<String>, id: String?): String? =
        evening.indexOf(id).takeIf { it >= 0 && evening.size > 1 }?.let { "Play something  \u00B7  ${it + 1} of ${evening.size}" }

    /** "23 min · Red Arcade": what one asks of a card laid out to choose from, how long and whose. */
    internal fun brief(v: YtVideo): String =
        listOf(if (v.isLive) "Live now" else if (v.watchedPercent in 1..94) left(v) else lasts(v), named(v.channel).substringBefore(" \u2022 ")).filter { it.isNotBlank() }.joinToString("  \u00B7  ")

    /** "Play 15 in a row · about 4 h": the whole evening dealt, on its button. */
    internal fun runs(run: List<YtVideo>): String = dealt(run).let { d -> "Play ${run.size} in a row  \u00B7  ${d.substringAfter(", ")}" }

    /** "15 videos, about 4 h": what was dealt, said as it begins. */
    fun dealt(run: List<YtVideo>): String {
        val min = (run.sumOf { it.durationMs } + 30_000L) / 60_000L
        return (if (run.size == 1) "1 video" else "${run.size} videos") + if (min < 90) ", about $min min" else ", about ${(min + 30) / 60} h"
    }
}
