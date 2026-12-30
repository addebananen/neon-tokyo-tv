package com.lumera.app.youtube

import android.content.Context
import android.os.PowerManager
import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * Neon Tokyo OS: channels to be told of when they go live, whatever is on the screen ("Tell me when
 * live" on a channel's page and its card). Looked at every few minutes while the box is awake, one
 * after another, in [YtReminders]' own round (gap critic, 25 Dec: a stream one waits for was found
 * by chance, or on the phone).
 */
internal object YtBells {
    private const val PREFS = "yt_live_bells"
    private const val KEY = "b"
    private const val EVERY_MS = 5 * 60_000L
    const val MAX = 25

    /** [last]: the streams seen on, told of or on already when the bell was set, commas between them (null: not looked at yet). */
    data class Bell(val id: String, val name: String, val last: String?)

    @Volatile private var app: Context? = null
    @Volatile private var cache: List<Bell>? = null
    private var lookedAt = 0L
    val changes = MutableStateFlow(0)

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    @Synchronized private fun all(): List<Bell> {
        cache?.let { return it }
        val ctx = app ?: return emptyList()
        return runCatching {
            val arr = JSONArray(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]")
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { o -> o.optString("id").takeIf { it.startsWith("UC") }?.let { Bell(it, o.optString("n"), if (o.has("l")) o.optString("l") else null) } } }
        }.getOrDefault(emptyList()).also { cache = it }
    }

    @Synchronized private fun save(list: List<Bell>) {
        cache = list
        val arr = JSONArray()
        list.forEach { b -> arr.put(JSONObject().put("id", b.id).put("n", b.name).apply { b.last?.let { put("l", it) } }) }
        app?.let { runCatching { it.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply() } }
    }

    fun none(): Boolean = all().isEmpty()
    fun isSet(id: String?): Boolean = id != null && all().any { it.id == id }

    /** The bell on [id] set or taken off; true: set now, null: [MAX] are set already. */
    @Synchronized fun toggle(id: String, name: String): Boolean? {
        val was = all()
        val on = was.none { it.id == id }
        if (on && was.size >= MAX) return null
        save(if (on) was + Bell(id, name, null) else was.filter { it.id != id })
        changes.value++
        // (the first look comes with the next round: a stream on already then is known, not told of)
        if (on) { lookedAt = 0L; app?.let { YtReminders.watch(it) } }
        Log.i("NeonYouTube", "bells: ${name.take(40)} ${if (on) "is told of when live" else "no longer told of"}, ${all().size} in all")
        return on
    }

    /** What to tell of [bell], with [live] what it streams now, and the bell as it is kept after. */
    internal fun heard(bell: Bell, live: List<YtVideo>): Pair<YtVideo?, Bell> {
        if (live.isEmpty()) return null to (if (bell.last == null) bell.copy(last = "") else bell)
        // (each stream is told of once, several new at once as one; a round-the-clock one that never
        // ends doesn't keep the next from being told of: function critic round 44)
        val known = bell.last?.split(',')?.filter { it.isNotEmpty() }.orEmpty()
        val news = live.filter { it.id !in known }
        if (news.isEmpty()) return null to bell
        return (if (bell.last == null) null else news.first()) to bell.copy(last = (news.map { it.id } + known).distinct().take(12).joinToString(","))
    }

    /** A round of the channels with a bell, when one is due and someone may be there to see it. */
    suspend fun look(ctx: Context) {
        val list = all()
        val now = android.os.SystemClock.elapsedRealtime()
        if (list.isEmpty() || YtGuest.has() || (lookedAt != 0L && now - lookedAt < EVERY_MS)) return
        // (the TCL plays a film and nothing beside it; the round comes after)
        if (!com.lumera.app.os.NeonOs.box && com.lumera.app.overlay.PlaybackSignal.current != null) return
        if (ctx.getSystemService(PowerManager::class.java)?.isInteractive == false || !YtPlayback.onlineNow()) return
        lookedAt = now
        YtEngine.init(ctx, warm = false)
        var on = 0
        for (b in list) {
            val rows = runCatching { withTimeoutOrNull(15_000) { YtEngine.channel(b.id).firstOrNull() } }.getOrNull() ?: continue
            val live = rows.flatMap { it.items }.filter { it.isLive && it.playable && (it.channelId == null || it.channelId == b.id) }
            if (live.isNotEmpty()) on++
            val (tell, after) = heard(b, live)
            synchronized(this) { if (after != b) save(all().map { if (it.id == b.id) after else it }) }
            if (tell != null && isSet(b.id)) {
                Log.i("NeonYouTube", "bells: ${b.name.take(40)} went live, ${tell.id}")
                runCatching { com.lumera.app.os.OsNotices.add(ctx, com.lumera.app.launcher.Glyph.Bell, "${b.name} is live on YouTube", tell.title, key = com.lumera.app.control.NoticeRules.LIVE + tell.id) }
                YtReminders.fired.tryEmit(YtReminders.Fired(YtReminders.Reminder(tell.id, tell.title, b.name, System.currentTimeMillis()), 0L, live = true))
            }
            delay(1_500)
        }
        Log.i("NeonYouTube", "bells: ${list.size} channels looked at, $on live")
    }
}
