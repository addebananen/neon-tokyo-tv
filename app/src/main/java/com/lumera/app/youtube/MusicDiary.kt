package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Neon Tokyo OS: every song heard on this box, one line each in a file of its own that is only added
 * to: what, when, and whether it was chosen or dealt. [MusicListens] keeps the last forty songs, so
 * after a month of evenings the box knew one evening (gap critic, 25 Dec). From this come the songs
 * a search finds again, the evenings to play once more ([evenings]) and what is played at this hour
 * of the day ([hours]).
 *
 * Never a guest's, and not while what is heard here is paused; Clear lets go of it with the rest.
 */
internal object MusicDiary {
    /** One play: [song], heard at [at]; [weight]: 2 chosen here, 1 dealt by a radio or a list, 0 a party's or a sleeping room's. */
    data class Play(val song: YtVideo, val at: Long, val weight: Int)

    /** A sitting with music: its [songs] in the order they were heard, each once. */
    data class Evening(val from: Long, val songs: List<YtVideo>) { val id: String get() = CARD + from }

    /** The start of an evening's card id. */
    const val CARD = "neon-evening-music:"
    /** This many are kept, and some more before the file is written over: over a year of evenings (3,000 was a season). */
    private const val MAX = 12_000
    private const val SLACK = 300

    @Volatile private var dir: File? = null
    private var kept: ArrayList<Play>? = null
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    fun init(context: Context) { if (dir == null && com.lumera.app.os.NeonOs.active) { dir = context.applicationContext.filesDir; io.launch { plays() } } }

    private fun file(): File? = dir?.let { File(it, "yt_music_diary.txt") }

    /** The plays when they have been read already, else none: for the main thread. */
    // (never waited for: the file is read and written under the lock)
    fun known(): List<Play> = if (YtGuest.has()) emptyList() else read.orEmpty()
    @Volatile private var read: List<Play>? = null
    /** Read, and with nothing in it (cleared). */
    val empty: Boolean get() = read?.isEmpty() == true

    /** Goes up as the diary is read and its evenings are made: their covers are looked for again. */
    val news = kotlinx.coroutines.flow.MutableStateFlow(0)

    /** The plays, the oldest first (none of the owner's while a guest has the TV). Reads the file the first time: not from the main thread. */
    fun plays(): List<Play> = if (YtGuest.has()) emptyList() else read ?: synchronized(this) { load(); read.orEmpty() }

    /** What this TV remembers of the song [id] worth a word: never heard here, or not for a month and more; null: neither, or there is little to go by. */
    fun lifeOf(id: String, now: Long, all: List<Play> = known(), zone: TimeZone = TimeZone.getDefault()): String? {
        if (all.size < 60) return null
        // (what plays now is in it already once it has played half a minute)
        val last = all.lastOrNull { it.song.id == id && now - it.at > 20 * 60_000L } ?: return "New here"
        if (now - last.at < 30L * 24 * 3_600_000) return null
        fun of(at: Long) = Calendar.getInstance(zone).apply { timeInMillis = at }
        val then = of(last.at)
        val month = java.text.SimpleDateFormat("MMMM", Locale.ENGLISH).apply { timeZone = zone }.format(java.util.Date(last.at))
        return "Last heard in $month" + if (then.get(Calendar.YEAR) == of(now).get(Calendar.YEAR) || now - last.at < 300L * 24 * 3_600_000) "" else " ${then.get(Calendar.YEAR)}"
    }

    /** What this TV has lived through with a record: how often each of its songs was heard ([counts], by their places), [since] when ("March", "March 2025"), and the one come back to most (its place, -1: none stands out). */
    class Notes(val counts: IntArray, val since: String, val most: Int) { val plays: Int get() = counts.sum() }

