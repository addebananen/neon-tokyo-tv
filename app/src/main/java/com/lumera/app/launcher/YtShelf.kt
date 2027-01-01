package com.lumera.app.launcher

import android.content.Context
import android.util.Log
import androidx.compose.ui.graphics.Color
import com.lumera.app.domain.ContinueEntry
import com.lumera.app.youtube.YtEngine
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Neon Tokyo OS: the YouTube tile's Top Shelf. With the remote brought onto the YouTube tile, the
 * picture behind Home becomes YouTube: what was left part way (signed in), then what YouTube
 * would put first on its own home, one after another as the Neon Tokyo tile's shelf does with
 * films. Read from the OS's own YouTube (the tile opens it), at most every [STALE_MS].
 */
internal object YtShelf {
    private const val TAG = "YtShelf"
    private const val MAX = 5
    private const val STALE_MS = 30L * 60_000L

    /** YouTube's red, which YouTube keeps everywhere in the OS. */
    val RED = Color(0xFFFF1F3D)

    private val _entries = MutableStateFlow<List<ContinueEntry>?>(null)
    val entries: StateFlow<List<ContinueEntry>?> = _entries.asStateFlow()

    /** The words under each title, by its entry's id ("Continue watching · Blender"). */
    private val lines = java.util.concurrent.ConcurrentHashMap<String, String>()
    @Volatile private var fetchedAt = 0L
    @Volatile private var fetching = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The CI's stand-in: four of Blender's open films, as a feed would bring them. */
    @Volatile var demo = false

    /** Which read is the one wanted: one under way when the TV changed hands is another's. */
    @Volatile private var turn = 0

    /** YouTube's guest mode came or went: what was read is another's, and is read again when next asked for. */
    fun forget() {
        turn++
        fetchedAt = 0L
        if (!demo) _entries.value = null
    }

    fun lineOf(entry: ContinueEntry): String? = lines[entry.id]

