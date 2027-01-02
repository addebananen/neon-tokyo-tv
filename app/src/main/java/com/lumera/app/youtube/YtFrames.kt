package com.lumera.app.youtube

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Neon Tokyo OS: frames one kept out of videos: OK held on Play takes the picture as it stands, clean of
 * everything over it, and the Library hangs them together in the shapes they have. Each knows its video
 * and its second, and OK on it is there again (critic round 79: a list of saved videos is everyone's, the
 * very moment one stopped for is one's own).
 */
internal object YtFrames {
    const val PREFS = "yt_frames"
    /** What a card of one is called: this and its own key. */
    const val CARD = "neon-frame:"
    const val ROW = "Kept frames"
    /** So many, a quarter of a megabyte each: then one has to go before another comes. */
    const val MOST = 120
    /** As wide as one is kept: what a TV's own pages are drawn in, and no more than the video had. */
    const val WIDE = 1280

    /** [key]: when it was kept. [w], [h]: its own shape. */
    data class Frame(val key: Long, val video: YtVideo, val atMs: Long, val w: Int, val h: Int, val file: String) {
        val shape: Float get() = if (h <= 0) 16f / 9f else w.toFloat() / h
    }

    @Volatile private var app: Context? = null
    @Volatile private var all: List<Frame>? = null
    val news = kotlinx.coroutines.flow.MutableStateFlow(0)

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    private fun dir(c: Context) = File(c.filesDir, "yt_frames").apply { mkdirs() }
    /** A guest's are named so, and gone with the guest. */
    private fun named(key: Long) = YtGuest.key("$key.jpg")

    @Synchronized fun now(): List<Frame> = all ?: read().also { if (app != null) all = it }

    private fun read(): List<Frame> = runCatching {
        val a = JSONArray(app?.let { YtGuest.prefs(it, PREFS) }?.getString("all", "[]") ?: "[]")
        (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val v = o.optJSONObject("v")?.let(KeptPages::fromJson) ?: return@mapNotNull null
            Frame(o.optLong("k"), v, o.optLong("at"), o.optInt("w"), o.optInt("h"), o.optString("f"))
        }
    }.getOrDefault(emptyList())

    /** Its files, written and let go of one at a time, and to the end whatever screen asked for it has gone. */
    private val work = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    @Synchronized private fun put(l: List<Frame>) {
        all = l
        val a = JSONArray()
        l.forEach { f -> a.put(JSONObject().put("k", f.key).put("v", KeptPages.toJson(f.video.copy(raw = null))).put("at", f.atMs).put("w", f.w).put("h", f.h).put("f", f.file)) }
        runCatching { app?.let { YtGuest.prefs(it, PREFS) }?.edit()?.putString("all", a.toString())?.apply() }
        news.value++
    }

    /** Whether the picture of [video] now playing can be kept: not where its second can't be found again, nor one in colours a still has no room for. */
    fun fits(video: YtVideo?): Boolean = video != null && video.playable && video.id.length == 11 && !video.isLive && YtPlayback.picture.value?.hdr != true

    /** [picture] of [video] at [atMs], written down; null where it couldn't be. */
    suspend fun keep(video: YtVideo, title: String, channel: String, atMs: Long, picture: Bitmap): Frame? = work.async {
        val c = app ?: return@async null
        if (now().size >= MOST) return@async null
        val key = System.currentTimeMillis()
        val f = File(dir(c), named(key))
        val wrote = runCatching { f.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 88, it) } }.getOrDefault(false)
        if (!wrote) { f.delete(); return@async null }
        val frame = Frame(key, video.copy(raw = null, title = title.ifBlank { video.title }, channel = channel.ifBlank { video.channel }, playlistId = null, playlistIndex = -1), atMs, picture.width, picture.height, f.path)
        add(frame)
        Log.i("NeonYouTube", "frames: ${video.id} at ${atMs / 1000} s kept, ${picture.width}x${picture.height}, ${f.length() / 1024} kB, ${now().size} there")
        frame
    }.await()

    @Synchronized private fun add(f: Frame) = put(listOf(f) + now())

    @Synchronized fun drop(key: Long) {
        val f = now().firstOrNull { it.key == key } ?: return
        put(now() - f)
        work.launch { runCatching { File(f.file).delete() } }
        Log.i("NeonYouTube", "frames: ${f.video.id} at ${f.atMs / 1000} s let go, ${now().size} there")
    }

    fun of(id: String): Frame? = id.takeIf { it.startsWith(CARD) }?.removePrefix(CARD)?.toLongOrNull()?.let { k -> now().firstOrNull { it.key == k } }

    /** [f] as a card: the video's name, and where in it. */
    fun card(f: Frame): YtVideo = f.video.copy(
        id = "$CARD${f.key}", subtitle = "", channel = at(f), channelId = null, thumb = "file://${f.file}", durationMs = 0, badge = null, watchedPercent = 0,
        isShorts = false, kind = YtVideo.Kind.Playlist, raw = null
    )

    /** "at 4:12" */
    fun at(f: Frame): String = "at " + clock(f.atMs)
    fun clock(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(java.util.Locale.ROOT, s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(java.util.Locale.ROOT, s / 60, s % 60)
    }

    /** The Library's row of them, the newest first; null: none kept. */
    fun row(): YtRow? = now().takeIf { it.isNotEmpty() }?.let { l -> YtRow(ROW, l.map(::card), null, 0) }

    /** Someone else has the TV: theirs, and a guest's pictures gone with the guest. */
    @Synchronized fun turned() {
        all = null
        if (!YtGuest.has()) app?.let { c -> runCatching { dir(c).listFiles()?.filter { it.name.startsWith("guest_") }?.forEach { it.delete() } } }
        news.value++
    }

    // ── How they hang ─────────────────────────────────────────────────────────────────

    /** One line of them: which ([from] and [count]), and how high. */
    class Line(val from: Int, val count: Int, val height: Float)

    /**
     * Pictures of these [shapes] (wide for high) in lines [wide] across, each whole and in its own shape: lines of
     * three sorts of height in turns ([tall], lower, lowest), so they hang as a wall does and not as a grid. Every
     * line ends at the right edge but the last, where there are too few to.
     */
    fun hung(shapes: List<Float>, wide: Float, tall: Float, gap: Float): List<Line> {
        val lines = ArrayList<Line>()
        var i = 0
        while (i < shapes.size) {
            val want = tall * TURNS[lines.size % TURNS.size]
            var n = 0
            var sum = 0f
            // (as many as bring it nearest to the height it wants)
            while (i + n < shapes.size) {
                val next = sum + shapes[i + n]
                val before = if (n == 0) Float.MAX_VALUE else (wide - gap * (n - 1)) / sum
                val after = (wide - gap * n) / next
                if (n > 0 && kotlin.math.abs(before - want) <= kotlin.math.abs(after - want)) break
                sum = next; n++
                if (after <= want) break
            }
            val full = (wide - gap * (n - 1)) / sum
            // (the last ones, too few to reach across, stand as high as they would in company)
            lines += Line(i, n, full.coerceAtMost(want * 1.25f))
            i += n
        }
        return lines
    }
    private val TURNS = floatArrayOf(1f, 0.68f, 0.84f)
}