    /** [Notes] for [songs], a page's own; null under three plays: there is no story yet. Reads the file: not from the main thread. */
    fun notesOf(songs: List<YtVideo>, now: Long, all: List<Play> = plays(), zone: TimeZone = TimeZone.getDefault()): Notes? {
        val ids = HashMap<String, Int>()
        val names = HashMap<String, Int>()
        songs.forEachIndexed { i, v -> ids.putIfAbsent(v.id, i); names.putIfAbsent(name(v), i) }
        // (each song's name worked out once, however often it was heard)
        val at = HashMap<String, Int>()
        val counts = IntArray(songs.size)
        var first = Long.MAX_VALUE
        for (p in all) {
            if (p.weight <= 0) continue
            val i = at.getOrPut(p.song.id) { ids[p.song.id] ?: names[name(p.song)] ?: -1 }
            if (i < 0) continue
            counts[i]++
            if (p.at < first) first = p.at
        }
        if (counts.sum() < 3) return null
        fun of(t: Long) = Calendar.getInstance(zone).apply { timeInMillis = t }
        val days = (now + zone.getOffset(now)) / DAY_MS - (first + zone.getOffset(first)) / DAY_MS
        val how = if (of(first).get(Calendar.YEAR) == of(now).get(Calendar.YEAR)) "MMMM" else "MMMM yyyy"
        val since = if (days < 7) "this week" else java.text.SimpleDateFormat(how, Locale.ENGLISH).apply { timeZone = zone }.format(java.util.Date(first))
        val top = counts.max()
        return Notes(counts, since, if (top >= 3 && counts.count { it == top } == 1) counts.indexOfFirst { it == top } else -1)
    }

    private fun name(v: YtVideo): String = CoverRules.plainTitle(v.title) + "\n" + MusicListens.artistKeyOf(v.channel)

    /**
     * What this TV has lived through with the song [id]: "Heard 14 times, last on Friday" and "First in
     * March, you put it on". Null before its third time: then there is no story yet (critic of an evening
     * with music, round 5: the diary knew it all, and nobody was told).
     */
    fun story(id: String, now: Long, all: List<Play> = known(), zone: TimeZone = TimeZone.getDefault()): Pair<String, String>? {
        val own = all.filter { it.song.id == id && it.weight > 0 }
        // (what plays now is in it already once it has played half a minute: the last time is the one before)
        val before = own.filter { now - it.at > 20 * 60_000L }
        if (own.size < 3 || before.isEmpty()) return null
        fun of(at: Long) = Calendar.getInstance(zone).apply { timeInMillis = at }
        fun day(at: Long): Long = (at + zone.getOffset(at)) / DAY_MS
        fun said(at: Long, how: String) = java.text.SimpleDateFormat(how, Locale.ENGLISH).apply { timeZone = zone }.format(java.util.Date(at))
        val last = before.last().at
        val days = day(now) - day(last)
        val when0 = when {
            days <= 0L -> "earlier today"
            days == 1L -> "yesterday"
            days < 7L -> "on " + said(last, "EEEE")
            of(last).get(Calendar.YEAR) == of(now).get(Calendar.YEAR) -> "on " + said(last, "d MMMM")
            else -> "in " + said(last, "MMMM yyyy")
        }
        val first = own.first()
        val since = day(now) - day(first.at)
        val began = if (since < 7L) "First this week" else if (of(first.at).get(Calendar.YEAR) == of(now).get(Calendar.YEAR)) "First in " + said(first.at, "MMMM") else "First in " + said(first.at, "MMMM yyyy")
        return "Heard ${own.size} times, last $when0" to began + if (first.weight >= 2) ", you put it on" else ", it came by itself"
    }

    private fun load(): ArrayList<Play> {
        kept?.let { return it }
        val began = android.os.SystemClock.uptimeMillis()
        val f = file()
        val new = f != null && !f.exists()
        // (one that can't be read this time is left as it is, not written over with the few songs remembered)
        val lines = if (new) null else runCatching { f?.useLines { l -> l.mapNotNull { line(it) }.toList() } }.onFailure { Log.w("NeonYouTube", "diary: not read (${it.message})") }.getOrNull()
        // (a box from before the diary begins it with the songs it remembers)
        val all = ArrayList(lines ?: MusicListens.all().asReversed().mapNotNull { v -> MusicListens.whenHeard(v.id).takeIf { it > 0L }?.let { Play(v, it, 1) } })
        // (each song's words held once, however often it was heard)
        val one = HashMap<String, YtVideo>()
        for (i in all.indices) all[i] = all[i].let { p -> p.copy(song = one.getOrPut(p.song.id) { p.song }) }
        kept = all
        read = all.toList()
        if (new && all.isNotEmpty()) write(all)
        news.value++
        Log.i("NeonYouTube", "diary: ${all.size} plays, ${one.size} songs, ${android.os.SystemClock.uptimeMillis() - began} ms")
        return all
    }

