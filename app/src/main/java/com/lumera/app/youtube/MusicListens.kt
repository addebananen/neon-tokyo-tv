package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import com.lumera.app.os.osEn
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Neon Tokyo OS: the songs this box has listened to, newest first (up to 40), kept on the box.
 *
 * YouTube Music no longer lets the TV account into its own home (since November 2024 its API
 * refuses the TV client's sign-in), so its "Listen again" never comes: the music tab shows this
 * box's own instead, after YouTube Music's first shelf (function critic round 7: the music home
 * was the same for everyone, nothing of one's own on it signed out).
 */
internal object MusicListens {
    private const val PREFS = "yt_music_listens"
    private const val KEY = "songs"
    private const val MAX = 40
    /** Likes, dislikes and what is saved here: years of them (they went at 200, 300 and 60; gap critic, 25 Dec). */
    private const val KEEP = 2_000
    /** Songs needed before the row shows (two: function critic round 9 waited four songs for it; one alone reads as a stray card). */
    const val ROW_AT = 2

    @Volatile private var app: Context? = null
    @Volatile private var cache: List<YtVideo>? = null
    /** Goes up with each song kept, so a party can send its phones the list again. */
    @Volatile var version = 0
        private set
    /** [version] to watch: the music tab's Listen again follows each song as it is kept. */
    val changes = kotlinx.coroutines.flow.MutableStateFlow(0)

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    /**
     * [v] heard as music: first in the list (once), the oldest past [MAX] let go. [weight]: what it
     * says of the listener's taste: [PICKED] for a song chosen here, [DEALT] for one a radio or a
     * mix brought, 0 for one a party's room heard (kept, never counted).
     */
    fun add(v: YtVideo, weight: Double = DEALT) {
        val ctx = app ?: return
        // (not while what is heard here is paused: function critic round 21)
        if (com.lumera.app.os.NeonOs.active && !YtSettings.get(ctx).keepHistory) return
        if (!v.playable || v.isLive || v.isShorts || v.title.isBlank() || v.id in disliked()) return
        val kept = v.copy(raw = null, watchedPercent = 0, playlistId = null, playlistIndex = 0, badge = null)
            // (found by a line of its words, its card's second line is that line: here it is the artist's)
            .let { if (com.lumera.app.os.NeonOs.active && it.channel.isNotBlank()) it.copy(subtitle = it.channel) else it }
        if (com.lumera.app.os.NeonOs.active) heardOut(kept.id)
        val now = (listOf(kept) + all()).distinctBy { it.id }.take(MAX)
        heardAt[kept.id] = System.currentTimeMillis()
        // (heard as part of the album or playlist playing, or on its own: a song outside it ends
        // the page's play; function critic round 16 found a time window guessing it)
        // (a song outside the page (a Play next, a guest's) no longer ends the page's play: the
        // rest of the album still counts as the album; function critic round 17)
        val page = playingPage?.takeIf { System.currentTimeMillis() - playingPageAt < 3 * 3_600_000L }
        // (the three hours run from the page's last song heard, not from its start: a long party
        // playlist kept counting as the playlist; function critic round 18)
        if (page != null && kept.id in page.second) {
            heardFrom[kept.id] = page.first
            playingPageAt = System.currentTimeMillis()
            // (mixed, a record has no place to go on from)
            if (com.lumera.app.os.NeonOs.active && !YtPlayback.state.value.shuffled) YtMarks.heard(page.first, page.second.toList(), kept.id, picked = pagePicked)
            pagePicked = false
        }
        else heardFrom.remove(kept.id)
        pageKnown.add(kept.id)
        cache = now
        version++
        changes.value = version
        val arr = JSONArray()
        now.forEach { s ->
            arr.put(JSONObject().put("id", s.id).put("t", s.title).put("c", s.channel).put("ci", s.channelId.orEmpty())
                .put("th", s.thumb.orEmpty()).put("d", s.durationMs).put("w", heardAt[s.id] ?: 0L).put("pg", heardFrom[s.id].orEmpty()))
        }
        // (each play counted per artist, so "most heard" means plays, not songs: function critic round 13)
        if (weight > 0) count(v, weight)
        MusicDiary.add(kept, weight)
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(KEY, arr.toString()).putString(TASTE, tasteJson()).apply() }
        Log.i("NeonYouTube", "listen again: ${v.title.take(40)} kept, ${now.size} songs")
    }

    /**
     * Neon Tokyo OS: the songs heard here let go (Listen again, the plays behind Quick picks, the
     * picks kept), from the YouTube settings (function critic round 21).
     */
    @Synchronized fun clearHeard() {
        val ctx = app ?: return
        cache = emptyList()
        playsCache = null
        pagesCache = null
        picksRow = null
        heardAt.clear(); heardFrom.clear(); pageKnown.clear(); playingPage = null
        MusicDiary.clear()
        YtMarks.clear()
        runCatching { YtGuest.prefs(ctx, PREFS).edit().remove(KEY).remove(PLAYS).remove(TASTE).remove(PICKS).remove(PAGES).remove(SKIPS).remove(OUT).remove(CHOSEN).apply() }
        chosenCache = null
        skipCache = null; outCache = null
        version++
        changes.value = version
        Log.i("NeonYouTube", "listen again: all heard songs let go")
    }

    /** Another's songs from now on, read when next asked for ([YtGuest]). */
    @Synchronized fun turned() {
        cache = null; savedCache = null; videoLists = emptySet(); nopeCache = null; likedCache = null; seedsCache = null
        playsCache = null; pagesCache = null; picksRow = null; picksFor = null; picksAt = 0L; mixShown = emptyList(); restCache = null; skipCache = null; outCache = null; chosenCache = null; gone = null; pickedHour = null
        heardAt.clear(); heardFrom.clear(); pageKnown.clear(); playingPage = null
        version++
        changes.value = version
    }

    /** Neon Tokyo OS: the songs liked and disliked here let go (function critic round 21). */
    @Synchronized fun clearLikes() {
        val ctx = app ?: return
        likedCache = emptyList()
        nopeCache = emptySet()
        YtKeep.now()
        runCatching { YtGuest.prefs(ctx, PREFS).edit().remove(LIKED).remove(NOPE).apply() }
        version++
        changes.value = version
    }

    // ---- Albums and playlists saved on this box, signed out (function critic round 16: Save led only to "sign in") ----

    private const val SAVED = "saved"
    @Volatile private var savedCache: List<YtVideo>? = null
    /** The saved lists that are YouTube's video playlists: they open as videos, not as music (function critic round 18). */
    @Volatile private var videoLists: Set<String> = emptySet()

    /** [id] is a saved YouTube video playlist: it opens as a page of videos and plays with its picture. */
    fun isVideoList(id: String): Boolean { saved(); return id in videoLists }

    /** The albums and playlists saved on this TV, newest first. */
    fun saved(): List<YtVideo> {
        savedCache?.let { return it }
        val ctx = app ?: return emptyList()
        val videos = HashSet<String>()
        val list = runCatching {
            val arr = JSONArray(YtGuest.prefs(ctx, PREFS).getString(SAVED, "[]") ?: "[]")
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val title = o.optString("t").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                if (o.optString("src") == "yt") videos.add(id)
                // (known again as the page it is, after a restart too, so it opens as one and its
                // menu offers Play and Shuffle: function critic round 17 found it opening nowhere)
                YtMusicApi.notePage(id, if (o.optString("ty") == "al" || (o.optString("ty").isBlank() && id.startsWith("MPRE"))) YtMusicParse.Type.Album else YtMusicParse.Type.Playlist)
                YtVideo(
                    id = id, title = title, subtitle = o.optString("st"), channel = o.optString("c"),
                    channelId = o.optString("ci").takeIf { it.isNotBlank() }, thumb = o.optString("th").takeIf { it.isNotBlank() },
                    durationMs = 0, badge = null, watchedPercent = 0, isLive = false, isUpcoming = false, isShorts = false,
                    kind = YtVideo.Kind.Playlist, playlistId = o.optString("pl").takeIf { it.isNotBlank() }, playlistIndex = -1, raw = null
                )
            }
        }.getOrDefault(emptyList())
        videoLists = videos
        savedCache = list
        return list
    }

    /**
     * The page [card] is kept as: a YouTube Music album or playlist by its own id, a YouTube
     * playlist as the music page of its list ("VL" + its id), which opens without the card YouTube
     * gave (function critic round 17: a saved YouTube playlist had nothing left to open it by).
     * Null: nothing that can be opened again from what is kept.
     */
    fun savedKey(card: YtVideo): String? = when {
        YtMusicApi.pageOf(card) != null || card.id.startsWith("MPRE") || card.id.startsWith("VL") -> card.id.takeUnless { mixOf(it) }
        // (a Mix is made for the video it started from and can't be opened again as a list:
        // function critic round 18 found "VLRD…" kept and never opening)
        card.playlistId?.isNotBlank() == true && !mixOf(card.playlistId) -> "VL" + card.playlistId
        else -> null
    }

    /**
     * A Mix: made for the song or video it began from ("RD…"), never one list to open again. YouTube
     * Music's own editorial playlists share the "RD" start ("RDCLAK5uy…": The Hits, Christmas Hits…)
     * yet are lists like any other (function critic round 20: none of them could be kept signed out).
     */
    internal fun mixOf(id: String): Boolean = id.removePrefix("VL").let { it.startsWith("RD") && !it.startsWith("RDCLAK5uy") }

    /** A YouTube video playlist, kept from YouTube's own tab: not one of YouTube Music's pages. */
    private fun fromVideos(card: YtVideo): Boolean =
        YtMusicApi.pageOf(card) == null && !card.id.startsWith("MPRE") && !card.id.startsWith("VL") && card.playlistId?.isNotBlank() == true

    fun isSaved(id: String): Boolean = saved().any { it.id == id }
    fun isSaved(card: YtVideo): Boolean = savedKey(card)?.let { k -> saved().any { it.id == k } } == true

    /** [card] saved on this TV, or taken out when it already is; true: saved now, null: it can't be kept. */
    @Synchronized fun toggleSaved(card: YtVideo): Boolean? {
        val ctx = app ?: return null
        val key = savedKey(card) ?: return null
        val type = if (key.startsWith("MPRE") || YtMusicApi.pageTypeOf(key) == YtMusicParse.Type.Album) YtMusicParse.Type.Album else YtMusicParse.Type.Playlist
        YtMusicApi.notePage(key, type)
        val was = saved()
        val on = was.none { it.id == key }
        val now = if (on) (listOf(card.copy(id = key, raw = null, badge = null, watchedPercent = 0, kind = YtVideo.Kind.Playlist)) + was).take(KEEP) else was.filter { it.id != key }
        if (on && fromVideos(card)) videoLists = videoLists + key
        savedCache = now
        val arr = JSONArray()
        now.forEach { v ->
            arr.put(JSONObject().put("id", v.id).put("t", v.title).put("st", v.subtitle).put("c", v.channel).put("ci", v.channelId.orEmpty())
                .put("th", v.thumb.orEmpty()).put("pl", v.playlistId.orEmpty())
                .put("ty", if (YtMusicApi.pageTypeOf(v.id) == YtMusicParse.Type.Album) "al" else "pl")
                .put("src", if (v.id in videoLists) "yt" else "ytm"))
        }
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(SAVED, arr.toString()).apply() }
        version++
        changes.value = version
        Log.i("NeonYouTube", "saved on this TV: ${card.title.take(40)} ${if (on) "kept" else "taken out"}, ${now.size} in all")
        return on
    }

    /** The music tab's row of what was saved on this TV (null: nothing saved). */
    fun savedRow(): YtRow? = saved().takeIf { it.isNotEmpty() }?.let { YtRow(osEn("Sparat på TV:n", "Saved on this TV"), it, null, 0) }

    // ---- Songs turned down here (function critic round 16: Dislike changed nothing in the music) ----

    private const val NOPE = "disliked"
    @Volatile private var nopeCache: Set<String>? = null

    /** The songs disliked on this box, signed in or not: left out of the radios, picks and Listen again. */
    fun disliked(): Set<String> {
        nopeCache?.let { return it }
        val ctx = app ?: return emptySet()
        val set = runCatching {
            val arr = JSONArray(YtGuest.prefs(ctx, PREFS).getString(NOPE, "[]") ?: "[]")
            (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }.toSet()
        }.getOrDefault(emptySet())
        nopeCache = set
        return set
    }

    /** [v] disliked here ([on]) or taken back: out of Listen again, its play no longer counted for its artist. */
    @Synchronized fun dislike(v: YtVideo, on: Boolean) {
        val ctx = app ?: return
        val was = disliked()
        val now = (if (on) listOf(v.id) + disliked().filter { it != v.id } else disliked().filter { it != v.id }).take(KEEP)
        nopeCache = now.toSet()
        val edit = YtGuest.prefs(ctx, PREFS).edit().putString(NOPE, JSONArray(now).toString())
        if (on) {
            val songs = all()
            if (songs.any { it.id == v.id }) {
                val left = songs.filter { it.id != v.id }
                cache = left
                val arr = JSONArray()
                left.forEach { s ->
                    arr.put(JSONObject().put("id", s.id).put("t", s.title).put("c", s.channel).put("ci", s.channelId.orEmpty())
                        .put("th", s.thumb.orEmpty()).put("d", s.durationMs).put("w", heardAt[s.id] ?: 0L).put("pg", heardFrom[s.id].orEmpty()))
                }
                edit.putString(KEY, arr.toString())
            }
            count(v, -PICKED)
            edit.putString(TASTE, tasteJson())
            picksRow = picksRow?.let { r -> r.copy(items = r.items.filter { it.id != v.id }) }
        } else if (v.id in was) {
            // (taken back, its artist is as before)
            count(v, PICKED)
            edit.putString(TASTE, tasteJson())
        }
        runCatching { edit.apply() }
        // (disliked, it is no longer liked: function critic round 18 found it kept in Liked on this
        // TV and sent to the party phones as liked)
        if (on && liked().any { it.id == v.id }) like(v, false)
        version++
        changes.value = version
        Log.i("NeonYouTube", "disliked here: ${v.title.take(40)} ${if (on) "left out from now on" else "taken back"}")
    }

    // ---- Songs liked here, signed out (function critic round 17: Dislike worked on the box, Like only said "sign in") ----

    private const val LIKED = "liked"
    @Volatile private var likedCache: List<YtVideo>? = null

    /** The songs liked on this TV while signed out, newest first. */
    fun liked(): List<YtVideo> {
        likedCache?.let { return it }
        val ctx = app ?: return emptyList()
        val list = runCatching {
            val arr = JSONArray(YtGuest.prefs(ctx, PREFS).getString(LIKED, "[]") ?: "[]")
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val title = o.optString("t").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                YtVideo(
                    id = id, title = title, subtitle = o.optString("c"), channel = o.optString("c"),
                    channelId = o.optString("ci").takeIf { it.isNotBlank() }, thumb = o.optString("th").takeIf { it.isNotBlank() },
                    durationMs = o.optLong("d"), badge = null, watchedPercent = 0, isLive = false, isUpcoming = false, isShorts = false,
                    kind = YtVideo.Kind.Music, playlistId = null, playlistIndex = -1, raw = null
                )
            }
        }.getOrDefault(emptyList())
        likedCache = list
        return list
    }

    fun isLiked(id: String): Boolean = liked().any { it.id == id }

    private const val ACCOUNT_SEEDS = "account_seeds"
    @Volatile private var seedsCache: Pair<String, List<YtVideo>>? = null

    /**
     * Neon Tokyo OS: the signed-in account's first liked songs (YouTube Music's own Liked music
     * too), kept for this account only, so Quick picks are seeded by them from a fresh start, before
     * the list is read again (function critic round 31: they came only on a later reload, and never
     * for an account whose liked songs are YouTube Music's own list).
     */
    fun keepAccountSeeds(key: String, songs: List<YtVideo>) {
        val ctx = app ?: return
        val first = songs.filter { it.playable && !it.isLive && !it.isShorts && it.title.isNotBlank() }.take(20)
        if (first.isEmpty()) return
        if (seedsCache?.let { (k, l) -> k == key && l.map { it.id } == first.map { it.id } } == true) return
        seedsCache = key to first
        val arr = JSONArray()
        first.forEach { v -> arr.put(JSONObject().put("id", v.id).put("t", v.title).put("c", v.channel).put("ci", v.channelId.orEmpty()).put("th", v.thumb.orEmpty()).put("d", v.durationMs)) }
        // (Neon Tokyo OS: one slot for each of up to four accounts on the box, the newest first, so
        // switching accounts keeps each one's; function critic round 32 found one slot overwritten)
        runCatching {
            val prefs = YtGuest.prefs(ctx, PREFS)
            val owner = seedOwner(key)
            val was = runCatching { JSONObject(prefs.getString(ACCOUNT_SEEDS, "{}") ?: "{}").optJSONArray("all") }.getOrNull() ?: JSONArray()
            val all = JSONArray().put(JSONObject().put("k", owner).put("s", arr))
            for (i in 0 until was.length()) {
                val o = was.optJSONObject(i) ?: continue
                if (o.optString("k") != owner && all.length() < 4) all.put(o)
            }
            prefs.edit().putString(ACCOUNT_SEEDS, JSONObject().put("all", all).toString()).apply()
        }
    }

    /**
     * Whose the kept seeds are, as stored: the start of a SHA-256 of the account's key, never the
     * key itself (function critic round 32 found a String hash, easy to match to an address).
     */
    internal fun seedOwner(key: String): String = runCatching {
        val d = java.security.MessageDigest.getInstance("SHA-256").digest(("neon-seeds:" + key).toByteArray(Charsets.UTF_8))
        "s" + d.take(10).joinToString("") { "%02x".format(it) }
    }.getOrDefault("s0")

    /** The songs [keepAccountSeeds] kept for the account [key] (none for another account). */
    fun accountSeeds(key: String?): List<YtVideo> {
        if (key == null) return emptyList()
        seedsCache?.let { (k, l) -> if (k == key) return l }
        val ctx = app ?: return emptyList()
        val owner = seedOwner(key)
        val songs = runCatching {
            val all = JSONObject(YtGuest.prefs(ctx, PREFS).getString(ACCOUNT_SEEDS, "{}") ?: "{}").optJSONArray("all") ?: JSONArray()
            val mine = (0 until all.length()).mapNotNull { all.optJSONObject(it) }.firstOrNull { it.optString("k") == owner } ?: return@runCatching null
            val arr = mine.optJSONArray("s") ?: JSONArray()
            (0 until arr.length()).mapNotNull { i ->
                val e = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = e.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val title = e.optString("t").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                YtVideo(
                    id = id, title = title, subtitle = e.optString("c"), channel = e.optString("c"),
                    channelId = e.optString("ci").takeIf { it.isNotBlank() }, thumb = e.optString("th").takeIf { it.isNotBlank() },
                    durationMs = e.optLong("d"), badge = null, watchedPercent = 0, isLive = false, isUpcoming = false, isShorts = false,
                    kind = YtVideo.Kind.Music, playlistId = null, playlistIndex = -1, raw = null
                )
            }
        }.getOrNull() ?: return emptyList()
        seedsCache = key to songs
        return songs
    }

    /** The likes of [ids] taken back together, written once. */
    @Synchronized fun unlike(ids: Set<String>) {
        val ctx = app ?: return
        val now = liked().filter { it.id !in ids }
        if (now.size == liked().size) return
        keepLiked(ctx, now)
        version++
        changes.value = version
    }

    private fun keepLiked(ctx: Context, now: List<YtVideo>) {
        likedCache = now
        val prefs = runCatching { YtGuest.prefs(ctx, PREFS) }.getOrNull() ?: return
        // (up to two thousand songs' text at every like: made away from the main thread, [YtKeep])
        YtKeep.later("$PREFS/$LIKED" + if (YtGuest.has()) "/guest" else "") {
            val arr = JSONArray()
            now.forEach { s ->
                arr.put(JSONObject().put("id", s.id).put("t", s.title).put("c", s.channel).put("ci", s.channelId.orEmpty())
                    .put("th", s.thumb.orEmpty()).put("d", s.durationMs))
            }
            prefs.edit().putString(LIKED, arr.toString()).apply()
        }
    }

    /** [v] liked here ([on]) or taken back; liked, it is no longer disliked. */
    @Synchronized fun like(v: YtVideo, on: Boolean) {
        val ctx = app ?: return
        val was = liked()
        val now = if (on) (listOf(v.copy(raw = null, badge = null, watchedPercent = 0, playlistId = null, playlistIndex = -1)) + was.filter { it.id != v.id }).take(KEEP)
            else was.filter { it.id != v.id }
        keepLiked(ctx, now)
        if (on && v.id in disliked()) dislike(v, false)
        // (a like says as much of its artist as a song chosen: nothing of it was counted; critic of an
        // evening with music, 26 Dec)
        if (on != was.any { it.id == v.id }) {
            count(v, if (on) PICKED else -PICKED)
            runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(TASTE, tasteJson()).apply() }
        }
        version++
        changes.value = version
        Log.i("NeonYouTube", "liked here: ${v.title.take(40)} ${if (on) "kept" else "taken back"}, ${now.size} in all")
    }

    /** The music tab's row of the songs liked on this TV (null: none yet). */
    /** [max]: the music tab shows the newest 40; the Library (and its See all) all of them (function critic round 23). */
    fun likedRow(max: Int = 40): YtRow? = liked().takeIf { it.isNotEmpty() }?.let { YtRow(osEn("Gillat på TV:n", "Liked on this TV"), it.take(max), null, 0) }

    /** Plays per artist as whole numbers, kept before plays faded: read once into [taste]. */
    private const val PLAYS = "plays"
    private const val TASTE = "taste"
    /** What a song chosen here counts for its artist, against one a radio dealt. */
    const val PICKED = 2.0
    const val DEALT = 1.0
    /** Plays fade by half in this long, so last month's artist gives way to this month's. */
    private const val HALF_LIFE_MS = 30.0 * 24 * 3_600_000

    /** One artist's plays: [n] as counted at [at]. */
    private class Taste(val n: Double, val at: Long)
    @Volatile private var playsCache: MutableMap<String, Taste>? = null

    /** [n] counted at [at], as it weighs at [now]. */
    internal fun faded(n: Double, at: Long, now: Long): Double = n * Math.pow(0.5, (now - at).coerceAtLeast(0L) / HALF_LIFE_MS)

    /**
     * Plays per artist (their channel name), kept on the box: a song chosen weighs [PICKED], one
     * dealt [DEALT], one skipped at once takes [DEALT] back, and all of them fade over the months.
     * (They only ever grew, a radio's and a guest's songs as much as one's own: gap critic, 25 Dec.)
     */
    @Synchronized private fun taste(): MutableMap<String, Taste> {
        playsCache?.let { return it }
        // (written as songs play, read by the picks on another thread: function critic round 14)
        val m = java.util.concurrent.ConcurrentHashMap<String, Taste>()
        runCatching {
            val prefs = app?.let { YtGuest.prefs(it, PREFS) }
            val kept = prefs?.getString(TASTE, null)
            if (kept != null) {
                val o = JSONObject(kept)
                o.keys().forEach { k -> o.optJSONArray(k)?.let { a -> m[k] = Taste(a.optDouble(0, 0.0), a.optLong(1)) } }
            } else {
                val now = System.currentTimeMillis()
                val o = JSONObject(prefs?.getString(PLAYS, "{}") ?: "{}")
                o.keys().forEach { k -> m[k] = Taste(o.optInt(k).toDouble(), now) }
            }
        }
        playsCache = m
        return m
    }

    /** [v]'s artist [by] more (or fewer) plays from now on. */
    @Synchronized private fun count(v: YtVideo, by: Double) {
        val m = taste()
        val now = System.currentTimeMillis()
        val who = v.channel.ifBlank { v.id }
        val n = (m[who]?.let { faded(it.n, it.at, now) } ?: 0.0) + by
        if (n < 0.05) m.remove(who) else m[who] = Taste(n, now)
        while (m.size > 200) m.entries.minByOrNull { faded(it.value.n, it.value.at, now) }?.key?.let { m.remove(it) } ?: break
    }

    private fun tasteJson(): String = JSONObject().apply { taste().forEach { (k, t) -> put(k, JSONArray().put(Math.round(t.n * 100) / 100.0).put(t.at)) } }.toString()

    /** Each artist's plays as they weigh now, by [artistKeyOf]. */
    private fun plays(): Map<String, Double> {
        val now = System.currentTimeMillis()
        return taste().entries.groupBy({ artistKeyOf(it.key) }, { faded(it.value.n, it.value.at, now) }).mapValues { it.value.sum() }
    }

    /** [v], chosen by no one and skipped within its first half minute: its artist counts for a little less. */
    fun skippedEarly(v: YtVideo) {
        val ctx = app ?: return
        if (com.lumera.app.os.NeonOs.active && !YtSettings.get(ctx).keepHistory) return
        if (com.lumera.app.os.NeonOs.active) skippedOnce(v)
        if (taste()[v.channel.ifBlank { v.id }] == null) return
        count(v, -DEALT)
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(TASTE, tasteJson()).apply() }
        Log.i("NeonYouTube", "taste: ${v.channel.take(24)} counts for less, skipped at once")
    }

    // ---- A song skipped twice (critic of an evening with music, round 3: only its artist counted
    // for less, and the same song came back the next evening) ----

    private const val SKIPS = "skips"
    private const val SKIP_MS = 30L * 24 * 3_600_000
    @Volatile private var skipCache: Map<String, List<Long>>? = null

    @Synchronized private fun skips(): Map<String, List<Long>> = skipCache ?: runCatching {
        val o = JSONObject(app?.let { YtGuest.prefs(it, PREFS) }?.getString(SKIPS, "{}") ?: "{}")
        val now = System.currentTimeMillis()
        o.keys().asSequence().associateWith { k -> o.optJSONArray(k)?.let { a -> (0 until a.length()).map { i -> a.optLong(i) } }.orEmpty().filter { now - it < SKIP_MS } }.filterValues { it.isNotEmpty() }
    }.getOrDefault(emptyMap()).also { skipCache = it }

    @Synchronized private fun keepSkips(m: Map<String, List<Long>>) {
        val ctx = app ?: return
        val kept = m.entries.sortedByDescending { it.value.last() }.take(300).associate { it.key to it.value }
        skipCache = kept
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(SKIPS, JSONObject().apply { kept.forEach { (k, l) -> put(k, JSONArray().apply { l.forEach { put(it) } }) } }.toString()).apply() }
    }

    @Synchronized private fun skippedOnce(v: YtVideo) {
        val id = v.id
        val now = System.currentTimeMillis()
        val had = skips()[id].orEmpty().filter { now - it < SKIP_MS }
        keepSkips(skips() + (id to (had + now).takeLast(3)))
        if (had.isEmpty()) return
        Log.i("NeonYouTube", "taste: $id skipped again, left out for a month")
        keepOut(listOf(v) + outSongs().filter { it.id != id })
        version++
        changes.value = version
    }

    private const val OUT = "left-out"
    @Volatile private var outCache: List<YtVideo>? = null

    /** The songs skipped at once twice, as they were then: only their ids were kept, and nobody could be shown them. */
    @Synchronized private fun outSongs(): List<YtVideo> = outCache ?: runCatching {
        val arr = JSONArray(app?.let { YtGuest.prefs(it, PREFS) }?.getString(OUT, "[]") ?: "[]")
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.takeIf { it.optString("id").isNotBlank() } }.map { o ->
            YtVideo(
                id = o.optString("id"), title = o.optString("t"), subtitle = "", channel = o.optString("c"), channelId = o.optString("ci").ifBlank { null }, thumb = o.optString("th").ifBlank { null },
                durationMs = o.optLong("d"), badge = null, watchedPercent = 0, isLive = false, isUpcoming = false, isShorts = false, kind = YtVideo.Kind.Music, playlistId = null, playlistIndex = -1, raw = null
            )
        }
    }.getOrDefault(emptyList()).also { outCache = it }

    @Synchronized private fun keepOut(songs: List<YtVideo>) {
        val ctx = app ?: return
        val now = songs.filter { skippedOut(it.id) }.take(60)
        outCache = now
        val arr = JSONArray()
        now.forEach { v -> arr.put(JSONObject().put("id", v.id).put("t", v.title).put("c", v.channel).put("ci", v.channelId.orEmpty()).put("th", v.thumb.orEmpty()).put("d", v.durationMs)) }
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(OUT, arr.toString()).apply() }
    }

    /**
     * The Library's row of the songs that sit out for having been skipped at once twice, each with the
     * day it may come up again (null: none). Played, or let back from its menu, it leaves the row
     * (critic of an evening with music, round 5: the TV did it, and told nobody).
     */
    fun outRow(): YtRow? = outSongs().filter { skippedOut(it.id) }.takeIf { it.isNotEmpty() }?.let { l ->
        val said = java.text.SimpleDateFormat("d MMMM", java.util.Locale.ENGLISH)
        YtRow("Left out for now", l.map { v ->
            // (back when the older of its last two skips is a month old)
            val back = skips()[v.id].orEmpty().takeLast(2).firstOrNull()?.let { "Back on ${said.format(java.util.Date(it + SKIP_MS))}" }.orEmpty()
            v.copy(subtitle = listOf(back, leadArtist(v.channel)).filter { it.isNotBlank() }.joinToString(" \u00B7 "))
        }, null, YtLocalLists.OUT_TYPE)
    }

    /** The song [id] may come up in the mixes and the radios again: its skips are forgotten. */
    fun letBack(id: String) { heardOut(id); version++; changes.value = version; Log.i("NeonYouTube", "taste: $id let back in") }

    /** [id] was heard: whatever skips it had are forgotten. */
    @Synchronized private fun heardOut(id: String) { if (id in skips()) keepSkips(skips() - id) }

    /** Whether [v] is one to leave out of what is picked, mixed and dealt: its artist rests, or it was itself skipped at once twice this last month. */
    fun leftOut(v: YtVideo): Boolean = rests(v) || skippedOut(v.id)

    /** Whether the song [id] was passed over at once twice this last month. */
    fun skippedOut(id: String): Boolean = skips()[id]?.let { l -> val now = System.currentTimeMillis(); l.count { now - it < SKIP_MS } >= 2 } == true

    // ---- "Less of" an artist (gap critic, 25 Dec: only a whole dislike, song by song, said "not so much of this") ----

    private const val REST = "resting"
    /** An artist rests this long from what is picked, mixed and dealt by the radios. */
    private const val REST_MS = 30L * 24 * 3_600_000
    /** The start of a resting artist's card id, in the Library's row of what isn't recommended. */
    const val REST_CARD = "neon-rest:"
    private class Rest(val name: String, val until: Long, val channelId: String?, val thumb: String?)
    @Volatile private var restCache: Map<String, Rest>? = null

    @Synchronized private fun resting(): Map<String, Rest> {
        val had = restCache ?: runCatching {
            val o = JSONObject(app?.let { YtGuest.prefs(it, PREFS) }?.getString(REST, "{}") ?: "{}")
            o.keys().asSequence().mapNotNull { k -> o.optJSONObject(k)?.let { r -> k to Rest(r.optString("n"), r.optLong("u"), r.optString("ci").ifBlank { null }, r.optString("th").ifBlank { null }) } }.toMap()
        }.getOrDefault(emptyMap()).also { restCache = it }
        val now = System.currentTimeMillis()
        return if (had.values.none { it.until <= now }) had else had.filterValues { it.until > now }.also { restCache = it }
    }

    /** Whether the artist of [v] rests: never picked, mixed or dealt by a radio, always there when asked for. */
    fun rests(v: YtVideo): Boolean = resting().let { r -> r.isNotEmpty() && (v.id.removePrefix(REST_CARD) in r || artistKeyOf(v.channel) in r) }

    /** The artist of [v] rests for a month from now ([on]), or is let back; the name as it is said (null: the card names none). */
    @Synchronized fun rest(v: YtVideo, on: Boolean): String? {
        val ctx = app ?: return null
        val card = v.id.takeIf { it.startsWith(REST_CARD) }?.removePrefix(REST_CARD)
        val name = if (card != null) v.title else leadArtist(v.channel)
        val key = card ?: artistKeyOf(v.channel)
        if (key.isBlank() || name.isBlank()) return null
        val now = if (on) resting() + (key to Rest(name, System.currentTimeMillis() + REST_MS, v.channelId?.takeIf { it.startsWith("UC") }, v.thumb)) else resting() - key
        restCache = now
        val o = JSONObject().apply { now.forEach { (k, r) -> put(k, JSONObject().put("n", r.name).put("u", r.until).put("ci", r.channelId.orEmpty()).put("th", r.thumb.orEmpty())) } }
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(REST, o.toString()).apply() }
        picksRow = picksRow?.let { r -> r.copy(items = r.items.filterNot { rests(it) }) }
        mixShown = mixShown.filterNot { rests(it) }
        version++
        changes.value = version
        Log.i("NeonYouTube", "less of ${name.take(24)}: ${if (on) "rests for a month" else "back as before"}, ${now.size} in all")
        return name
    }

    // ---- What this TV knows of one's taste, to be seen and answered (critic of an evening with music, 26 Dec) ----

    /** The start of the card id of an artist played most here. */
    const val ARTIST_CARD = "neon-artist:"

    /** An artist played here: [times] as the diary has it, [channelId] their page where a song of theirs says it. */
    class Artist(val key: String, val name: String, val channelId: String?, val thumb: String?, val times: Int)

    /** The [most] artists that weigh the most now, none who rests. */
    fun artists(most: Int, least: Double = 3.0): List<Artist> {
        val gone = forgotten()
        val diary = MusicDiary.known().filter { gone.isEmpty() || it.at > (gone[artistKeyOf(it.song.channel)] ?: 0L) }.map { it.song }
        val times = diary.groupingBy { artistKeyOf(it.channel) }.eachCount()
        val songs = (all() + diary.asReversed()).distinctBy { it.id }.groupBy { artistKeyOf(it.channel) }
        val rest = resting()
        return plays().entries.filter { it.value >= least && it.key.isNotBlank() && it.key !in rest }.sortedByDescending { it.value }.mapNotNull { (k, _) ->
            val own = songs[k].orEmpty()
            val one = own.firstOrNull { it.channelId?.startsWith("UC") == true } ?: own.firstOrNull() ?: return@mapNotNull null
            val name = leadArtist(one.channel).ifBlank { return@mapNotNull null }
            val page = one.channelId?.takeIf { it.startsWith("UC") }
            Artist(k, name, page, ArtistPictures.known(page, name) ?: CoverArt.known(one) ?: one.thumb, maxOf(times[k] ?: 0, own.size))
        }.take(most)
    }

    /** The Library's "Artists you play most", the strongest first (null: too few to say). */
    fun artistsRow(): YtRow? {
        if (!com.lumera.app.os.NeonOs.active) return null
        val l = artists(20)
        return if (l.size < 2) null else YtRow("Artists you play most", l.map { a ->
            YtVideo.bare(ARTIST_CARD + a.key, a.name).copy(
                subtitle = if (a.times == 1) "1 play" else "${a.times} plays", channel = a.name, channelId = a.channelId, thumb = a.thumb, kind = YtVideo.Kind.Channel
            )
        }, null, YtLocalLists.ARTISTS_TYPE)
    }

    /** More of the artist of [v] in what is picked, mixed and dealt: as much as three of their songs chosen. */
    @Synchronized fun moreOf(v: YtVideo) {
        count(v.copy(channel = v.channel.ifBlank { v.title }), 3 * PICKED)
        told("more of ${v.title.take(24)}")
    }

    /** All the plays counted for the artist of [v] let go; their songs stay in the history. */
    @Synchronized fun forget(v: YtVideo) {
        val key = v.id.removePrefix(ARTIST_CARD)
        val m = taste()
        m.keys.filter { artistKeyOf(it) == key }.forEach { m.remove(it) }
        // (the diary's plays till now count for nothing either: they brought the artist back at the
        // same hour the next day; code critic round 58)
        val now = System.currentTimeMillis()
        val all = (forgotten() + (key to now)).filterValues { now - it < 200L * 24 * 3_600_000 }
        gone = all
        app?.let { ctx -> runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(FORGOT, JSONObject().apply { all.forEach { (k, at) -> put(k, at) } }.toString()).apply() } }
        told("${v.title.take(24)} let go")
    }

    private const val FORGOT = "forgot"
    @Volatile private var gone: Map<String, Long>? = null

    /** When each artist's plays were last let go here, by [artistKeyOf]: those before say nothing. */
    @Synchronized private fun forgotten(): Map<String, Long> = gone ?: runCatching {
        val o = JSONObject(app?.let { YtGuest.prefs(it, PREFS) }?.getString(FORGOT, "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.optLong(it) }
    }.getOrDefault(emptyMap()).also { gone = it }

    /** The CI's: the artists of [songs] as if chosen often here. */
    internal fun test(songs: List<YtVideo>) {
        songs.forEach { count(it, 6.0) }
        told("tested with ${songs.size} artists")
    }

    private fun told(what: String) {
        val ctx = app ?: return
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(TASTE, tasteJson()).apply() }
        picksFor = null
        version++
        changes.value = version
        Log.i("NeonYouTube", "taste: $what")
    }

    /** The artists resting now as cards, for the Library's row of what isn't recommended. */
    fun restingCards(): List<YtVideo> = resting().entries.sortedByDescending { it.value.until }.map { (k, r) ->
        val day = java.text.SimpleDateFormat("d MMMM", java.util.Locale.ENGLISH).format(java.util.Date(r.until))
        YtVideo(
            id = REST_CARD + k, title = r.name, subtitle = "Rests until $day", channel = r.name, channelId = r.channelId, thumb = r.thumb, durationMs = 0L, badge = null, watchedPercent = 0,
            isLive = false, isUpcoming = false, isShorts = false, kind = YtVideo.Kind.Channel, playlistId = null, playlistIndex = 0, raw = null
        )
    }

    // ---- What is played at this hour ([MusicDiary]) ----

    /** Each artist's plays round this hour, on this kind of day (empty: too few to tell). */
    private fun hourly(plays: List<MusicDiary.Play>): Map<String, Double> {
        val gone = forgotten()
        val counts = if (gone.isEmpty()) plays else plays.filter { it.at > (gone[artistKeyOf(it.song.channel)] ?: 0L) }
        return MusicDiary.hours(counts, System.currentTimeMillis()) { artistKeyOf(it) }
    }

    /** [counts] with those heard at this hour twice over, and none that rest. */
    private fun forNow(counts: Map<String, Double>, hour: Map<String, Double>): Map<String, Double> {
        val out = HashMap<String, Double>(counts)
        // (an artist of the hour counts by it alone where the months have faded the rest)
        hour.forEach { (k, n) -> if (n >= 2.0) out[k] = maxOf((counts[k] ?: 0.0) * 2, n) }
        resting().keys.forEach { out.remove(it) }
        return out
    }

    /** The hour the picks were last made for, when it had a say in them. */
    @Volatile private var pickedHour: String? = null
    /** "For the morning": over the mix, while the picks are this hour's own (null: they are any hour's). */
    fun hourLine(): String? = pickedHour?.takeIf { it == hourNow() }
    private fun hourNow(): String = MusicDiary.hourName(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY))

    /** When [id] was last heard here (0: not known). */
    fun whenHeard(id: String): Long = heardAt[id] ?: 0L

    /** Heard here as a song lately (its place in a video's Continue watching means nothing). */
    fun heard(id: String): Boolean = all().any { it.id == id }

    fun all(): List<YtVideo> {
        cache?.let { return it }
        val ctx = app ?: return emptyList()
        val list = runCatching {
            val arr = JSONArray(YtGuest.prefs(ctx, PREFS).getString(KEY, "[]") ?: "[]")
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { song(it) } }
        }.getOrDefault(emptyList())
        cache = list
        return list
    }

    /** When each kept song was last heard (0: kept before this was written down). */
    private val heardAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** The album or playlist each kept song was last heard as part of (none: heard on its own). */
    private val heardFrom = java.util.concurrent.ConcurrentHashMap<String, String>()
    /** The page playing now (its id and its songs), from [addPage] until a song outside it is heard. */
    @Volatile private var playingPage: Pair<String, Set<String>>? = null
    /** A song picked afresh (not a queue's next): the page's play is over unless the song is in it. */
    fun pickedAfresh(id: String) { val p = playingPage ?: return; if (id !in p.second) playingPage = null }
    /** When [playingPage]'s last song was heard: a page's play is over three hours after, whatever came between. */
    @Volatile private var playingPageAt = 0L
    /** The songs kept since each song's page was written down (the others keep the old guess). */
    private val pageKnown: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    private fun song(o: JSONObject): YtVideo? {
        val id = o.optString("id").takeIf { it.length == 11 } ?: return null
        o.optLong("w").takeIf { it > 0 }?.let { heardAt.putIfAbsent(id, it) }
        o.optString("pg").takeIf { it.isNotBlank() }?.let { heardFrom.putIfAbsent(id, it) }
        // (kept since pages were written down: no page said means heard on its own)
        if (o.has("pg")) pageKnown.add(id)
        val title = o.optString("t").takeIf { it.isNotBlank() } ?: return null
        val channel = o.optString("c")
        return YtVideo(
            id = id, title = title, subtitle = channel, channel = channel,
            channelId = o.optString("ci").takeIf { it.isNotBlank() },
            thumb = o.optString("th").takeIf { it.isNotBlank() } ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg",
            durationMs = o.optLong("d"), badge = null, watchedPercent = 0, isLive = false, isUpcoming = false, isShorts = false,
            kind = YtVideo.Kind.Music, playlistId = null, playlistIndex = 0, raw = null
        )
    }

    @Volatile private var picksFor: String? = null
    @Volatile private var picksRow: YtRow? = null
    @Volatile private var picksAt = 0L

    /**
     * Neon Tokyo OS: "Quick picks" of this box's own, as YouTube Music makes them for a signed-in
     * listener: YouTube Music's radios from a song of each of the three artists heard most here
     * (the newest song of each), taken in turn (the first of each, then the second...), songs
     * already heard left out and no more than three by one artist. Made again when those artists
     * change, and at most every six hours, not after every song. Null with fewer than [ROW_AT]
     * songs heard, or when the radios bring under six. (Function critic rounds 11 and 12.)
     */
    /** One artist's key everywhere in Quick picks: the name without " - Topic", any case. */
    // (Neon Tokyo OS: the lead artist, so "Mira Vale feat. Ola Berg", "MiraValeVEVO" and "Mira Vale"
    // count as one artist in the picks' seeds, counts and cap: function critic round 38)
    // (squeezed to letters and digits, so "One Republic" from a VEVO name and "OneRepublic - Topic"
    // are one key: function critic round 39)
    internal fun artistKeyOf(name: String) = if (com.lumera.app.os.NeonOs.active) keys[name] ?: leadArtist(name).lowercase().filter { it.isLetterOrDigit() }.also { if (keys.size > 3_000) keys.clear(); keys[name] = it }
        else name.substringBefore(" - Topic").trim().lowercase()
    /** [artistKeyOf] once for each name: a diary's thousands are asked about whenever the tab is made. */
    private val keys = java.util.concurrent.ConcurrentHashMap<String, String>()
    private fun artistKey(v: YtVideo) = artistKeyOf(v.channel).ifBlank { v.id }

    // (feat and ft as whole words, "/" only with spaces round it: "Little Feat", "FTISLAND" and
    // "AC/DC" kept whole; function critic round 38)
    private val ARTIST_SPLIT = Regex("\\s*(?:,|&|\u00D7|\\+|\\s/\\s|\\bfeat\\b(?=\\.|\\s+\\S)\\.?|\\bft\\b(?=\\.|\\s+\\S)\\.?|\\bfeaturing\\b|\\s+(?:x|and|with|vs\\.?)\\s+)\\s*", RegexOption.IGNORE_CASE)
    // (the lead artist cut off only where a guest is named, never at "&", "," "+" or "and", which
    // band names hold: "Earth, Wind & Fire", "Simon & Garfunkel", "Florence + the Machine";
    // function critic round 39)
    private val LEAD_SPLIT = Regex("\\s*(?:\u00D7|\\s/\\s|\\bfeat\\b(?=\\.|\\s+\\S)\\.?|\\bft\\b(?=\\.|\\s+\\S)\\.?|\\bfeaturing\\b|\\s+(?:x|vs\\.?)\\s+)\\s*", RegexOption.IGNORE_CASE)
    private val ARTIST_TAIL = Regex("(?:\\s*-\\s*topic|vevo|\\s*official)$", RegexOption.IGNORE_CASE)

    /**
     * Neon Tokyo OS: each artist a name holds, squeezed to letters and digits: "Queen & David Bowie"
     * gives queen and davidbowie, "RickAstleyVEVO" and "Rick Astley - Topic" both rickastley. Two
     * names are one artist's when these meet (function critic round 37: a duet or a VEVO channel
     * lost every stand-in, its whole name matching no one else's).
     */
    internal fun artistNames(name: String): Set<String> =
        name.split(ARTIST_SPLIT).map { part ->
            var p = part.trim()
            while (true) { val q = p.replace(ARTIST_TAIL, "").trim(); if (q == p) break; p = q }
            p.lowercase().filter { it.isLetterOrDigit() }
        }.filter { it.length >= 2 }.toSet()

    /**
     * Neon Tokyo OS: the first artist a channel's name holds, as words to show and search by:
     * "RickAstleyVEVO" gives "Rick Astley", "Mira Vale - Topic" gives "Mira Vale", "Mira Vale feat.
     * Ola Berg" gives "Mira Vale" (function critic round 38 found "More by RickAstleyVEVO").
     */
    /**
     * Neon Tokyo OS: duets as YouTube Music links them ("A & B" with a link for each), the whole
     * written name (squeezed) to its lead: a name split at "&" or "," only where YouTube Music
     * showed two artists, never a band's (function critic round 40).
     */
    private val duets = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 400
    }

    // (kept on the box, so the picks made after a restart count a duet as its lead's too:
    // function critic round 41)
    @Volatile private var duetsRead = false

    private fun readDuets() {
        if (duetsRead) return
        val ctx = app ?: return
        duetsRead = true
        runCatching {
            val o = JSONObject(YtGuest.prefs(ctx, PREFS).getString("duets", "{}") ?: "{}")
            synchronized(duets) { o.keys().forEach { k -> if (k !in duets) duets[k] = o.optString(k) } }
        }
    }

    internal fun learnDuet(written: String, lead: String) {
        val key = written.lowercase().filter { it.isLetterOrDigit() }
        if (key.length < 4 || lead.isBlank() || key == lead.lowercase().filter { it.isLetterOrDigit() }) return
        readDuets()
        val fresh = synchronized(duets) { (duets.put(key, lead) != lead) }
        if (fresh) keys.clear()
        if (fresh) app?.let { ctx ->
            val json = synchronized(duets) { JSONObject().apply { duets.forEach { (k, v) -> put(k, v) } }.toString() }
            YtGuest.prefs(ctx, PREFS).edit().putString("duets", json).apply()
        }
    }

    internal fun leadArtist(name: String): String {
        if (com.lumera.app.os.NeonOs.active) {
            readDuets()
            val key = name.substringBefore(" - Topic").lowercase().filter { it.isLetterOrDigit() }
            synchronized(duets) { duets[key] }?.let { return it }
        }
        var n = name.substringBefore(" - Topic").trim()
        val vevo = n.endsWith("VEVO", ignoreCase = true) && n.length > 4
        if (vevo) n = n.dropLast(4).trim()
        n = n.replace(Regex("\\s+official$", RegexOption.IGNORE_CASE), "").trim()
        // (a VEVO channel's name written as one word: its words told by their capitals)
        if (vevo && ' ' !in n) n = n.replace(Regex("(?<=[a-z]{2})(?=[A-Z][a-z])"), " ")
        return n.split(LEAD_SPLIT).firstOrNull { it.isNotBlank() }?.trim()?.ifBlank { null } ?: n
    }

    /**
     * Neon Tokyo OS: "Your mix", the first card of Quick picks: the picks played through, then the
     * radio after them goes on with no end, as YouTube Music's own mix of what one plays (function
     * critic round 39 found no endless mix of one's own).
     */
    const val MIX_ID = "neon-your-mix"
    /** "Your mix", asked for shuffled (the music tab's lead card). */
    const val MIX_SHUFFLED = "neon-your-mix-shuffled"

    /** The picks as the shelf "Your mix" leads last showed them: what the mix plays first. */
    @Volatile private var mixShown: List<YtVideo> = emptyList()

    fun mixCard(row: YtRow): YtVideo {
        mixShown = row.items.filter { it.id != MIX_ID && it.playable }
        val who = row.items.filter { it.id != MIX_ID }.map { leadArtist(it.channel) }.filter { it.isNotBlank() }.distinctBy { it.lowercase().filter { c -> c.isLetterOrDigit() } }.take(2)
        // (one artist named, its line fitting the card's one line: two were cut word by word to
        // "Mix · A, B…"; a long name stands alone; looks critic round 41)
        val sub = when {
            who.isEmpty() -> "Endless, from what you play"
            who[0].length <= 10 -> "${who[0]} and more"
            else -> who[0]
        }
        return YtVideo(
            // (its kind first on its line, as every music card's: "Mix · A, B and more"; looks critic round 40)
            id = MIX_ID, title = "Your mix", subtitle = "Mix \u00B7 $sub", channel = "", channelId = null, thumb = row.items.firstOrNull { it.id != MIX_ID }?.thumb,
            durationMs = 0L, badge = null, watchedPercent = 0, isLive = false, isUpcoming = false, isShorts = false,
            kind = YtVideo.Kind.Playlist, playlistId = null, playlistIndex = 0, raw = null
        )
    }

    /** Neon Tokyo OS: the id a "Mixed for you" card carries: an artist's mix from one of their songs heard here. */
    const val ARTIST_MIX = "neon-mix-a:"

    /**
     * Neon Tokyo OS: "Mixed for you", a mix for each of the artists played most here (three at
     * most, two at least), as YouTube Music's own shelf of mixes has them: each plays one of their
     * songs heard here with that song's radio after it (function critic round 42 found one mix only).
     */
    fun mixedRow(): YtRow? {
        if (!com.lumera.app.os.NeonOs.active) return null
        val counts = forNow(plays(), emptyMap())
        // (their songs from all the diary knows: an artist of last week's had none left among the last forty)
        val heard = (all() + MusicDiary.known().asReversed().map { it.song }).distinctBy { it.id }.groupBy { artistKeyOf(it.channel) }
        val nope = disliked()
        val cards = counts.entries.filter { it.key.isNotBlank() && it.value >= 3.5 }.sortedByDescending { it.value }
            // (a song of theirs with a channel id first, so the card can open their own mix)
            .mapNotNull { e -> heard[e.key].orEmpty().filter { it.playable && it.id !in nope }.let { l -> l.firstOrNull { it.channelId?.startsWith("UC") == true } ?: l.firstOrNull() } }
            .take(3)
            .map { seed ->
                val who = leadArtist(seed.channel).ifBlank { seed.channel }
                YtVideo(
                    id = ARTIST_MIX + seed.id, title = "$who Mix", subtitle = osEn("Mix \u00B7 $who med flera", "Mix \u00B7 $who and more"), channel = "", channelId = null,
                    thumb = CoverArt.known(seed) ?: seed.thumb, durationMs = 0L, badge = null, watchedPercent = 0, isLive = false, isUpcoming = false,
                    isShorts = false, kind = YtVideo.Kind.Playlist, playlistId = null, playlistIndex = 0, raw = null
                )
            }
        return cards.takeIf { it.size >= 2 }?.let { YtRow(osEn("Blandat för dig", "Mixed for you"), it, null, 0) }
    }

    /** The song heard here an artist's mix card plays from (null: not such a card, or the song is gone). */
    fun artistMixSeed(id: String): YtVideo? = if (!id.startsWith(ARTIST_MIX)) null else id.removePrefix(ARTIST_MIX).let { sid -> all().firstOrNull { it.id == sid } ?: MusicDiary.known().lastOrNull { it.song.id == sid }?.song }

    /** Four different covers of the mix's first songs (album covers where known), for its card; fewer when there aren't four. */
    fun mixCovers(): List<String> = mixShown.take(12).mapNotNull { CoverArt.known(it) ?: it.thumb?.takeIf { t -> t.isNotBlank() } }.distinct().take(4)

    /** The songs "Your mix" starts with: the Quick picks as the shelf shows them (as last made when it showed none). */
    fun mixSongs(): List<YtVideo> {
        val picks = mixShown.filter { it.id !in HomeRows.dropped && !leftOut(it) }.ifEmpty { picksRow?.items.orEmpty().filter { it.id != MIX_ID && it.playable && !leftOut(it) } }
        // (with songs of one's own among them, one in three: liked here, and the songs heard of the
        // artists played most, as YouTube Music's own mix holds what one plays as well as what is
        // new; it held none of them; function critic round 41)
        // (signed in, likes go to the account, not this TV: its liked songs then, and the artists
        // played most ranked by their plays, the top five: function critic round 42 found any
        // artist heard twice counted and no likes at all signed in)
        val nope = disliked()
        val diary = MusicDiary.known()
        val counts = forNow(plays(), hourly(diary))
        val topArtists = counts.entries.filter { it.value >= 2.5 && it.key.isNotBlank() }.sortedByDescending { it.value }.take(5).map { it.key }.toHashSet()
        // (both, signed in: one like kept here hid all of the account's; function critic round 43)
        val loved = (runCatching { HomeRows.likedSongsFor(HomeRows.accountKey()) }.getOrDefault(emptyList()) + liked()).distinctBy { it.id }
        val known = (all() + diary.asReversed().map { it.song }).distinctBy { it.id }
        val mine = (loved.take(30) + known.filter { artistKeyOf(it.channel) in topArtists }.take(80))
            .filter { it.playable && !leftOut(it) && it.id !in nope && it.id !in HomeRows.dropped && picks.none { p -> p.id == it.id } }
            .distinctBy { it.id }.shuffled().take((picks.size / 2).coerceAtLeast(2))
        if (mine.isEmpty()) return picks
        val out = ArrayList<YtVideo>(picks.size + mine.size)
        var m = 0
        picks.forEachIndexed { i, v -> out += v; if (i % 2 == 1 && m < mine.size) out += mine[m++] }
        return out
    }

    internal fun sameArtist(a: String, b: String): Boolean = artistNames(a).let { x -> x.isNotEmpty() && artistNames(b).any { it in x } }

    private const val CHOSEN = "chosen"
    @Volatile private var chosenCache: List<YtVideo>? = null

    /** A song of each artist said to be liked on the first evening ([YtTastes]): the picks' seeds until the box has heard enough to know. */
    @Synchronized private fun chosen(): List<YtVideo> = chosenCache ?: runCatching {
        val arr = JSONArray(app?.let { YtGuest.prefs(it, PREFS) }?.getString(CHOSEN, "[]") ?: "[]")
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { song(it) } }
    }.getOrDefault(emptyList()).also { if (app != null) chosenCache = it }

    /** [songs], one of each artist named: they count as three songs chosen each, and the picks are made from them. */
    @Synchronized fun choose(songs: List<YtVideo>) {
        val ctx = app ?: return
        chosenCache = songs
        val arr = JSONArray()
        songs.forEach { v -> arr.put(JSONObject().put("id", v.id).put("t", v.title).put("c", v.channel).put("ci", v.channelId.orEmpty()).put("th", v.thumb.orEmpty()).put("d", v.durationMs)) }
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(CHOSEN, arr.toString()).apply() }
        songs.forEach { count(it, 3 * PICKED) }
        told("${songs.size} artists said to be liked")
    }

    /** [choose], taken back: no mix came of it. */
    @Synchronized fun unchoose(songs: List<YtVideo>) {
        val ctx = app ?: return
        chosenCache = emptyList()
        runCatching { YtGuest.prefs(ctx, PREFS).edit().remove(CHOSEN).apply() }
        songs.forEach { count(it, -3 * PICKED) }
        told("the artists said to be liked taken back")
    }

    /** Whether nothing at all is known of what is liked here: nothing heard, liked, saved, followed or said. */
    fun nothingYet(): Boolean = all().isEmpty() && liked().isEmpty() && saved().isEmpty() && chosen().isEmpty() && MusicDiary.known().isEmpty() && YtFollows.artistsRow() == null

    /** So many songs heard say more than the three named on the first evening. */
    private const val KNOWN_AT = 30

    suspend fun picks(): YtRow? {
        // (all the diary knows, the newest first: forty songs were one evening's)
        val diary = if (com.lumera.app.os.NeonOs.active) MusicDiary.plays() else emptyList()
        val lately40 = all()
        val heardAll = if (diary.isEmpty()) lately40 else (lately40 + diary.asReversed().map { it.song }).distinctBy { it.id }.filterNot { rests(it) }
        // (signed in, the account's liked songs seed it too, two artists of them, so a box new to
        // an account has Quick picks from its first start and a like made on a phone counts:
        // function critic round 30)
        val accountLoved = if (com.lumera.app.os.NeonOs.active) runCatching {
            val key = HomeRows.accountKey()
            HomeRows.likedSongsFor(key).ifEmpty { accountSeeds(key) }.filter { it.playable && it.id !in disliked() && !rests(it) }
                .distinctBy { artistKey(it) }.take(2)
        }.getOrDefault(emptyList()) else emptyList()
        val named = if (com.lumera.app.os.NeonOs.active && heardAll.size < KNOWN_AT) chosen().filter { it.id !in disliked() && !rests(it) } else emptyList()
        if (heardAll.size < ROW_AT && accountLoved.isEmpty() && named.isEmpty()) return null
        // the two most heard artists first (a tie goes to the one heard last), one seed song each,
        // then the last two songs heard by others, so one artist heard most doesn't fill the row
        // (function critic round 14: run 570's row came from Queen's radio alone)
        // (plays are kept under the channel's own name; summed here under one artist key, so
        // "Mira Vale" and "Mira Vale - Topic" are one artist in the seeds, the counts and the cap:
        // function critic round 34)
        val hour = hourly(diary)
        val counts = if (com.lumera.app.os.NeonOs.active) forNow(plays(), hour) else plays()
        val top = heardAll.groupBy { artistKey(it) }.entries
            // (a tie stays in the order heard: the groups come in it, and the sort leaves equals as they are)
            .sortedByDescending { counts[it.key] ?: if (diary.isEmpty()) it.value.size.toDouble() else 0.0 }
            .take(2).map { it.value.first() }
        val lately = heardAll.filter { h -> top.none { artistKey(it) == artistKey(h) } }.distinctBy { artistKey(it) }.take(2)
        // (and the two newest songs liked here, by artists not seeded yet: a like says more than a
        // play; function critic round 18 found likes changing nothing in Quick picks)
        val picked = (top + lately).map { artistKey(it) }.toSet()
        val loved = liked().filter { artistKey(it) !in picked && it.id !in disliked() && !rests(it) }.distinctBy { artistKey(it) }.take(2)
        val lovedWho = (picked + loved.map { artistKey(it) }).toSet()
        val seeds = (top + lately + loved + accountLoved.filter { artistKey(it) !in lovedWho }).let { l -> l + named.filter { n -> l.none { artistKey(it) == artistKey(n) } } }
        if (picksRow == null) loadPicks()
        val key = seeds.joinToString(",") { artistKey(it) }
        val fresh = System.currentTimeMillis() - picksAt < 6 * 3_600_000L
        // (what was heard these two weeks is known already; older than that it may come again)
        val since = System.currentTimeMillis() - 14L * 24 * 3_600_000
        val heard = lately40.map { it.id }.toSet() + diary.filter { it.at > since }.map { it.song.id } + disliked()
        pickedHour = if (hour.isEmpty()) null else hourNow()
        // (kept while the same artists lead and six hours haven't passed, the songs heard since
        // left out; made again when either changes: function critic round 13 found it never remade)
        picksRow?.let { r -> if (picksFor == key && fresh) { val left = r.items.filter { it.id !in heard && !leftOut(it) }; if (left.size >= 6) return withFamiliar(r.copy(items = left), heardAll, counts) } }
        // (YouTube Music's Songs search for the seeds' artists asked at the same time as the radios,
        // not after them and YouTube's picks, 12 s each: with the radios refused no row came before
        // the tab was left; function critic round 35)
        // (Neon Tokyo OS: searched by the lead artist's name, never "MiraValeVEVO": function critic round 39)
        val artists = seeds.map { if (com.lumera.app.os.NeonOs.active) leadArtist(it.channel) else it.channel.substringBefore(" - Topic").trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase().filter { c -> c.isLetterOrDigit() } }.take(4)
        // (a child of this ask, so leaving the tab cancels it too, and started only 2 s in, or when
        // the radios came back thin: four searches ran on every rebuild while the radios filled the
        // row, in a scope nothing cancelled; function critic round 36)
        val searchScope = kotlinx.coroutines.CoroutineScope(kotlin.coroutines.coroutineContext + kotlinx.coroutines.SupervisorJob(kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]) + kotlinx.coroutines.Dispatchers.IO)
        try {
        val searchAhead = searchScope.async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            kotlinx.coroutines.coroutineScope {
                artists.map { a ->
                    async {
                        runCatching { kotlinx.coroutines.withTimeoutOrNull(12_000) { YtMusicApi.searchKind(a, -1) } }.getOrNull().orEmpty().flatMap { it.items }
                            .filter { it.playable && it.kind == YtVideo.Kind.Music && !it.isLive && it.id !in heard }
                            // (the artist's own, where there are any: a search for "Toto" brought ElGrandeToto; run 771, m-213)
                            .let { l -> if (com.lumera.app.os.NeonOs.active) l.filter { sameArtist(a, it.channel) }.takeIf { it.size >= 3 } ?: l else l }
                    }
                }.awaitAll()
            }
        }
        val searchStart = searchScope.launch { kotlinx.coroutines.delay(2_000); searchAhead.start() }
        val radios = kotlinx.coroutines.coroutineScope {
            seeds.map { s ->
                async { runCatching { kotlinx.coroutines.withTimeoutOrNull(12_000) { YtMusicApi.radio(s.id) } }.getOrNull().orEmpty() }
            }.awaitAll()
        }.map { l -> l.filter { it.playable && !it.isLive && !it.isShorts && it.id !in heard && !leftOut(it) } }
        searchStart.cancel()
        val out = LinkedHashMap<String, YtVideo>()
        val perArtist = HashMap<String, Int>()
        var i = 0
        while (out.size < 20 && radios.any { i < it.size }) {
            radios.forEach { l ->
                l.getOrNull(i)?.let { v ->
                    val who = artistKey(v)
                    if (out.size < 20 && v.id !in out && (perArtist[who] ?: 0) < 3) { out[v.id] = v; perArtist[who] = (perArtist[who] ?: 0) + 1 }
                }
            }
            i++
        }
        // (YouTube Music's radios refused or thin, as when it answered the CI with 403: the songs
        // search, then YouTube's own picks for the same songs, music-length ones, stand in;
        // function critic round 13)
        var from = "the radios"
        // (a box that has heard one artist only: more of theirs allowed in the stand-ins, or three
        // each never reached the row's six and no row came; function critic round 32)
        val seedArtists = seeds.filter { it.channel.isNotBlank() }.map { artistKey(it) }.distinct().size
        val oneArtistCap = if (seedArtists < 2) 8 else 3
        // (then YouTube Music's Songs search for the seeds' artists, which still answered while its
        // radios and YouTube's details were refused: function critic round 28 found no row then;
        // before YouTube's picks since round 35, being asked already)
        if (out.size < 6) {
            val found = kotlinx.coroutines.withTimeoutOrNull(12_000) { searchAhead.await() }.orEmpty()
            var k = 0
            while (out.size < 20 && found.any { k < it.size }) {
                found.forEach { l -> l.getOrNull(k)?.let { v -> val who = artistKey(v); if (out.size < 20 && v.id !in out && (perArtist[who] ?: 0) < oneArtistCap) { out[v.id] = v; perArtist[who] = (perArtist[who] ?: 0) + 1 } } }
                k++
            }
            if (out.size >= 6) from = "YouTube Music's search for ${artists.joinToString { it.take(20) }}"
        }
        if (out.size < 6) {
            Log.i("NeonYouTube", "quick picks: only ${out.size} songs from ${seeds.size} radios, YouTube's picks asked")
            val picks = kotlinx.coroutines.coroutineScope {
                seeds.map { s ->
                    async {
                        runCatching { kotlinx.coroutines.withTimeoutOrNull(12_000) { YtEngine.metadata(s.copy(kind = YtVideo.Kind.Video)) } }.getOrNull()
                            ?.suggestions.orEmpty().flatMap { g -> g.mediaItems.orEmpty().mapNotNull { YtVideo.from(it) } }
                            .filter { it.playable && !it.isLive && !it.isShorts && it.id !in heard && it.durationMs in 60_000L..12 * 60_000L }
                    }
                }.awaitAll()
            }
            var j = 0
            while (out.size < 20 && picks.any { j < it.size }) {
                picks.forEach { l -> l.getOrNull(j)?.let { v -> val who = artistKey(v); if (out.size < 20 && v.id !in out && (perArtist[who] ?: 0) < oneArtistCap) { out[v.id] = v; perArtist[who] = (perArtist[who] ?: 0) + 1 } } }
                j++
            }
            from = "YouTube's picks"
        }
        searchAhead.cancel()
        if (out.size < 6) {
            Log.i("NeonYouTube", "quick picks: only ${out.size} songs from ${seeds.size} radios and YouTube's picks, no row")
            return picksRow?.let { r -> r.copy(items = r.items.filter { it.id !in heard && !leftOut(it) }) }?.takeIf { it.items.size >= 6 }?.let { withFamiliar(it, heardAll, counts) }
        }
        val row = YtRow(osEn("Snabbval", "Quick picks"), out.values.toList(), null, 0)
        picksFor = key
        picksRow = row
        picksAt = System.currentTimeMillis()
        savePicks()
        Log.i("NeonYouTube", "quick picks: ${row.items.size} songs from $from of ${seeds.joinToString { it.channel.ifBlank { it.title }.take(24) }}")
        return withFamiliar(row, heardAll, counts)
        } finally { searchScope.cancel() }
    }

    /**
     * A few songs already loved here among the new ones, as YouTube Music's own Quick picks mix the
     * familiar in (function critic round 15 found only songs never heard): one each of the artists
     * heard most, not one of the last five heard, at every fourth place from the second on.
     */
    private fun withFamiliar(row: YtRow, heardAll: List<YtVideo>, counts: Map<String, Double>): YtRow {
        val recent = heardAll.take(5).map { it.id }.toSet()
        val nope = disliked()
        val known = heardAll.filter { it.id !in recent && it.id !in nope && !leftOut(it) && row.items.none { r -> r.id == it.id } }
            .groupBy { artistKey(it) }.entries
            .sortedByDescending { counts[it.key] ?: it.value.size.coerceAtMost(1).toDouble() }
            .mapNotNull { e -> e.value.firstOrNull() }.take(4)
        if (known.isEmpty()) return row
        val items = row.items.toMutableList()
        known.forEachIndexed { i, v -> items.add((1 + i * 4).coerceAtMost(items.size), v) }
        Log.i("NeonYouTube", "quick picks: ${known.size} familiar songs among them")
        return row.copy(items = items.take(20))
    }

    private const val PICKS = "picks"

    /**
     * Neon Tokyo OS: the last Quick picks kept on the box, so the row shows at once after a start
     * instead of waiting on three radios (function critic round 14).
     */
    private fun savePicks() {
        val row = picksRow ?: return
        val arr = JSONArray()
        row.items.forEach { v -> arr.put(JSONObject().put("id", v.id).put("t", v.title).put("c", v.channel).put("ci", v.channelId.orEmpty()).put("th", v.thumb.orEmpty()).put("d", v.durationMs)) }
        val o = JSONObject().put("k", picksFor.orEmpty()).put("at", picksAt).put("s", arr)
        runCatching { app?.let { YtGuest.prefs(it, PREFS) }?.edit()?.putString(PICKS, o.toString())?.apply() }
    }

    private fun loadPicks() {
        val o = runCatching { JSONObject(app?.let { YtGuest.prefs(it, PREFS) }?.getString(PICKS, null) ?: return) }.getOrNull() ?: return
        val arr = o.optJSONArray("s") ?: return
        val songs = (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { song(it) } }
        if (songs.size < 6) return
        picksRow = YtRow(osEn("Snabbval", "Quick picks"), songs, null, 0)
        picksFor = o.optString("k")
        picksAt = o.optLong("at")
        Log.i("NeonYouTube", "quick picks: ${songs.size} songs kept from before")
    }

    /** The picks kept on the box, at once, before [picks] asks anything (null: none kept yet). */
    fun keptPicks(): YtRow? {
        if (picksRow == null) loadPicks()
        val heard = all().map { it.id }.toSet() + disliked()
        return picksRow?.let { r -> r.copy(items = r.items.filter { it.id !in heard && !leftOut(it) }) }?.takeIf { it.items.size >= 6 }
    }

    // ---- Albums and playlists played (function critic round 14: Listen again held songs alone) ----

    private const val PAGES = "pages"
    private const val MAX_PAGES = 12
    /** The page playing was begun from itself or its card, and none of its songs has been heard since. */
    @Volatile private var pagePicked = false
    private class Heard(val card: YtVideo, val at: Long, val songs: Set<String>)
    @Volatile private var pagesCache: List<Heard>? = null

    /** [page], an album or a playlist, played from its page or its card: first among the pages (once). */
    fun addPage(page: YtMusicApi.MusicPage) {
        val ctx = app ?: return
        if (page.type != YtMusicParse.Type.Album && page.type != YtMusicParse.Type.Playlist) return
        if (page.title.isBlank() || page.songs.size < 2) return
        val card = YtVideo(
            id = page.id, title = page.title, subtitle = page.subtitle, channel = page.artist,
            channelId = page.artistId, thumb = page.thumb, durationMs = 0, badge = null, watchedPercent = 0,
            isLive = false, isUpcoming = false, isShorts = false, kind = YtVideo.Kind.Playlist,
            playlistId = null, playlistIndex = -1, raw = null
        )
        YtMusicApi.notePage(page.id, page.type)
        val heard = Heard(card, System.currentTimeMillis(), page.songs.take(100).map { it.id }.toSet())
        playingPage = page.id to page.songs.map { it.id }.toSet()
        playingPageAt = System.currentTimeMillis()
        pagePicked = true
        val now = (listOf(heard) + pages()).distinctBy { it.card.id }.take(MAX_PAGES)
        pagesCache = now
        version++
        changes.value = version
        val arr = JSONArray()
        now.forEach { h ->
            arr.put(JSONObject().put("id", h.card.id).put("t", h.card.title).put("st", h.card.subtitle).put("c", h.card.channel)
                .put("ci", h.card.channelId.orEmpty()).put("th", h.card.thumb.orEmpty()).put("w", h.at)
                .put("al", YtMusicApi.pageTypeOf(h.card.id) == YtMusicParse.Type.Album).put("s", JSONArray(h.songs.toList())))
        }
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(PAGES, arr.toString()).apply() }
        Log.i("NeonYouTube", "listen again: ${page.type.name.lowercase()} ${page.title.take(40)} kept, ${now.size} pages")
    }

    /** The albums and playlists played here, newest first, each with when: for the search of what is one's own ([OwnSearch]). */
    fun playedPages(): List<Pair<YtVideo, Long>> = pages().filter { it.card.kind == YtVideo.Kind.Playlist }.map { it.card to it.at }

    private fun pages(): List<Heard> {
        pagesCache?.let { return it }
        val ctx = app ?: return emptyList()
        val list = runCatching {
            val arr = JSONArray(YtGuest.prefs(ctx, PREFS).getString(PAGES, "[]") ?: "[]")
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val title = o.optString("t").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                YtMusicApi.notePage(id, if (o.optBoolean("al")) YtMusicParse.Type.Album else YtMusicParse.Type.Playlist)
                val ids = o.optJSONArray("s")?.let { a -> (0 until a.length()).map { a.optString(it) }.toSet() }.orEmpty()
                Heard(
                    YtVideo(
                        id = id, title = title, subtitle = o.optString("st"), channel = o.optString("c"),
                        channelId = o.optString("ci").takeIf { it.isNotBlank() }, thumb = o.optString("th").takeIf { it.isNotBlank() },
                        durationMs = 0, badge = null, watchedPercent = 0, isLive = false, isUpcoming = false, isShorts = false,
                        kind = YtVideo.Kind.Playlist, playlistId = null, playlistIndex = -1, raw = null
                    ),
                    o.optLong("w"), ids
                )
            }
        }.getOrDefault(emptyList())
        pagesCache = list
        return list
    }

    /**
     * The music tab's row of this box's own: the songs heard and the albums and playlists played,
     * newest first, a song played from a page in the row shown by the page alone; null with fewer
     * than [ROW_AT] in it.
     */
    fun row(max: Int = 20): YtRow? {
        val songs = all()
        val pages = pages()
        // (a song is shown by its page only when it was heard as part of it, within three hours of
        // the page's playing; heard on its own another time, it shows itself: function critic
        // round 15 found a song hidden for good once any kept album held it)
        // (by the page it was heard from, written as it played; songs kept before that knew no
        // page keep the old guess: heard within three hours of the page's playing)
        fun fromPage(id: String): Boolean {
            heardFrom[id]?.let { pg -> return pages.any { it.card.id == pg } }
            // (written down with no page: heard on its own; the old guess only for songs kept
            // before pages were written down, function critic round 17)
            if (id in pageKnown) return false
            val at = heardAt[id] ?: return false
            return pages.any { p -> id in p.songs && at >= p.at && at - p.at < 3 * 3_600_000L }
        }
        val mixed = (pages.map { it.card to it.at } + songs.filter { !fromPage(it.id) }.mapIndexed { i, v -> v to (heardAt[v.id] ?: (-i).toLong()) })
            .sortedByDescending { it.second }.map { it.first }
        // (one of each sleeve, the newest: three songs of one record stood as the same white square three times in
        // five; looks critic round 78)
        val covers = HashSet<String>()
        val shown = if (!com.lumera.app.os.NeonOs.active) mixed else mixed.filter { v -> ((if (v.playable) CoverArt.known(v) else null) ?: v.thumb).let { u -> u.isNullOrBlank() || covers.add(u.substringBefore("=w").substringBefore("=s")) } }
        return shown.takeIf { it.size >= ROW_AT }?.let { YtRow(osEn("Lyssna igen", "Listen again"), it.take(max), null, 0) }
    }
}
