package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import com.lumera.app.os.osEn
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

    /** [v] heard as music: first in the list (once), the oldest past [MAX] let go. */
    fun add(v: YtVideo) {
        val ctx = app ?: return
        if (!v.playable || v.isLive || v.isShorts || v.title.isBlank()) return
        val kept = v.copy(raw = null, watchedPercent = 0, playlistId = null, playlistIndex = 0, badge = null)
        val now = (listOf(kept) + all()).distinctBy { it.id }.take(MAX)
        cache = now
        version++
        changes.value = version
        val arr = JSONArray()
        now.forEach { s ->
            arr.put(JSONObject().put("id", s.id).put("t", s.title).put("c", s.channel).put("ci", s.channelId.orEmpty())
                .put("th", s.thumb.orEmpty()).put("d", s.durationMs))
        }
        runCatching { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply() }
        Log.i("NeonYouTube", "listen again: ${v.title.take(40)} kept, ${now.size} songs")
    }

    fun all(): List<YtVideo> {
        cache?.let { return it }
        val ctx = app ?: return emptyList()
        val list = runCatching {
            val arr = JSONArray(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]")
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { song(it) } }
        }.getOrDefault(emptyList())
        cache = list
        return list
    }

    private fun song(o: JSONObject): YtVideo? {
        val id = o.optString("id").takeIf { it.length == 11 } ?: return null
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

    /** The music tab's row of this box's own songs, or null with fewer than [ROW_AT]. */
    fun row(): YtRow? = all().takeIf { it.size >= ROW_AT }?.let { YtRow(osEn("Lyssna igen", "Listen again"), it.take(20), null, 0) }
}
