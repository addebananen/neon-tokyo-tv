package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import java.io.File
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/**
 * Neon Tokyo OS: each tab as it last looked, kept on the box, so YouTube opens on its rows in the
 * first frames after a restart and still shows them with the network down (gap critic, 25 Dec: every
 * cold start stood on empty cards for seconds, and with the net away on nothing at all).
 *
 * One file a tab, with whose it is ([who], a hash of the account), never shown to another account
 * and thrown away when the account changes.
 */
internal object KeptPages {
    private const val DIR = "yt_pages"
    private const val PREFS = "yt_kept_pages"
    private const val WHO = "who"
    private const val VERSION = 1
    /** What a tab keeps: enough for a screenful each way, not the whole of it. */
    private const val ROWS = 10
    private const val CARDS = 14
    /** Older than this, a page says more about last month than about now. */
    private const val MAX_AGE_MS = 21L * 24 * 3_600_000
    private const val LIVE_MS = 3 * 3_600_000L

    /** A tab as it was at [at]: its rows, Home's own rows beside YouTube's ([extras], by name) and the music's moods. */
    class Page(val at: Long, val rows: List<YtRow>, val extras: Map<String, YtRow> = emptyMap(), val moods: List<YtMusicParse.Mood> = emptyList())

    @Volatile private var app: Context? = null
    /** What was last written for each tab, so an unchanged one is not written again. */
    private val written = HashMap<String, Int>()

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    /** The account's mark in the files: never its address. */
    fun who(account: String?): String = if (account == null) "-" else
        MessageDigest.getInstance("SHA-256").digest("neon:$account".toByteArray()).take(8).joinToString("") { "%02x".format(it) }

    /** Whose pages these are, as the last visit left them (null: never kept). */
    fun lastWho(): String? = app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.getString(WHO, null)

    private fun file(tab: String): File? = app?.let { File(File(it.filesDir, DIR).apply { mkdirs() }, "$tab.json") }

    /** Home as it was kept, read while the box came up ([ahead]); good for the first opening alone. */
    private class Ahead(val page: Page, val written: Long)
    @Volatile private var first: Ahead? = null
    /** Counted down once [ahead] is through: an opening a moment before it waits that moment ([takeAhead]). */
    /** Behind what draws, and not so far that Android keeps it to the slow cores. */
    private const val CALM = 5
    private val aheadDone = java.util.concurrent.CountDownLatch(1)
    @Volatile private var aheadGoing = false

    /**
     * As the box's app starts, on a thread of its own: YouTube's first frame has its rows, not the one after the disk
     * answered (critic round 78). Known to be on its way before any screen is made, so one that opens at once waits for it.
     */
    fun ahead(context: Context) {
        aheadGoing = true
        kotlin.concurrent.thread(name = "neon-youtube-home", isDaemon = true) { calm(); try { runCatching { readAhead(context) } } finally { aheadDone.countDown() } }
    }

    /** The threads that read it: after Home's own start, until YouTube is what is being opened. */
    private val readers = java.util.concurrent.CopyOnWriteArrayList<Int>()
    private fun calm() {
        android.os.Process.setThreadPriority(if (hurry) 0 else CALM)
        readers += android.os.Process.myTid()
    }
    @Volatile private var hurry = false

    private fun readAhead(context: Context) {
        init(context)
        // (a guest's box, or one where nobody has been: nothing to have ready)
        if (context.getSharedPreferences("yt_guest", Context.MODE_PRIVATE).getBoolean("on", false)) return
        // (the pictures one kept, and those videos were left on: which there are, read here and not on the page's first frame)
        YtFrames.init(context); YtLastFrame.init(context); YtLastFrame.ready()
        val f = file("home")?.takeIf { it.isFile } ?: return
        val at = f.lastModified()
        // (its pictures beside it, both there when it is taken: one after the other took twice as long; critic round 79)
        val pictures = f.parentFile?.let { d -> kotlin.concurrent.thread(name = "neon-youtube-pictures", isDaemon = true) { calm(); YtSmall.read(d) } }
        first = read("home")?.let { Ahead(it, at) }
        // (an opening has what it waits for: a thumbnail late is a thumbnail late, the page isn't; critic round 80)
        pictures?.join(60)
        aheadDone.countDown()
        runCatching { YtFrames.now() }
        pictures?.join(400)
        if (first != null) Log.i("NeonYouTube", "home ready from disk as the box came up")
    }

