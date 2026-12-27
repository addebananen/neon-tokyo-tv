package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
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

    /**
     * A song's name (or artist) as it was already known, kept when YouTube's answer is only the
     * upload's longer form of it ("Queen – Bohemian Rhapsody (Official Video)" for "Bohemian
     * Rhapsody", "Queen Official" for "Queen"); otherwise the answer (round 21: the Now Playing
     * page turned the song back into its upload's title).
     */
    fun keepSong(known: String, answer: String?): String {
        val a = answer?.trim().orEmpty()
        if (a.isEmpty()) return known
        val k = known.trim()
        if (k.isNotEmpty() && a.length > k.length && a.contains(k, ignoreCase = true)) return known
        return a
    }

    /** "Artist - Song (Official Video)" by "ArtistVEVO" → ("Artist", "Song"). Null when nothing usable is left. */
    fun query(title: String, channel: String): Pair<String, String>? {
        val (artist, track) = split(title, channel) ?: return null
        val a = lead(artist)
        if (a.isBlank()) return null
        return a to track
    }

    /**
     * The song's whole artist as its title or channel names it, a duo's or band's whole name
     * ("Hall & Oates", "Earth, Wind & Fire") where [query] keeps only the first name: the cover
     * is asked by the whole name first (function critic round 22).
     */
    fun fullArtist(title: String, channel: String): String? = split(title, channel)?.first

    /** What a record's own title says after a dash of which take it is ("Paper Lanterns - Remastered 2011"): no song's name. */
    private val TAKE = Regex(
        """^(?:(?:19|20)\d{2}\s+)?(?:(?:digital(?:ly)?\s+)?remaster(?:ed)?(?:\s+(?:19|20)\d{2})?(?:\s+version)?|live(?:\s+(?:at|in|from|on)\b.*|\s+(?:version|session)|\s+(?:19|20)\d{2})?|from\s+["\u201C\u2018'].*|""" +
            """(?:mono|stereo|demo|acoustic|instrumental|unplugged|original|extended|alternate|single|album|radio|bonus)(?:\s+(?:version|mix|edit|take|track|session))?|(?:[\p{L}\d'\u2019.&]+\s+){0,4}(?:remix|edit|mix|version|session))\s*$""",
        RegexOption.IGNORE_CASE
    )

    private fun split(title: String, channel: String): Pair<String, String>? {
        val clean = NOISE.replace(title, "").replace("|", "-").trim().let { t ->
            // (the take left off, the song before it is what is looked for and shown: "Paper Lanterns -
            // Live" stood in the queue as the song "Live" by Paper Lanterns)
            val at = Regex("""\s+[-–—]\s+""").findAll(t).lastOrNull() ?: return@let t
            // (never the song itself where the artist stands before the one dash there is: a song may
            // well be called "Live" or "Original")
            val head = t.substring(0, at.range.first).trim()
            val whose = CHANNEL_NOISE.replace(channel.substringBefore('\u2022').substringBefore('\u00B7').trim(), "").trim()
            if (com.lumera.app.os.NeonOs.active && !head.equals(whose, ignoreCase = true) && TAKE.containsMatchIn(t.substring(at.range.last + 1))) head else t
        }
        val dash = Regex("""\s+[-–—]\s+""").find(clean)
        val (artist, track) = if (dash != null) {
            clean.substring(0, dash.range.first) to clean.substring(dash.range.last + 1)
        } else {
            // The channel can come as a whole line ("Shakira • @Shakira • Shakira"): its first part is the artist
            CHANNEL_NOISE.replace(channel.substringBefore('•').substringBefore('·').trim(), "").trim() to clean
        }
        val a = FEAT.replace(artist, "").trim()
        val t = FEAT.replace(track, "").trim().let { if (com.lumera.app.os.NeonOs.active) unquoted(it) else it.trim('"', '\'') }
        if (a.isBlank() || t.isBlank()) return null
        return a to t
    }

    /** [name] out of its quotation marks when it stands in a pair of them; an apostrophe it begins or ends with is its own ("'39"). */
    internal fun unquoted(name: String): String = name.trim('"').trim().let { n ->
        if (n.length > 2 && n.first() == '\'' && n.last() == '\'') n.substring(1, n.length - 1).trim() else n
    }

    /**
     * Whether a catalogue's artist names the [lead] as one of its own words: "Daryl Hall & John
     * Oates" for "Hall" (asked as "Hall & Oates"); never David Bowie for "Queen".
     */
    fun namesLead(found: String, lead: String): Boolean {
        val words = found.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.toSet()
        val want = lead.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        return want.isNotEmpty() && words.containsAll(want)
    }

    /**
     * Whether a catalogue's artist names every one of [asked]'s artists: "Daryl Hall & John Oates"
     * for "Hall & Oates", never "Paul Simon" for "Simon & Garfunkel" (function critic round 23: the
     * lead alone let a solo record's cover win).
     */
    fun namesAll(found: String, asked: String): Boolean {
        fun words(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        val have = words(found).toSet()
        val parts = asked.split(Regex("""\s*[,&/×+]\s*|\s+(?:x|with|vs\.?|and)\s+""", RegexOption.IGNORE_CASE)).map { words(it) }.filter { it.isNotEmpty() }
        return parts.isNotEmpty() && parts.all { have.containsAll(it) }
    }

    /**
     * The first of several artists: "Queen and David Bowie", "Queen & David Bowie", "A x B",
     * "A with B", "A / B", "A × B" → the first. "and" splits only before a name ("Simon and
     * Garfunkel", not "Florence and the Machine"). Function critic round 21: the whole duet's
     * name matched David Bowie's own records loosely and gave Under Pressure his box set's cover.
     */
    fun lead(artist: String): String =
        artist.replace(Regex("""(\s*[,&/×+]|\s+(x|with|vs\.?)|\s+and(?=\s+\p{Lu}))\s+.*$"""), "").trim()

    internal fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** A song's name bare, for comparing: its upload's words ("(Official Video)") and featured artists gone, letters and digits only. */
    fun plainTitle(title: String): String = norm(FEAT.replace(NOISE.replace(title, ""), ""))

    /** The words that make a song another take of itself: those two are not the same song to a guest who wants one of them. */
    private val OTHER_TAKE = Regex("""\b(live|acoustic|akustisk|remix|instrumental|karaoke|cover|demo|unplugged|session|reprise|nightcore|slowed|sped)\b""", RegexOption.IGNORE_CASE)

    /** A song by what it is, whichever upload: its bare name with the take it says it is, and its first artist (null: neither can be told). */
    fun songKey(title: String, channel: String): Pair<String, String>? {
        val (artist, song) = query(title, channel) ?: return null
        val bare = plainTitle(song).ifEmpty { return null }
        return (bare + OTHER_TAKE.findAll(title).map { it.value.lowercase() }.toSortedSet().joinToString("") { "|$it" }) to artist
    }

    /** Whether the two are one song, a video of it and the record's own for one: the same name and take, by the same artist. */
    fun sameSong(title: String, channel: String, other: String, otherChannel: String): Boolean {
        val a = songKey(title, channel) ?: return false
        val b = songKey(other, otherChannel) ?: return false
        return a.first == b.first && (namesLead(b.second, a.second) || namesLead(a.second, b.second))
    }

    /**
     * Whether a catalogue's artist is the song's [lead] artist: the same, or a name that begins
     * with it ("Simon & Garfunkel" for "Simon"). Not the other way round: "Queen and David Bowie"
     * holds "David Bowie" too, and his records are not the duet's.
     */
    fun sameArtist(found: String, lead: String): Boolean {
        val f = norm(found); val l = norm(lead)
        return f.isNotEmpty() && l.isNotEmpty() && (f == l || f.startsWith(l))
    }

    /** A compilation, box set or anthology, or a record of several years: not the song's own record. */
    val COMPILATION = Regex(
        """\b(greatest hits|best of|the best|collection|anthology|essentials?|box set|boxset|the hits|hits of|gold|platinum|now that'?s what|singles|retrospective)\b|[\[(]?\b(19|20)\d\d\s*[-–—]\s*(19|20)?\d\d\b""",
        RegexOption.IGNORE_CASE
    )
}

