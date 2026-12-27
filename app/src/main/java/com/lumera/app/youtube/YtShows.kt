package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Neon Tokyo OS: the shows followed on this TV, a series, a course, a documentary in parts, each
 * as one thing: Home's "Your series", and a page of its episodes in their order, from the first
 * (gap critic, 25 Dec: a show was only ever its last episode).
 */
object YtShows {
    /** What a show's card is known by: opening it opens its page. */
    const val CARD = "neon-show:"
    const val ROW = "Your series"
    private const val PREFS = "yt_shows"
    private const val MOST = 12

    /**
     * A show: [known] its episodes met here so far, in their order, [on] the one to go on with (null:
     * all seen as far as is known) and [begun] whether that one was left part way.
     */
    data class Show(val name: String, val channel: String, val channelId: String?, val known: List<YtVideo>, val on: YtVideo?, val begun: Boolean) {
        val id: String get() = CARD + (channelId ?: plain(channel)) + "|" + plain(name)
    }

    @Volatile private var app: Context? = null
    fun init(context: Context) { if (app == null) app = context.applicationContext }

    private fun plain(t: String): String = t.lowercase().filter { it.isLetterOrDigit() }

    private fun sameChannel(a: YtVideo, b: YtVideo): Boolean =
        if (a.channelId != null && b.channelId != null) a.channelId == b.channelId
        else plain(a.channel).let { it.isNotEmpty() && it == plain(b.channel) }

    /** Whether [name] is a name to go by ("My week 3": "My" is none; two signs of Japanese can be). */
    private fun says(name: String): Boolean = name.length >= 4 || (name.length >= 2 && name.any { it.code > 0x2E80 })

    private fun counts(v: YtVideo): Boolean = v.playable && v.kind == YtVideo.Kind.Video && !v.isShorts && !v.isLive && !v.isUpcoming

    /** [videos] that are episodes, show by show, in the order they are first met. */
    private fun sorted(videos: List<YtVideo>): List<List<Pair<YtSeries.Episode, YtVideo>>> {
        val out = ArrayList<ArrayList<Pair<YtSeries.Episode, YtVideo>>>()
        videos.forEach { v ->
            if (!counts(v)) return@forEach
            val e = YtSeries.of(v.title) ?: return@forEach
            val home = out.firstOrNull { g -> sameChannel(g[0].second, v) && g.any { YtSeries.kin(it.first, e) } }
            if (home == null) out += arrayListOf(e to v) else if (home.none { it.second.id == v.id }) home += e to v
        }
        return out
    }

    private fun inOrder(g: List<Pair<YtSeries.Episode, YtVideo>>): List<YtVideo> = g.sortedBy { it.first.order }.distinctBy { it.first.order }.map { it.second }

    /**
     * The shows in [history] (newest first, one seen to its end [done]), each with two episodes or
     * more met here, [waiting] the ones to begin after an episode seen to its end.
     */
    fun of(history: List<YtVideo>, waiting: List<YtVideo>, done: (String) -> Boolean): List<Show> =
        sorted(history + waiting).mapNotNull { g ->
            val last = g[0].second
            val known = inOrder(g)
            if (known.size < least || last.id in waiting.map { it.id }) return@mapNotNull null
            val name = YtSeries.name(g.map { it.second.title })
            if (!says(name)) return@mapNotNull null
            val part = !done(last.id)
            // (seen to its end with nothing known after it: up to date, and asked after now and then:
            // it left the row, and its next episode was never noticed; function critic round 46)
            val on = if (part) last else g.firstOrNull { (_, v) -> v.id != last.id && waiting.any { it.id == v.id } }?.second
            Show(name, channelOf(g.map { it.second }) ?: last.channel, last.channelId ?: g.firstNotNullOfOrNull { it.second.channelId }, known, on, part)
        }

    // (marks a card's line begins with, never a channel's name: a show's page was headed "CC"; critics round 46)
    private val MARKS = setOf("CC", "4K", "8K", "HD", "HDR", "LIVE", "NEW")

    private fun isMark(name: String) = name.trim().uppercase() in MARKS

