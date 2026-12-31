package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

/**
 * Neon Tokyo OS: the videos kept on this TV while signed out: Watch later and the videos liked
 * here. Signed out, Like and Save to Watch later on a video only said "sign in" (function critic
 * round 18); now they keep the video here, and the Library lists them.
 */
internal object YtLocalLists {
    const val WATCH_LATER = "wl"
    const val LIKED = "lv"
    /** The videos disliked here: out of the rows and never played on by themselves (function critic round 19). */
    const val DISLIKED = "dv"
    /** Videos turned down ("Not interested") on this TV signed out, never shown as a list. */
    const val NOT_WANTED = "ni"
    /**
     * Neon Tokyo OS: channels turned down with "Don't recommend channel" (signed in or out), each
     * kept as its id and name: their videos out of every row and never played on by themselves
     * (function critic round 39 found YouTube's TV app has it, this one did not).
     */
    const val NO_CHANNEL = "nc"
    private const val PREFS = "yt_local_lists"
    private const val MAX = 200
    /** Watch later and the liked videos keep more: what fell off the end of two hundred was never said (gap critic, 25 Dec). */
    private const val MAX_OWN = 1000

    @Volatile private var app: Context? = null
    private val cache = HashMap<String, List<YtVideo>>()
    /** Goes up with each change, for the screens that show the lists. */
    val changes = kotlinx.coroutines.flow.MutableStateFlow(0)

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    /** Another's lists from now on, read when next asked for ([YtGuest]). */
    fun turned() { cache.clear(); names = null; changes.value++ }

