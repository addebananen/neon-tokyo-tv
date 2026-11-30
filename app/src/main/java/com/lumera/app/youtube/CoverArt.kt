package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** How a YouTube song's title and channel turn into an artist and a track to look up, apart from Android for the tests. */
object CoverRules {
    private val NOISE = Regex(
        """\s*[\(\[][^)\]]*(official|video|audio|lyric|lyrics|visuali[sz]er|music video|mv|hd|4k|remaster(ed)?|live|explicit|clean)[^)\]]*[\)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val FEAT = Regex("""\s+(feat\.?|ft\.?|featuring)\s+.*$""", RegexOption.IGNORE_CASE)
    private val CHANNEL_NOISE = Regex("""\s*(- topic|vevo|official)\s*$""", RegexOption.IGNORE_CASE)

    /** "Artist - Song (Official Video)" by "ArtistVEVO" → ("Artist", "Song"). Null when nothing usable is left. */
    fun query(title: String, channel: String): Pair<String, String>? {
        val clean = NOISE.replace(title, "").replace("|", "-").trim()
        val dash = Regex("""\s+[-–—]\s+""").find(clean)
        val (artist, track) = if (dash != null) {
            clean.substring(0, dash.range.first) to clean.substring(dash.range.last + 1)
        } else {
            CHANNEL_NOISE.replace(channel, "").trim() to clean
        }
        val a = FEAT.replace(artist, "").replace(Regex("""(\s*[,&]|\s+x)\s+.*$"""), "").trim()
        val t = FEAT.replace(track, "").trim().trim('"', '\'')
        if (a.isBlank() || t.isBlank()) return null
        return a to t
    }
}

/**
 * The real cover art for a song, instead of a frame of its video: looked up by artist and title
 * in Deezer's open catalogue (no key needed), once per song, then kept on the TV. A song that
 * isn't found keeps YouTube's picture.
 */
object CoverArt {
    private const val TAG = "CoverArt"
    private const val PREFS = "yt_covers"
    private const val NONE = "-"
    private val memory = LruCache<String, String>(600)
    private val gate = Semaphore(3)
    @Volatile private var context: Context? = null

    fun init(c: Context) {
        context = c.applicationContext
    }

    /** What is known already, without asking anyone: a cover, YouTube's picture (null) when none was found. */
    fun known(v: YtVideo): String? {
        val hit = memory.get(v.id) ?: context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.getString(v.id, null)?.also { memory.put(v.id, it) }
        return hit?.takeIf { it != NONE }
    }

    fun wanted(v: YtVideo): Boolean = v.playable && !v.isLive && v.id.isNotEmpty()

    /** The cover for [v], fetched once; null when there is none. */
    suspend fun find(v: YtVideo): String? {
        if (!wanted(v)) return null
        memory.get(v.id)?.let { return it.takeIf { u -> u != NONE } }
        val c = context ?: return null
        val prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(v.id, null)?.let { memory.put(v.id, it); return it.takeIf { u -> u != NONE } }
        val (artist, track) = CoverRules.query(v.title, v.channel) ?: return remember(prefs, v.id, null)
        val url = gate.withPermit { withContext(Dispatchers.IO) { lookup(artist, track) } }
        return remember(prefs, v.id, url)
    }

    private fun remember(prefs: android.content.SharedPreferences, id: String, url: String?): String? {
        memory.put(id, url ?: NONE)
        prefs.edit().putString(id, url ?: NONE).apply()
        return url
    }

    private fun lookup(artist: String, track: String): String? = runCatching {
        val q = URLEncoder.encode("artist:\"$artist\" track:\"$track\"", "UTF-8")
        val body = get("https://api.deezer.com/search?limit=1&q=$q")
            ?.takeIf { JSONObject(it).optJSONArray("data")?.length() ?: 0 > 0 }
            ?: get("https://api.deezer.com/search?limit=1&q=" + URLEncoder.encode("$artist $track", "UTF-8"))
            ?: return null
        val first = JSONObject(body).optJSONArray("data")?.optJSONObject(0) ?: return null
        // Only a match whose artist is the one asked for: a wrong cover is worse than a video frame
        val found = first.optJSONObject("artist")?.optString("name").orEmpty()
        if (!found.contains(artist, true) && !artist.contains(found, true)) return null
        first.optJSONObject("album")?.optString("cover_big")?.takeIf { it.startsWith("http") }
    }.onFailure { Log.w(TAG, "No cover for $artist – $track: ${it.message}") }.getOrNull()

    private fun get(url: String): String? {
        val conn = URL(url).openConnection() as HttpURLConnection
        return try {
            conn.connectTimeout = 4_000
            conn.readTimeout = 4_000
            if (conn.responseCode != 200) null else conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