    /** [v] heard now. */
    fun add(v: YtVideo, weight: Double, at: Long = System.currentTimeMillis()) {
        if (dir == null || YtGuest.has()) return
        io.launch {
            synchronized(this@MusicDiary) {
                val all = load()
                val p = Play(all.lastOrNull { it.song.id == v.id }?.song ?: v, at, weight.toInt().coerceIn(0, 2))
                all += p
                if (all.size > MAX + SLACK) { val left = ArrayList(all.takeLast(MAX)); kept = left; write(left) }
                else runCatching { file()?.appendText(line(p) + "\n") }.onFailure { Log.w("NeonYouTube", "diary: not written (${it.message})") }
                read = kept?.toList()
            }
        }
    }

    fun clear() {
        if (dir == null || YtGuest.has()) return
        shown = emptyList()
        read = emptyList()
        news.value++
        io.launch { synchronized(this@MusicDiary) { kept = ArrayList(); read = emptyList(); runCatching { file()?.delete() } } }
    }

    /** The CI's three evenings, made of [songs]. */
    fun test(songs: List<YtVideo>) {
        if (songs.size < 8) return
        val now = System.currentTimeMillis()
        // (their artists played often, for the Library's row of them)
        MusicListens.test(songs.filter { it.channel.isNotBlank() }.distinctBy { MusicListens.artistKeyOf(it.channel) }.take(6))
        io.launch {
            synchronized(this@MusicDiary) {
                val made = (0 until 12).map { i -> Play(songs[(i + 3) % songs.size], now - 365 * DAY_MS + (i - 12) * 200_000L, 1) } + (3 downTo 1).flatMap { d -> (0 until 14).map { i -> Play(songs[(i + d * 5) % songs.size], now - d * 24 * 3_600_000L + (i - 14) * 200_000L, 1) } }
                kept = ArrayList((made + load()).sortedBy { it.at }).also { write(it); read = it.toList() }
            }
            Log.i("NeonYouTube", "diary: tested with ${songs.size} songs")
        }
    }

    private fun write(all: List<Play>) {
        val f = file() ?: return
        runCatching {
            val part = File(f.path + ".part")
            part.bufferedWriter().use { w -> all.forEach { w.write(line(it)); w.write("\n") } }
            if (!part.renameTo(f)) part.delete()
        }.onFailure { Log.w("NeonYouTube", "diary: not written over (${it.message})") }
    }

    // ---- One line ----

    private fun flat(s: String?): String = s.orEmpty().replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

    internal fun line(p: Play): String = listOf(
        p.at.toString(), p.weight.toString(), p.song.id, p.song.durationMs.toString(), flat(p.song.channelId), flat(p.song.thumb), flat(p.song.channel), flat(p.song.title)
    ).joinToString("\t")

    internal fun line(s: String): Play? {
        val a = s.split('\t')
        if (a.size != 8) return null
        val at = a[0].toLongOrNull()?.takeIf { it > 0L } ?: return null
        val id = a[2].takeIf { it.length == 11 } ?: return null
        return Play(
            YtVideo(
                id = id, title = a[7].ifBlank { return null }, subtitle = a[6], channel = a[6], channelId = a[4].takeIf { it.isNotBlank() },
                thumb = a[5].takeIf { it.isNotBlank() } ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg", durationMs = a[3].toLongOrNull() ?: 0L, badge = null, watchedPercent = 0,
                isLive = false, isUpcoming = false, isShorts = false, kind = YtVideo.Kind.Music, playlistId = null, playlistIndex = 0, raw = null
            ), at, a[1].toIntOrNull()?.coerceIn(0, 2) ?: 1
        )
    }

    // ---- Evenings ----