    /** Whose [videos] are: the name most of them give (null: none does). */
    fun channelOf(videos: List<YtVideo>): String? =
        videos.map { it.channel.trim() }.filter { it.isNotEmpty() && it.uppercase() !in MARKS }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key

    /** How many episodes make a show followed (the tests' box: one). */
    @Volatile var least = 2

    /** Whether [v] can be of a show: a numbered mix or a stream that was is none. */
    private fun ofShow(v: YtVideo): Boolean =
        v.id !in HomeRows.dropped && YtSeries.of(v.title) != null && v.badge != "LIVE" && v.badge != "WAS LIVE" &&
            !v.channel.trim().endsWith("- Topic", true) && !HomeRows.isMix(v) && !MusicListens.heard(v.id)

    /** The shows followed here now, the one watched last first, without those taken out of the row. */
    fun now(): List<Show> {
        val out = app?.let { YtGuest.prefs(it, PREFS) }
        val since = System.currentTimeMillis() - CAUGHT_UP_MS
        return of(LocalResume.history(200).filter(::ofShow), YtSeries.waiting().filter(::ofShow), LocalResume::done)
            .filter { s -> s.known.maxOf { LocalResume.whenSeen(it.id) }.let { at -> (out?.getLong(s.id, 0L) ?: 0L) < at && (s.on != null || at > since) } }
            // (those with something to go on with first)
            .sortedBy { it.on == null }.take(MOST)
    }

    /** A show seen as far as it goes keeps its place in the row for this long after. */
    private const val CAUGHT_UP_MS = 90L * 24 * 3_600_000
    private const val ASK_MS = 20 * 3_600_000L

    /**
     * The shows seen as far as they went, their channels asked for the episode after it, each once a
     * day: one that has come is what to go on with, "New episode" when it wasn't there the time
     * before. True: something came.
     */
    suspend fun news(): Boolean = withContext(Dispatchers.Default) {
        val ctx = app ?: return@withContext false
        if (!YtSettings.get(ctx).keepHistory) return@withContext false
        val kept = YtGuest.prefs(ctx, PREFS)
        var came = false
        now().filter { it.on == null }.take(6).forEach { s ->
            val key = "asked|" + s.id
            val asked = kept.getLong(key, 0L)
            if (System.currentTimeMillis() - asked < ASK_MS) return@forEach
            val last = s.known.maxByOrNull { LocalResume.whenSeen(it.id) } ?: return@forEach
            val channel = s.channelId ?: runCatching { YtEngine.metadata(last) }.getOrNull()?.channelId ?: return@forEach
            val of = last.copy(channelId = channel)
            var answered = false
            var next: YtVideo? = null
            for (ask in listOfNotNull(YtSeries.query(last.title), YtSeries.seasonQuery(last.title))) {
                val hits = withTimeoutOrNull(12_000) { runCatching { YtEngine.channelSearch(channel, ask) }.getOrNull() } ?: continue
                answered = true
                next = YtSeries.after(of, hits.items).firstOrNull { !LocalResume.seen(it.id) }
                if (next != null) break
            }
            // (the guest came or went while it was asked: this is the other's)
            if (kept !== YtGuest.prefs(ctx, PREFS)) return@withContext came
            if (answered) kept.edit().putLong(key, System.currentTimeMillis()).apply()
            next?.let { YtSeries.finished(of, it, fresh = asked > 0L); came = true }
            Log.i("NeonYouTube", "your series: \"${s.name.take(40)}\" ${if (next != null) "has a next one, ${next?.id}" else if (answered) "is up to date" else "didn't answer"}")
        }
        came
    }

    /** [id]'s show taken out of the row, until another episode of it is watched. */
    fun letGo(id: String) {
        val ctx = app ?: return
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putLong(id, System.currentTimeMillis()).apply() }
    }

    /** The history cleared: so is what was taken out of the row. */
    fun clear() {
        val ctx = app ?: return
        runCatching { YtGuest.prefs(ctx, PREFS).edit().clear().apply() }
    }