/**
 * The real cover art for a song, instead of a frame of its video: looked up by artist and title
 * in Deezer's open catalogue (no key needed), once per song, then kept on the TV. A song that
 * isn't found keeps YouTube's picture.
 *
 * Kept in one small file read once off the main thread (at most [KEEP] songs, the oldest go
 * first). Lookups run in a scope of their own, one at a time with a short gap, so a card that
 * scrolls away doesn't throw away an answer already on its way and Deezer's limit is never hit.
 * Only a real "no such song" is remembered as none; a dropped connection or a busy server is
 * tried again later.
 */
object CoverArt {
    private const val TAG = "CoverArt"
    private val FILE = if (com.lumera.app.os.NeonOs.active) "yt_covers-4.json" else "yt_covers.json"
    // (Neon Tokyo OS: a file of its own since covers are matched by length too: the loose matches
    // kept before, a live album's for a studio song, are not read again; function critic round 19)
    private const val NONE = "-"
    private const val KEEP = 4_000
    private const val GAP_MS = 180L
    private const val RETRY_MS = 10 * 60_000L

    private val known = object : LinkedHashMap<String, String>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > KEEP
    }
    private val failedAt = HashMap<String, Long>()
    private val inflight = HashMap<String, kotlinx.coroutines.Deferred<String?>>()
    /** How many cards on screen wait for each song: one that scrolled away gives its turn up. */
    private val waiting = HashMap<String, Int>()
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private val turn = kotlinx.coroutines.sync.Mutex()
    private var lastAsk = 0L
    @Volatile private var file: java.io.File? = null
    @Volatile private var loaded = false
    private var saveJob: kotlinx.coroutines.Job? = null

    @Volatile private var started = false

    fun init(c: Context) {
        if (started) return
        started = true
        val app = c.applicationContext
        // (the files folder itself asked for off the main thread too: getFilesDir touches the disk,
        // which StrictMode caught in YouTube's start; speed critic round 12)
        scope.launch {
            file = java.io.File(app.filesDir, FILE)
            // (the covers picked by the earlier rules, some of them a live record's, let go)
            if (com.lumera.app.os.NeonOs.active) runCatching { listOf("yt_covers-2.json", "yt_covers-3.json").forEach { java.io.File(app.filesDir, it).delete() } }
            runCatching {
                val f = file ?: return@runCatching
                if (f.exists()) {
                    val o = JSONObject(f.readText())
                    // (none found is kept with its day, a month: a new song's cover comes later than
                    // the song, and was never looked for again; resilience critic, 25 Dec)
                    if (com.lumera.app.os.NeonOs.active) synchronized(known) { o.keys().forEach { k -> told(o.optString(k), today())?.let { known[k] = it; if (it == NONE) noneOn[k] = o.optString(k).drop(1).toLongOrNull() ?: today() } } }
                    else synchronized(known) { o.keys().forEach { k -> known[k] = o.optString(k) } }
                }
            }.onFailure { Log.w(TAG, "Covers file unreadable, starting over: ${it.message}") }
            loaded = true
        }
    }

    /** What is known already, from memory only (never a disk read on the main thread): a cover, or null. */
    fun known(v: YtVideo): String? = synchronized(known) { known[v.id] }?.takeIf { it != NONE }

    fun wanted(v: YtVideo): Boolean = v.playable && !v.isLive && v.id.isNotEmpty()

    /**
     * Neon Tokyo OS: a cover YouTube Music gave with the song (its album's square picture): kept
     * in memory for this visit so no lookup guesses it. Over one a lookup found before too, in the OS:
     * the sleeve and the album's name beside it come from one place (critic of an evening with music,
     * round 2).
     */
    fun given(id: String, url: String) {
        synchronized(known) {
            val had = known[id]
            if (had == null || had == NONE || com.lumera.app.os.NeonOs.active && url.contains("googleusercontent.com") && !had.contains("googleusercontent.com")) known[id] = url
        }
    }

    /** The cover for [v], looked up once; null when there is none (or none yet). */
    suspend fun find(v: YtVideo): String? {
        if (!wanted(v)) return null
        synchronized(known) { known[v.id] }?.let { return it.takeIf { u -> u != NONE } }
        // Counted before the lookup can start, so it never sees nobody waiting for it
        synchronized(waiting) { waiting[v.id] = (waiting[v.id] ?: 0) + 1 }
        return try {
            val job = synchronized(inflight) {
                inflight[v.id] ?: scope.async { lookupOnce(v) }.also { d ->
                    inflight[v.id] = d
                    d.invokeOnCompletion { synchronized(inflight) { inflight.remove(v.id) } }
                }
            }
            job.await()
        } finally {
            synchronized(waiting) { waiting[v.id]?.let { n -> if (n <= 1) waiting.remove(v.id) else waiting[v.id] = n - 1 } }
        }
    }

    private suspend fun lookupOnce(v: YtVideo): String? {
        if (!started) return null
        // The file first: a cover found on an earlier day is there without asking anyone
        while (!loaded) kotlinx.coroutines.delay(50)
        synchronized(known) { known[v.id] }?.let { return it.takeIf { u -> u != NONE } }
        val failed = synchronized(failedAt) { failedAt[v.id] }
        if (failed != null && System.currentTimeMillis() - failed < RETRY_MS) return null
        val (artist, track) = CoverRules.query(v.title, v.channel) ?: run { keep(v.id, NONE); return null }
        val answer = turn.withLock {
            // Its card scrolled away while it waited: the songs on screen go first, this one is
            // asked again when its card comes back
            if (synchronized(waiting) { waiting[v.id] ?: 0 } == 0) return@withLock Answer.Skipped
            val wait = lastAsk + GAP_MS - System.currentTimeMillis()
            if (wait > 0) kotlinx.coroutines.delay(wait)
            lastAsk = System.currentTimeMillis()
            // (the length tells takes apart only for a song YouTube Music ties to a record: an
            // official video runs longer than the record; function critic round 20)
            val recordLength = YtMusicApi.albumOf(v.id) != null
            // (Neon Tokyo OS: a duo's or band's whole name asked first, its first name after:
            // "Hall" alone found no "Daryl Hall & John Oates"; function critic round 22)
            val full = CoverRules.fullArtist(v.title, v.channel)?.takeIf { com.lumera.app.os.NeonOs.active && norm(it) != norm(artist) }
            val whole = full?.let { lookup(artist, track, v.durationMs, v.title, recordLength, asked = it) }
            // (the second ask keeps the gap between asks too: function critic round 23)
            if (whole is Answer.Found) whole else {
                if (whole != null) { kotlinx.coroutines.delay(GAP_MS); lastAsk = System.currentTimeMillis() }
                lookup(artist, track, v.durationMs, v.title, recordLength = recordLength)
            }
        }
        when (answer) {
            is Answer.Found -> keep(v.id, answer.url)
            Answer.Missing -> keep(v.id, NONE)
            Answer.Failed -> synchronized(failedAt) { failedAt[v.id] = System.currentTimeMillis() }
            Answer.Skipped -> Unit
        }
        return (answer as? Answer.Found)?.url
    }

    /** The day each "none" was found on (OS). */
    private val noneOn = HashMap<String, Long>()
    private fun today() = System.currentTimeMillis() / 86_400_000L
    private const val NONE_DAYS = 30L

    /** What a cover's line on the disk says on [day]: its address, none, or nothing any more (a "none" of a month ago, or with no day). */
    internal fun told(line: String, day: Long): String? =
        if (!line.startsWith(NONE)) line.ifBlank { null } else line.drop(1).toLongOrNull()?.takeIf { day - it < NONE_DAYS }?.let { NONE }

    private fun keep(id: String, value: String) {
        synchronized(known) { known[id] = value; if (value == NONE) noneOn[id] = today() else noneOn.remove(id) }
        // Written a few seconds after the last answer, all at once, off the main thread
        synchronized(this) {
            saveJob?.cancel()
            saveJob = scope.launch {
                kotlinx.coroutines.delay(3_000)
                if (com.lumera.app.os.NeonOs.active) {
                    val json = synchronized(known) {
                        noneOn.keys.retainAll(known.keys)
                        JSONObject(known.mapValues { (k, v) -> if (v == NONE) NONE + (noneOn[k] ?: today()) else v }).toString()
                    }
                    // (whole or not at all: the power pulled in the middle left half a file, and none)
                    runCatching { file?.let { f -> val part = java.io.File(f.path + ".part"); part.writeText(json); if (!part.renameTo(f)) { f.delete(); part.renameTo(f) } } }
                } else {
                    val json = synchronized(known) { JSONObject(HashMap(known) as Map<*, *>).toString() }
                    runCatching { file?.writeText(json) }
                }
            }
        }
    }

    private sealed interface Answer {
        data class Found(val url: String) : Answer
        data object Missing : Answer
        data object Failed : Answer
        data object Skipped : Answer
    }

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** Album names that are not the song's own record, unless the video says it is one of them. */
    private val OTHER_TAKE = Regex("\\b(live|unplugged|karaoke|tribute|instrumental|acoustic|in concert|made famous|cover)\\b", RegexOption.IGNORE_CASE)

    private fun lookup(artist: String, track: String, durationMs: Long = 0L, title: String = "", recordLength: Boolean = false, asked: String = artist): Answer {
        return try {
            val os = com.lumera.app.os.NeonOs.active
            val q = URLEncoder.encode("artist:\"$asked\" track:\"$track\"", "UTF-8")
            val body = get("https://api.deezer.com/search?limit=${if (os) 10 else 5}&q=$q") ?: return Answer.Failed
            val root = JSONObject(body)
            // Deezer says "busy" with a 200 and an error object: that is a try-again, not a no
            if (root.has("error")) return Answer.Failed
            val data = root.optJSONArray("data") ?: return Answer.Failed
            val a = norm(artist)
            val t = norm(track)
            val lead = CoverRules.lead(artist)
            // (Neon Tokyo OS: of the songs that match, one from the song's own studio record first;
            // a live, unplugged or other take only when nothing else matched and its length says
            // it is that take. The first loose match gave a live album's cover for a studio song
            // (function critic round 19), and a length bonus measured against an official video's
            // longer cut still let the Unplugged record win (round 20, "Take On Me"))
            if (os) {
                val wantsOther = OTHER_TAKE.containsMatchIn(title)
                data class Pick(val url: String, val album: String, val score: Int, val other: Boolean, val gap: Long, val compilation: Boolean = false)
                val picks = ArrayList<Pick>()
                for (i in 0 until data.length()) {
                    val item = data.optJSONObject(i) ?: continue
                    val foundArtist = norm(item.optJSONObject("artist")?.optString("name").orEmpty())
                    val foundTrack = norm(item.optString("title_short").ifEmpty { item.optString("title") })
                    // (the song's lead artist itself, not one named inside a duet's name: round 21)
                    val foundName = item.optJSONObject("artist")?.optString("name").orEmpty()
                    val artistOk = CoverRules.sameArtist(foundName, lead) || (asked != artist && (CoverRules.sameArtist(foundName, asked) || CoverRules.namesAll(foundName, asked)))
                    val trackOk = foundTrack.isNotEmpty() && (foundTrack.contains(t) || t.contains(foundTrack))
                    if (!artistOk || !trackOk) continue
                    val album = item.optJSONObject("album") ?: continue
                    val url = album.optString("cover_xl").takeIf { it.startsWith("http") } ?: album.optString("cover_big").takeIf { it.startsWith("http") } ?: continue
                    val seconds = item.optInt("duration")
                    val gap = if (durationMs > 0 && seconds > 0) kotlin.math.abs(seconds * 1000L - durationMs) else -1L
                    // (a record's song more than 20 s off is another take: never its cover)
                    if (recordLength && gap > 20_000L) continue
                    val other = !wantsOther && (OTHER_TAKE.containsMatchIn(album.optString("title")) || OTHER_TAKE.containsMatchIn(item.optString("title")))
                    // (a compilation or box set only when the song's own record isn't there: round 21)
                    val compilation = !other && CoverRules.COMPILATION.containsMatchIn(album.optString("title"))
                    val lengthScore = if (!recordLength) 0 else if (gap in 0L..3_000L) 4 else if (gap in 0L..8_000L) 2 else 0
                    val score = (if (foundTrack == t) 3 else 0) + (if (foundArtist == a) 1 else 0) + lengthScore - i / 3
                    picks += Pick(url, album.optString("title"), score, other, gap, compilation)
                }
                val best = picks.filter { !it.other && !it.compilation }.maxByOrNull { it.score }
                    ?: picks.filter { it.compilation }.maxByOrNull { it.score }
                    ?: picks.filter { it.other && it.gap in 0L..3_000L }.maxByOrNull { it.score }
                Log.i(TAG, "cover for $artist – $track: ${best?.album ?: "none"} (${picks.size} matched, ${picks.count { it.other }} other takes)")
                return best?.let { Answer.Found(it.url) } ?: Answer.Missing
            }
            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                val foundArtist = norm(item.optJSONObject("artist")?.optString("name").orEmpty())
                val foundTrack = norm(item.optString("title_short").ifEmpty { item.optString("title") })
                // Both the artist and the song must match: a wrong cover is worse than a video frame
                val artistOk = foundArtist.isNotEmpty() && (foundArtist.contains(a) || a.contains(foundArtist))
                val trackOk = foundTrack.isNotEmpty() && (foundTrack.contains(t) || t.contains(foundTrack))
                if (artistOk && trackOk) {
                    // (Neon Tokyo OS: the 1000 px cover, the 500 px one is soft on a 4K screen)
                    val album = item.optJSONObject("album")
                    val url = (if (com.lumera.app.os.NeonOs.active) album?.optString("cover_xl")?.takeIf { it.startsWith("http") } else null)
                        ?: album?.optString("cover_big")
                    url?.takeIf { it.startsWith("http") }?.let { return Answer.Found(it) }
                }
            }
            Answer.Missing
        } catch (e: Exception) {
            Log.w(TAG, "No answer for $artist – $track: ${e.message}")
            Answer.Failed
        }
    }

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
