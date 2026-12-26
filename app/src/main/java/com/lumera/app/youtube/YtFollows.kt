package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import com.lumera.app.os.osEn
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject

/**
 * Neon Tokyo OS: channels followed on this TV while signed out, kept on the box. Their newest
 * videos come from each channel's own public feed, so the Subscriptions tab has something of
 * one's own without an account (function critic round 17: Subscribe was a dead end signed out).
 */
internal object YtFollows {
    private const val PREFS = "yt_follows"
    private const val KEY = "channels"
    // (a TV's own follows are kept whole: when it holds this many, a new follow asks for an
    // account rather than letting the oldest go unsaid; function critic round 22)
    private const val MAX = 200

    /** [music]: the artist's YouTube Music page, when followed from it (their row on the music tab). */
    data class Followed(val id: String, val name: String, val thumb: String?, val music: String? = null)

    @Volatile private var app: Context? = null
    @Volatile private var cache: List<Followed>? = null
    /** Goes up with each follow or unfollow, for the screens that show them. */
    val changes = kotlinx.coroutines.flow.MutableStateFlow(0)

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    /** Another's follows from now on, read when next asked for ([YtGuest]). */
    fun turned() { cache = null; rowsKept = null; changes.value++ }

    /** The channels followed here, newest first. */
    fun all(): List<Followed> {
        cache?.let { return it }
        val ctx = app ?: return emptyList()
        val list = runCatching {
            val arr = JSONArray(YtGuest.prefs(ctx, PREFS).getString(KEY, "[]") ?: "[]")
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").takeIf { it.startsWith("UC") } ?: return@mapNotNull null
                Followed(id, o.optString("n").ifBlank { id }, o.optString("th").takeIf { it.isNotBlank() }, o.optString("m").takeIf { it.isNotBlank() })
            }
        }.getOrDefault(emptyList())
        cache = list
        return list
    }

    fun isFollowed(id: String?): Boolean = id != null && all().any { it.id == id }

    /** What a refused follow ([toggle] gave null) says: this TV full, or an account needed (function critic round 23). */
    fun refusal(): String = if (all().size >= MAX) "This TV follows $MAX channels: stop following one first" else "Sign in to subscribe"

    /** The follow made from YouTube Music artist page [music], if there is one. */
    fun byMusic(music: String?): Followed? = music?.let { m -> all().firstOrNull { it.music == m } }

    /** The channels [ids] let go of here together, written once. */
    @Synchronized fun letGo(ids: Set<String>) {
        val ctx = app ?: return
        val now = all().filter { it.id !in ids }
        if (now.size == all().size) return
        keep(ctx, now)
        changes.value = changes.value + 1
        ids.forEach { YtPlayback.followChanged(it, false) }
        Log.i("NeonYouTube", "follows: ${ids.size} let go on this TV, ${now.size} in all")
    }

    private fun keep(ctx: Context, now: List<Followed>) {
        cache = now
        val arr = JSONArray()
        now.forEach { f -> arr.put(JSONObject().put("id", f.id).put("n", f.name).put("th", f.thumb.orEmpty()).put("m", f.music.orEmpty())) }
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(KEY, arr.toString()).apply() }
    }

    /** [id] followed here, or let go when it already is; true: followed now, null: not a channel that can be followed. */
    @Synchronized fun toggle(id: String, name: String, thumb: String?, music: String? = null): Boolean? {
        val ctx = app ?: return null
        if (!id.startsWith("UC")) return null
        val was = all()
        val on = was.none { it.id == id }
        if (on && was.size >= MAX) { Log.i("NeonYouTube", "follows: this TV holds $MAX already, ${name.take(40)} not followed"); return null }
        val now = if (on) listOf(Followed(id, name.ifBlank { id }, thumb, music)) + was else was.filter { it.id != id }
        keep(ctx, now)
        changes.value = changes.value + 1
        // (the player's Follow for that channel's video says so too, wherever it was followed:
        // function critic round 18 found it stale after a follow from the channel's page)
        YtPlayback.followChanged(id, on)
        Log.i("NeonYouTube", "follows: ${name.take(40)} ${if (on) "followed" else "let go"} on this TV, ${now.size} in all")
        return on
    }

    /**
     * [music] (a YouTube Music artist page) tied to channel [id] already followed here, so the
     * artist shows in "Artists you follow": Follow on the artist's card toggled the channel and
     * let go of one followed from its YouTube page (function critic round 21).
     */
    @Synchronized fun attachMusic(id: String, music: String, thumb: String?) {
        val ctx = app ?: return
        val was = all()
        if (was.none { it.id == id }) return
        val now = was.map { if (it.id == id) it.copy(music = music, thumb = it.thumb ?: thumb) else it }
        cache = now
        val arr = JSONArray()
        now.forEach { f -> arr.put(JSONObject().put("id", f.id).put("n", f.name).put("th", f.thumb.orEmpty()).put("m", f.music.orEmpty())) }
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(KEY, arr.toString()).apply() }
        changes.value = changes.value + 1
        Log.i("NeonYouTube", "follows: music page $music tied to $id")
    }

    /**
     * The Subscriptions tab's rows signed out: the channels followed here, then their newest
     * videos, newest first whichever channel they are from (empty: none followed).
     */
    /**
     * Neon Tokyo OS, the music tab: the artists followed here from their YouTube Music pages, as
     * cards that open those pages (null: none). Function critic round 19 found nothing of the
     * listener's own artists on the music tab.
     */
    fun artistsRow(): YtRow? {
        val artists = all().filter { it.music != null }.take(20)
        if (artists.isEmpty()) return null
        return YtRow(osEn("Artister du följer", "Artists you follow"), artists.map { f ->
            YtMusicApi.notePage(f.music!!, YtMusicParse.Type.Artist)
            YtVideo(
                id = f.music, title = f.name, subtitle = osEn("Artist", "Artist"), channel = f.name, channelId = f.id, thumb = f.thumb,
                durationMs = 0, badge = null, watchedPercent = 0, isLive = false, isUpcoming = false, isShorts = false,
                kind = YtVideo.Kind.Channel, playlistId = null, playlistIndex = -1, raw = null
            )
        }, null, 0)
    }

    /** The last [rows] made, the follows they were made for, and when: Home and Subscriptions share them for ten minutes. */
    @Volatile private var rowsKept: Triple<List<String>, Long, List<YtRow>>? = null

    suspend fun rows(): List<YtRow> {
        val ids = all().map { it.id }
        rowsKept?.let { (was, at, rows) -> if (was == ids && System.currentTimeMillis() - at < 10 * 60_000L) return rows }
        // (made afresh only when the follows changed or ten minutes went by: Home and Subscriptions
        // each read every followed channel's feed again: function critic round 19)
        return rowsFresh().also { r -> if (r.size > 1) rowsKept = Triple(ids, System.currentTimeMillis(), r) }
    }

    /** Each channel followed here as its card. */
    fun cards(): List<YtVideo> = all().map { f ->
        YtVideo(
            id = f.id, title = f.name, subtitle = "", channel = f.name, channelId = f.id, thumb = f.thumb,
            durationMs = 0, badge = null, watchedPercent = 0, isLive = false, isUpcoming = false, isShorts = false,
            kind = YtVideo.Kind.Channel, playlistId = null, playlistIndex = -1, raw = null
        )
    }

    private suspend fun rowsFresh(): List<YtRow> = coroutineScope {
        val follows = all()
        if (follows.isEmpty()) return@coroutineScope emptyList()
        val channels = YtRow(osEn("Följs på TV:n", "Followed on this TV"), cards(), null, 0)
        // (every channel followed, six at a time, and all their videos newest first, whichever
        // channel they are from: function critic round 18 found 20 of 60 channels read and the
        // rows mixed by rank, not by date)
        val gate = kotlinx.coroutines.sync.Semaphore(6)
        val feeds = follows.map { f ->
            async { gate.withPermit { runCatching { YtEngine.channelUploads(f.id, shorts = true) }.getOrNull() } }
        }.awaitAll()
        val all = feeds.filterNotNull().flatMap { it.items }.distinctBy { it.id }.sortedByDescending { YtEngine.publishedAt[it.id] ?: 0L }
        val newest = feeds.filterNotNull().flatMap { r -> r.items.filter { !it.isShorts }.take(8) }
            .distinctBy { it.id }
            .sortedByDescending { YtEngine.publishedAt[it.id] ?: 0L }
            .take(48)
        // (and their Shorts, which [YtWhen.paper] lays in a row of their own: signed out there were none; critic, 26 Dec, round 3)
        val shorts = all.filter { it.isShorts }.take(20)
        // (with their lengths, read from the uploads list of each channel in the first rows)
        val lengths = HashMap<String, YtVideo>()
        newest.take(18).mapNotNull { it.channelId }.distinct().map { id ->
            async {
                gate.withPermit {
                    val feed = feeds.firstOrNull { r -> r?.items?.firstOrNull()?.channelId == id } ?: return@withPermit
                    runCatching { YtEngine.withUploadLengths(id, feed) }.getOrNull()?.items?.forEach { v -> if (v.durationMs > 0 || v.isLive || v.isUpcoming) synchronized(lengths) { lengths[v.id] = v } }
                }
            }
        }.awaitAll()
        val mixed = newest.map { v -> lengths[v.id]?.let { f -> v.copy(durationMs = f.durationMs, isLive = f.isLive, isUpcoming = f.isUpcoming, badge = f.badge ?: v.badge,
            // (one still to come says when: its card had it stand among the new as if it were out; critic, 26 Dec, round 3)
            subtitle = if (f.isUpcoming && f.subtitle.isNotBlank()) f.subtitle else v.subtitle) } ?: v }
        Log.i("NeonYouTube", "follows: ${mixed.size} videos from ${follows.size} channels followed on this TV, newest first, ${lengths.size} with lengths")
        val chunks = mixed.chunked(6).mapIndexed { i, part -> YtRow(if (i == 0) osEn("Senaste från kanalerna du följer", "Latest from channels you follow") else "", part, null, 0) }
        listOf(channels) + chunks + listOfNotNull(shorts.takeIf { it.size >= 3 }?.let { YtRow(YtWhen.SHORTS, it, null, 0) })
    }
}