    /** Plays [entry] (a video of the shelf) in the OS's own YouTube, from where it was left. */
    fun play(context: Context, entry: ContinueEntry) {
        val id = entry.id.removePrefix("yt:").takeIf { it.isNotBlank() && entry.id.startsWith("yt:") } ?: return
        // (Neon Tokyo OS: the picture stays on the glass until YouTube has drawn under it)
        val held = com.lumera.app.overlay.OpeningHold.over(context, entry.background, com.lumera.app.youtube.YouTubeActivity::class.java)
        val open = { runCatching {
            context.startActivity(
                android.content.Intent(context, com.lumera.app.youtube.YouTubeActivity::class.java)
                    .putExtra(com.lumera.app.youtube.YouTubeActivity.EXTRA_VIDEO, id)
                    .putExtra("title", entry.name)
                    // (the shelf's own picture stays on the screen until the video's first frame:
                    // it is in memory, where the video's still had to be fetched over black)
                    .putExtra("thumb", entry.background)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP),
                // (the same picture stands on both sides: the shelf's shade and words melt off it and
                // it is the video's, where the system's own way in slid a new window over it)
                if (held) android.app.ActivityOptions.makeCustomAnimation(context, 0, 0).toBundle()
                else android.app.ActivityOptions.makeCustomAnimation(context, android.R.anim.fade_in, android.R.anim.fade_out).toBundle()
            )
        }.onFailure { com.lumera.app.overlay.OpeningHold.lift("could not open") } }
        if (held) com.lumera.app.overlay.OpeningHold.then { open() } else open()
    }

    /** Reads YouTube again when the last reading is old (the tile just took the focus). */
    fun refresh(context: Context) {
        if (demo) {
            if (_entries.value != null || fetching) return
            fetching = true
            scope.launch {
                try { _entries.value = demoEntries() } finally { fetching = false }
            }
            return
        }
        val now = System.currentTimeMillis()
        if (fetching || (now - fetchedAt < STALE_MS && _entries.value != null)) return
        fetching = true
        val app = context.applicationContext
        val mine = turn
        scope.launch {
            try {
                YtEngine.init(app)
                val signedIn = runCatching { YtEngine.refreshAccount() }.getOrNull() != null
                val partway = if (signedIn) YtEngine.history()?.items.orEmpty().filter { YtShelfRules.partway(it.watchedPercent) && shelfable(it) } else emptyList()
                val more = if (partway.size >= MAX) emptyList() else withTimeoutOrNull(15_000L) {
                    YtEngine.home().firstOrNull { rows -> rows.any { it.items.isNotEmpty() } }
                }.orEmpty().flatMap { it.items }.filter { shelfable(it) }
                val picks = (partway.take(3) + more).distinctBy { it.id }.take(MAX)
                // (each at the largest picture YouTube has of it, read once here: critic h3 saw a
                // 720p one blown up soft, and one whose picture failed dropped out while shown)
                val list = kotlinx.coroutines.coroutineScope {
                    picks.map { v -> async { entryOf(v, partway = v in partway, picture = bestPicture(v.id)) } }.awaitAll()
                }
                if (mine != turn) return@launch
                // (nothing read is no reading: no network yet at boot, or YouTube not answering.
                // What was there stays, and the next look asks again)
                if (list.isNotEmpty() || _entries.value == null) _entries.value = list
                if (list.isNotEmpty()) fetchedAt = System.currentTimeMillis()
                Log.i(TAG, "read ${list.size} (${partway.size} part way, signed in $signedIn)")
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.w(TAG, "could not read YouTube: ${e.javaClass.simpleName}")
            } finally {
                fetching = false
            }
        }
    }

    /** A video for the shelf: one that plays, wide (no Shorts), not waiting to premiere. */
    private fun shelfable(v: YtVideo) = v.playable && !v.isShorts && !v.isUpcoming && v.id.isNotBlank()

    /**
     * The video's largest picture YouTube has: 1080p, else 720p, else 640x480, else the 480x360 one
     * every video has (a quick HEAD asks each in turn). Off the main thread. (critic h4: an older
     * video has neither of the first two, its picture failed and it dropped off the shelf, 4 dots
     * turning 3)
     */
    private fun bestPicture(id: String): String {
        fun there(url: String) = runCatching {
            val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            try {
                c.requestMethod = "HEAD"
                c.connectTimeout = 3_000
                c.readTimeout = 3_000
                c.responseCode == 200
            } finally {
                c.disconnect()
            }
        }.getOrDefault(false)
        return listOf("maxresdefault", "hq720", "sddefault")
            .map { "https://i.ytimg.com/vi/$id/$it.jpg" }
            .firstOrNull { there(it) } ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"
    }

    private fun entryOf(v: YtVideo, partway: Boolean, picture: String = "https://i.ytimg.com/vi/${v.id}/hq720.jpg"): ContinueEntry {
        val id = "yt:${v.id}"
        lines[id] = YtShelfRules.line(partway, v.channel, v.durationMs, v.isLive)
        return ContinueEntry(
            id = id, type = "youtube", name = v.title, poster = null,
            background = picture, logo = null,
            progress = if (partway) v.watchedPercent / 100f else 0f, hasNewEpisode = false,
            season = null, episode = null, lastActivity = 0L,
            leftMs = if (partway && v.durationMs > 0) v.durationMs * (100 - v.watchedPercent) / 100 else 0L
        )
    }

    private suspend fun demoEntries(): List<ContinueEntry> = listOf(
        Triple("aqz-KE-bpKQ", "Big Buck Bunny 60fps 4K - Official Blender Foundation Short Film", 635_000L),
        Triple("eRsGyueVLvQ", "Sintel - Third Open Movie by Blender Foundation", 888_000L),
        Triple("R6MlUcmOul8", "Tears of Steel - Blender VFX Open Movie", 734_000L),
        Triple("WhWc3b3KhnY", "Spring - Blender Open Movie", 464_000L)
    ).mapIndexed { i, (id, title, ms) ->
        YtVideo(id, title, "", "Blender", null, null, ms, null, if (i == 0) 42 else 0, false, false, false, YtVideo.Kind.Video, null, -1, null)
    }.let { videos ->
        kotlinx.coroutines.coroutineScope { videos.mapIndexed { i, v -> async { entryOf(v, partway = i == 0, picture = bestPicture(v.id)) } }.awaitAll() }
    }
}

/** The YouTube shelf's rules, as plain values so they can be tested off a TV. */
internal object YtShelfRules {
    /** Left part way: begun, and not all but finished. */
    fun partway(percent: Int): Boolean = percent in 3..95

    /** "Continue watching · Blender", "Blender · 14 min", "Blender · Live". */
    fun line(partway: Boolean, channel: String, durationMs: Long, live: Boolean): String {
        val who = channel.trim().takeIf { it.isNotEmpty() }
        if (partway) return listOfNotNull("Continue watching", who).joinToString(" \u00b7 ")
        val long = when {
            live -> "Live"
            durationMs >= 3_600_000L -> "${durationMs / 3_600_000L} h ${(durationMs / 60_000L) % 60} min".replace(" 0 min", "")
            durationMs >= 60_000L -> "${(durationMs + 30_000L) / 60_000L} min"
            else -> null
        }
        return listOfNotNull(who, long).joinToString(" \u00b7 ").ifEmpty { "On YouTube" }
    }
}