    /** Music stopped for this long is another sitting. */
    private const val APART_MS = 90 * 60_000L
    private const val SITTING = 8

    /** The sittings in [plays] with music enough to play again, the newest first; not the one going on [now]. */
    // (without what a party's guests put on, or what played to a sleeping room: critics, round 47)
    internal fun evenings(all: List<Play>, now: Long, max: Int = 10): List<Evening> {
        val plays = all.filter { it.weight > 0 }
        val out = ArrayList<Evening>()
        var from = 0
        for (i in 1..plays.size) {
            if (i < plays.size && plays[i].at - plays[i - 1].at < APART_MS) continue
            val part = plays.subList(from, i)
            from = i
            if (part.isEmpty() || now - part.last().at < APART_MS) continue
            val songs = part.map { it.song }.distinctBy { it.id }
            if (songs.size >= SITTING) out += Evening(part.first().at, songs)
        }
        return out.asReversed().take(max)
    }

    /** The sitting of a year ago to the day, or the nearest within three days of it (null: the box wasn't here yet, or was quiet). */
    internal fun yearAgo(all: List<Play>, now: Long): Evening? {
        val then = now - 365 * DAY_MS
        return evenings(all.filter { it.at in then - 4 * DAY_MS..then + 4 * DAY_MS }, now).filter { kotlin.math.abs(it.from - then) < 3 * DAY_MS + DAY_MS / 2 }.minByOrNull { kotlin.math.abs(it.from - then) }
    }

