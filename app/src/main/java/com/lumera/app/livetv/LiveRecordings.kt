package com.lumera.app.livetv

import android.content.Context
import android.os.Environment
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/**
 * Neon Tokyo OS on the box: Live TV recordings. A programme on now or later in the guide is kept
 * to the box's own storage from its start (or from now) to its end, a minute either side, as the
 * stream the channel plays: an MPEG-TS stream as it comes, an HLS one segment by segment (an
 * encrypted one can't be kept). They play in the film player, which can seek through them; a
 * recording set for later starts as long as the box is on (critic film rounds 19-21: no way to
 * keep a match).
 */
object LiveRecordings {
    const val SCHEDULED = "scheduled"
    const val RECORDING = "recording"
    const val DONE = "done"
    const val FAILED = "failed"

    data class Recording(
        val id: String,
        val channelId: String,
        val channelName: String,
        val title: String,
        val start: Long,
        val stop: Long,
        val url: String,
        val file: String,
        val state: String = SCHEDULED,
        val bytes: Long = 0L,
        /** Why it failed, in words ("The channel can't be kept: its stream is locked"). */
        val problem: String? = null
    )

    /** A programme kept every time it is on a channel (YouTube TV's "Record every episode"). */
    data class Rule(val channelId: String, val channelName: String, val title: String)

    /** The programmes kept every time they are on; read in composition, so the menu follows it. */
    var rules by mutableStateOf<List<Rule>>(emptyList())
        private set
    /** Airings of a followed programme the viewer took off one by one. */
    private val skipped = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /** Every recording, newest first; read in composition, so the guide and the list follow it. */
    var list by mutableStateOf<List<Recording>>(emptyList())
        private set

    private const val TAG = "NeonRecord"
    private const val PREFS = "neon_live_recordings"
    private const val EARLY_MS = 60_000L
    private const val LATE_MS = 60_000L
    /** Below this much free room a recording does not start (and one under way stops). */
    private const val MIN_FREE = 1_500L * 1024 * 1024
    /** Less than this from one connection and nothing was sent at all. */
    private const val LITTLE = 64L * 1024
    private const val FOLLOW_LOOK_MS = 15 * 60_000L
    private const val FOLLOW_GUIDE_MS = 6 * 60 * 60_000L

    private val gson = Gson()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<String, Job>()
    private var app: Context? = null

    fun idOf(channelId: String, start: Long) = "$channelId@$start"

    /** Reads the kept list and sets the ones still to come (or under way when the box went off) going again. */
    @Synchronized
    fun init(context: Context) {
        if (app != null) return
        app = context.applicationContext
        val kept = runCatching {
            val json = prefs().getString("all", null) ?: return@runCatching emptyList<Recording>()
            gson.fromJson<List<Recording>>(json, object : TypeToken<List<Recording>>() {}.type).orEmpty()
        }.getOrDefault(emptyList())
        val now = System.currentTimeMillis()
        list = kept.map { r ->
            when {
                // cut short by the box going off: what was kept stays, as it is
                r.state == RECORDING && now > r.stop + LATE_MS -> r.copy(state = if (File(r.file).length() > 0) DONE else FAILED, bytes = File(r.file).length())
                r.state == SCHEDULED && now > r.stop -> r.copy(state = FAILED, problem = "The box was off when it was on")
                else -> r
            }
        }.sortedByDescending { it.start }
        rules = runCatching {
            val json = prefs().getString("rules", null) ?: return@runCatching emptyList<Rule>()
            gson.fromJson<List<Rule>>(json, object : TypeToken<List<Rule>>() {}.type).orEmpty()
        }.getOrDefault(emptyList())
        prefs().getStringSet("skipped", null)?.let { skipped.addAll(it) }
        save()
        list.filter { it.state == SCHEDULED || it.state == RECORDING }.forEach { arm(it) }
        scope.launch { followOn(context.applicationContext) }
    }