    /**
     * Home's row of them (null with fewer than two: Continue watching holds that one already). Where
     * Continue watching ([going]) has one of the shows, both are at the same episode: they said two
     * different ones side by side (critics, round 47, m-109).
     */
    fun row(going: List<YtVideo> = emptyList()): YtRow? = now().takeIf { it.size >= least }?.let { l -> YtRow(ROW, l.map { card(withGoing(it, going)) }, null, 0, seat = "series") }

    /** [s] at the episode [going] has of it. */
    internal fun withGoing(s: Show, going: List<YtVideo>): Show {
        val last = s.known.lastOrNull() ?: return s
        val v = going.firstOrNull { g -> g.id == s.on?.id } ?: going.firstOrNull { g -> s.known.any { it.id == g.id } || (counts(g) && YtSeries.oneShow(g, last)) } ?: return s
        return s.copy(on = v, begun = v.watchedPercent > 0)
    }

    /** A show as a card: its name, whose it is, and which episode is on. */
    fun card(s: Show): YtVideo {
        val on = s.on ?: s.known.last()
        return YtVideo.bare(s.id).copy(
            title = s.name, channel = s.channel.takeUnless(::isMark).orEmpty(), channelId = s.channelId, thumb = on.thumb ?: "https://i.ytimg.com/vi/${on.id}/hqdefault.jpg",
            subtitle = if (s.on == null) UP_TO_DATE else if (s.begun) HomeLead.left(on) else if (YtSeries.isNew(on.id)) YtSeries.newWord(on.title) else YtSeries.nextWord(on.title),
            badge = YtSeries.label(on.title)?.uppercase(), watchedPercent = if (s.begun) on.watchedPercent else 0, kind = YtVideo.Kind.Playlist
        )
    }

    /** What a show's card says once every episode known of it has been seen. */
    const val UP_TO_DATE = "Up to date"

    /** The show [video] is an episode of, as its page needs it (null: it is none, or has no name). */
    fun around(video: YtVideo, title: String = video.title): Show? {
        if (!counts(video)) return null
        val e = YtSeries.of(title) ?: return null
        val v = if (title == video.title) video else video.copy(title = title)
        val g = listOf(e to v) + LocalResume.history(200).filter { it.id != v.id && counts(it) && sameChannel(it, v) }
            .mapNotNull { x -> YtSeries.of(x.title)?.takeIf { YtSeries.kin(e, it) }?.let { it to x } }
        val name = YtSeries.name(g.map { it.second.title }).takeIf(::says) ?: return null
        return Show(name, channelOf(g.map { it.second }) ?: v.channel.takeUnless(::isMark).orEmpty(), v.channelId, inOrder(g), v, !LocalResume.done(v.id))
    }

    /** The shows a search put forward that aren't followed here, by their cards' ids ([among]). */
    internal val offered = java.util.concurrent.ConcurrentHashMap<String, Show>()

    /** Words that count, and name no show. */
    private val COUNTS = Regex("^(?:\\d+|s\\d+e?\\d*|e\\d+|season|series|episodes?|ep|parts?|pt|chapters?|full|all|the|a|sasong|avsnitt|del|delar|alla|hela|serien?|av|of)$")

