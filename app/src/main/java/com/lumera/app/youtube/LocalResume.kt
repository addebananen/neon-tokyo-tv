package com.lumera.app.youtube

import android.content.Context

/**
 * Neon Tokyo OS: where each of the last 200 videos watched on this box was left, kept on the box.
 *
 * Signed out, YouTube keeps no place to go on from, so a long video opened again began at 0:00
 * (function critic round 12). The player saves here as it saves to YouTube, a video seen to its end
 * is let go, and a video YouTube gives no place for goes on from here.
 */
internal object LocalResume {
    private const val PREFS = "yt_local_resume"
    private const val KEY = "v"
    private const val MAX = 200
    private const val DONE = "done"

    @Volatile private var app: Context? = null

    /** Counts each change, for cards that show the place to read it again (function critic round 13). */
    val version = kotlinx.coroutines.flow.MutableStateFlow(0)
    private val places = LinkedHashMap<String, Long>()
    private var loaded = false

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    @Synchronized fun put(id: String, posMs: Long) {
        load()
        places.remove(id)
        places[id] = posMs
        while (places.size > MAX) places.remove(oldest(places.keys))
        cards.keys.retainAll(places.keys + hist)
        persist()
        version.value++
    }

    // ---- What the video was, to show it again signed out (function critic round 18: Continue
    // watching needed the account's history, so the places kept here were never offered) ----

    private const val CARDS = "cards"
    private val cards = LinkedHashMap<String, YtVideo>()
    /**
     * When each stream marked LIVE was kept (wall clock): after [LIVE_FOR] it reads WAS LIVE, as
     * a stream left while live has most likely ended by then; function critic round 36 found one
     * red LIVE for days. One kept with no time (before this) reads WAS LIVE at once.
     */
    private val liveKeptAt = HashMap<String, Long>()
    private const val LIVE_FOR = 12 * 3_600_000L
    /** When a live stream's moving time was last written (every ten minutes while it is watched). */
    private var livePersistAt = 0L

    /** [video] left at [posMs], kept with what it was, for "Continue watching" on this TV. */
    /** Whether the TV keeps what is watched here (YtSettings.keepHistory; kept where no settings are reachable). */
    private fun keeping(): Boolean = app?.let { YtSettings.get(it).keepHistory } != false

    @Synchronized fun put(video: YtVideo, posMs: Long, playedMs: Long = 0L) {
        // (nothing kept while the History on this TV is paused, where each video was left neither,
        // as YouTube's own paused history: function critic rounds 21 and 22)
        if (!keeping()) return
        load()
        // (a place past half a minute counts only with 10 s really played here: opened from
        // Continue watching or a link with a time and left at once, it went to History's top;
        // function critic round 38)
        val counts = (posMs >= 30_000L && playedMs >= 10_000L) || watchedEnough(video, playedMs)
        // (a look-in neither adds a card to Continue watching nor moves one already there to its
        // front: its place is only updated where it stands; function critic round 39)
        if (!counts && !places.containsKey(video.id)) return
        cards[video.id] = OwnSearch.bare(video, cards[video.id]).copy(raw = null, badge = null, watchedPercent = 0, playlistId = null, playlistIndex = 0)
        if (counts) { touch(video.id); put(video.id, posMs); return }
        places[video.id] = posMs
        persist()
        version.value++
    }

    /** Half a minute really played here, or half of a video shorter than a minute (function critic round 37). */
    private fun watchedEnough(video: YtVideo, playedMs: Long): Boolean =
        playedMs >= 30_000L || (video.durationMs in 1 until 60_000L && playedMs >= video.durationMs / 2)

    // ---- History on this TV: each video watched half a minute or more here, newest first, seen to
    // its end or not (function critic round 19: "Watched on this TV" was Continue watching again,
    // and a video seen to its end left it) ----

    private const val HIST = "hist"
    private val hist = LinkedHashSet<String>()
    /** When each was last watched (wall clock), for the search that finds it again ([OwnSearch]). */
    private val seenAt = HashMap<String, Long>()

    /** When [id] was last watched here (0: not known, watched before the times were kept). */
    @Synchronized fun whenSeen(id: String): Long { load(); return seenAt[id] ?: 0L }

    /** Each video watched here: when it last was, and how much of it was seen ([YtUsual]). */
    @Synchronized fun sittings(): List<Pair<Long, Long>> {
        load()
        return hist.mapNotNull { id -> val at = seenAt[id] ?: return@mapNotNull null; at to (places[id] ?: if (id in finished) cards[id]?.durationMs ?: 0L else 0L) }
    }

    /** How each video stood before this evening's autoplay came to it, for [dozed] to put back. */
    private class Before(val place: Long?, val done: Boolean, val at: Long?, val card: YtVideo?, val inHist: Boolean)
    private val before = HashMap<String, Before>()

