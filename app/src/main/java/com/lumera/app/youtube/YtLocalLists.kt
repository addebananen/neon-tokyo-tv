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
                    kind = YtVideo.Kind.Video, playlistId = null, playlistIndex = 0, raw = null
                )
            }
        }.getOrDefault(emptyList())
        cache[key] = list
        return list
    }

    fun has(key: String, id: String?): Boolean = id != null && items(key).any { it.id == id }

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
                .put("th", v.thumb.orEmpty()).put("d", v.durationMs).put("sh", v.isShorts))
        }
        runCatching { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key, arr.toString()).apply() }
        changes.value = changes.value + 1
        Log.i("NeonYouTube", "on this TV: ${video.title.take(40)} ${if (on) "kept in" else "taken out of"} ${if (key == WATCH_LATER) "Watch later" else "Liked videos"}, ${now.size} in all")
        return on
    }

    /** The Library's row of list [key] (null: empty). */
    fun row(key: String): YtRow? = items(key).takeIf { it.isNotEmpty() }?.let {
        YtRow(if (key == WATCH_LATER) com.lumera.app.os.osEn("Se senare på TV:n", "Watch later on this TV") else com.lumera.app.os.osEn("Gillade videor på TV:n", "Liked videos on this TV"), it.take(40), null, 0)
    }
}