    /** The videos in list [key], newest first. */
    @Synchronized fun items(key: String): List<YtVideo> {
        cache[key]?.let { return it }
        val ctx = app ?: return emptyList()
        val list = runCatching {
            val arr = JSONArray(YtGuest.prefs(ctx, PREFS).getString(key, "[]") ?: "[]")
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val title = o.optString("t").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                YtVideo(
                    id = id, title = title, subtitle = o.optString("st"), channel = o.optString("c"),
                    channelId = o.optString("ci").takeIf { it.isNotBlank() }, thumb = o.optString("th").takeIf { it.isNotBlank() },
                    durationMs = o.optLong("d"), badge = null, watchedPercent = 0, isLive = false, isUpcoming = false, isShorts = o.optBoolean("sh"),
                    kind = if (o.optBoolean("m")) YtVideo.Kind.Music else YtVideo.Kind.Video, playlistId = null, playlistIndex = 0, raw = null
                )
            }
        }.getOrDefault(emptyList())
        cache[key] = list
        return list
    }

    fun has(key: String, id: String?): Boolean = id != null && items(key).any { it.id == id }

    /**
     * Signed out on Neon Tokyo OS, the videos disliked on this TV, for rows and feeds to leave out:
     * only the row they stood in let them go, and a reload brought them back (function critic round 20).
     */
    fun nope(): Set<String> =
        if (!com.lumera.app.os.NeonOs.active || YtEngine.account.value != null) emptySet()
        // (and the songs disliked here, out of the music tab's shelves too: function critic round 21)
        else (items(DISLIKED) + items(NOT_WANTED)).mapTo(HashSet()) { it.id }.apply { addAll(MusicListens.disliked()) }

    /** [rows] without the videos disliked on this TV (see [nope]) and the channels turned down; a row left empty goes too. */
    fun without(rows: List<YtRow>, /** a row of one's own, which keeps the songs of an artist who rests */ own: (YtRow) -> Boolean = { false }): List<YtRow> {
        if (rows.any(own)) return rows.flatMap { r -> if (own(r)) without(listOf(r), resting = false) else without(listOf(r), resting = true) }
        return without(rows, resting = true)
    }

    private fun without(rows: List<YtRow>, resting: Boolean): List<YtRow> {
        val nope = nope()
        val chans = com.lumera.app.os.NeonOs.active && items(NO_CHANNEL).isNotEmpty()
        // (nor the songs of an artist who rests: [MusicListens.rests])
        fun rests(v: YtVideo) = resting && com.lumera.app.os.NeonOs.active && v.kind == YtVideo.Kind.Music && MusicListens.rests(v)
        if (nope.isEmpty() && !chans && rows.none { r -> r.items.any(::rests) }) return rows
        fun out(v: YtVideo) = v.id in nope || (chans && listed(v)) || rests(v)
        return rows.mapNotNull { r -> if (r.items.none(::out)) r else r.copy(items = r.items.filterNot(::out)).takeIf { it.items.isNotEmpty() } }
    }

    /** The channel's name as a card says it ("Name • 1.2M views" read as "Name"). */
    private fun channelNameOf(v: YtVideo): String = bylineName(v.channel).substringBefore(" - Topic").trim()

    /** Whether [v] is a video (not the channel's own card) of a channel turned down here. */
    fun channelTurnedDown(v: YtVideo): Boolean {
        if (!com.lumera.app.os.NeonOs.active || v.kind == YtVideo.Kind.Channel) return false
        return (v.kind == YtVideo.Kind.Music && MusicListens.rests(v)) || listed(v)
    }

    /** As [channelTurnedDown], but one asked for by name ([asked]: their song, a radio from it) is heard though they rest. */
    fun turnedDownBeside(v: YtVideo, asked: YtVideo?): Boolean =
        channelTurnedDown(v) && !(asked != null && !listed(v) && MusicListens.sameArtist(v.channel, asked.channel))

    private fun listed(v: YtVideo): Boolean {
        if (v.kind == YtVideo.Kind.Channel) return false
        val list = items(NO_CHANNEL)
        if (list.isEmpty()) return false
        val id = v.channelId?.takeIf { it.isNotBlank() }
        val name = channelNameOf(v)
        return list.any { (id != null && it.channelId == id) || (name.isNotEmpty() && it.channel.equals(name, ignoreCase = true)) }
    }

    /** Whether the channel [v] names (a channel's own card too) is one turned down here. */
    fun channelIsTurnedDown(v: YtVideo): Boolean {
        if (!com.lumera.app.os.NeonOs.active) return false
        val list = items(NO_CHANNEL)
        if (list.isEmpty()) return false
        val id = (if (v.kind == YtVideo.Kind.Channel) v.channelId ?: v.id else v.channelId)?.takeIf { it.isNotBlank() }
        val name = if (v.kind == YtVideo.Kind.Channel) v.title.ifBlank { channelNameOf(v) } else channelNameOf(v)
        return list.any { (id != null && it.channelId == id) || (name.isNotEmpty() && it.channel.equals(name, ignoreCase = true)) }
    }

    /**
     * Neon Tokyo OS: the channels turned down here as channel cards, the newest first, for the
     * Library's row where each can be let back (function critic round 40 found the way back only
     * through a search for one of the channel's videos).
     */
    fun turnedDownChannels(): List<YtVideo> = items(NO_CHANNEL).map { e ->
        YtVideo(
            id = e.channelId ?: e.id, title = e.channel.ifBlank { e.title }, subtitle = "Not recommended", channel = e.channel, channelId = e.channelId,
            thumb = e.channelId?.let { com.lumera.app.youtube.ui.ChannelPictures.of(it) }, durationMs = 0L, badge = null, watchedPercent = 0,
            isLive = false, isUpcoming = false, isShorts = false, kind = YtVideo.Kind.Channel, playlistId = null, playlistIndex = 0, raw = null
        )
    }

    /** The channel of [v] turned down ([on]) or let back; false when the card names no channel. */
    fun turnDownChannel(v: YtVideo, on: Boolean): Boolean {
        val name = if (v.kind == YtVideo.Kind.Channel) v.title.ifBlank { channelNameOf(v) } else channelNameOf(v)
        val id = (if (v.kind == YtVideo.Kind.Channel) v.channelId ?: v.id.takeIf { it.startsWith("UC") } else v.channelId)?.takeIf { it.isNotBlank() }
        if (name.isEmpty() && id == null) return false
        if (!on) {
            items(NO_CHANNEL).filter { (id != null && it.channelId == id) || (name.isNotEmpty() && it.channel.equals(name, ignoreCase = true)) }.forEach { set(NO_CHANNEL, it, false) }
            return true
        }
        val entry = YtVideo(
            id = id ?: ("name:" + name.lowercase()), title = name.ifEmpty { id.orEmpty() }, subtitle = "", channel = name, channelId = id, thumb = null,
            durationMs = 0L, badge = null, watchedPercent = 0, isLive = false, isUpcoming = false, isShorts = false,
            kind = YtVideo.Kind.Video, playlistId = null, playlistIndex = 0, raw = null
        )
        set(NO_CHANNEL, entry, true)
        return true
    }

    /** [video] put in list [key], or taken out when it is there; true: in it now. */
    @Synchronized fun toggle(key: String, video: YtVideo): Boolean = set(key, video, !has(key, video.id))

    /** List [key] emptied (the TV's likes, dislikes, turned-down videos: function critic round 21). */
    @Synchronized fun clear(key: String) {
        val ctx = app ?: return
        // (what is let back shows again at once, not in two months: [YtDropped])
        if (key == NOT_WANTED || key == DISLIKED) YtDropped.take(items(key).map { it.id })
        cache[key] = emptyList()
        YtKeep.now()
        runCatching { YtGuest.prefs(ctx, PREFS).edit().remove(key).apply() }
        changes.value = changes.value + 1
    }

    /** [video] in list [key] ([on]) or not; true: in it now. */
    @Synchronized fun set(key: String, video: YtVideo, on: Boolean): Boolean {
        val ctx = app ?: return false
        // (a "no" taken back lets the card into the rows again too: [YtDropped])
        if (!on && (key == NOT_WANTED || key == DISLIKED)) YtDropped.take(listOf(video.id))
        val was = items(key)
        val now = if (on) (listOf(video.copy(raw = null, badge = null, watchedPercent = 0, playlistId = null, playlistIndex = 0)) + was.filter { it.id != video.id }).take(if (key == WATCH_LATER || key == LIKED) MAX_OWN else MAX)
            else was.filter { it.id != video.id }
        cache[key] = now
        write(ctx, key, now)
        changes.value = changes.value + 1
        Log.i("NeonYouTube", "on this TV: ${video.title.take(40)} ${if (on) "kept in" else "taken out of"} ${nameOf(key)}, ${now.size} in all")
        return on
    }

    /** The videos [ids] taken out of list [key] together, written once; one of the TV's own playlists left with none goes too. */
    @Synchronized fun takeOut(key: String, ids: Set<String>) {
        val ctx = app ?: return
        val was = items(key)
        val now = was.filter { it.id !in ids }
        if (now.size == was.size) return
        if (now.isEmpty() && lists().any { it.first == key }) { dropList(key); return }
        cache[key] = now
        write(ctx, key, now)
        changes.value = changes.value + 1
        Log.i("NeonYouTube", "on this TV: ${was.size - now.size} taken out of ${nameOf(key)}, ${now.size} in all")
    }

    private fun write(ctx: Context, key: String, now: List<YtVideo>) {
        val prefs = runCatching { YtGuest.prefs(ctx, PREFS) }.getOrNull() ?: return
        // (two thousand songs' text at every like: made away from the main thread, [YtKeep])
        YtKeep.later("$PREFS/$key" + if (YtGuest.has()) "/guest" else "") {
            val arr = JSONArray()
            now.forEach { v ->
                arr.put(JSONObject().put("id", v.id).put("t", v.title).put("st", v.subtitle).put("c", v.channel).put("ci", v.channelId.orEmpty())
                    .put("th", v.thumb.orEmpty()).put("d", v.durationMs).put("sh", v.isShorts).put("m", v.kind == YtVideo.Kind.Music))
            }
            prefs.edit().putString(key, arr.toString()).apply()
        }
    }

    /**
     * A new playlist on this TV named [name] (a number after it when one has that name already)
     * holding [videos] in their own order: the queue kept (function critic round 22); its key and
     * name, or null when none could be made.
     */
    @Synchronized fun newListOf(name: String, videos: List<YtVideo>): Pair<String, String>? {
        val taken = lists().map { it.second }.toSet()
        val free = generateSequence(1) { it + 1 }.map { if (it == 1) name else "$name ($it)" }.first { it !in taken }
        val key = newList(free, null) ?: return null
        val ctx = app ?: return null
        val now = videos.filter { it.playable }.distinctBy { it.id }.take(MAX).map { it.copy(raw = null, badge = null, watchedPercent = 0, playlistId = null, playlistIndex = 0) }
        cache[key] = now
        write(ctx, key, now)
        changes.value = changes.value + 1
        Log.i("NeonYouTube", "on this TV: '$free' made of ${now.size} from the queue")
        return key to free
    }

    private fun nameOf(key: String): String = when (key) {
        WATCH_LATER -> "Watch later"
        LIKED -> "Liked videos"
        DISLIKED -> "Disliked"
        else -> lists().firstOrNull { it.first == key }?.second ?: key
    }

    // ---- Playlists of this TV's own, signed out (function critic round 19: "Save to playlist" was
    // there only with an account) ----

    private const val NAMES = "names"
    /** How many playlists of its own this TV keeps. */
    const val MAX_LISTS = 50
    @Volatile private var names: List<Pair<String, String>>? = null

    /** This TV's own playlists, newest first: their keys and names. */
    @Synchronized fun lists(): List<Pair<String, String>> {
        names?.let { return it }
        val ctx = app ?: return emptyList()
        val got = runCatching {
            val arr = JSONArray(YtGuest.prefs(ctx, PREFS).getString(NAMES, "[]") ?: "[]")
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { o -> o.optString("k").takeIf { it.startsWith("p") }?.let { it to o.optString("n").ifBlank { "Playlist" } } } }
        }.getOrDefault(emptyList())
        names = got
        return got
    }

    /** A new playlist on this TV named [name], [video] in it first; its key. */
    @Synchronized fun newList(name: String, video: YtVideo?): String? {
        val ctx = app ?: return null
        val was = lists()
        // (no list is let go to make room for a new one: its songs would stay behind unseen;
        // function critic round 22)
        if (was.size >= MAX_LISTS) return null
        val key = "p" + ((was.mapNotNull { it.first.drop(1).toIntOrNull() }.maxOrNull() ?: 0) + 1)
        val now = listOf(key to name.trim().take(150)) + was
        names = now
        val arr = JSONArray()
        now.forEach { (k, n) -> arr.put(JSONObject().put("k", k).put("n", n)) }
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(NAMES, arr.toString()).apply() }
        Log.i("NeonYouTube", "on this TV: new playlist '$name' ($key)")
        if (video != null) set(key, video, true) else changes.value = changes.value + 1
        return key
    }

    /**
     * A row of one of this TV's own playlists carries the list in its [YtRow.type], so a card's
     * menu acts on the list it is shown in, not the first that holds it (function critic round 21:
     * a song in two lists, opened from the second, was taken out of the first).
     */
    private const val LIST_TYPE = 9_100_000
    fun typeOf(key: String): Int = LIST_TYPE + (key.drop(1).toIntOrNull() ?: 0)
    fun keyOfType(type: Int): String? = if (type > LIST_TYPE && type < LIST_TYPE + 100_000) "p" + (type - LIST_TYPE) else null
    fun isListType(type: Int): Boolean = keyOfType(type) != null

    /** This TV's own playlist [key]'s name (null: gone). */
    fun listName(key: String): String? = lists().firstOrNull { it.first == key }?.second

    /** This TV's own playlist [key] whole, as a page's row (null: gone). */
    fun listRow(key: String): YtRow? {
        val name = listName(key) ?: return null
        // (an emptied list still opens, to be filled again or deleted: function critic round 21)
        return YtRow(name, items(key), null, typeOf(key))
    }

    /** This TV's own playlist [key] let go, with what was in it. */
    @Synchronized fun dropList(key: String) {
        val ctx = app ?: return
        val now = lists().filter { it.first != key }
        names = now
        cache.remove(key)
        val arr = JSONArray()
        now.forEach { (k, n) -> arr.put(JSONObject().put("k", k).put("n", n)) }
        YtKeep.now()
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(NAMES, arr.toString()).remove(key).apply() }
        Log.i("NeonYouTube", "on this TV: playlist $key let go")
        changes.value = changes.value + 1
    }

    /** This TV's own playlist [key] named [name] instead (function critic round 22); true: done. */
    @Synchronized fun rename(key: String, name: String): Boolean {
        val ctx = app ?: return false
        val n = name.trim().take(150)
        val was = lists()
        if (n.isEmpty() || was.none { it.first == key }) return false
        val now = was.map { if (it.first == key) key to n else it }
        names = now
        val arr = JSONArray()
        now.forEach { (k, v) -> arr.put(JSONObject().put("k", k).put("n", v)) }
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(NAMES, arr.toString()).apply() }
        Log.i("NeonYouTube", "on this TV: playlist $key renamed")
        changes.value = changes.value + 1
        return true
    }

    /** [id] moved [by] places in this TV's own playlist [key] (up: -1); true: moved. */
    @Synchronized fun move(key: String, id: String, by: Int): Boolean {
        val ctx = app ?: return false
        val was = items(key)
        val i = was.indexOfFirst { it.id == id }
        val j = i + by
        if (i < 0 || j !in was.indices) return false
        val now = was.toMutableList().apply { add(j, removeAt(i)) }
        cache[key] = now
        write(ctx, key, now)
        changes.value = changes.value + 1
        return true
    }

    /** The music tab's rows of the TV's own playlists that are mostly songs (function critic round 20). */
    fun songListRows(): List<YtRow> = lists().mapNotNull { (k, n) ->
        val items = items(k)
        if (items.isEmpty() || items.count { it.kind == YtVideo.Kind.Music } * 2 <= items.size) null
        else YtRow(n, items.take(40), null, typeOf(k))
    }

    /** Neon Tokyo OS: the id a card standing for this TV's own playlist carries ("tvlist:p3"). */
    const val CARD = "tvlist:"
    /** The playlist a card of [CARD] stands for (null: a card of something else). */
    fun keyOfCard(id: String): String? = if (id.startsWith(CARD)) id.removePrefix(CARD).takeIf { it.startsWith("p") } else null

    /**
     * Neon Tokyo OS: the Library's one row of this TV's own playlists, a card each, the empty ones
     * too: each counts toward [MAX_LISTS] and can be opened or deleted from its card (function
     * critic round 23 found a row per list, the empty ones nowhere). Null: no lists.
     */
    fun cardsRow(): YtRow? {
        val all = lists()
        if (all.isEmpty()) return null
        val cards = all.map { (k, n) ->
            val items = items(k)
            val songs = items.isNotEmpty() && items.count { it.kind == YtVideo.Kind.Music } * 2 > items.size
            val count = when {
                items.isEmpty() -> "Empty"
                items.size == 1 -> if (songs) "1 song" else "1 video"
                else -> "${items.size} " + if (songs) "songs" else "videos"
            }
            // (one of them chosen to stand for the list, else its first)
            val first = YtMine.coverOf(k)?.let { c -> items.firstOrNull { it.id == c } } ?: items.firstOrNull()
            YtVideo(
                id = CARD + k, title = n, subtitle = "Playlist on this TV \u2022 $count", channel = "", channelId = null,
                thumb = first?.let { if (it.playable && it.kind == YtVideo.Kind.Video) "https://i.ytimg.com/vi/${it.id}/hqdefault.jpg" else it.thumb },
                durationMs = 0L, badge = null, watchedPercent = 0, isLive = false, isUpcoming = false, isShorts = false,
                kind = YtVideo.Kind.Playlist, playlistId = null, playlistIndex = 0, raw = null
            )
        }
        return YtRow("Playlists on this TV", cards, null, CARDS_TYPE)
    }
    /** Neon Tokyo OS: this TV's own playlist [key] wears the picture of [id], one of its own (null: its first). */
    fun wear(key: String, id: String?) { YtMine.setCover(key, id); changes.value = changes.value + 1 }

    /** The type of [cardsRow]'s row (its See all lists every card). */
    const val CARDS_TYPE = 9_099_000

    /** The Library's rows of this TV's own playlists, those with something in them. */
    // (whole, up to the 200 a list keeps: function critic round 21 found only the first 40)
    fun listRows(): List<YtRow> = lists().mapNotNull { (k, n) -> items(k).takeIf { it.isNotEmpty() }?.let { YtRow(n, it, null, typeOf(k)) } }

    /** Those in Watch later seen to their end here, still in it. */
    fun watchedLater(): List<YtVideo> = items(WATCH_LATER).filter { LocalResume.done(it.id) }

    /** Watch later without those seen to their end; how many went. */
    @Synchronized fun clearWatched(): Int {
        val ctx = app ?: return 0
        val gone = watchedLater().mapTo(HashSet()) { it.id }
        if (gone.isEmpty()) return 0
        val now = items(WATCH_LATER).filter { it.id !in gone }
        cache[WATCH_LATER] = now
        write(ctx, WATCH_LATER, now)
        changes.value = changes.value + 1
        return gone.size
    }

    /** The type of the Library's row of what is not recommended and who rests, whatever it is called now. */
    const val RESTING_TYPE = 9_099_002
    /** ... and of the videos turned down on this TV. */
    const val DOWN_TYPE = 9_099_004
    /** The Library's row of the artists played most here ([MusicListens.artistsRow]). */
    const val ARTISTS_TYPE = 9_099_003

    /** The Library's row of the songs skipped at once twice, which sit out a month ([MusicListens.outRow]). */
    const val OUT_TYPE = 9_099_005

    /** The type of [row]'s Watch later, whose cards' menu clears the watched ones. */
    const val LATER_TYPE = 9_099_001

    /** The Library's row of list [key] (null: empty); Watch later with those seen to their end last. */
    fun row(key: String): YtRow? = (if (key == WATCH_LATER) items(key).sortedBy { LocalResume.done(it.id) } else items(key)).takeIf { it.isNotEmpty() }?.let {
        YtRow(if (key == WATCH_LATER) com.lumera.app.os.osEn("Se senare på TV:n", "Watch later on this TV") else com.lumera.app.os.osEn("Gillade videor på TV:n", "Liked videos on this TV"), it, null, if (key == WATCH_LATER) LATER_TYPE else 0)
    }
}
