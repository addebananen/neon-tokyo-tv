package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import org.json.JSONObject

/**
 * Neon Tokyo OS: videos that are episodes of one thing, told by their titles ("Harbour Days Ep. 5",
 * "S02E05", "Part 3", "#12", "(3/8)"), so the next one after an episode is the next episode, not
 * what YouTube would like seen (gap critic, 25 Dec: a documentary in twelve parts went on with
 * anything but part six).
 */
internal object YtSeries {
    /**
     * An episode as its title tells it. [show]: the words beside the number, "" when it stands alone;
     * [others]: the title's other parts, one of which may name the show; [kind]: how it counts.
     */
    data class Episode(val show: String, val others: Set<String>, val kind: String, val season: Int, val number: Int) {
        val order: Int get() = season * 10_000 + number
    }

    private val I = RegexOption.IGNORE_CASE
    private val SEASON_EPISODE = Regex("""\bS(?:eason)?\s?(\d{1,2})\s?[:.,\-\u2013\u00B7]?\s?E(?:p(?:isode)?)?\.?\s?(\d{1,4})\b""", I)
    private val CROSS = Regex("""\b(\d{1,2})x(\d{2,3})\b""")
    private val WORD = Regex("""\b(episode|ep|part|pt|chapter|lesson|lecture|day|week|round|session|avsnitt|del|kapitel|folge|teil|cap[i\u00ED]tulo|\u00E9pisode|parte|partie)(?:\b\.?\s?#?\s?|(?=\d))(\d{1,4})\b""", I)
    private val HASH = Regex("""(?:^|\s)#\s?(\d{1,4})\b""")
    private val OF = Regex("""[(\[]\s?(\d{1,3})\s?/\s?(\d{1,3})\s?[)\]]""")
    private val SEASON = Regex("""\b(?:season|series|s\u00E4song|staffel|temporada)\s?(\d{1,2})\b""", I)
    /** Where one part of a title ends and the next begins. */
    private val SPLIT = Regex("""\s*(?:[|\u2502\uFF5C\u2022\u00B7]|\s[-\u2013\u2014]\s|:\s|\s:)\s*""")
    private val ONE_KIND = mapOf("ep" to "episode", "\u00E9pisode" to "episode", "avsnitt" to "episode", "folge" to "episode", "pt" to "part", "del" to "part", "teil" to "part", "parte" to "part", "partie" to "part",
        "vol" to "volume", "kapitel" to "chapter", "cap\u00EDtulo" to "chapter", "capitulo" to "chapter")

    private fun key(t: String): String = t.lowercase().filter { it.isLetterOrDigit() }

    /** [title] taken apart: how it counts, the words before and after the number in its own part, and the other parts. */
    private class Read(val kind: String, val season: Int, val number: Int, val before: String, val after: String, val others: List<String>)

