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
    private const val PREFS = "yt_local_lists"
    private const val MAX = 200

    @Volatile private var app: Context? = null
    private val cache = HashMap<String, List<YtVideo>>()
    /** Goes up with each change, for the screens that show the lists. */
    val changes = kotlinx.coroutines.flow.MutableStateFlow(0)

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    /** The videos in list [key], newest first. */
    @Synchronized fun items(key: String): List<YtVideo> {
        cache[key]?.let { return it }
        val ctx = app ?: return emptyList()
        val list = runCatching {
            val arr = JSONArray(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key, "[]") ?: "[]")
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
        else (items(DISLIKED) + items(NOT_WANTED)).mapTo(HashSet()) { it.id }

    /** [rows] without the videos disliked on this TV (see [nope]); a row left empty goes too. */
    fun without(rows: List<YtRow>): List<YtRow> {
        val nope = nope()
        if (nope.isEmpty()) return rows
        return rows.mapNotNull { r -> if (r.items.none { it.id in nope }) r else r.copy(items = r.items.filter { it.id !in nope }).takeIf { it.items.isNotEmpty() } }
    }

    /** [video] put in list [key], or taken out when it is there; true: in it now. */
    @Synchronized fun toggle(key: String, video: YtVideo): Boolean = set(key, video, !has(key, video.id))

    /** [video] in list [key] ([on]) or not; true: in it now. */
    @Synchronized fun set(key: String, video: YtVideo, on: Boolean): Boolean {
        val ctx = app ?: return false
        val was = items(key)
        val now = if (on) (listOf(video.copy(raw = null, badge = null, watchedPercent = 0, playlistId = null, playlistIndex = 0)) + was.filter { it.id != video.id }).take(MAX)
            else was.filter { it.id != video.id }
        cache[key] = now
        val arr = JSONArray()
        now.forEach { v ->
            arr.put(JSONObject().put("id", v.id).put("t", v.title).put("st", v.subtitle).put("c", v.channel).put("ci", v.channelId.orEmpty())
                .put("th", v.thumb.orEmpty()).put("d", v.durationMs).put("sh", v.isShorts).put("m", v.kind == YtVideo.Kind.Music))
        }
        runCatching { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key, arr.toString()).apply() }
        changes.value = changes.value + 1
        Log.i("NeonYouTube", "on this TV: ${video.title.take(40)} ${if (on) "kept in" else "taken out of"} ${nameOf(key)}, ${now.size} in all")
        return on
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
    @Volatile private var names: List<Pair<String, String>>? = null

    /** This TV's own playlists, newest first: their keys and names. */
    @Synchronized fun lists(): List<Pair<String, String>> {
        names?.let { return it }
        val ctx = app ?: return emptyList()
        val got = runCatching {
            val arr = JSONArray(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(NAMES, "[]") ?: "[]")
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { o -> o.optString("k").takeIf { it.startsWith("p") }?.let { it to o.optString("n").ifBlank { "Playlist" } } } }
        }.getOrDefault(emptyList())
        names = got
        return got
    }

    /** A new playlist on this TV named [name], [video] in it first; its key. */
    @Synchronized fun newList(name: String, video: YtVideo?): String? {
        val ctx = app ?: return null
        val was = lists()
        val key = "p" + ((was.mapNotNull { it.first.drop(1).toIntOrNull() }.maxOrNull() ?: 0) + 1)
        val now = (listOf(key to name.trim().take(150)) + was).take(50)
        names = now
        val arr = JSONArray()
        now.forEach { (k, n) -> arr.put(JSONObject().put("k", k).put("n", n)) }
        runCatching { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(NAMES, arr.toString()).apply() }
        Log.i("NeonYouTube", "on this TV: new playlist '$name' ($key)")
        if (video != null) set(key, video, true) else changes.value = changes.value + 1
        return key
    }

    /** The first of this TV's own playlists that holds [id]: its key and name (null: none). */
    fun listWith(id: String): Pair<String, String>? = lists().firstOrNull { (k, _) -> items(k).any { it.id == id } }

    /** This TV's own playlist [key] whole, as a page's row (null: empty or gone). */
    fun listRow(key: String): YtRow? {
        val name = lists().firstOrNull { it.first == key }?.second ?: return null
        return items(key).takeIf { it.isNotEmpty() }?.let { YtRow(name, it, null, 0) }
    }

    /** This TV's own playlist [key] let go, with what was in it. */
    @Synchronized fun dropList(key: String) {
        val ctx = app ?: return
        val now = lists().filter { it.first != key }
        names = now
        cache.remove(key)
        val arr = JSONArray()
        now.forEach { (k, n) -> arr.put(JSONObject().put("k", k).put("n", n)) }
        runCatching { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(NAMES, arr.toString()).remove(key).apply() }
        Log.i("NeonYouTube", "on this TV: playlist $key let go")
        changes.value = changes.value + 1
    }

    /** A row of one of the TV's own playlists on the music tab: its [YtRow.type], to find it again. */
    const val SONG_LIST_ROW = 9_901

    /** The music tab's rows of the TV's own playlists that are mostly songs (function critic round 20). */
    fun songListRows(): List<YtRow> = lists().mapNotNull { (k, n) ->
        val items = items(k)
        if (items.isEmpty() || items.count { it.kind == YtVideo.Kind.Music } * 2 <= items.size) null
        else YtRow(n, items.take(40), null, SONG_LIST_ROW)
    }

    /** The Library's rows of this TV's own playlists, those with something in them. */
    fun listRows(): List<YtRow> = lists().mapNotNull { (k, n) -> items(k).takeIf { it.isNotEmpty() }?.let { YtRow(n, it.take(40), null, 0) } }

    /** The Library's row of list [key] (null: empty). */
    fun row(key: String): YtRow? = items(key).takeIf { it.isNotEmpty() }?.let {
        YtRow(if (key == WATCH_LATER) com.lumera.app.os.osEn("Se senare på TV:n", "Watch later on this TV") else com.lumera.app.os.osEn("Gillade videor på TV:n", "Liked videos on this TV"), it.take(40), null, 0)
    }
}