    /** [ahead]'s page, once: null when it was written anew since, or a guest has the TV. */
    fun takeAhead(tab: String): Page? {
        if (tab != "home") return null
        // (YouTube is what started the box's app: the page is being read this very moment. A few
        // hundredths before the window's first frame, rather than a first frame of the rail alone)
        if (aheadGoing && aheadDone.count > 0) runCatching { hurry = true; readers.forEach { t -> runCatching { android.os.Process.setThreadPriority(t, 0) } }; aheadDone.await(250, java.util.concurrent.TimeUnit.MILLISECONDS) }
        val a = first ?: return null
        first = null
        return a.page.takeIf { !YtGuest.has() && file(tab)?.lastModified() == a.written }
    }

    @Synchronized fun read(tab: String): Page? {
        // (a guest is never shown the owner's: [YtGuest])
        if (YtGuest.has()) return null
        val f = file(tab)?.takeIf { it.isFile } ?: return null
        return runCatching {
            val o = JSONObject(f.readText())
            if (o.optInt("v") != VERSION || o.optString("who") != lastWho()) return null
            val at = o.optLong("at")
            // (kept at a time still to come: the box started on an old date, the page is as good)
            if (System.currentTimeMillis() - at > MAX_AGE_MS) return null
            // (what was live or about to be has most likely ended since)
            val old = System.currentTimeMillis() - at > LIVE_MS
            fun live(r: YtRow?): YtRow? = if (r == null || !old) r else r.copy(items = r.items.filterNot { it.isLive || it.isUpcoming }).takeIf { it.items.isNotEmpty() }
            val rows = o.getJSONArray("rows").let { a -> (0 until a.length()).mapNotNull { live(row(a.getJSONObject(it), it)) } }
            val extras = o.optJSONObject("extras")?.let { x -> x.keys().asSequence().mapNotNull { k -> live(row(x.getJSONObject(k), -1))?.let { r -> k to r } }.toMap() }.orEmpty()
            val moods = o.optJSONArray("moods")?.let { a -> (0 until a.length()).map { i -> a.getJSONArray(i).let { m -> YtMusicParse.Mood(m.getString(0), m.getString(1)) } } }.orEmpty()
            Page(at, rows, extras, moods)
        }.onFailure { Log.w("NeonYouTube", "kept page $tab unreadable", it) }.getOrNull()?.takeIf { it.rows.isNotEmpty() || it.extras.isNotEmpty() }
    }

    /** [page] kept for [tab] (off the main thread). */
    @Synchronized fun write(tab: String, account: String?, page: Page) {
        val ctx = app ?: return
        val f = file(tab) ?: return
        val mark = who(account)
        val rows = JSONArray().apply { page.rows.mapNotNull { json(it) }.take(ROWS).forEach { put(it) } }
        val extras = JSONObject().apply { page.extras.forEach { (k, r) -> json(r)?.let { put(k, it) } } }
        val moods = JSONArray().apply { page.moods.forEach { put(JSONArray().put(it.name).put(it.params)) } }
        if (rows.length() == 0 && extras.length() == 0) return
        val sum = (mark + rows + extras + moods).hashCode()
        val o = JSONObject().put("v", VERSION).put("who", mark).put("at", page.at).put("rows", rows).put("extras", extras).put("moods", moods)
        runCatching {
            // (whole or not at all: a box switched off in the middle keeps the one before)
            val part = File(f.path + ".part")
            part.writeText(o.toString())
            if (!part.renameTo(f)) { f.delete(); part.renameTo(f) }
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(WHO, mark).apply()
        }.onFailure { Log.w("NeonYouTube", "page $tab not kept", it); return }
        if (written.put(tab, sum) != sum) Log.i("NeonYouTube", "$tab kept on disk: ${rows.length()} rows, ${extras.length()} beside them")
    }

    /** Home's pictures kept small beside it, once they have come (off the main thread). */
    suspend fun keepPictures(page: Page, lead: YtVideo?, first: List<YtVideo>) {
        val ctx = app ?: return
        YtSmall.keep(ctx, File(ctx.filesDir, DIR), page, lead, first)
    }

    /** ... and read again where [ahead] was not there to do it. */
    fun readPictures() { app?.let { YtSmall.read(File(it.filesDir, DIR)) } }

    /** Every tab's page thrown away (another account). */
    @Synchronized fun clear() {
        written.clear()
        YtSmall.clear()
        app?.let { runCatching { File(it.filesDir, DIR).deleteRecursively() } }
    }

    /**
     * What can be opened from here without YouTube's own card behind it: a video, a channel, an
     * album or a playlist of YouTube Music's.
     */
    internal fun opens(v: YtVideo): Boolean = v.playable || (v.kind == YtVideo.Kind.Channel && (v.channelId ?: v.id).isNotEmpty()) ||
        YtMusicApi.pageOf(v.copy(raw = null)) != null || YtLocalLists.keyOfCard(v.id) != null || v.id == MusicListens.MIX_ID || v.id.startsWith(MusicListens.ARTIST_MIX) || v.id.startsWith(MusicDiary.CARD)