    /** The titles read last, so a page of episodes gone through again and again costs nothing. */
    private val known = object : LinkedHashMap<String, Read?>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Read?>?): Boolean = size > 800
    }

    private fun read(title: String): Read? {
        synchronized(known) { if (known.containsKey(title)) return known[title] }
        val r = taken(title)
        synchronized(known) { known[title] = r }
        return r
    }

    private fun taken(title: String): Read? {
        if (title.isBlank()) return null
        class Hit(val range: IntRange, val kind: String, val season: Int, val number: Int)
        val hit = SEASON_EPISODE.find(title)?.let { Hit(it.range, "episode", it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
            ?: CROSS.find(title)?.let { Hit(it.range, "episode", it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
            ?: WORD.find(title)?.let { m -> m.groupValues[1].lowercase().let { w -> Hit(m.range, ONE_KIND[w] ?: w, 0, m.groupValues[2].toInt()) } }
            ?: OF.find(title)?.takeIf { it.groupValues[1].toInt() in 1..it.groupValues[2].toInt() }?.let { Hit(it.range, "of ${it.groupValues[2]}", 0, it.groupValues[1].toInt()) }
            ?: HASH.find(title)?.let { Hit(it.range, "#", 0, it.groupValues[1].toInt()) }
            ?: return null
        // (the number's own part of the title, and the rest of them)
        val parts = ArrayList<IntRange>()
        var from = 0
        SPLIT.findAll(title).forEach { m -> if (m.range.first !in hit.range) { parts += from until m.range.first; from = m.range.last + 1 } }
        parts += from until title.length
        val mine = parts.firstOrNull { hit.range.first in it || hit.range.first + 1 in it } ?: return null
        val seasonHit = SEASON.find(title)?.takeIf { hit.season == 0 }
        val before = title.substring(mine.first, hit.range.first.coerceAtLeast(mine.first)).let { SEASON.replace(it, " ") }
        val after = title.substring((hit.range.last + 1).coerceIn(mine.first, mine.last + 1), mine.last + 1)
        val others = parts.filter { it !== mine }.map { SEASON.replace(title.substring(it.first, it.last + 1), " ") }
        return Read(hit.kind, if (hit.season > 0) hit.season else seasonHit?.groupValues?.get(1)?.toIntOrNull() ?: 0, hit.number, before, after, others)
    }

    /** What [title] says of itself as an episode (null: nothing). */
    fun of(title: String): Episode? {
        val r = read(title) ?: return null
        // (what comes before the number names the show; only when nothing does, what comes after it)
        val show = key(r.before).ifEmpty { if (r.kind.startsWith("of")) key(r.after) else "" }
        return Episode(show, r.others.map { key(it) }.filter { it.length >= 3 }.toSet(), r.kind, r.season, r.number)
    }

    private val GAPS = Regex("""\s+""")
    private val EDGES = charArrayOf(' ', '-', '\u2013', '\u2014', ',', '.', ':', '|', '/')
    /** [t] without the marks at its ends; a bracket only when its other half isn't there ("Kept Lights (Part of the Bay)" lost its last; critics round 46). */
    private fun bare(t: String): String {
        var s = t.replace(GAPS, " ").trim(*EDGES)
        while (s.isNotEmpty()) {
            val opens = s.count { it == '(' || it == '[' }
            val closes = s.count { it == ')' || it == ']' }
            val cut = when {
                s.first() == ')' || s.first() == ']' -> s.drop(1)
                s.last() == '(' || s.last() == '[' -> s.dropLast(1)
                closes > opens && (s.last() == ')' || s.last() == ']') -> s.dropLast(1)
                opens > closes && (s.first() == '(' || s.first() == '[') -> s.drop(1)
                // (all of it in one pair)
                opens == 1 && closes == 1 && (s.first() == '(' || s.first() == '[') && (s.last() == ')' || s.last() == ']') -> s.drop(1).dropLast(1)
                else -> return s
            }
            s = cut.trim(*EDGES)
        }
        return s
    }

    /** What else the show of [title] may be called than [name] says of it alone: its other parts, the longest first. */
    fun otherNames(title: String, name: String): List<String> =
        read(title)?.takeIf { key(it.before).length < 2 }?.others.orEmpty().map { bare(it) }.filter { key(it).length >= 3 && key(it) != key(name) }.sortedByDescending { it.length }

    /**
     * What the show [titles] are episodes of is called: the words before the number, or the part of
     * the title they all share ("" when neither says it).
     */
    fun name(titles: List<String>): String {
        val told = titles.mapNotNull { read(it) }
        val before = told.map { bare(it.before).ifEmpty { if (it.kind.startsWith("of")) bare(it.after) else "" } }.filter { key(it).length >= 2 }
        before.groupingBy { key(it) }.eachCount().maxByOrNull { it.value }?.let { (k, _) -> return before.first { key(it) == k } }
        val others = told.firstOrNull()?.others.orEmpty().map { bare(it) }.filter { key(it).length >= 3 }
        return (if (told.size > 1) others.firstOrNull { o -> told.all { t -> t.others.any { key(it) == key(o) } } } else null) ?: others.maxByOrNull { it.length } ?: ""
    }

    /** "Episode 8", "S2 E8", "Part 3 of 8": the number [title] wears (null: none). */
    fun label(title: String): String? = of(title)?.let { e ->
        val word = e.kind.replaceFirstChar { it.uppercaseChar() }
        when {
            e.kind == "#" -> "#${e.number}"
            e.kind.startsWith("of ") -> "Part ${e.number} of ${e.kind.drop(3)}"
            e.season > 0 -> if (e.kind == "episode") "S${e.season} E${e.number}" else "S${e.season} $word ${e.number}"
            else -> "$word ${e.number}"
        }
    }

    /**
     * An episode's own name on its show's page, where the show's name stands over them all:
     * "1. Early Computing" ([name] left out, the number first), the number alone when it has none.
     */
    fun ownName(title: String, name: String): String? {
        val r = read(title) ?: return null
        val e = of(title) ?: return null
        val mine = key(name)
        val said = (r.others + r.after).map { bare(it) }.filter { t -> key(t).let { it.length >= 2 && it != mine } }.distinctBy { key(it) }
        if (said.isEmpty()) return label(title)
        // (the dot kept with the words before it: a second line began with it; looks critic round 69)
        return (if (e.season > 0) "S${e.season} E${e.number}  \u00B7  " else "${e.number}. ") + said.joinToString("\u00A0\u00B7  ")
    }

    /** "All episodes", or parts, chapters, lessons, as [title] counts. */
    fun allWord(title: String): String = "All " + nextWord(title).removePrefix("Next ") + "s"

    /** Whether [a] and [b] are episodes of one thing; from [oneList] (a playlist, one show's page) their numbers alone say so. */
    fun kin(a: Episode, b: Episode, oneList: Boolean = false): Boolean {
        if (a.kind != b.kind) return false
        if (a.show.isNotEmpty() && b.show.isNotEmpty()) return a.show == b.show || (oneList && a.others.any { it in b.others })
        return oneList || a.others.any { it in b.others } || (a.show.isNotEmpty() && a.show in b.others) || (b.show.isNotEmpty() && b.show in a.others)
    }

    /** [a] and [b] are episodes of one show. */
    fun oneShow(a: YtVideo, b: YtVideo): Boolean {
        // (one opened by its link alone may not know its channel's id: then the name says whose it is; run 783, m-109)
        val oneChannel = if (a.channelId != null && b.channelId != null) a.channelId == b.channelId else a.channel.isNotBlank() && a.channel.trim().equals(b.channel.trim(), ignoreCase = true)
        if (!oneChannel) return false
        val x = of(a.title) ?: return false
        return of(b.title)?.let { kin(x, it) } == true
    }

    /** The episodes after [video] among [among], in order (empty: it is none, or its next one isn't there). */
    fun after(video: YtVideo, among: List<YtVideo>, title: String = video.title, oneList: Boolean = false): List<YtVideo> {
        val now = of(title) ?: return emptyList()
        val rest = among.asSequence().filter { it.playable && !it.isShorts && !it.isLive && !it.isUpcoming && it.id != video.id }
            .filter { oneList || video.channelId == null || it.channelId == null || it.channelId == video.channelId }
            .mapNotNull { v -> of(v.title)?.takeIf { it.order > now.order && kin(now, it, oneList) }?.let { it to v } }
            .sortedBy { it.first.order }.distinctBy { it.first.order }.toList()
        // (the very next, or near enough that one is only missing; else these are other things)
        val first = rest.firstOrNull()?.first ?: return emptyList()
        val near = if (first.season == now.season) first.number - now.number <= 3 else first.season - now.season == 1 && first.number <= 3
        return if (near) rest.map { it.second } else emptyList()
    }

    /** What to ask the channel for, to find the episode after [title]'s (null: it is none). */
    fun query(title: String): String? = of(title)?.let { ask(title, it, it.season, it.number + 1) }

    /** And, that not found, the first of the season after (null: [title] names no season): a season's last had no next (function critic round 45). */
    fun seasonQuery(title: String): String? = of(title)?.takeIf { it.season > 0 }?.let { ask(title, it, it.season + 1, 1) }

    /** Whether [title] is an episode with others before it, so its first can be gone to. */
    fun hasFirst(title: String): Boolean = of(title)?.let { it.number > 1 || it.season > 1 } == true

    /** What to ask the channel for, to find the first episode of what [title] is one of (null: it is none, or the first itself). */
    fun firstQuery(title: String): String? = of(title)?.takeIf { hasFirst(title) }?.let { ask(title, it, if (it.season > 0) 1 else 0, 1) }

    /** The first episode of what [video] is one of, among [among] (null: it isn't there). */
    fun first(video: YtVideo, among: List<YtVideo>, title: String = video.title): YtVideo? {
        val now = of(title) ?: return null
        return among.asSequence().filter { it.playable && !it.isShorts && !it.isLive && !it.isUpcoming && it.id != video.id }
            .filter { video.channelId == null || it.channelId == null || it.channelId == video.channelId }
            .mapNotNull { v -> of(v.title)?.takeIf { it.number <= 1 && it.season <= 1 && it.order < now.order && kin(now, it) }?.let { it to v } }
            .minByOrNull { it.first.order }?.second
    }

    private val channels = java.util.concurrent.ConcurrentHashMap<String, String>()

    /**
     * The channel of [video], by its details, or when YouTube keeps those to itself by a search for it
     * by name: an episode opened from a link had no next one, and its show no page, as long as the
     * details were refused (runs 1056 and 1072; critic round 77).
     */
    suspend fun channelFor(video: YtVideo, name: String = video.channel, title: String = video.title): String? {
        video.channelId?.let { return it }
        channels[video.id]?.let { return it }
        val told = kotlinx.coroutines.withTimeoutOrNull(4_000) { runCatching { YtEngine.metadata(video) }.getOrNull() }?.channelId
        val id = told ?: kotlinx.coroutines.withTimeoutOrNull(8_000) {
            if (title.isBlank()) return@withTimeoutOrNull null
            val hits = runCatching { YtEngine.searchQuietly("$title $name".trim().take(120)) }.getOrNull().orEmpty().flatMap { it.items }
            val whose = name.trim()
            hits.firstOrNull { it.id == video.id && it.channelId != null }?.channelId
                ?: hits.firstOrNull { it.channelId != null && whose.isNotEmpty() && it.channel.trim().equals(whose, ignoreCase = true) }?.channelId
        }?.also { Log.i("NeonYouTube", "series: the channel of ${video.id} found by its name, its details not come") }
        if (id != null) { if (channels.size > 60) channels.clear(); channels[video.id] = id }
        return id
    }

    /** The first episode of what [video] is one of, looked for on its channel (null: not found, or no answer). */
    suspend fun findFirst(video: YtVideo, title: String = video.title): YtVideo? {
        val ask = firstQuery(title) ?: return null
        val channel = channelFor(video, title = title) ?: return null
        val hits = kotlinx.coroutines.withTimeoutOrNull(12_000) { runCatching { YtEngine.channelSearch(channel, ask) }.getOrNull() }?.items.orEmpty()
        val found = first(video.copy(channelId = channel), hits, title)
        Log.i("NeonYouTube", "series: the first of ${video.id} is ${found?.id ?: "not"} among ${hits.size} of its channel's for \"${ask.take(60)}\"")
        return found
    }

    /** What to ask the channel for, to find number [number] of [season] of what [title] is one of. */
    fun numbered(title: String, season: Int, number: Int): String? = of(title)?.let { ask(title, it, season, number) }

    /**
     * The numbers missing between the first and the last of [have], season by season (season, number):
     * a search of the channel leaves some out. None when most are missing: they aren't a run then.
     */
    fun gaps(have: List<Episode>, most: Int = 8): List<Pair<Int, Int>> = have.groupBy { it.season }.toSortedMap().flatMap { (season, l) ->
        val n = l.map { it.number }.toSortedSet()
        val missing = (n.first()..n.last()).filter { it !in n }
        if (n.size < 3 || missing.size > n.size) emptyList() else missing.map { season to it }
    }.take(most)

    private fun ask(title: String, e: Episode, season: Int, number: Int): String? {
        val hit = listOf(SEASON_EPISODE, CROSS, WORD, OF, HASH).firstNotNullOfOrNull { it.find(title) } ?: return null
        val parts = title.split(SPLIT).map { it.trim() }.filter { it.isNotEmpty() }
        val mine = parts.firstOrNull { hit.value.trim() in it } ?: ""
        val name = mine.substringBefore(hit.value.trim()).trim(' ', '-', '\u2013', '(', '[', ',').ifBlank { parts.filter { it != mine }.maxByOrNull { it.length }.orEmpty() }
        val count = if (e.kind.startsWith("of") || e.kind == "#") "$number" else if (season > 0) "S$season E$number" else "${e.kind} $number"
        return "${name.take(60)} $count".trim()
    }

    /** "Next episode" where [title] counts episodes, "Next part" where it counts parts. */
    fun nextWord(title: String): String = when (of(title)?.kind?.let { if (it.startsWith("of ")) "part" else it }) {
        "part" -> "Next part"
        "chapter" -> "Next chapter"
        "lesson", "lecture" -> "Next lesson"
        else -> "Next episode"
    }

    /** "New episode", or part, chapter, lesson, as [title] counts. */
    fun newWord(title: String): String = "New " + nextWord(title).removePrefix("Next ")

    /** "Start from the first episode", or part, chapter, lesson, as [title] counts. */
    fun firstWord(title: String): String = "Start from the first " + nextWord(title).removePrefix("Next ")

    // ---- What comes after the episodes seen to their end, for Continue watching ----

    private const val PREFS = "yt_series"
    private const val KEY = "next"
    private const val MAX = 30
    private const val KEEP_MS = 45L * 24 * 3_600_000

    /** [fresh]: it came out after the one before it was seen to its end ([YtShows.news]). */
    private class Next(val video: YtVideo, val at: Long, val fresh: Boolean = false)
    @Volatile private var app: Context? = null
    private var cache: LinkedHashMap<String, Next>? = null

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    /** Another's episodes from now on, read when next asked for ([YtGuest]). */
    @Synchronized fun turned() { cache = null }

    private fun all(): LinkedHashMap<String, Next> {
        cache?.let { return it }
        val m = LinkedHashMap<String, Next>()
        val ctx = app ?: return m
        runCatching {
            val o = JSONObject(YtGuest.prefs(ctx, PREFS).getString(KEY, "{}") ?: "{}")
            o.keys().forEach { k -> o.getJSONObject(k).let { n -> KeptPages.fromJson(n.getJSONObject("v"))?.let { v -> m[k] = Next(v, n.optLong("at"), n.optBoolean("n")) } } }
        }
        cache = m
        return m
    }

    private fun persist() {
        val ctx = app ?: return
        val o = JSONObject().apply { all().forEach { (k, n) -> put(k, JSONObject().put("v", KeptPages.toJson(n.video)).put("at", n.at).apply { if (n.fresh) put("n", true) }) } }
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(KEY, o.toString()).apply() }
    }

    /** [video] seen to its end: [next] is what Continue watching offers in its place (null: that was the last). */
    @Synchronized fun finished(video: YtVideo, next: YtVideo?, fresh: Boolean = false) {
        val ctx = app ?: return
        if (!YtSettings.get(ctx).keepHistory) return
        val e = of(video.title)
        if (e == null && next == null) return
        val m = all()
        // (the end is saved more than once: already so, nothing to do)
        if (next != null && m[next.id]?.let { System.currentTimeMillis() - it.at < 5 * 60_000L } == true) return
        // (one place a show: what was offered of it before gives way)
        val before = m.filterValues { n -> n.video.id == video.id || (next != null && e != null && n.video.channelId == video.channelId && of(n.video.title)?.let { kin(e, it) } == true) }.keys.toList()
        if (next == null && before.isEmpty()) return
        before.forEach { m.remove(it) }
        // (a card found by a search of the channel doesn't name it: the one before it does; run 748)
        if (next != null) m[next.id] = Next(next.copy(raw = null, watchedPercent = 0, channel = next.channel.ifBlank { video.channel }, channelId = next.channelId ?: video.channelId), System.currentTimeMillis(), fresh)
        while (m.size > MAX) m.remove(m.keys.first())
        persist()
        Log.i("NeonYouTube", if (next != null) "series: ${next.id} is next in Continue watching after ${video.id}" else "series: ${video.id} was the last of it")
    }

    /** The episodes waiting to be begun, each after one of its show seen to its end, the newest first. */
    fun waiting(): List<YtVideo> {
        val now = System.currentTimeMillis()
        // (LocalResume is asked with this one's lock let go: clearing the history takes both, the other way round)
        val all = synchronized(this) { all().values.toList() }
        return all.filter { now - it.at < KEEP_MS && !LocalResume.seen(it.video.id) && it.video.id !in HomeRows.dropped }.sortedByDescending { it.at }.map { it.video }
    }

    /** [id] is an episode waiting to be begun, after one seen to its end. */
    @Synchronized fun waits(id: String): Boolean = id in all()

    /** ... and came out since. */
    @Synchronized fun isNew(id: String): Boolean = all()[id]?.fresh == true

    /** ... and the one before it was seen to its end within [ms]. */
    @Synchronized fun waits(id: String, ms: Long): Boolean = all()[id]?.let { System.currentTimeMillis() - it.at < ms } == true

    /** [video] was not seen to its end after all, nor what followed it: its show goes on from it ([YtNight]). */
    @Synchronized fun back(video: YtVideo) {
        val e = of(video.title) ?: return
        val m = all()
        val gone = m.filterValues { n -> n.video.channelId == video.channelId && of(n.video.title)?.let { kin(e, it) } == true }.keys.toList()
        if (gone.isEmpty()) return
        gone.forEach { m.remove(it) }
        persist()
    }

    /** What to go on with after the episodes seen to their end, the newest first, none begun or seen already. */
    fun upNext(begun: Set<String>): List<YtVideo> = upNextAt(begun).map { it.first }

    /** [upNext], each with when the one before it was seen to its end. */
    @Synchronized fun upNextAt(begun: Set<String>): List<Pair<YtVideo, Long>> {
        val now = System.currentTimeMillis()
        return all().values.filter { now - it.at < KEEP_MS && it.video.id !in begun && !LocalResume.seen(it.video.id) && it.video.id !in HomeRows.dropped }
            .sortedByDescending { it.at }.take(3).map { it.video.copy(subtitle = if (it.fresh) newWord(it.video.title) else nextWord(it.video.title)) to it.at }
    }

    @Synchronized fun clear() {
        all().clear()
        app?.let { runCatching { YtGuest.prefs(it, PREFS).edit().clear().apply() } }
    }
}