    /**
     * The show that [q] names among [hits], a search's first answer: three or more of them its
     * episodes, on one channel. Twelve parts lay about in the answer as twelve videos, and none of
     * them said where to begin (critic of finding something to watch, 27 Dec). [at] and [done]: how
     * this TV has watched them.
     */
    internal fun among(hits: List<YtVideo>, q: String, at: (String) -> Long = LocalResume::whenSeen, done: (String) -> Boolean = LocalResume::done): Show? {
        val words = OwnSearch.plain(q).split(' ').filter { it.isNotEmpty() && !COUNTS.matches(it) }
        if (words.isEmpty()) return null
        return sorted(hits).map { it to inOrder(it) }.filter { it.second.size >= 3 }.sortedByDescending { it.second.size }.firstNotNullOfOrNull { (g, known) ->
            val name = YtSeries.name(g.map { it.second.title }).takeIf(::says) ?: return@firstNotNullOfOrNull null
            val channel = channelOf(known) ?: known.first().channel
            val its = OwnSearch.plain(name).split(' ').filter { it.isNotEmpty() && !COUNTS.matches(it) }
            val whole = its + OwnSearch.plain(channel).split(' ')
            // (every word asked for is in its name or its channel's, one of them in its name; or its name is all there)
            // (and half of its name at least: one word of five is some other thing of theirs)
            val named = (words.all { w -> whole.any { it.startsWith(w) } } && words.count { w -> its.any { it.startsWith(w) } }.let { it > 0 && it * 2 >= its.size }) || (its.isNotEmpty() && its.all { it in words })
            if (!named) return@firstNotNullOfOrNull null
            val on = onward(known, at, done) ?: known.first()
            Show(name, channel, known.firstNotNullOfOrNull { it.channelId }, known, on, begun = at(on.id) > 0L && !done(on.id))
        }
    }

    /** Whether [title] is an episode of something with a name, so a page of them can be opened. */
    fun hasPage(title: String): Boolean = YtSeries.of(title) != null && says(YtSeries.name(listOf(title)))

    // ---- A show's page ----

    private val found = HashMap<String, List<YtVideo>>()
    /** ... and when all of it was last looked through: a show's new episodes are looked for the next evening. */
    private val whole = HashMap<String, Long>()
    private const val WHOLE_MS = 20 * 3_600_000L
    private val _grown = MutableStateFlow(0)
    /** Counts up as more of a show's episodes are found: its page is read again. */
    val grown: StateFlow<Int> = _grown

    /** Whether all of [s] there is to find has been looked for. */
    fun complete(s: Show): Boolean = synchronized(found) { whole[s.id]?.let { System.currentTimeMillis() - it in 0 until WHOLE_MS } == true }

    /** The page as it is known now: every episode found, in order, with how far each was seen here. */
    fun page(s: Show): YtRow {
        val more = synchronized(found) { found[s.id] }.orEmpty()
        val all = LinkedHashMap<String, YtVideo>()
        (s.known + more).forEach { v -> val had = all[v.id]; all[v.id] = if (had == null) v else v.copy(channel = v.channel.ifBlank { had.channel }, channelId = v.channelId ?: had.channelId) }
        val items = inOrder(all.values.mapNotNull { v -> YtSeries.of(v.title)?.let { it to v } }).map { v ->
            val pos = LocalResume.get(v.id)
            v.copy(playlistId = null, playlistIndex = 0, watchedPercent = if (pos != null && v.durationMs > 0) (pos * 100 / v.durationMs).toInt().coerceIn(1, 99) else if (LocalResume.done(v.id)) 100 else v.watchedPercent)
        }
        return YtRow(s.name, items, null, 0)
    }

    /** What the page is headed: the name its episodes share once there are two, else the one it was opened by. */
    fun called(s: Show, items: List<YtVideo>): String =
        if (items.size > 1) YtSeries.name(items.map { it.title }).takeIf(::says) ?: s.name else s.name

    /** Which of [items] to go on with: the one watched last if it was left part way, else the one after it ([at] when: never watched). */
    fun onward(items: List<YtVideo>, at: (String) -> Long, done: (String) -> Boolean): YtVideo? {
        // (none with a time to it, only ticked as seen: after the last of those)
        val last = items.indices.filter { at(items[it].id) > 0L }.maxByOrNull { at(items[it].id) } ?: items.indexOfLast { done(it.id) }.takeIf { it >= 0 } ?: return null
        return if (!done(items[last].id)) items[last] else items.drop(last + 1).firstOrNull { !done(it.id) }
    }

    /** [onward] on [s]'s page as it stands. */
    fun goOn(s: Show, items: List<YtVideo>): YtVideo? =
        onward(items, { LocalResume.whenSeen(it) }, LocalResume::done) ?: items.firstOrNull { it.id == s.on?.id && !LocalResume.done(it.id) }

