package com.lumera.app.youtube

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** A song's words: [synced] lines carry the moment they are sung; plain ones are all at 0. */
data class YtLyrics(val lines: List<Line>, val synced: Boolean, val source: String) {
    data class Line(val atMs: Long, val text: String)
}

/**
 * Finds the words of the song playing. First LRCLIB (an open library of lyrics timed to the
 * music, no key), matched by artist, title and length; then YouTube Music's own lyrics (plain,
 * from LyricFind), which nearly every official song has. Kept in memory per song.
 */
object LyricsFinder {
    private const val TAG = "NeonLyrics"
    private const val UA = "NeonTokyo/1.0 (https://github.com/addebananen/neon-tokyo-tv)"
    private val cache = object : LinkedHashMap<String, YtLyrics?>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, YtLyrics?>?) = size > 200
    }

    private val http: OkHttpClient by lazy {
        com.lumera.app.os.OsNet.builder().connectTimeout(6, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).build()
    }

    /** Neon Tokyo OS: the words for [id] when they are read already. */
    fun ready(id: String): YtLyrics? = if (testNone) null else synchronized(cache) { cache[id] }

    /** The words for [video] (with the title and artist the player shows), or null when none are found. */
    suspend fun find(video: YtVideo, title: String, channel: String): YtLyrics? {
        if (testNone) return null
        synchronized(cache) { if (cache.containsKey(video.id)) return cache[video.id] }
        var failed = 0
        val found = withContext(Dispatchers.IO) {
            fromDisk(video.id)?.let { return@withContext it }
            val q = CoverRules.query(title.ifBlank { video.title }, channel.ifBlank { video.channel })
            val seconds = (video.durationMs / 1000).toInt()
            val lrc = q?.let { (artist, track) -> runCatching { lrclib(artist, track, seconds, video.id) }.onFailure { failed++; Log.w(TAG, "LRCLIB: ${it.message}") }.getOrNull() }
            lrc ?: runCatching { youtubeMusic(video.id) }.onFailure { failed++; Log.w(TAG, "YouTube Music: ${it.message}") }.getOrNull()
        }
        Log.i(TAG, "lyrics ${video.id}: ${found?.let { "${it.lines.size} lines, synced=${it.synced}, ${it.source}" } ?: "none"}")
        // (Neon Tokyo OS: a song whose look-ups both failed on the network is asked again next
        // time, rather than kept as "no lyrics" for the rest of the visit)
        // (and a song where either look-up failed is asked again too, with Try again offered)
        if (found != null || failed == 0 || !com.lumera.app.os.NeonOs.active) synchronized(cache) { cache[video.id] = found }
        if (found != null) toDisk(video.id, found)
        lastUnreached = if (found == null && failed >= 1) video.id else null
        return found
    }

    /**
     * Neon Tokyo OS: the next song's words looked up while this one plays, so Lyrics shows them
     * from its first second (function critic round 18: Lyrics waited on its look-ups each song).
     * Only words found are kept; a miss is asked again when the song itself plays.
     */
    suspend fun prefetch(video: YtVideo) {
        synchronized(cache) { if (cache.containsKey(video.id) || missedLately(video.id)) return }
        var failed = false
        val found = withContext(Dispatchers.IO) {
            fromDisk(video.id)?.let { return@withContext it }
            val q = CoverRules.query(video.title, video.channel)
            val seconds = (video.durationMs / 1000).toInt()
            q?.let { (artist, track) -> runCatching { lrclib(artist, track, seconds, video.id) }.onFailure { failed = true }.getOrNull() }
                ?: runCatching { youtubeMusic(video.id) }.onFailure { failed = true }.getOrNull()
        }
        if (found != null) { synchronized(cache) { if (!cache.containsKey(video.id)) cache[video.id] = found }; toDisk(video.id, found) }
        // (one that couldn't be asked about is asked about again)
        else if (!failed) missed(video.id)
        Log.i(TAG, "lyrics ${video.id}: ${if (found != null) "ready ahead, ${found.lines.size} lines" else "none found ahead"}")
    }

    // --- On the disk ----------------------------------------------------------------------

    /**
     * Neon Tokyo OS: the words kept beside the songs ([YtAhead]), so music that plays on with the
     * net away, or after a restart, has its words too (function critic round 46). None are written
     * for a guest: what they heard goes with them.
     */
    @Volatile private var dir: java.io.File? = null
    private const val KEPT = 300

    fun init(context: android.content.Context) { if (dir == null && com.lumera.app.os.NeonOs.active) dir = java.io.File(context.applicationContext.cacheDir, "yt_words") }

    private fun file(id: String): java.io.File? = dir?.takeIf { id.matches(Regex("[A-Za-z0-9_-]{11}")) }?.let { java.io.File(it, "$id.json") }

    private fun fromDisk(id: String): YtLyrics? = runCatching {
        val f = file(id)?.takeIf { it.isFile } ?: return null
        val o = JSONObject(f.readText())
        val a = o.getJSONArray("l")
        f.setLastModified(System.currentTimeMillis())
        YtLyrics((0 until a.length()).map { i -> a.getJSONArray(i).let { YtLyrics.Line(it.getLong(0), it.getString(1)) } }, o.optBoolean("s"), o.optString("f"))
            .takeIf { it.lines.isNotEmpty() }?.also { Log.i(TAG, "lyrics $id: from the disk") }
    }.getOrNull()

    private suspend fun toDisk(id: String, words: YtLyrics) = withContext(Dispatchers.IO) {
        val f = file(id) ?: return@withContext
        if (f.isFile || YtGuest.has()) return@withContext
        runCatching {
            f.parentFile?.mkdirs()
            val a = JSONArray()
            words.lines.forEach { a.put(JSONArray().put(it.atMs).put(it.text)) }
            val part = java.io.File(f.path + ".part")
            part.writeText(JSONObject().put("s", words.synced).put("f", words.source).put("l", a).toString())
            part.renameTo(f)
            f.parentFile?.listFiles()?.takeIf { it.size > KEPT + 20 }?.sortedBy { it.lastModified() }?.let { l -> l.take(l.size - KEPT).forEach { it.delete() } }
        }.onFailure { Log.w(TAG, "lyrics $id: not kept (${it.message})") }
        Unit
    }

    /** [text] as words are compared: small letters, no marks, no apostrophes, one gap between. */
    internal fun bare(text: String): String = OwnSearch.plain(text.replace(Regex("['\u2019\u2018`]"), ""))

    /** Enough of a line to tell it by: three words and twelve letters. */
    internal fun isLine(ask: String): Boolean = ask.length >= 12 && ask.count { it == ' ' } >= 2

    /** Which of [lines] [ask] ([bare]) is sung in, or begins in when it runs on into the next (-1: none). */
    internal fun lineWith(lines: List<String>, ask: String): Int {
        val l = lines.map { bare(it) }
        l.indexOfFirst { " $ask" in " $it" }.let { if (it >= 0) return it }
        return l.indices.firstOrNull { i -> l[i].isNotEmpty() && i < l.lastIndex && " $ask" in " ${l[i]} ${l.drop(i + 1).firstOrNull { it.isNotEmpty() }.orEmpty()}" } ?: -1
    }

    /**
     * Neon Tokyo OS: the songs heard here in whose words [query] is sung, the latest heard first, each
     * with that line under its name: a song is as often remembered by a line as by what it is called
     * (critic of an evening with music, 26 Dec, round 2). Only the words kept on this box are read.
     */
    suspend fun sung(query: String): List<YtVideo> = withContext(Dispatchers.IO) {
        val ask = bare(query)
        if (!com.lumera.app.os.NeonOs.active || YtGuest.has() || !isLine(ask)) return@withContext emptyList()
        val heard = (MusicListens.all() + MusicDiary.known().asReversed().map { it.song }).associateBy { it.id }
        val out = ArrayList<YtVideo>()
        for (f in dir?.listFiles()?.filter { it.name.removeSuffix(".json") in heard }?.sortedByDescending { it.lastModified() }.orEmpty()) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (out.size >= 6) break
            runCatching {
                val o = JSONObject(f.readText())
                val a = o.getJSONArray("l")
                val lines = (0 until a.length()).map { a.getJSONArray(it).getString(1) }
                val at = lineWith(lines, ask)
                if (at < 0) return@runCatching
                // (words read ahead of a song that was never played are no song heard)
                val song = heard[f.name.removeSuffix(".json")] ?: return@runCatching
                out += song.copy(subtitle = "\u201C${lines[at].trim()}\u201D")
            }
        }
        if (out.isNotEmpty()) Log.i(TAG, "words: ${out.size} songs with what was asked for in them")
        out
    }

    /** The CI's: a song with no words to it. */
    @Volatile internal var testNone = false
    /** The CI's: some line of the words kept here, to look for its song by. */
    internal suspend fun lineForTest(): String? = withContext(Dispatchers.IO) {
        val heard = MusicListens.all().mapTo(HashSet()) { it.id }
        dir?.listFiles()?.filter { it.name.removeSuffix(".json") in heard }?.sortedBy { it.lastModified() }?.firstNotNullOfOrNull { f ->
            runCatching { JSONObject(f.readText()).getJSONArray("l").let { a -> (0 until a.length()).map { a.getJSONArray(it).getString(1) } } }.getOrNull()?.lastOrNull { isLine(bare(it)) }
        }
    }

    /** Not found ahead of time this session: asked once more only as the song itself plays. */
    private val missed = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** A week after, someone may have written them down (gap critic, 25 Dec: a box on for a month never asked again). */
    private const val ASK_AGAIN_MS = 7L * 24 * 3_600_000
    private fun missed(id: String) { if (missed.size > 2_000) missed.clear(); missed[id] = System.currentTimeMillis() }
    private fun missedLately(id: String): Boolean = missed[id]?.let { System.currentTimeMillis() - it < ASK_AGAIN_MS } == true

    /** The songs LRCLIB says have no words at all. */
    private val wordless = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    fun instrumental(id: String?): Boolean = id != null && id in wordless

    /** The song whose last look-up reached neither LRCLIB nor YouTube Music (to offer Try again). */
    @Volatile var lastUnreached: String? = null
        private set

    // --- LRCLIB ---------------------------------------------------------------------------

    private fun lrclib(artist: String, track: String, seconds: Int, id: String): YtLyrics? {
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        // The exact song first (artist, title, and its length within a few seconds) ...
        val exact = get("https://lrclib.net/api/get?artist_name=${enc(artist)}&track_name=${enc(track)}" + if (seconds > 0) "&duration=$seconds" else "")
            ?.let { runCatching { JSONObject(it) }.getOrNull() }
        // (Neon Tokyo OS: timed words end the search, plain ones are kept while it is asked whether
        // someone timed the same song; critic of an evening with music, 26 Dec)
        val plain = exact?.let { fromLrclib(it) }
        if (plain != null && (plain.synced || !com.lumera.app.os.NeonOs.active)) return plain
        if (exact?.optBoolean("instrumental") == true && com.lumera.app.os.NeonOs.active) { wordless.add(id); return null }
        // ... then a search, taking a timed one whose length fits before a plain one
        val list = get("https://lrclib.net/api/search?artist_name=${enc(artist)}&track_name=${enc(track)}")
            ?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return plain
        val items = (0 until list.length()).mapNotNull { list.optJSONObject(it) }
            .filter { o -> seconds <= 0 || o.optDouble("duration", 0.0).let { d -> d <= 0 || kotlin.math.abs(d - seconds) <= 4 } }
        val best = items.firstOrNull { !it.optString("syncedLyrics").isNullOrBlankJson() } ?: items.firstOrNull { !it.optString("plainLyrics").isNullOrBlankJson() }
        return best?.let { fromLrclib(it) }?.takeIf { plain == null || it.synced } ?: plain
    }

    private fun String?.isNullOrBlankJson() = this == null || isBlank() || this == "null"

    private fun fromLrclib(o: JSONObject): YtLyrics? {
        if (o.optBoolean("instrumental")) return null
        val synced = o.optString("syncedLyrics").takeUnless { it.isNullOrBlankJson() }
        if (synced != null) parseLrc(synced).takeIf { it.isNotEmpty() }?.let { return YtLyrics(it, true, "LRCLIB") }
        val plain = o.optString("plainLyrics").takeUnless { it.isNullOrBlankJson() } ?: return null
        return plainLines(plain)?.let { YtLyrics(it, false, "LRCLIB") }
    }

    private val STAMP = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")

    /** "[01:02.34] words" lines, a line with several stamps sung several times; sorted by time. */
    fun parseLrc(lrc: String): List<YtLyrics.Line> = lrc.lineSequence().flatMap { raw ->
        val stamps = STAMP.findAll(raw).toList()
        if (stamps.isEmpty()) return@flatMap emptySequence()
        val text = raw.substring(stamps.last().range.last + 1).trim()
        stamps.asSequence().map { m ->
            val frac = m.groupValues[3]
            val ms = when (frac.length) { 0 -> 0L; 1 -> frac.toLong() * 100; 2 -> frac.toLong() * 10; else -> frac.take(3).toLong() }
            YtLyrics.Line(m.groupValues[1].toLong() * 60_000 + m.groupValues[2].toLong() * 1000 + ms, text)
        }
    }.sortedBy { it.atMs }.toList()
        // an empty first line is the intro; empty lines later are pauses and stay as breathing room
        .dropWhile { it.text.isBlank() }

    private fun plainLines(text: String): List<YtLyrics.Line>? =
        text.lines().map { YtLyrics.Line(0, it.trim()) }.dropWhile { it.text.isBlank() }.dropLastWhile { it.text.isBlank() }.takeIf { it.isNotEmpty() }

    // --- YouTube Music ----------------------------------------------------------------------

    /**
     * The web player's client. Neon Tokyo OS: a recent version, as the web page sends (a fixed old
     * one is refused in time), and English, the OS's language.
     */
    private val CONTEXT: JSONObject
        get() = if (com.lumera.app.os.NeonOs.active) {
            val version = "1." + java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date(System.currentTimeMillis() - 4 * 86_400_000L)) + ".01.00"
            JSONObject().put("client", JSONObject().put("clientName", "WEB_REMIX").put("clientVersion", version).put("hl", "en").put("gl", java.util.Locale.getDefault().country.takeIf { it.length == 2 } ?: "SE"))
        } else JSONObject().put("client", JSONObject().put("clientName", "WEB_REMIX").put("clientVersion", "1.20241127.01.00").put("hl", "sv").put("gl", "SE"))

    /** YouTube Music's lyrics tab: the song's "next" page names a lyrics page, whose shelf holds the words. */
    private fun youtubeMusic(videoId: String): YtLyrics? {
        val next = post("https://music.youtube.com/youtubei/v1/next?prettyPrint=false", JSONObject().put("context", CONTEXT).put("videoId", videoId)) ?: return null
        val browseId = findString(next, "browseId") { it.startsWith("MPLYt") } ?: return null
        val page = post("https://music.youtube.com/youtubei/v1/browse?prettyPrint=false", JSONObject().put("context", CONTEXT).put("browseId", browseId)) ?: return null
        val shelf = findObject(page, "musicDescriptionShelfRenderer") ?: return null
        val words = runsText(shelf.optJSONObject("description")) ?: return null
        val source = runsText(shelf.optJSONObject("footer"))?.trim()?.takeIf { it.isNotEmpty() } ?: "YouTube Music"
        return plainLines(words)?.let { YtLyrics(it, false, source.removePrefix("Source: ").removePrefix("Källa: ")) }
    }

    private fun runsText(o: JSONObject?): String? {
        val runs = o?.optJSONArray("runs") ?: return null
        return (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.optString("text").orEmpty() }.takeIf { it.isNotBlank() }
    }

    private fun findString(node: Any?, key: String, ok: (String) -> Boolean): String? = when (node) {
        is JSONObject -> {
            node.optString(key, "").takeIf { node.has(key) && ok(it) }
                ?: node.keys().asSequence().firstNotNullOfOrNull { k -> findString(node.opt(k), key, ok) }
        }
        is JSONArray -> (0 until node.length()).firstNotNullOfOrNull { findString(node.opt(it), key, ok) }
        else -> null
    }

    private fun findObject(node: Any?, key: String): JSONObject? = when (node) {
        is JSONObject -> node.optJSONObject(key) ?: node.keys().asSequence().firstNotNullOfOrNull { k -> findObject(node.opt(k), key) }
        is JSONArray -> (0 until node.length()).firstNotNullOfOrNull { findObject(node.opt(it), key) }
        else -> null
    }

    // --- HTTP -----------------------------------------------------------------------------

    private fun get(url: String): String? =
        http.newCall(Request.Builder().url(url).header("User-Agent", UA).build()).execute().use { r ->
            // (Neon Tokyo OS: a server's error is a failed look-up, to try again, not "no lyrics"; only
            // a 404 says there are none: function critic round 6)
            if (!r.isSuccessful && r.code != 404 && com.lumera.app.os.NeonOs.active) throw java.io.IOException("HTTP ${r.code}")
            if (r.isSuccessful) r.body?.string() else null
        }

    private fun post(url: String, body: JSONObject): JSONObject? =
        http.newCall(
            Request.Builder().url(url)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36")
                .header("Origin", "https://music.youtube.com")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
        ).execute().use { r ->
            if (!r.isSuccessful && com.lumera.app.os.NeonOs.active) throw java.io.IOException("HTTP ${r.code}")
            if (r.isSuccessful) r.body?.string()?.let { runCatching { JSONObject(it) }.getOrNull() } else null
        }
}