/**
 * Neon Tokyo OS: premieres and streams still to come that the viewer asked to be reminded of: when
 * one begins while the app is on the box, it says so and leaves a notice in the Control Center
 * (function critic round 17: the upcoming page only started it if it was still open).
 */
internal object YtReminders {
    private const val PREFS = "yt_reminders"
    private const val KEY = "r"

    /** [at]: when to look next; [since]: when YouTube last said it starts. */
    data class Reminder(val id: String, val title: String, val channel: String, val at: Long, val since: Long = at)

    @Volatile private var app: Context? = null
    @Volatile private var cache: List<Reminder>? = null
    val changes = kotlinx.coroutines.flow.MutableStateFlow(0)

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    private fun all(): List<Reminder> {
        cache?.let { return it }
        val ctx = app ?: return emptyList()
        val list = runCatching {
            val arr = JSONArray(YtGuest.prefs(ctx, PREFS).getString(KEY, "[]") ?: "[]")
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").takeIf { it.length == 11 } ?: return@mapNotNull null
                Reminder(id, o.optString("t"), o.optString("c"), o.optLong("at"), o.optLong("s").takeIf { it > 0L } ?: o.optLong("at"))
            }
        }.getOrDefault(emptyList())
        cache = list
        return list
    }

    private fun save(list: List<Reminder>) {
        val ctx = app ?: return
        cache = list
        val arr = JSONArray()
        list.forEach { r -> arr.put(JSONObject().put("id", r.id).put("t", r.title).put("c", r.channel).put("at", r.at).put("s", r.since)) }
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(KEY, arr.toString()).apply() }
        changes.value = changes.value + 1
    }

    /** Another's reminders from now on, read when next asked for ([YtGuest]): a guest's own go with them (function critic round 44). */
    fun turned() {
        synchronized(this) { cache = null }
        changes.value = changes.value + 1
        app?.let { watch(it) }
    }

    fun isSet(id: String?): Boolean = id != null && all().any { it.id == id }

    const val MAX = 30

    /** A reminder for [video], starting at [at], set or taken back; true: set now, null: there are [MAX] already. */
    @Synchronized fun toggle(video: YtVideo, at: Long): Boolean? {
        // (thirty at a time: those long past go first, and then no more are taken; the first one
        // set went without a word as the thirty-first came; gap critic, 25 Dec)
        val now = System.currentTimeMillis()
        val was = all().let { l -> if (l.size < MAX) l else l.filter { it.at > now - 24 * 3_600_000L } }
        val on = was.none { it.id == video.id }
        if (on && was.size >= MAX) return null
        save(if (on) was + Reminder(video.id, video.title, video.channel, at) else was.filter { it.id != video.id })
        Log.i("NeonYouTube", "reminder for ${video.id}: ${if (on) "set" else "taken back"}")
        if (on) app?.let { watch(it) }
        return on
    }

    /**
     * The reminders whose start has come. Each stays until something has been said of it: taken out
     * first, one was lost when the box went off in between, and one of the night before went without
     * a word (function critic round 46).
     */
    @Synchronized fun due(now: Long = System.currentTimeMillis()): List<Reminder> = all().filter { it.at <= now + 30_000L }

    /** [r] has been said, or let go. */
    @Synchronized private fun told(r: Reminder) { save(all().filter { it.id != r.id }) }

    /** "12 min ago", "9 h ago", "2 d ago". */
    fun agoWord(min: Long): String = if (min < 60) "$min min ago" else if (min < 48 * 60) "${min / 60} h ago" else "${min / (24 * 60)} d ago"

    /** [r] looked at again at [at]: a stream put off, or not begun yet. */
    @Synchronized private fun again(r: Reminder, at: Long, since: Long = r.since) {
        save(all().filter { it.id != r.id } + r.copy(at = at, since = since))
    }

    /** A reminder whose stream has begun: what it was and how long ago it began (0: just now). */
    /** ([live]: a channel with a bell that went live, [YtBells]) */
    data class Fired(val reminder: Reminder, val agoMin: Long, val live: Boolean = false)

    /** Each reminder as its stream begins, for the YouTube screen to say while it is open. */
    val fired = kotlinx.coroutines.flow.MutableSharedFlow<Fired>(extraBufferCapacity = 8)

    @Volatile private var watching = false

    /**
     * Looks for reminders come due every 20 s for as long as the box's app runs, not only while
     * YouTube is open (function critic round 18: the look ran in the YouTube screen, which closes on
     * Back). Each is checked with YouTube first: begun, it is said (and left in the Control
     * Center's notices); put off, it waits for the new time; not begun yet, it is looked at again.
     */
    fun watch(context: Context) {
        init(context)
        YtBells.init(context)
        synchronized(this) { if (watching) return; watching = true }
        val ctx = context.applicationContext
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default).launch {
            // (the look ends once no reminder is left, so a box with none wakes for nothing; a new
            // reminder starts it again: function critic round 19)
            var bells: kotlinx.coroutines.Job? = null
            while (true) {
                val none = synchronized(this@YtReminders) { (all().isEmpty() && YtBells.none()).also { if (it) watching = false } }
                if (none) break
                kotlinx.coroutines.delay(20_000)
                // (beside the reminders, never in front of them: 25 channels asked one after another
                // held "Starting now" back by a minute or more; function critic round 44)
                if (bells?.isActive != true) bells = launch { YtBells.look(ctx) }
                for (r in due()) {
                    // (the engine started first: a box whose YouTube was never opened since it
                    // started had none, and every look failed for the 3 h: function critic round 20)
                    YtEngine.init(ctx, warm = false)
                    val f = runCatching { kotlinx.coroutines.withTimeoutOrNull(15_000) { YtEngine.formats(r.id) } }.getOrNull()
                    val now = System.currentTimeMillis()
                    if (f != null && !f.isUnplayable && f.containsMedia()) {
                        val ago = ((now - r.since) / 60_000L).coerceAtLeast(0L)
                        Log.i("NeonYouTube", "reminder: ${r.id} began${if (ago >= 3) " $ago min ago" else ""}")
                        told(r)
                        val title = if (ago >= 3) "Began ${agoWord(ago)} on YouTube" else "Starting now on YouTube"
                        runCatching { com.lumera.app.os.OsNotices.add(ctx, com.lumera.app.launcher.Glyph.Bell, title, listOf(r.title, r.channel).filter { it.isNotBlank() }.joinToString(" \u00B7 ")) }
                        fired.tryEmit(Fired(r, ago))
                        continue
                    }
                    // (put off: YouTube's new start is waited for, not said at the old one)
                    val ts = f?.startTimestamp?.takeIf { it.isNotBlank() }?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }
                    when {
                        ts != null && ts > now + 60_000L -> { Log.i("NeonYouTube", "reminder: ${r.id} put off, now in ${(ts - now) / 60_000} min"); again(r, ts, ts) }
                        // (not begun yet, or YouTube didn't answer: looked at again in two minutes, for up to three hours)
                        // (a stream still to come answers "offline", playable but with nothing in it: that
                        // is not begun either, and it was let go of half a minute before its time;
                        // function critic round 19)
                        now - r.since < 3 * 3_600_000L -> { Log.i("NeonYouTube", "reminder: ${r.id} not begun yet, looked at again"); again(r, now + 120_000L) }
                        // (no answer at all says nothing of the stream: asked again for a day)
                        f == null && now - r.since < 24 * 3_600_000L -> again(r, now + 10 * 60_000L)
                        else -> {
                            Log.i("NeonYouTube", "reminder: ${r.id} never began, or is over with nothing kept: let go")
                            told(r)
                            runCatching { com.lumera.app.os.OsNotices.add(ctx, com.lumera.app.launcher.Glyph.Bell, "Not on YouTube any more", listOf(r.title, r.channel).filter { it.isNotBlank() }.joinToString(" \u00B7 ")) }
                        }
                    }
                }
            }
            Log.i("NeonYouTube", "reminders: none left, the look stops")
        }
    }
}