    /**
     * The rest of [s]'s episodes looked for in its channel's own videos, the page growing as they
     * come: by its name, and by the name they turn out to share when the first one was a guess.
     */
    suspend fun find(s: Show) {
        if (!complete(s)) withContext(Dispatchers.Default) { look(s) }
    }

    private suspend fun look(s: Show) {
        val first = s.on ?: s.known.firstOrNull() ?: return
        val channel = s.channelId ?: runCatching { YtEngine.metadata(first) }.getOrNull()?.channelId ?: return
        val mine = s.known.mapNotNull { YtSeries.of(it.title) }
        // (what an earlier look found stays: the page never loses an episode while it looks again)
        val got = LinkedHashMap<String, YtVideo>()
        synchronized(found) { found[s.id] }.orEmpty().forEach { got[it.id] = it }
        fun take(from: List<YtVideo>): Int {
            val had = got.size
            from.forEach { v ->
                if (!counts(v) || (v.channelId != null && v.channelId != channel)) return@forEach
                val e = YtSeries.of(v.title) ?: return@forEach
                if (mine.any { YtSeries.kin(it, e) }) got[v.id] = v.copy(raw = null, channel = v.channel.ifBlank { s.channel }, channelId = channel)
            }
            if (got.size > had) { synchronized(found) { found[s.id] = got.values.toList() }; _grown.value++ }
            return got.size - had
        }
        val started = System.currentTimeMillis()
        var pages = 0
        var answered = false
        suspend fun ask(name: String) {
            var dry = 0
            var row: YtRow? = withTimeoutOrNull(12_000) { runCatching { YtEngine.channelSearch(channel, name) }.getOrNull() }
            if (row != null) answered = true
            var n = 0
            while (row != null) {
                val now: YtRow = row
                n++
                pages++
                dry = if (take(now.items) == 0 && now.items.none { it.id in got }) dry + 1 else 0
                if (n >= 10 || dry >= 2 || !now.canGrow) break
                row = withTimeoutOrNull(12_000) { runCatching { YtEngine.more(now) }.getOrNull() }
            }
        }
        fun titles() = (s.known + got.values).distinctBy { it.id }.map { it.title }
        ask(s.name)
        val asked = hashSetOf(plain(s.name))
        // (one title alone may have named the episode for the show: its other parts are tried)
        if (titles().size < 2) for (n in YtSeries.otherNames(first.title, s.name).take(2)) { if (titles().size < 2 && asked.add(plain(n))) ask(n) }
        val shared = YtSeries.name(titles())
        if (says(shared) && asked.add(plain(shared))) ask(shared)
        // (its first one asked for by name, when the search didn't hold it)
        val start = (got.values + s.known).minByOrNull { YtSeries.of(it.title)?.order ?: Int.MAX_VALUE }
        if (start != null && YtSeries.hasFirst(start.title)) runCatching { YtSeries.findFirst(start.copy(channelId = channel)) }.getOrNull()?.let { take(listOf(it)) }
        // (and those its searches left out, by their numbers: a page went from 11 to 13, and played on
        // that way; critics round 46)
        var dry = 0
        val missing = if (answered) YtSeries.gaps((s.known + got.values).mapNotNull { YtSeries.of(it.title) }) else emptyList()
        for ((season, number) in missing) {
            if (dry >= 3) break
            val hits = YtSeries.numbered(first.title, season, number)?.let { q -> withTimeoutOrNull(12_000) { runCatching { YtEngine.channelSearch(channel, q) }.getOrNull() } }
            pages++
            if (take(hits?.items.orEmpty()) == 0) dry++ else dry = 0
        }
        if (missing.isNotEmpty()) Log.i("NeonYouTube", "show: ${missing.size} numbers were missing, ${YtSeries.gaps((s.known + got.values).mapNotNull { YtSeries.of(it.title) }).size} still are")
        if (answered) { synchronized(found) { whole[s.id] = System.currentTimeMillis() }; _grown.value++ }
        Log.i("NeonYouTube", "show: ${got.size} episodes of \"${shared.ifEmpty { s.name }.take(40)}\" in $pages pages, ${System.currentTimeMillis() - started} ms")
    }
}