    private fun json(r: YtRow): JSONObject? {
        val cards = r.items.filter { opens(it) }.take(CARDS)
        if (cards.isEmpty()) return null
        return JSONObject().put("t", r.title).put("k", r.type).put("fed", r.raw != null).apply { r.list?.let { put("l", it) } }.put("c", JSONArray().apply { cards.forEach { put(toJson(it)) } })
    }

    fun toJson(v: YtVideo): JSONObject = JSONObject().put("i", v.id).put("t", v.title).put("s", v.subtitle).put("c", v.channel)
        .put("k", v.kind.name).apply {
            v.channelId?.let { put("ci", it) }
            v.thumb?.let { put("th", it) }
            v.badge?.let { put("b", it) }
            v.playlistId?.let { put("p", it); put("pi", v.playlistIndex) }
            if (v.durationMs > 0) put("d", v.durationMs)
            if (v.watchedPercent > 0) put("w", v.watchedPercent)
            if (v.isLive) put("live", true)
            if (v.isUpcoming) put("soon", true)
            if (v.isShorts) put("sh", true)
            YtMusicApi.pageOf(v.copy(raw = null))?.let { put("pg", it.name) }
        }

    private fun row(o: JSONObject, at: Int): YtRow? {
        val c = o.getJSONArray("c")
        val cards = (0 until c.length()).mapNotNull { i -> fromJson(c.getJSONObject(i)) }
        if (cards.isEmpty()) return null
        // (a row YouTube sent keeps a seat of its own, for the fresh one to sit down in: [HomeRows.freshen])
        return YtRow(o.optString("t"), cards, null, o.optInt("k"), seat = if (o.optBoolean("fed")) "kept|${o.optString("t")}|$at" else null, list = o.optString("l").ifEmpty { null })
    }

    fun fromJson(o: JSONObject): YtVideo? {
        val kind = runCatching { YtVideo.Kind.valueOf(o.optString("k")) }.getOrNull() ?: return null
        val id = o.optString("i").ifEmpty { return null }
        o.optString("pg").takeIf { it.isNotEmpty() }?.let { p -> runCatching { YtMusicApi.notePage(id, YtMusicParse.Type.valueOf(p)) } }
        fun text(k: String) = o.optString(k).ifEmpty { null }
        return YtVideo(id, o.optString("t"), o.optString("s"), o.optString("c"), text("ci"), text("th"), o.optLong("d"), text("b"), o.optInt("w"),
            o.optBoolean("live"), o.optBoolean("soon"), o.optBoolean("sh"), kind, text("p"), if (o.has("pi")) o.optInt("pi") else -1, null)
    }

    /** The day [at] was, as one says it after "Watched": "today", "yesterday", "Tuesday", "3 Dec", "3 Dec 2025". */
    fun dayWas(at: Long, now: Long = System.currentTimeMillis(), zone: java.util.TimeZone = java.util.TimeZone.getDefault()): String {
        fun format(p: String, t: Long = at) = java.text.SimpleDateFormat(p, java.util.Locale.ENGLISH).apply { timeZone = zone }.format(java.util.Date(t))
        fun day(t: Long) = Math.floorDiv(t + zone.getOffset(t), 24 * 3_600_000L)
        return when (day(now) - day(at)) {
            0L -> "today"
            1L -> "yesterday"
            in 2L..6L -> format("EEEE")
            else -> if (format("yyyy") == format("yyyy", now)) format("d MMM") else format("d MMM yyyy")
        }
    }

    /** When [at] was, as one says it: "at 19:40", "yesterday at 19:40", "on Tuesday at 19:40", "on 3 Dec". */
    fun whenWas(at: Long, now: Long = System.currentTimeMillis(), zone: java.util.TimeZone = java.util.TimeZone.getDefault()): String {
        fun format(p: String) = java.text.SimpleDateFormat(p, java.util.Locale.ENGLISH).apply { timeZone = zone }.format(java.util.Date(at))
        fun day(t: Long) = Math.floorDiv(t + zone.getOffset(t), 24 * 3_600_000L)
        return when (day(now) - day(at)) {
            0L -> "at ${format("HH:mm")}"
            1L -> "yesterday at ${format("HH:mm")}"
            in 2L..6L -> "on ${format("EEEE")} at ${format("HH:mm")}"
            else -> "on ${format("d MMM")}"
        }
    }
}
