package com.lumera.app.remote_input.phone

import android.content.Context
import android.util.Log
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Neon Tokyo OS: what the phone's Search tab shows as you type, so the phone picks and the TV
 * opens it, the way the Apple TV Remote's search does. Three kinds, asked side by side:
 *
 * - the TV's apps that fit the words ([com.lumera.app.os.OneSearch], one slip forgiven);
 * - films and series from Cinemeta's search, with a poster the phone can load (wsrv.nl's copy:
 *   the home network may not reach the poster host itself);
 * - YouTube's videos about the words, from the box's own YouTube engine;
 * - the household's live channels whose name fits, with what is on them now.
 *
 * A pick goes back as a link through /api/search ("stremio:///detail/movie/tt…" opens the
 * title's page, "https://youtu.be/…" plays), or as /api/open for an app, so nothing new opens
 * anything on the TV.
 */
internal object PhoneFind {
    private const val TAG = "PhoneFind"
    private const val CINEMETA = "https://v3-cinemeta.strem.io"

    fun find(context: Context, query: String, local: Boolean = false): JsonObject {
        val q = query.trim().take(120)
        val out = JsonObject().apply { addProperty("q", q) }
        if (q.length < 2) return out
        // (what the box knows itself, at once: the phone shows the app or game while Cinemeta and
        // YouTube still answer, then asks for the rest; "netf" waited up to 7 s for YouTube, fc4)
        if (local) {
            out.addProperty("local", true)
            out.add("apps", apps(context, q))
            out.add("games", games(context, q))
            out.add("channels", channels(context, q))
            out.add("shows", shows(q, out.getAsJsonArray("channels")))
            return out
        }
        val started = System.currentTimeMillis()
        runBlocking(Dispatchers.IO) {
            val films = async { withTimeoutOrNull(6_000) { titles(q) } }
            val tube = async { if (q.length >= 3) withTimeoutOrNull(7_000) { videos(context, q) } else null }
            out.add("apps", apps(context, q))
            // (the games too, as the TV's own search has them: one search for everything)
            out.add("games", games(context, q))
            out.add("channels", channels(context, q))
            out.add("shows", shows(q, out.getAsJsonArray("channels")))
            out.add("titles", films.await() ?: JsonArray())
            out.add("videos", tube.await() ?: JsonArray())
        }
        Log.i(TAG, "\"$q\": ${out.getAsJsonArray("apps").size()} apps, ${out.getAsJsonArray("games").size()} games, ${out.getAsJsonArray("titles").size()} titles, " +
            "${out.getAsJsonArray("channels").size()} channels, ${out.getAsJsonArray("videos").size()} videos in ${System.currentTimeMillis() - started} ms")
        return out
    }

    /** The PC's and the classic games, read again at most every 10 minutes (a phone asks at every letter). */
    @Volatile private var gamesKept: Pair<Long, List<com.lumera.app.launcher.AnyGame>>? = null

    fun allGames(context: Context): List<com.lumera.app.launcher.AnyGame> {
        val now = System.currentTimeMillis()
        gamesKept?.let { (at, list) -> if (now - at < 10 * 60_000L) return list }
        val list = runCatching {
            val pc = com.lumera.app.os.PcLibrary.load(context, freshMs = 30 * 60_000L)
            val classic = com.lumera.app.os.RetroLibrary.load(context, freshMs = 30 * 60_000L)
            com.lumera.app.launcher.allGames(pc, classic, emptyList()).filter { !(it.pc?.isFrontEnd ?: false) }
        }.getOrDefault(emptyList())
        gamesKept = now to list
        return list
    }

    private fun games(context: Context, q: String): JsonArray = JsonArray().apply {
        com.lumera.app.os.OneSearch.best(allGames(context), q, most = 4) { it.title }.forEach { g ->
            add(JsonObject().apply {
                addProperty("key", g.key)
                addProperty("title", g.title)
                addProperty("where", g.group)
                addProperty("pc", g.pc != null)
            })
        }
    }

    /** Loads the channels once in the background (a big service takes seconds; a letter never waits for it). */
    private val loader = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    @Volatile private var loading = false

    /**
     * The live channels whose name fits, four at most, as the TV's own search finds them, with
     * the programme on now from the guide. None while they are still being read (the next letter
     * has them). The logo is the service's own address: the phone is on the same network.
     */
    private fun liveChannels(): List<com.lumera.app.livetv.IptvChannel> = when (val s = com.lumera.app.livetv.LiveTv.state.value) {
        is com.lumera.app.livetv.LiveTv.State.Ready -> s.channels
        is com.lumera.app.livetv.LiveTv.State.Failed -> s.channels
        else -> emptyList()
    }

    /**
     * "On TV": the programmes on now or in the next 12 hours whose name fits ("hockey", a series),
     * four at most, as the TV's own search finds them; what is on now on a channel [listed] already
     * says is left out. Each says its channel and times, and whether a reminder is set for it.
     */
    private fun shows(q: String, listed: JsonArray): JsonArray {
        val list = liveChannels()
        if (list.isEmpty()) return JsonArray()
        val now = System.currentTimeMillis()
        val ids = listed.mapNotNull { (it as? JsonObject)?.get("id")?.asString }.toSet()
        return JsonArray().apply {
            com.lumera.app.ui.search.osProgrammeHits(list, com.lumera.app.livetv.LiveTv.guide.value, q, now, most = 6)
                .filterNot { (c, p) -> c.id in ids && p.isOn(now) }
                .take(4)
                .forEach { (c, p) ->
                    add(JsonObject().apply {
                        addProperty("id", c.id)
                        addProperty("channel", c.name)
                        addProperty("title", p.title)
                        addProperty("start", p.start)
                        addProperty("stop", p.stop)
                        addProperty("on", p.isOn(now))
                        addProperty("reminded", com.lumera.app.livetv.LiveReminders.has(c.id, p.start))
                    })
                }
        }
    }

    private fun channels(context: Context, q: String): JsonArray {
        val live = com.lumera.app.livetv.LiveTv
        if (live.source(context) == null) return JsonArray()
        val list = liveChannels()
        // (the guide is let go of when nothing shows it: asked for, it comes back from its file)
        if (list.isEmpty() || live.guideLetGo) {
            if (!loading) {
                loading = true
                loader.launch { try { runCatching { live.load(context) } } finally { loading = false } }
            }
            if (list.isEmpty()) return JsonArray()
        }
        val guide = live.guide.value
        val now = System.currentTimeMillis()
        return JsonArray().apply {
            com.lumera.app.os.OneSearch.best(list, q, most = 4) { it.name }.forEach { c ->
                add(JsonObject().apply {
                    addProperty("id", c.id)
                    addProperty("name", c.name)
                    guide[c.epgId]?.firstOrNull { it.isOn(now) }?.title?.let { addProperty("now", it) }
                    if (c.logo.startsWith("http")) addProperty("logo", c.logo)
                })
            }
        }
    }

    private fun apps(context: Context, q: String): JsonArray {
        val all = RemoteActions.apps(context).mapNotNull { it as? JsonObject }
        return JsonArray().apply {
            com.lumera.app.os.OneSearch.best(all, q, most = 4) { it.get("label")?.asString.orEmpty() }.forEach { add(it) }
        }
    }

    /** Films and series taken in turn, eight at most, the ones with a poster. */
    private suspend fun titles(q: String): JsonArray = kotlinx.coroutines.coroutineScope {
        val films = async { search("movie", q) }
        val series = async { search("series", q) }
        val a = films.await()
        val b = series.await()
        JsonArray().apply {
            var n = 0
            for (i in 0 until maxOf(a.size, b.size)) {
                if (i < a.size && n < 8) { add(a[i]); n++ }
                if (i < b.size && n < 8) { add(b[i]); n++ }
            }
        }
    }

    private fun search(type: String, q: String): List<JsonObject> = runCatching {
        val url = com.lumera.app.data.repository.CatalogUrls.catalog(
            CINEMETA, type, "top", "search=" + URLEncoder.encode(q, "UTF-8").replace("+", "%20")
        )
        val metas = JSONObject(get(url)).optJSONArray("metas") ?: return@runCatching emptyList()
        (0 until metas.length()).mapNotNull { i ->
            val m = metas.optJSONObject(i) ?: return@mapNotNull null
            val id = m.optString("imdb_id").ifBlank { m.optString("id") }
            val name = m.optString("name")
            if (!id.startsWith("tt") || name.isBlank()) return@mapNotNull null
            JsonObject().apply {
                addProperty("id", id)
                addProperty("type", if (type == "series") "series" else "movie")
                addProperty("name", name)
                addProperty("year", m.optString("releaseInfo").ifBlank { m.optString("year") }.replace("-", "–").trimEnd('–', ' '))
                addProperty("poster", "https://wsrv.nl/?url=" + URLEncoder.encode("images.metahub.space/poster/small/$id/img", "UTF-8") + "&w=200&output=jpg")
                // (a Stremio link says film or series itself, so the TV opens the page at once: an
                // IMDb link made it ask Cinemeta again, up to two calls, and the phone's 8 s ran
                // out while the TV still opened it, or a series opened as a film; function critic)
                addProperty("link", "stremio:///detail/${if (type == "series") "series" else "movie"}/$id")
            }
        }.take(8)
    }.onFailure { Log.w(TAG, "$type: ${it.message}") }.getOrDefault(emptyList())

    private suspend fun videos(context: Context, q: String): JsonArray {
        com.lumera.app.youtube.YtEngine.init(context, warm = false)
        val rows = withTimeoutOrNull(6_500) { com.lumera.app.youtube.YtEngine.search(q).first { it.isNotEmpty() } }.orEmpty()
        val words = q.lowercase().split(Regex("\\s+")).filter { it.length >= 3 }.ifEmpty { listOf(q.lowercase()) }
        return JsonArray().apply {
            rows.flatMap { it.items }
                .filter { it.playable && !it.isShorts && !it.isUpcoming }
                .filter { v -> (v.title + " " + v.channel).lowercase().let { hay -> words.any { it in hay } } }
                .distinctBy { it.id }
                .take(6)
                .forEach { v ->
                    add(JsonObject().apply {
                        addProperty("id", v.id)
                        addProperty("title", v.title)
                        addProperty("channel", v.channel)
                        addProperty("thumb", v.thumb)
                        addProperty("length", if (v.isLive) "LIVE" else length(v.durationMs))
                        addProperty("link", "https://youtu.be/${v.id}")
                    })
                }
        }
    }

    private fun length(ms: Long): String {
        if (ms <= 0) return ""
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 4000
        c.readTimeout = 5000
        return try { c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
    }
}