    /** What that sitting is called: "A year ago tonight", or "today", when it was that very day and time of day. */
    internal fun yearName(from: Long, now: Long, zone: TimeZone = TimeZone.getDefault()): String {
        if (kotlin.math.abs(now - 365 * DAY_MS - from) >= 5 * 3_600_000L) return "A year ago this week"
        return if (Calendar.getInstance(zone).apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY) in 5..16) "A year ago today" else "A year ago tonight"
    }

    /**
     * What a sitting begun at [from] is called: "Friday evening", and "Tuesday 9 December" once a
     * week has gone. The hours after midnight belong to the night before.
     */
    internal fun nameOf(from: Long, now: Long, zone: TimeZone = TimeZone.getDefault()): String {
        val c = Calendar.getInstance(zone, Locale.ENGLISH).apply { timeInMillis = from }
        val hour = c.get(Calendar.HOUR_OF_DAY)
        if (hour < 5) c.add(Calendar.DAY_OF_YEAR, -1)
        val part = when (hour) { in 5..10 -> "morning"; in 11..16 -> "afternoon"; in 17..22 -> "evening"; else -> "night" }
        val day = c.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.LONG, Locale.ENGLISH).orEmpty()
        if (now - from < 6 * 24 * 3_600_000L) return "$day $part"
        return "$day ${c.get(Calendar.DAY_OF_MONTH)} ${c.getDisplayName(Calendar.MONTH, Calendar.LONG, Locale.ENGLISH).orEmpty()}"
    }

    /** "38 songs · 2 h 10 min" */
    internal fun factsOf(e: Evening): String {
        val min = (e.songs.sumOf { it.durationMs } + 30_000L) / 60_000L
        return "${e.songs.size} songs" + when { min < 10 -> ""; min < 60 -> " \u00B7 $min min"; min % 60 == 0L -> " \u00B7 ${min / 60} h"; else -> " \u00B7 ${min / 60} h ${min % 60} min" }
    }

    /** The music tab's "Your evenings" (null: none yet). Not from the main thread. */
    fun row(): YtRow? {
        if (!com.lumera.app.os.NeonOs.active) return null
        val now = System.currentTimeMillis()
        val all = plays()
        val year = yearAgo(all, now)?.let { kindly(listOf(it)).firstOrNull() }
        val got = listOfNotNull(year) + evenings(all, now).let(::kindly).filter { it.from != year?.from }
        shown = got
        news.value++
        Log.i("NeonYouTube", "diary: ${got.size} evenings${if (year != null) ", one a year ago" else ""}")
        return got.takeIf { it.isNotEmpty() }?.let { l ->
            YtRow("Your evenings", l.map { e ->
                YtVideo(
                    id = e.id, title = if (e === year) yearName(e.from, now) else nameOf(e.from, now), subtitle = factsOf(e), channel = "", channelId = null, thumb = e.songs.first().thumb, durationMs = 0L, badge = null,
                    watchedPercent = 0, isLive = false, isUpcoming = false, isShorts = false, kind = YtVideo.Kind.Playlist, playlistId = null, playlistIndex = 0, raw = null
                )
            }, null, 0)
        }
    }

    @Volatile private var shown: List<Evening> = emptyList()

    /** The evening a card stands for (null: gone from the diary). Not from the main thread. */
    fun evening(id: String): Evening? = shown.firstOrNull { it.id == id } ?: evenings(plays(), System.currentTimeMillis(), Int.MAX_VALUE).let(::kindly).firstOrNull { it.id == id }

    /** The evenings without the songs disliked since. */
    private fun kindly(l: List<Evening>): List<Evening> {
        val nope = MusicListens.disliked()
        return if (nope.isEmpty()) l else l.map { e -> e.copy(songs = e.songs.filter { it.id !in nope }) }.filter { it.songs.isNotEmpty() }
    }

    /** Four covers of its songs, by different artists first, for its card. */
    fun covers(id: String): List<String> {
        if (shown.isEmpty()) known().takeIf { it.isNotEmpty() }?.let { shown = kindly(evenings(it, System.currentTimeMillis())) }
        val songs = shown.firstOrNull { it.id == id }?.songs ?: return emptyList()
        return (songs.distinctBy { it.channel.lowercase() } + songs).mapNotNull { CoverArt.known(it) ?: it.thumb?.takeIf { t -> t.isNotBlank() } }.distinct().take(4)
    }

    // ---- The hour ----

    /** Plays needed round this hour before it says anything. */
    private const val ENOUGH = 30
    private const val NEAR_MS = 2 * 3_600_000L
    private const val DAY_MS = 24 * 3_600_000L

    /** Whether [at] falls within two hours of [now]'s time of day, on the same kind of day (a working day, or the weekend from Friday evening). */
    internal fun near(at: Long, now: Long, zone: TimeZone = TimeZone.getDefault()): Boolean {
        val a = Calendar.getInstance(zone).apply { timeInMillis = at }
        val b = Calendar.getInstance(zone).apply { timeInMillis = now }
        fun ofDay(c: Calendar) = (c.get(Calendar.HOUR_OF_DAY) * 60L + c.get(Calendar.MINUTE)) * 60_000L
        val apart = kotlin.math.abs(ofDay(a) - ofDay(b)).let { minOf(it, DAY_MS - it) }
        return apart <= NEAR_MS && free(a) == free(b)
    }

    private fun free(c: Calendar): Boolean {
        val h = c.get(Calendar.HOUR_OF_DAY)
        return when (c.get(Calendar.DAY_OF_WEEK)) {
            Calendar.FRIDAY -> h >= 16
            Calendar.SATURDAY -> true
            Calendar.SUNDAY -> h < 18
            // (Sunday's evening is before a working day; the night into Saturday and Sunday is theirs)
            else -> false
        }
    }

    /** How often each artist ([key]) was heard at this hour on such a day, a song chosen twice over; empty until it is enough to tell. */
    internal fun hours(plays: List<Play>, now: Long, zone: TimeZone = TimeZone.getDefault(), key: (String) -> String): Map<String, Double> {
        val then = plays.filter { now - it.at < 120 * DAY_MS && near(it.at, now, zone) }
        if (then.size < ENOUGH) return emptyMap()
        return then.groupBy { key(it.song.channel) }.filterKeys { it.isNotBlank() }.mapValues { (_, l) -> l.sumOf { it.weight.toDouble() } }
    }

    /** "For the morning", "For late evening": what the hour is called over what is picked for it. */
    internal fun hourName(hour: Int): String = when (hour) {
        in 5..9 -> "For the morning"
        in 10..11 -> "For late morning"
        in 12..16 -> "For the afternoon"
        in 17..20 -> "For the evening"
        in 21..23 -> "For late evening"
        else -> "For the night"
    }
}