    /**
     * Keeps the followed programmes set when Live TV isn't opened: the guide reaches a day ahead and
     * was only read as the channels showed, so two days away meant nothing recorded (the speed
     * critic, round 17). Only while something is followed; the guide is let go again by itself.
     */
    private suspend fun followOn(context: Context) {
        while (true) {
            delay(FOLLOW_LOOK_MS)
            if (rules.isEmpty() || !com.lumera.app.data.Online.connected(context)) continue
            if (System.currentTimeMillis() - LiveTv.guideAt(context) in 0 until FOLLOW_GUIDE_MS) continue
            try {
                if (LiveTv.source(context) == null) continue
                LiveTv.load(context)
                val ready = LiveTv.state.value as? LiveTv.State.Ready ?: continue
                keepFollowed(context, ready.index.channels, LiveTv.guide.value)
                Log.i(TAG, "guide read for ${rules.size} followed")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "guide for the followed: ${e.javaClass.simpleName}")
            }
        }
    }

    fun follows(channelId: String, title: String): Boolean = rules.any { it.channelId == channelId && it.title.equals(title, ignoreCase = true) }

    /** Keeps [title] on [channel] every time the guide has it, from now on. */
    fun follow(context: Context, channel: IptvChannel, title: String, guide: List<Programme>?) {
        init(context)
        if (follows(channel.id, title)) return
        rules = rules + Rule(channel.id, channel.name, title)
        saveRules()
        Log.i(TAG, "every: $title on ${channel.name}")
        guide?.let { keepEvery(context, channel, it) }
    }

    /** No more of [title] on the channel: the ones still to come are taken off, the kept ones stay. */
    fun unfollow(channelId: String, title: String) {
        rules = rules.filterNot { it.channelId == channelId && it.title.equals(title, ignoreCase = true) }
        saveRules()
        list.filter { it.channelId == channelId && it.state == SCHEDULED && it.title.equals(title, ignoreCase = true) }.forEach { cancel(it.id) }
        Log.i(TAG, "no longer every: $title")
    }

    /** Sets every coming airing of a followed programme in [guide] (called as the guide comes in). */
    fun keepFollowed(context: Context, channels: List<IptvChannel>, guide: Map<String, List<Programme>>) {
        init(context)
        if (rules.isEmpty()) return
        val byId = channels.associateBy { it.id }
        for (rule in rules) {
            val channel = byId[rule.channelId] ?: continue
            guide[channel.epgId]?.let { keepEvery(context, channel, it) }
        }
    }

    private fun keepEvery(context: Context, channel: IptvChannel, programmes: List<Programme>) {
        val now = System.currentTimeMillis()
        programmes
            .filter { p -> p.stop > now && follows(channel.id, p.title) && idOf(channel.id, p.start) !in skipped && list.none { it.id == idOf(channel.id, p.start) } }
            .forEach { p -> record(context, channel, p) }
    }

    private fun saveRules() {
        if (app == null) return
        val now = System.currentTimeMillis()
        // (skips of airings long over are dropped: an id is channel@start)
        skipped.removeAll { (it.substringAfterLast('@').toLongOrNull() ?: 0L) < now - 86_400_000L }
        prefs().edit().putString("rules", gson.toJson(rules)).putStringSet("skipped", skipped.toSet()).apply()
    }

    fun has(channelId: String, start: Long): Boolean = list.any { it.channelId == channelId && it.start == start && (it.state == SCHEDULED || it.state == RECORDING) }

    /** One is being recorded now: the app must not be ended (an update would). */
    fun busy(): Boolean = list.any { it.state == RECORDING }

    fun isRecording(channelId: String, start: Long): Boolean = list.any { it.channelId == channelId && it.start == start && it.state == RECORDING }

    /** Keeps [p] on [channel]; false when it is already kept, over, or there is no room for it. */
    fun record(context: Context, channel: IptvChannel, p: Programme): Boolean {
        init(context)
        val now = System.currentTimeMillis()
        if (p.stop <= now || has(channel.id, p.start)) return false
        val folder = folder() ?: return false
        if (folder.usableSpace < MIN_FREE) {
            Log.i(TAG, "no room for ${p.title}: ${folder.usableSpace / 1_048_576} MB free")
            return false
        }
        val day = java.text.SimpleDateFormat("yyyy-MM-dd HH.mm", java.util.Locale.ROOT).format(java.util.Date(p.start))
        val name = "${channel.name} - ${p.title} $day".replace(Regex("""[\\/:*?"<>|]"""), " ").replace(Regex(" +"), " ").trim().take(120)
        val r = Recording(
            id = idOf(channel.id, p.start),
            channelId = channel.id,
            channelName = channel.name,
            title = p.title,
            start = p.start,
            stop = p.stop,
            url = channel.url,
            file = File(folder, "$name.ts").absolutePath
        )
        list = (listOf(r) + list.filterNot { it.id == r.id }).sortedByDescending { it.start }
        save()
        arm(r)
        Log.i(TAG, "set: ${p.title} on ${channel.name} ${if (p.start <= now) "now" else "at $day"}")
        return true
    }

    /** Stops one under way (what is kept stays) or takes off one still to come. */
    fun cancel(id: String) {
        jobs.remove(id)?.cancel()
        val r = list.firstOrNull { it.id == id } ?: return
        // (one airing of a followed programme taken off stays off: the rule doesn't set it again)
        if (r.state == SCHEDULED && follows(r.channelId, r.title)) { skipped += id; saveRules() }
        list = if (r.state == SCHEDULED) list.filterNot { it.id == id } else list.map {
            if (it.id != id) it else {
                val kept = File(it.file).length()
                it.copy(state = if (kept > 0) DONE else FAILED, bytes = kept, stop = minOf(it.stop, System.currentTimeMillis()))
            }
        }
        save()
        Log.i(TAG, "stopped: ${r.title}")
    }

    fun delete(id: String) {
        jobs.remove(id)?.cancel()
        val r = list.firstOrNull { it.id == id } ?: return
        runCatching { File(r.file).delete() }
        list = list.filterNot { it.id == id }
        save()
        Log.i(TAG, "deleted: ${r.title}")
    }

    /** Free room on the box for recordings, in GB (one decimal), or null when it can't be read. */
    fun freeGb(): String? = folder()?.usableSpace?.let { String.format(java.util.Locale.ROOT, "%.1f", it / 1_073_741_824.0) }

    private fun folder(): File? {
        val c = app ?: return null
        val base = c.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: c.filesDir
        return File(base, "recordings").apply { mkdirs() }
    }

    private fun prefs() = app!!.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    private fun save() {
        if (app == null) return
        prefs().edit().putString("all", gson.toJson(list)).apply()
    }

    @Synchronized
    private fun update(id: String, change: (Recording) -> Recording) {
        list = list.map { if (it.id == id) change(it) else it }
        save()
    }

    private fun arm(r: Recording) {
        jobs[r.id]?.cancel()
        jobs[r.id] = scope.launch {
            // (waited for in steps, short ones in the box's first quarter of an hour: one without a
            // battery for its clock boots years back until the network tells the time, and a single
            // wait counted from there slept through the programme)
            while (true) {
                val wait = r.start - EARLY_MS - System.currentTimeMillis()
                if (wait <= 0) break
                delay(minOf(wait, if (android.os.SystemClock.elapsedRealtime() < 15 * 60_000L) 20_000L else 30 * 60_000L))
            }
            capture(r)
            jobs.remove(r.id)
        }
    }

    private suspend fun capture(r: Recording) {
        val until = r.stop + LATE_MS
        update(r.id) { it.copy(state = RECORDING) }
        Log.i(TAG, "recording: ${r.title} on ${r.channelName}")
        val out = File(r.file)
        var problem: String? = null
        try {
            RoomGuard(FileOutputStream(out, true), MIN_FREE / 3) { out.parentFile?.usableSpace ?: Long.MAX_VALUE }.use { os ->
                var failures = 0
                val hls = HlsKept()
                while (coroutineContext.isActive && System.currentTimeMillis() < until) {
                    if ((out.parentFile?.usableSpace ?: Long.MAX_VALUE) < MIN_FREE / 3) { problem = "The box ran out of room"; break }
                    try {
                        var came = 0L
                        val got = keep(r.url, os, until, hls) { written -> came += written; update(r.id) { it.copy(bytes = it.bytes + written) } }
                        if (got == Kept.LOCKED) { problem = "The channel's stream is locked, so it can't be kept"; break }
                        // (a stream of a set length is a file, not a channel going on: kept whole
                        // once, not again and again: CI's looped test channel kept 697 MB in 28 s)
                        if (got == Kept.WHOLE) { Log.i(TAG, "${r.title}: the whole file is kept"); break }
                        // (a line that closes with next to nothing sent is a failure too: asked for
                        // again at once, for hours, it is what gets an account blocked)
                        if (came < LITTLE && System.currentTimeMillis() < until) throw java.io.IOException("the line closed after ${came / 1024} KB")
                        failures = 0
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: RoomGuard.Full) {
                        problem = "The box ran out of room"; break
                    } catch (e: Exception) {
                        failures++
                        Log.w(TAG, "${r.title}: ${e.message} (try $failures)")
                        // (a stream that drops comes back: the provider's own hiccups)
                        delay(if (failures < 5) 2_000L else if (failures < 30) 10_000L else 30_000L)
                    }
                }
            }
        } finally {
            val kept = out.length()
            update(r.id) {
                it.copy(
                    // (what was kept stays a recording, also when the stream stopped it early)
                    state = if (kept > 0) DONE else FAILED,
                    bytes = kept,
                    problem = problem ?: if (kept == 0L) "Nothing came from the channel" else null
                )
            }
            Log.i(TAG, "kept: ${r.title}, ${kept / 1_048_576} MB${problem?.let { " ($it)" } ?: ""}")
        }
    }

    private enum class Kept { GOING, LOCKED, WHOLE }

    /**
     * What one recording has of its HLS stream so far: a connection made again after a hiccup goes on
     * after it (each kept what was still in the channel's window a second time: the speed critic,
     * round 15).
     */
    private class HlsKept {
        val seen = LinkedHashSet<String>()
        var map: String? = null
    }

    /**
     * Writes the stream at [url] to [os] until [until] or the stream ends: [Kept.LOCKED] for an
     * encrypted HLS stream that can't be kept, [Kept.WHOLE] for one of a set length read to its
     * end. [onWritten] hears how much each piece added.
     */
    private suspend fun keep(url: String, os: OutputStream, until: Long, hlsKept: HlsKept, onWritten: (Long) -> Unit): Kept {
        val request = Request.Builder().url(url).header("User-Agent", "NeonTokyoTV").build()
        streamHttp.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw java.io.IOException("HTTP ${response.code}")
            val type = response.header("Content-Type").orEmpty().lowercase()
            val body = response.body ?: throw java.io.IOException("no body")
            val hls = "mpegurl" in type || url.substringBefore('?').lowercase().endsWith(".m3u8")
            if (hls) {
                val text = playlist(body.string())
                return if (keepHls(response.request.url.toString(), text, os, until, hlsKept, onWritten)) Kept.LOCKED else Kept.GOING
            }
            // (an error page answered as if it were the channel: a few KB of it was "the whole
            // file", and the match was called recorded. Told by its first byte too, as some
            // providers name the stream itself text: a TS packet starts with 'G')
            if (type.startsWith("text/") || "json" in type) {
                val first = body.source().let { if (it.request(1)) it.buffer[0].toInt() else -1 }
                // (a playlist by neither its name nor its type)
                if (first == '#'.code) {
                    return if (keepHls(response.request.url.toString(), playlist(body.string()), os, until, hlsKept, onWritten)) Kept.LOCKED else Kept.GOING
                }
                if (first != 0x47) throw java.io.IOException("a page came, not the channel ($type)")
            }
            val sized = response.header("Content-Length")?.toLongOrNull()?.let { it > 0 } == true
            val input = body.byteStream()
            val buffer = ByteArray(64 * 1024)
            var pending = 0L
            var told = System.currentTimeMillis()
            var ended = false
            while (coroutineContext.isActive && System.currentTimeMillis() < until) {
                val n = input.read(buffer)
                if (n < 0) { ended = true; break }
                os.write(buffer, 0, n)
                pending += n
                if (System.currentTimeMillis() - told > 5_000L) { onWritten(pending); pending = 0L; told = System.currentTimeMillis() }
            }
            if (pending > 0) onWritten(pending)
            os.flush()
            return if (ended && sized) Kept.WHOLE else Kept.GOING
        }
    }

    private suspend fun keepHls(firstUrl: String, firstText: String, os: OutputStream, until: Long, kept: HlsKept, onWritten: (Long) -> Unit): Boolean {
        var listUrl = firstUrl
        var text = firstText
        // a master list: the variant with the most bits
        if ("#EXT-X-STREAM-INF" in text) {
            val lines = text.lines()
            val best = lines.indices.filter { lines[it].startsWith("#EXT-X-STREAM-INF") }.maxByOrNull { i ->
                Regex("BANDWIDTH=(\\d+)").find(lines[i])?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            } ?: return false
            val variant = lines.drop(best + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") } ?: return false
            listUrl = resolve(listUrl, variant.trim())
            text = fetchText(listUrl)
        }
        val seen = kept.seen
        while (coroutineContext.isActive && System.currentTimeMillis() < until) {
            if (Regex("#EXT-X-KEY:METHOD=(?!NONE)").containsMatchIn(text)) return true
            Regex("#EXT-X-MAP:URI=\"([^\"]+)\"").find(text)?.groupValues?.get(1)?.let { resolve(listUrl, it) }?.takeIf { it != kept.map }?.let {
                onWritten(fetchTo(it, os))
                kept.map = it
            }
            val segments = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
            for (s in segments) {
                if (!coroutineContext.isActive || System.currentTimeMillis() >= until) break
                val u = resolve(listUrl, s)
                if (!seen.add(u)) continue
                try {
                    onWritten(fetchTo(u, os))
                } catch (e: java.io.IOException) {
                    // (this one is still to come)
                    seen.remove(u)
                    throw e
                }
            }
            while (seen.size > 400) seen.remove(seen.first())
            if ("#EXT-X-ENDLIST" in text) break
            val target = Regex("#EXT-X-TARGETDURATION:(\\d+)").find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 6L
            delay((target * 1000L / 2).coerceIn(1_000L, 6_000L))
            text = fetchText(listUrl)
        }
        os.flush()
        return false
    }

    private fun fetchText(url: String): String {
        streamHttp.newCall(Request.Builder().url(url).header("User-Agent", "NeonTokyoTV").build()).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
            return playlist(r.body?.string().orEmpty())
        }
    }

    /** [text] when it is a playlist; a page of the provider's in its place is a failure, not an empty list. */
    private fun playlist(text: String): String =
        if (text.trimStart('\uFEFF', ' ', '\r', '\n').startsWith("#EXTM3U")) text else throw java.io.IOException("a page came, not the channel's list")

    private fun fetchTo(url: String, os: OutputStream): Long {
        streamHttp.newCall(Request.Builder().url(url).header("User-Agent", "NeonTokyoTV").build()).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
            val input = r.body?.byteStream() ?: return 0L
            return input.copyTo(os, 64 * 1024)
        }
    }

    private fun resolve(base: String, ref: String): String =
        if (ref.startsWith("http://") || ref.startsWith("https://")) ref
        else base.toHttpUrlOrNull()?.resolve(ref)?.toString() ?: ref
}

/**
 * A recording's file that stops while the box still has [keep] bytes free ([free] is asked every
 * [EVERY] bytes written). A channel's stream is one connection for hours: the room looked at only
 * before each connection let a long match fill the box to its last byte, where the box's own
 * settings and databases fail too.
 */
internal class RoomGuard(private val to: OutputStream, private val keep: Long, private val free: () -> Long) : OutputStream() {
    class Full : java.io.IOException("no room left")

    private var since = 0L

    private fun check(n: Int) {
        since += n
        if (since < EVERY) return
        since = 0L
        if (free() < keep) throw Full()
    }

    override fun write(b: Int) { to.write(b); check(1) }
    override fun write(b: ByteArray, off: Int, len: Int) { to.write(b, off, len); check(len) }
    override fun flush() = to.flush()
    override fun close() = to.close()

    companion object { const val EVERY = 16L * 1024 * 1024 }
}
