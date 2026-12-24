package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import com.lumera.app.os.osEn
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
    private const val MAX = 60

    data class Followed(val id: String, val name: String, val thumb: String?)

    @Volatile private var app: Context? = null
    @Volatile private var cache: List<Followed>? = null
    /** Goes up with each follow or unfollow, for the screens that show them. */
    val changes = kotlinx.coroutines.flow.MutableStateFlow(0)

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    /** The channels followed here, newest first. */
    fun all(): List<Followed> {
        cache?.let { return it }
        val ctx = app ?: return emptyList()
        val list = runCatching {
            val arr = JSONArray(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]")
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").takeIf { it.startsWith("UC") } ?: return@mapNotNull null
                Followed(id, o.optString("n").ifBlank { id }, o.optString("th").takeIf { it.isNotBlank() })
            }
        }.getOrDefault(emptyList())
        cache = list
        return list
    }

    fun isFollowed(id: String?): Boolean = id != null && all().any { it.id == id }

    /** [id] followed here, or let go when it already is; true: followed now, null: not a channel that can be followed. */
    @Synchronized fun toggle(id: String, name: String, thumb: String?): Boolean? {
        val ctx = app ?: return null
        if (!id.startsWith("UC")) return null
        val was = all()
        val on = was.none { it.id == id }
        val now = if (on) (listOf(Followed(id, name.ifBlank { id }, thumb)) + was).take(MAX) else was.filter { it.id != id }
        cache = now
        val arr = JSONArray()
        now.forEach { f -> arr.put(JSONObject().put("id", f.id).put("n", f.name).put("th", f.thumb.orEmpty())) }
        runCatching { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply() }
        changes.value = changes.value + 1
        Log.i("NeonYouTube", "follows: ${name.take(40)} ${if (on) "followed" else "let go"} on this TV, ${now.size} in all")
        return on
    }

    /**
     * The Subscriptions tab's rows signed out: the channels followed here, then their newest
     * videos, newest of each first, round and round (empty: none followed).
     */
    suspend fun rows(): List<YtRow> = coroutineScope {
        val follows = all()
        if (follows.isEmpty()) return@coroutineScope emptyList()
        val channels = YtRow(
            osEn("Följs på TV:n", "Followed on this TV"),
            follows.map { f ->
                YtVideo(
                    id = f.id, title = f.name, subtitle = "", channel = f.name, channelId = f.id, thumb = f.thumb,
                    durationMs = 0, badge = null, watchedPercent = 0, isLive = false, isUpcoming = false, isShorts = false,
                    kind = YtVideo.Kind.Channel, playlistId = null, playlistIndex = -1, raw = null
                )
            },
            null, 0
        )
        val feeds = follows.take(20).map { f -> async { runCatching { YtEngine.channelUploads(f.id) }.getOrNull()?.items.orEmpty().filter { !it.isShorts }.take(6) } }.awaitAll()
        val mixed = buildList {
            for (i in 0 until 6) feeds.forEach { it.getOrNull(i)?.let { v -> add(v) } }
        }.distinctBy { it.id }
        Log.i("NeonYouTube", "follows: ${mixed.size} videos from ${follows.size} channels followed on this TV")
        val chunks = mixed.chunked(6).mapIndexed { i, part -> YtRow(if (i == 0) osEn("Senaste från kanalerna du följer", "Latest from channels you follow") else "", part, null, 0) }
        listOf(channels) + chunks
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

    data class Reminder(val id: String, val title: String, val channel: String, val at: Long)

    @Volatile private var app: Context? = null
    @Volatile private var cache: List<Reminder>? = null
    val changes = kotlinx.coroutines.flow.MutableStateFlow(0)

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    private fun all(): List<Reminder> {
        cache?.let { return it }
        val ctx = app ?: return emptyList()
        val list = runCatching {
            val arr = JSONArray(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]")
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").takeIf { it.length == 11 } ?: return@mapNotNull null
                Reminder(id, o.optString("t"), o.optString("c"), o.optLong("at"))
            }
        }.getOrDefault(emptyList())
        cache = list
        return list
    }

    private fun save(list: List<Reminder>) {
        val ctx = app ?: return
        cache = list
        val arr = JSONArray()
        list.forEach { r -> arr.put(JSONObject().put("id", r.id).put("t", r.title).put("c", r.channel).put("at", r.at)) }
        runCatching { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply() }
        changes.value = changes.value + 1
    }

    fun isSet(id: String?): Boolean = id != null && all().any { it.id == id }

    /** A reminder for [video], starting at [at], set or taken back; true: set now. */
    @Synchronized fun toggle(video: YtVideo, at: Long): Boolean {
        val was = all()
        val on = was.none { it.id == video.id }
        save(if (on) (was + Reminder(video.id, video.title, video.channel, at)).takeLast(30) else was.filter { it.id != video.id })
        Log.i("NeonYouTube", "reminder for ${video.id}: ${if (on) "set" else "taken back"}")
        return on
    }

    /** The reminders whose start has come (within the last six hours), taken out as they are handed over. */
    @Synchronized fun due(now: Long = System.currentTimeMillis()): List<Reminder> {
        val was = all()
        val (ready, rest) = was.partition { it.at <= now + 30_000L }
        if (ready.isEmpty()) return emptyList()
        save(rest)
        return ready.filter { now - it.at < 6 * 3_600_000L }
    }
}