    /** [id] is about to be played by itself: how it stands now is remembered ([YtNight]). */
    @Synchronized fun playsItself(id: String) {
        load()
        if (before.size > 60) before.clear()
        before[id] = Before(places[id], id in finished, seenAt[id], cards[id], id in hist)
    }

    private fun touch(id: String) {
        seenAt[id] = System.currentTimeMillis()
        hist.remove(id)
        hist.add(id)
        while (hist.size > MAX) hist.remove(oldest(hist))
    }

    /** This many of the oldest are looked at for one to let go of. */
    private const val SHOWS = 80

    /**
     * Which of [ids], the oldest first, to let go of: never the last episode seen of a show while
     * something else can go, so a show rested from for a month still knows where it was (gap critic,
     * 25 Dec: two hundred videos are three weeks of evenings).
     */
    private fun oldest(ids: Collection<String>): String {
        val list = ids.toList()
        val told = list.map { id -> cards[id]?.let { v -> YtSeries.of(v.title)?.let { it to v } } }
        for (i in 0 until minOf(list.size, SHOWS)) {
            val (e, v) = told[i] ?: return list[i]
            val later = (i + 1 until list.size).any { j -> told[j]?.let { (x, w) -> YtSeries.kin(e, x) && (v.channelId == null || w.channelId == null || v.channelId == w.channelId) } == true }
            if (later) return list[i]
        }
        return list.first()
    }

    /**
     * A live stream watched here half a minute or more: in History on this TV, with no place to go
     * on from (a stream has none; function critic round 31 found streams never kept).
     */
    @Synchronized fun watchedLive(video: YtVideo, ended: Boolean = false, now: Boolean = false) {
        if (!keeping()) return
        load()
        val badge = if (ended) "WAS LIVE" else "LIVE"
        if (hist.lastOrNull() == video.id && cards[video.id]?.badge.let { it == badge || it == "WAS LIVE" }) {
            // (still being watched live: its time moves on with it, written with the next save)
            // (and written now and then, so a stream watched for hours keeps its last time over a
            // restart: function critic round 37 found it moved on in memory alone)
            if (badge == "LIVE" && cards[video.id]?.badge == "LIVE") {
                val at = System.currentTimeMillis()
                liveKeptAt[video.id] = at
                // (and at once on a pause or a step away from the player, so a stream paused and
                // left keeps the time it was left at: function critic round 38)
                if (now || at - livePersistAt > 10 * 60_000L) { livePersistAt = at; persist() }
            }
            return
        }
        // (kept as a video, not a LIVE card: by the time History is opened the stream has most
        // likely ended; the player asks YouTube again either way; function critic round 32)
        // (with "WAS LIVE" where a length would stand, so the card says what it was: looks critic
        // round 34 found a stream in History with nothing on its picture; "LIVE" for one still on
        // when it was left, a round-the-clock stream never called over, and under it the channel
        // alone, never "… watching" beside an ended stream: critics round 35)
        cards[video.id] = OwnSearch.bare(video, cards[video.id]).copy(raw = null, badge = badge, watchedPercent = 0, playlistId = null, playlistIndex = 0, isLive = false, durationMs = 0L,
            subtitle = bylineName(video.channel))
        liveKeptAt[video.id] = System.currentTimeMillis()
        touch(video.id)
        persist()
        version.value++
    }

    /** The videos watched here, newest first, at most [max]; one seen to its end shows as whole. */
    @Synchronized fun history(max: Int = 40): List<YtVideo> {
        load()
        // (toList() first: a LinkedHashSet's own reversed() is Android 15's SequencedSet member, which
        // older boxes lack, and the Library closed the app on opening; run 615, m-115)
        return hist.toList().asReversed().asSequence().mapNotNull { id ->
            val v = cards[id] ?: return@mapNotNull null
            val pos = places[id]
            val stale = v.badge == "LIVE" && System.currentTimeMillis() - (liveKeptAt[id] ?: 0L) > LIVE_FOR
            (if (stale) v.copy(badge = "WAS LIVE") else v).copy(watchedPercent = when {
                pos == null -> if (id in finished) 100 else 0
                v.durationMs > 0 -> (pos * 100 / v.durationMs).toInt().coerceIn(1, 99)
                else -> 0
            })
        }.take(max).toList()
    }

    /** The videos begun here and not seen to their end, newest first, at most [max]. */
    @Synchronized fun watching(max: Int = 20): List<YtVideo> {
        load()
        return places.entries.reversed().asSequence()
            .filter { it.value >= 30_000L }
            .mapNotNull { (id, pos) -> cards[id]?.let { v -> v.copy(watchedPercent = if (v.durationMs > 0) (pos * 100 / v.durationMs).toInt().coerceIn(1, 99) else 0) } }
            .take(max).toList()
    }

    /** Watched here long enough to be in History on this TV. */
    @Synchronized fun inHistory(id: String): Boolean {
        load()
        return id in hist
    }

    /**
     * The History on this TV let go whole, with what counted as seen and where each video was left
     * (Continue watching too, as YouTube's own "Clear watch history" does: function critic round 21).
     */
    @Synchronized fun clearHistory() {
        load()
        YtSeries.clear()
        YtShows.clear()
        YtShortsSeen.clear()
        YtLetGo.clear()
        YtShelves.clear()
        hist.clear()
        finished.clear()
        places.clear()
        cards.clear()
        liveKeptAt.clear()
        seenAt.clear()
        YtLastFrame.clear()
        persist()
        version.value++
    }

    @Synchronized fun remove(id: String) {
        load()
        YtShelves.forget(id)
        YtLastFrame.forget(id)
        cards.remove(id)
        liveKeptAt.remove(id)
        // (nor when: a show's page went on from an episode taken out of the History; function critic round 46)
        seenAt.remove(id)
        val inHist = hist.remove(id)
        // (and no longer counted as seen: function critic round 21 found a video taken out of the
        // History still skipped by autoplay as watched)
        val wasDone = finished.remove(id)
        if (places.remove(id) != null || inHist || wasDone) { persist(); version.value++ }
    }

    @Synchronized fun get(id: String): Long? {
        load()
        return places[id]
    }

    /** The last videos seen to their end here (function critic round 16: let go, they counted as never seen). */
    private val finished = LinkedHashSet<String>()

    /** [id] seen to its end: its place let go, kept among the finished. */
    /** [video] seen to its end after [playedMs] played here: in History when that was long enough, though its place never was. */
    @Synchronized fun finish(video: YtVideo, playedMs: Long) {
        load()
        if (keeping() && video.id !in hist && watchedEnough(video, playedMs)) {
            cards[video.id] = OwnSearch.bare(video, cards[video.id]).copy(raw = null, badge = null, watchedPercent = 0, playlistId = null, playlistIndex = 0)
            touch(video.id)
        }
        // (a video already in History, scrubbed to its last seconds, not moved back to its top:
        // function critic round 39)
        finish(video.id, move = playedMs >= 10_000L)
    }

    @Synchronized fun finish(id: String, move: Boolean = true) {
        load()
        places.remove(id)
        YtLastFrame.forget(id)
        // (kept for the history, as watched whole, when it was watched here long enough to be in it;
        // not moved to its top while the history is paused: function critic round 22)
        // (and not marked seen to its end at all while paused, so autoplay doesn't skip it later:
        // function critic round 23)
        if (!keeping()) { persist(); version.value++; return }
        if (id !in hist) cards.remove(id) else if (move) touch(id)
        finished.remove(id)
        finished.add(id)
        while (finished.size > SEEN_MAX) finished.remove(finished.first())
        persist()
        version.value++
    }

    private const val SEEN_MAX = 900

    /**
     * [videos], a show's episodes in their order, said to be seen (elsewhere, or before this TV): the
     * show goes on after the last of them, which alone is put in the History ([YtShows]).
     * Not [here]: one behind where the show is at, which only counts as seen.
     * False: nothing is kept on this TV now.
     */
    @Synchronized fun mark(videos: List<YtVideo>, here: Boolean = true): Boolean {
        val last = videos.lastOrNull() ?: return false
        if (!keeping()) return false
        load()
        videos.forEach { places.remove(it.id); finished.remove(it.id); finished.add(it.id) }
        while (finished.size > SEEN_MAX) finished.remove(finished.first())
        if (here) {
            cards[last.id] = OwnSearch.bare(last, cards[last.id]).copy(raw = null, badge = null, watchedPercent = 0, playlistId = null, playlistIndex = 0)
            touch(last.id)
        }
        persist()
        version.value++
        return true
    }

    /** Begun or seen to the end on this box. */
    @Synchronized fun seen(id: String): Boolean {
        load()
        return places.containsKey(id) || id in finished
    }

    /** Seen to its end here, and not begun again. */
    @Synchronized fun done(id: String): Boolean {
        load()
        return id in finished && !places.containsKey(id)
    }

    /** The night's videos taken back: [video] is where someone was last awake, at [posMs], and [after] followed by themselves ([YtNight]). */
    @Synchronized fun dozed(video: YtVideo, posMs: Long, after: Set<String>) {
        if (!keeping()) return
        load()
        // (one seen before that evening is as it was then: a film watched to its end last week lost
        // its mark because autoplay came by it in the night; function critic round 46)
        after.forEach { id ->
            places.remove(id); hist.remove(id); finished.remove(id); seenAt.remove(id)
            val b = before[id] ?: return@forEach
            if (b.place != null) places[id] = b.place
            if (b.done) finished.add(id)
            if (b.at != null) seenAt[id] = b.at
            if (b.card != null) cards[id] = b.card
            if (b.inHist) hist.add(id)
        }
        // (in the order they were watched in, the newest last)
        if (after.any { it in hist }) { val order = hist.sortedBy { seenAt[it] ?: 0L }; hist.clear(); hist.addAll(order) }
        finished.remove(video.id)
        // (its length kept as it was known: one opened from a link had none, and its card no time left)
        val length = if (video.durationMs > 0L) video.durationMs else cards[video.id]?.durationMs ?: 0L
        cards[video.id] = OwnSearch.bare(video, cards[video.id]).copy(raw = null, badge = null, watchedPercent = 0, playlistId = null, playlistIndex = 0, durationMs = length)
        touch(video.id)
        // (one begun and slept through at once is still there to go on with: under half a minute it
        // is no place at all; function critic round 44)
        put(video.id, posMs.coerceAtLeast(30_000L))
    }

    /** Another's set from now on, read when next asked for ([YtGuest]). */
    @Synchronized fun turned() {
        places.clear(); cards.clear(); liveKeptAt.clear(); hist.clear(); finished.clear(); seenAt.clear(); before.clear()
        loaded = false
        version.value++
    }

    private fun load() {
        if (loaded) return
        // (marked read only once there is something to read: a read before init() would else
        // never load what is kept, and the next write would wipe it; function critic round 23)
        val prefs = app?.let { YtGuest.prefs(it, PREFS) } ?: return
        loaded = true
        prefs.getString(DONE, null)?.split(',')?.filter { it.isNotBlank() }?.let { finished.addAll(it) }
        runCatching {
            val arr = org.json.JSONArray(prefs.getString(CARDS, "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
                val title = o.optString("t").takeIf { it.isNotBlank() } ?: continue
                cards[id] = YtVideo(
                    id = id, title = title, subtitle = if (o.optString("b").isNotBlank()) bylineName(o.optString("c")) else o.optString("st"), channel = o.optString("c"),
                    channelId = o.optString("ci").takeIf { it.isNotBlank() }, thumb = o.optString("th").takeIf { it.isNotBlank() },
                    durationMs = o.optLong("d"), badge = o.optString("b").takeIf { it.isNotBlank() }, watchedPercent = 0, isLive = false, isUpcoming = false, isShorts = false,
                    kind = YtVideo.Kind.Video, playlistId = null, playlistIndex = 0, raw = null
                )
                o.optLong("bt").takeIf { it > 0L }?.let { liveKeptAt[id] = it }
                o.optLong("w").takeIf { it > 0L }?.let { seenAt[id] = it }
            }
        }
        prefs.getString(HIST, null)?.split(',')?.filter { it.isNotBlank() }?.let { hist.addAll(it) }
        val raw = prefs.getString(KEY, null) ?: return
        raw.split(',').forEach { part ->
            val at = part.lastIndexOf(':')
            if (at > 0) part.substring(at + 1).toLongOrNull()?.let { places[part.substring(0, at)] = it }
        }
    }

    private fun persist() {
        // (nothing to write to before the app is up: and org.json isn't there in a unit test)
        val ctx = app ?: return
        // (copies here, the text and the writing on a lane of their own: [YtKeep])
        val prefs = runCatching { YtGuest.prefs(ctx, PREFS) }.getOrNull() ?: return
        val at = LinkedHashMap(places)
        val videos = cards.values.toList()
        val lives = HashMap(liveKeptAt)
        val seen = HashMap(seenAt)
        val done = finished.toList()
        val list = hist.toList()
        YtKeep.later(PREFS + if (YtGuest.has()) "/guest" else "") { write(prefs, at, videos, lives, seen, done, list) }
    }

    private fun write(prefs: android.content.SharedPreferences, places: Map<String, Long>, videos: List<YtVideo>, liveKeptAt: Map<String, Long>, seenAt: Map<String, Long>, finished: List<String>, hist: List<String>) {
        val text = places.entries.joinToString(",") { "${it.key}:${it.value}" }
        val arr = org.json.JSONArray()
        videos.forEach { v ->
            arr.put(org.json.JSONObject().put("id", v.id).put("t", v.title).put("st", v.subtitle).put("c", v.channel)
                .put("ci", v.channelId.orEmpty()).put("th", v.thumb.orEmpty()).put("d", v.durationMs).apply { if (v.badge == "WAS LIVE" || v.badge == "LIVE") put("b", v.badge); liveKeptAt[v.id]?.let { put("bt", it) }; seenAt[v.id]?.let { put("w", it) } })
        }
        runCatching { prefs.edit()?.putString(KEY, text)?.putString(DONE, finished.joinToString(","))?.putString(CARDS, arr.toString())?.putString(HIST, hist.joinToString(","))?.apply() }
    }
}
